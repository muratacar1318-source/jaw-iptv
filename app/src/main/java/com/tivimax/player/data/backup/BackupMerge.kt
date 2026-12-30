package com.tivimax.player.data.backup

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.tivimax.player.data.backup.BackupKeys.Merge
import com.tivimax.player.data.backup.BackupKeys.Scope
import com.tivimax.player.data.playlist.Playlist
import com.tivimax.player.data.playlist.PlaylistRepository
import com.tivimax.player.data.preferences.EpisodeRef
import com.tivimax.player.data.preferences.LiveChannelGroup
import com.tivimax.player.data.preferences.MAX_EPISODE_REFS
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.preferences.WatchProgress
import com.tivimax.player.data.preferences.parseEpisodeRefs
import com.tivimax.player.data.preferences.trimProgress
import com.tivimax.player.data.profile.MAIN_PROFILE_ID
import com.tivimax.player.data.profile.Profile
import com.tivimax.player.data.profile.ProfileRepository
import com.tivimax.player.data.reminder.ReminderRules
import java.util.Locale

/** Yedeğin içeriği ve geri yüklemenin sonucu. Sayılar yedektekilerdir. */
data class BackupSummary(
    val playlists: Int,
    val profiles: Int,
    val favorites: Int,
    /** Profil sınırı dolu olduğu için eklenemeyen profiller. */
    val skippedProfiles: Int,
    val createdAtMs: Long,
    /** Cihazda hiç liste yokken geri yüklendiyse açılacak liste; öbür durumda null (açık liste değişmez). */
    val openPlaylistId: String?
) {
    /** "2 liste, 3 profil, 45 favori" */
    val contents: String
        get() = listOfNotNull(
            "$playlists liste".takeIf { playlists > 0 },
            "$profiles profil".takeIf { profiles > 1 },
            "$favorites favori".takeIf { favorites > 0 }
        ).joinToString(", ").ifEmpty { "yalnız ayarlar" }

    val message: String
        get() = if (skippedProfiles == 0) {
            "Yedek geri yüklendi: $contents."
        } else {
            "Yedek geri yüklendi; en fazla ${ProfileRepository.MAX_PROFILES} profil olabildiği için $skippedProfiles profil eklenmedi."
        }
}

/**
 * Yedeği cihazdaki kayıtlarla birleştirir (saf). Cihazdaki hiçbir liste, profil, favori ya da izleme kaydı silinmez;
 * yalnız uygulama geneli ayarlar yedekteki değeri alır.
 */
internal class BackupMerge(
    private val current: Map<String, Any>,
    private val backup: BackupCodec.Backup,
    private val nowMs: Long,
    private val newId: () -> String
) {
    class Plan(val changes: Map<String, Any>, val summary: BackupSummary)

    private val gson = Gson()
    private val changes = LinkedHashMap<String, Any>()
    private val playlistIds = LinkedHashMap<String, String>()
    private val profileIds = LinkedHashMap<String, String>()

    fun plan(): Plan {
        val values = backup.values.filter { (name, value) -> BackupKeys.ruleFor(name, value) != null }
        if (values.isEmpty()) throw BackupException("Yedekte geri yüklenecek bilgi yok.")

        val openPlaylistId = mergePlaylists(values)
        val skippedProfiles = mergeProfiles(values)
        if (openPlaylistId != null) {
            changes[BackupKeys.ACTIVE_PLAYLIST] = openPlaylistId
            changes[BackupKeys.ACTIVE_PROFILE] = profileIds[values[BackupKeys.ACTIVE_PROFILE] as? String] ?: MAIN_PROFILE_ID
        }

        var favorites = 0
        for ((name, value) in values) {
            val rule = BackupKeys.ruleFor(name, value) ?: continue
            if (rule.scope == Scope.STRUCTURE) continue
            if (rule.scope == Scope.SETTING) {
                changes[name] = value
                continue
            }
            val key = BackupKeys.parse(name) ?: continue
            val playlistId = playlistIds[key.playlistId] ?: continue
            if (key.base in BackupKeys.FAVORITES) favorites += (value as Set<*>).size
            val profileId = profileIds[key.profileId] ?: continue
            val target = UserPreferences.personalKey(key.base, playlistId, profileId)
            val existing = (changes[target] ?: current[target])?.takeIf { rule.type.accepts(it) }
            changes[target] = merged(rule.merge, existing, value, playlistId)
        }
        return Plan(
            changes = changes.filter { (name, value) -> current[name] != value },
            summary = BackupSummary(
                playlists = playlistIds.size,
                profiles = profileIds.size + skippedProfiles,
                favorites = favorites,
                skippedProfiles = skippedProfiles,
                createdAtMs = backup.createdAtMs,
                openPlaylistId = openPlaylistId
            )
        )
    }

    /** Cihazda olmayan listeleri ekler; cihazda hiç liste yoksa açılacak listenin kimliğini döner. */
    private fun mergePlaylists(values: Map<String, Any>): String? {
        val incoming = PlaylistRepository.parsePlaylistsJson(values[BackupKeys.PLAYLISTS] as? String, gson)
            ?: throw BackupException(BackupCodec.DAMAGED)
        val rawDevice = current[BackupKeys.PLAYLISTS] as? String
        val device = PlaylistRepository.parsePlaylistsJson(rawDevice, gson).orEmpty()
        val all = device.toMutableList()
        for (playlist in incoming) {
            if (playlist.id in playlistIds) continue
            val same = device.filter { isSameAccount(it, playlist) }
            val match = same.firstOrNull { it.id == playlist.id } ?: same.firstOrNull()
            if (match != null) {
                playlistIds[playlist.id] = match.id
                continue
            }
            val id = freeId(playlist.id, all.map { it.id })
            playlistIds[playlist.id] = id
            // İçerik yedekte yoktur: liste kurulmamış sayılır ve açılınca yeniden iner
            all += playlist.copy(id = id, dbName = PlaylistRepository.dbNameFor(id), isSynced = false, lastSyncAt = "")
        }
        if (all.size > device.size) {
            if (rawDevice != null && PlaylistRepository.hasUnreadableRecords(rawDevice, gson)) {
                changes[PlaylistRepository.KEY_PLAYLISTS_UNREADABLE.name] = rawDevice
            }
            changes[BackupKeys.PLAYLISTS] = gson.toJson(all)
        }
        if (device.isNotEmpty() || all.isEmpty()) return null
        val active = values[BackupKeys.ACTIVE_PLAYLIST] as? String ?: PlaylistRepository.DEFAULT_PLAYLIST_ID
        return playlistIds[active] ?: all.first().id
    }

    /** Eklenemeyen profil sayısını döner. */
    private fun mergeProfiles(values: Map<String, Any>): Int {
        val device = ProfileRepository.parseProfiles(current[BackupKeys.PROFILES] as? String)
        val all = device.toMutableList()
        var skipped = 0
        for (profile in ProfileRepository.parseProfiles(values[BackupKeys.PROFILES] as? String)) {
            if (profile.id in profileIds) continue
            val name = ProfileRepository.cleanName(profile.name)
            if (profile.id == MAIN_PROFILE_ID) {
                profileIds[profile.id] = MAIN_PROFILE_ID
                // Ana profil cihazda hiç düzenlenmediyse yedekteki adını ve rengini alır
                val index = all.indexOfFirst { it.id == MAIN_PROFILE_ID }
                if (name != null && all[index] == ProfileRepository.defaultProfiles().first()) {
                    all[index] = profile.copy(name = name)
                }
                continue
            }
            val match = device.firstOrNull { it.id == profile.id } ?: device.firstOrNull {
                it.id != MAIN_PROFILE_ID && it.isKids == profile.isKids && it.name.equals(name, ignoreCase = true)
            }
            if (match != null) {
                profileIds[profile.id] = match.id
            } else if (name == null || !ProfileRepository.canAdd(all)) {
                skipped++
            } else {
                val id = freeId(profile.id, all.map { it.id })
                profileIds[profile.id] = id
                all += Profile(id, name, profile.colorIndex, profile.isKids)
            }
        }
        if (all != device) changes[BackupKeys.PROFILES] = gson.toJson(all)
        return skipped
    }

    /** Kimlik dosya ve ayar adlarına girer: biçimi beklenmedikse ya da cihazda kullanılıyorsa yenisi verilir. */
    private fun freeId(id: String, taken: List<String>): String =
        if (SAFE_ID.matches(id) && id !in taken) id else newId()

    private fun isSameAccount(a: Playlist, b: Playlist): Boolean = when {
        a.isM3u != b.isM3u -> false
        a.isM3u -> a.m3uUrl.isNotBlank() && a.m3uUrl.trim() == b.m3uUrl.trim()
        else -> a.username.trim() == b.username.trim() && serverKey(a) == serverKey(b)
    }

    private fun serverKey(playlist: Playlist): String =
        playlist.serverUrl.trim().lowercase(Locale.ROOT).substringAfter("://").trimEnd('/')

    private fun merged(merge: Merge, device: Any?, incoming: Any, playlistId: String): Any = when (merge) {
        Merge.KEEP_DEVICE -> device ?: incoming
        Merge.UNION -> texts(device) + texts(incoming)
        else -> mergedJson(merge, device as? String ?: "", incoming as String, playlistId)
    }

    private fun texts(value: Any?): Set<String> = (value as? Set<*>).orEmpty().filterIsInstance<String>().toSet()

    private fun mergedJson(merge: Merge, device: String, incoming: String, playlistId: String): String = when (merge) {
        Merge.PROGRESS -> gson.toJson(trimProgress(newest(readProgress(device), readProgress(incoming)) { it.timestamp }))
        Merge.EPISODES -> gson.toJson(
            newest(readEpisodes(device), readEpisodes(incoming)) { it.savedAt }.entries
                .sortedByDescending { it.value.savedAt }.take(MAX_EPISODE_REFS).associate { it.key to it.value }
        )
        Merge.CHANNELS -> gson.toJson(
            (readList(device) + readList(incoming)).mapNotNull { it.toDoubleOrNull()?.toInt() }.distinct().take(MAX_RECENT_CHANNELS)
        )
        Merge.SEARCHES -> gson.toJson(
            (readList(device) + readList(incoming)).distinctBy { it.lowercase(Locale.ROOT) }.take(MAX_RECENT_SEARCHES)
        )
        Merge.ORDER -> gson.toJson((readList(device) + readList(incoming)).distinct())
        Merge.GROUPS -> gson.toJson(mergedGroups(readGroups(device), readGroups(incoming)))
        Merge.NAMES -> gson.toJson(readNames(incoming) + readNames(device))
        Merge.REMINDERS -> ReminderRules.toJson(
            ReminderRules.prune(
                ReminderRules.fromJson(device) + ReminderRules.fromJson(incoming).map { it.copy(playlistId = playlistId) },
                nowMs
            )
        )
        Merge.KEEP_DEVICE, Merge.UNION -> incoming
    }

    private fun <T> newest(device: Map<String, T>, incoming: Map<String, T>, time: (T) -> Long): Map<String, T> {
        val result = LinkedHashMap(device)
        for ((key, value) in incoming) {
            val existing = result[key]
            if (existing == null || time(existing) < time(value)) result[key] = value
        }
        return result
    }

    private fun mergedGroups(device: List<LiveChannelGroup>, incoming: List<LiveChannelGroup>): List<LiveChannelGroup> {
        val extra = incoming.associateBy { it.id }
        val known = device.mapTo(HashSet()) { it.id }
        return device.map { group ->
            group.copy(channelIds = (group.channelIds + extra[group.id]?.channelIds.orEmpty()).distinct())
        } + incoming.filter { it.id !in known }
    }

    private fun readProgress(json: String): Map<String, WatchProgress> =
        read<Map<String, WatchProgress?>>(json, object : TypeToken<Map<String, WatchProgress?>>() {}).withoutNulls()

    private fun readEpisodes(json: String): Map<String, EpisodeRef> {
        if (json.isBlank()) return emptyMap()
        val refs: Map<String, EpisodeRef?> = parseEpisodeRefs(gson, json)
        return refs.withoutNulls()
    }

    private fun readNames(json: String): Map<String, String> =
        read<Map<String, String?>>(json, object : TypeToken<Map<String, String?>>() {}).withoutNulls()

    private fun readList(json: String): List<String> =
        read<List<String?>>(json, object : TypeToken<List<String?>>() {}).orEmpty().filterNotNull()

    private fun readGroups(json: String): List<LiveChannelGroup> =
        read<List<LiveChannelGroup?>>(json, object : TypeToken<List<LiveChannelGroup?>>() {}).orEmpty().mapNotNull { group ->
            // Gson eksik alanı null bırakabilir
            val id: String? = group?.id
            val name: String? = group?.name
            val channelIds: List<String?>? = group?.channelIds
            if (id.isNullOrBlank()) null else LiveChannelGroup(id, name.orEmpty(), channelIds.orEmpty().filterNotNull())
        }

    /** Bozuk kayıt boş sayılır; tek bozuk kayıt bütün geri yüklemeyi durdurmaz. */
    private fun <T> read(json: String, type: TypeToken<T>): T? = try {
        if (json.isBlank()) null else gson.fromJson<T>(json, type.type)
    } catch (_: Exception) {
        null
    }

    private fun <T : Any> Map<String, T?>?.withoutNulls(): Map<String, T> {
        val result = LinkedHashMap<String, T>()
        this?.forEach { (key, value) -> if (value != null) result[key] = value }
        return result
    }

    private companion object {
        val SAFE_ID = Regex("[A-Za-z0-9-]{1,64}")
        const val MAX_RECENT_CHANNELS = 20
        const val MAX_RECENT_SEARCHES = 8
    }
}
