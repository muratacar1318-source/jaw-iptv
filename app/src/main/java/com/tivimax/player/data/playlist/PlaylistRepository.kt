package com.tivimax.player.data.playlist

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.tivimax.player.data.config.AppConfig
import com.tivimax.player.data.network.UrlParts
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.preferences.appDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class PlaylistRepository(private val context: Context) {

    private val gson = Gson()

    companion object {
        val KEY_PLAYLISTS = stringPreferencesKey("playlists_json")
        val KEY_ACTIVE_PLAYLIST_ID = stringPreferencesKey("active_playlist_id")
        /** Okunamayan liste kaydının yedeği; üstüne yeni liste yazılırken eski veri burada kalır. */
        val KEY_PLAYLISTS_UNREADABLE = stringPreferencesKey("playlists_json_unreadable")

        /** G-024 geçişi yapıldı: sonrasında kayıtlı https adresi kullanıcının güvenli bağlantı seçimidir. */
        private val KEY_HTTPS_MIGRATED = booleanPreferencesKey("https_migrated")

        const val DEFAULT_PLAYLIST_ID = "default"
        const val DEFAULT_DB_NAME = "jaw_iptv.db"

        /** Uygulamanın eski adından kalan dosya öneki. Yalnızca eski kayıtları yeni ada taşımak için. */
        const val LEGACY_FILE_PREFIX = "vega_"
        const val FILE_PREFIX = "jaw_"

        /** Eski adla kaydedilmiş veritabanı adını yeni öneke çevirir; diğer adları olduğu gibi bırakır. */
        fun migrateLegacyDbName(dbName: String): String {
            return if (dbName.startsWith(LEGACY_FILE_PREFIX)) {
                FILE_PREFIX + dbName.removePrefix(LEGACY_FILE_PREFIX)
            } else {
                dbName
            }
        }

        fun dbNameFor(playlistId: String): String {
            return if (playlistId == DEFAULT_PLAYLIST_ID) {
                DEFAULT_DB_NAME
            } else {
                "jaw_pl_${playlistId}.db"
            }
        }

        /**
         * Bir liste silindiğinde bir sonraki aktif listenin kimliğini belirler.
         * Aktif liste silinmediyse mevcut aktif kimlik korunur.
         * Aktif liste silindiyse listede kalan ilk eleman seçilir, liste boşsa null döner.
         */
        fun selectNextActive(
            remainingPlaylists: List<Playlist>,
            removedId: String,
            currentActiveId: String
        ): String? {
            if (removedId != currentActiveId) {
                return currentActiveId
            }
            return remainingPlaylists.firstOrNull()?.id
        }

        /**
         * Aynı hesabın (ya da aynı liste adresinin) kurulumu bitmemiş kaydı; yeniden girişte ikinci kayıt açılmaz.
         * Bağlantı türü (güvenli/normal) değiştirilerek yeniden girilse de aynı hesaptır.
         */
        fun findUnfinished(
            playlists: List<Playlist>,
            serverUrl: String,
            username: String,
            m3uUrl: String = ""
        ): Playlist? {
            return playlists.firstOrNull { p ->
                when {
                    p.isSynced -> false
                    m3uUrl.isNotEmpty() -> p.isM3u && p.m3uUrl == m3uUrl
                    else -> !p.isM3u && p.username == username &&
                        UrlParts.withoutHttpScheme(p.serverUrl).equals(UrlParts.withoutHttpScheme(serverUrl), ignoreCase = true)
                }
            }
        }

        /**
         * Liste başka bir sağlayıcının hesabına mı çevrildi? Yalnız sunucu makinesi VE kullanıcı adı birlikte
         * değiştiyse doğru: tek başına değişim çoğunlukla aynı sağlayıcıda yenilemedir, eski içerik işe yarar.
         */
        fun isDifferentProvider(
            oldServerUrl: String,
            oldUsername: String,
            newServerUrl: String,
            newUsername: String
        ): Boolean {
            if (oldUsername.trim() == newUsername.trim()) return false
            val oldHost = UrlParts.withScheme(oldServerUrl).toHttpUrlOrNull()?.host
            val newHost = UrlParts.withScheme(newServerUrl).toHttpUrlOrNull()?.host
            if (oldHost != null && newHost != null) return oldHost != newHost
            return !oldServerUrl.trim().trimEnd('/').equals(newServerUrl.trim().trimEnd('/'), ignoreCase = true)
        }

        /**
         * G-082: G-082 öncesi kayıtlarda type/m3uUrl/epgUrl alanları yoktur ve Gson bunları null bırakır.
         * Null tür "xtream", null adresler boş metin yapılır; böylece eski listeler aynen Xtream olarak çalışır.
         */
        fun normalizeM3uFields(p: Playlist): Playlist {
            val type: String? = p.type
            val m3uUrl: String? = p.m3uUrl
            val epgUrl: String? = p.epgUrl
            if (!type.isNullOrBlank() && m3uUrl != null && epgUrl != null) return p
            return p.copy(
                type = if (type.isNullOrBlank()) Playlist.TYPE_XTREAM else type,
                m3uUrl = m3uUrl ?: "",
                epgUrl = epgUrl ?: ""
            )
        }

        /** Kayıtlı listeleri okur. Boş metin → boş liste; veri hiç okunamıyorsa → null (üstüne yazılmamalı). */
        fun parsePlaylistsJson(json: String?, gson: Gson): List<Playlist>? {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val root = gson.fromJson(json, JsonElement::class.java)
                if (root == null || root.isJsonNull) return emptyList()
                val records = root.asJsonArray
                val playlists = records.mapNotNull { readPlaylist(it, gson) }
                // Kayıt var ama hiçbiri okunamıyorsa boş liste sayılmaz; yoksa eski veri ezilir
                if (playlists.isEmpty() && records.size() > 0) null else playlists
            } catch (e: Exception) {
                logSilentFailure("Kayıtlı liste verisi okunamadı", e)
                null
            }
        }

        /**
         * Veride okunamayan kayıt var mı: tamamı okunamıyor ya da bir kısmı atlanıyor.
         * Öyleyse üstüne yazmadan önce ham veri yedeklenir; atlanan kayıt kalıcı silinmesin.
         */
        fun hasUnreadableRecords(json: String?, gson: Gson): Boolean {
            if (json.isNullOrBlank()) return false
            val readable = parsePlaylistsJson(json, gson) ?: return true
            return try {
                val root = gson.fromJson(json, JsonElement::class.java)
                root != null && root.isJsonArray && root.asJsonArray.size() > readable.size
            } catch (_: Exception) {
                true
            }
        }

        /** Tek kaydı okur; kimliği ya da veritabanı adı olmayan kayıt atlanır. */
        private fun readPlaylist(element: JsonElement, gson: Gson): Playlist? {
            return try {
                val p: Playlist? = gson.fromJson(element, Playlist::class.java)
                // Gson eksik alanı null bırakabilir; copy() null alanda çöktüğü için yeni nesne kurulur.
                val id: String? = p?.id
                val dbName: String? = p?.dbName
                if (p == null || id.isNullOrBlank() || dbName.isNullOrBlank()) {
                    throw IllegalArgumentException("eksik kayıt")
                }
                val name: String? = p.name
                val serverUrl: String? = p.serverUrl
                val username: String? = p.username
                val password: String? = p.password
                val lastSyncAt: String? = p.lastSyncAt
                val type: String? = p.type
                val m3uUrl: String? = p.m3uUrl
                val epgUrl: String? = p.epgUrl
                normalizeM3uFields(
                    Playlist(
                        id = id,
                        name = name ?: "",
                        serverUrl = serverUrl ?: "",
                        username = username ?: "",
                        password = password ?: "",
                        dbName = migrateLegacyDbName(dbName),
                        createdAt = p.createdAt,
                        isSynced = p.isSynced,
                        lastSyncAt = lastSyncAt ?: "",
                        type = type ?: "",
                        m3uUrl = m3uUrl ?: "",
                        epgUrl = epgUrl ?: ""
                    )
                )
            } catch (e: Exception) {
                logSilentFailure("Bozuk liste kaydı atlandı", e)
                null
            }
        }

        /**
         * HTTPS serverUrl kayıtlarını HTTP'ye çeviren saf yardımcı.
         */
        fun migrateHttpsToHttp(playlists: List<Playlist>, httpsUrl: String, httpUrl: String): List<Playlist> {
            return playlists.map { pl ->
                if (pl.serverUrl.equals(httpsUrl, ignoreCase = true)) {
                    pl.copy(serverUrl = httpUrl)
                } else {
                    pl
                }
            }
        }

        /**
         * Verilen durumlar için migration gerekip gerekmediğini ve oluşturulacak
         * playlist nesnesini belirler.
         */
        fun computeMigration(
            hasExistingPlaylists: Boolean,
            isLoggedIn: Boolean,
            serverUrl: String,
            username: String,
            password: String,
            isSynced: Boolean,
            lastSyncAt: String
        ): Playlist? {
            if (hasExistingPlaylists) return null
            if (!isLoggedIn) return null

            val effectiveUrl = if (serverUrl.equals(AppConfig.SERVER_URL_HTTPS, ignoreCase = true)) {
                AppConfig.SERVER_URL_HTTP
            } else if (serverUrl.isBlank() || serverUrl.contains("my-iptv-server")) {
                AppConfig.DEFAULT_SERVER_URL
            } else {
                serverUrl
            }

            return Playlist(
                id = DEFAULT_PLAYLIST_ID,
                name = "Ana liste",
                serverUrl = effectiveUrl,
                username = username,
                password = password,
                dbName = DEFAULT_DB_NAME,
                createdAt = System.currentTimeMillis(),
                isSynced = isSynced,
                lastSyncAt = lastSyncAt
            )
        }
    }

    // Her ayar kaydında yeniden yayınlanır; liste değişmediyse ayrıştırma yinelenmez
    val playlistsFlow: Flow<List<Playlist>> = context.appDataStore.data
        .map { prefs -> prefs[KEY_PLAYLISTS] }
        .distinctUntilChanged()
        .map { json -> parsePlaylists(json) }

    val activePlaylistIdFlow: Flow<String> = context.appDataStore.data.map { prefs ->
        prefs[KEY_ACTIVE_PLAYLIST_ID] ?: DEFAULT_PLAYLIST_ID
    }

    val activePlaylistFlow: Flow<Playlist?> = combine(playlistsFlow, activePlaylistIdFlow) { list, activeId ->
        list.find { it.id == activeId } ?: list.firstOrNull()
    }

    private fun parsePlaylists(json: String?): List<Playlist> {
        return parsePlaylistsJson(json, gson) ?: emptyList()
    }

    /** Okunamayan kayıt içeren veriyi, üstüne yazılmadan önce yedeğe alır. */
    private fun backupUnreadable(prefs: androidx.datastore.preferences.core.MutablePreferences) {
        val raw = prefs[KEY_PLAYLISTS] ?: return
        if (hasUnreadableRecords(raw, gson)) prefs[KEY_PLAYLISTS_UNREADABLE] = raw
    }

    suspend fun getPlaylists(): List<Playlist> {
        return playlistsFlow.first()
    }

    suspend fun getActivePlaylistId(): String {
        return activePlaylistIdFlow.first()
    }

    suspend fun getActivePlaylist(): Playlist? {
        return activePlaylistFlow.first()
    }

    suspend fun add(playlist: Playlist) {
        context.appDataStore.edit { prefs ->
            // Okunamayan kayıt silinmez, yedeğe alınır; kullanıcı yine de liste ekleyebilsin
            backupUnreadable(prefs)
            val current = parsePlaylistsJson(prefs[KEY_PLAYLISTS], gson).orEmpty().toMutableList()
            val existingIndex = current.indexOfFirst { it.id == playlist.id }
            if (existingIndex >= 0) {
                current[existingIndex] = playlist
            } else {
                current.add(playlist)
            }
            prefs[KEY_PLAYLISTS] = gson.toJson(current)
            if (current.size == 1) {
                prefs[KEY_ACTIVE_PLAYLIST_ID] = playlist.id
            }
        }
    }

    suspend fun update(playlist: Playlist) {
        add(playlist)
    }

    suspend fun remove(id: String): Playlist? {
        var nextActive: Playlist? = null
        context.appDataStore.edit { prefs ->
            // Kayıt okunamıyorsa üstüne yazılmaz
            val current = parsePlaylistsJson(prefs[KEY_PLAYLISTS], gson)?.toMutableList() ?: return@edit
            current.removeAll { it.id == id }
            backupUnreadable(prefs)
            prefs[KEY_PLAYLISTS] = gson.toJson(current)

            val currentActive = prefs[KEY_ACTIVE_PLAYLIST_ID] ?: DEFAULT_PLAYLIST_ID
            val nextActiveId = selectNextActive(current, id, currentActive)
            if (nextActiveId != null) {
                prefs[KEY_ACTIVE_PLAYLIST_ID] = nextActiveId
                nextActive = current.find { it.id == nextActiveId }
            } else {
                prefs.remove(KEY_ACTIVE_PLAYLIST_ID)
                nextActive = null
            }
        }
        return nextActive
    }

    suspend fun setActive(id: String) {
        context.appDataStore.edit { prefs ->
            prefs[KEY_ACTIVE_PLAYLIST_ID] = id
        }
    }

    /** Listeyi kullanılabilir işaretler. [timestamp] yalnız bütün adımlar bitince verilir; null ise son güncelleme zamanı korunur. */
    suspend fun markSynced(id: String, timestamp: String?) {
        context.appDataStore.edit { prefs ->
            // Kayıt okunamıyorsa üstüne yazılmaz
            val current = parsePlaylistsJson(prefs[KEY_PLAYLISTS], gson)?.toMutableList() ?: return@edit
            val index = current.indexOfFirst { it.id == id }
            if (index >= 0) {
                current[index] = current[index].copy(
                    isSynced = true,
                    lastSyncAt = timestamp ?: current[index].lastSyncAt
                )
                backupUnreadable(prefs)
                prefs[KEY_PLAYLISTS] = gson.toJson(current)
            }
        }
    }

    /**
     * Tek seferlik geçiş (Migration):
     * Liste kaydı yoksa ve kullanıcı giriş yapmışsa mevcut kimlik bilgilerinden
     * "default" (Ana liste) kaydı oluşturulur ve aktif yapılır.
     * Giriş yapılmamışsa liste boş bırakılır.
     */
    suspend fun migrateIfNeeded(userPrefs: UserPreferences): Playlist? {
        val existing = getPlaylists()
        if (existing.isNotEmpty()) {
            return getActivePlaylist()
        }
        // Kayıt var ama okunamıyorsa "Ana liste" kurulmaz; yoksa eski listeler silinir
        val rawJson = context.appDataStore.data.first()[KEY_PLAYLISTS]
        if (parsePlaylistsJson(rawJson, gson) == null) return null

        val isLoggedIn = userPrefs.isLoggedInFlow.first()
        val defaultPl = computeMigration(
            hasExistingPlaylists = existing.isNotEmpty(),
            isLoggedIn = isLoggedIn,
            serverUrl = userPrefs.serverUrlFlow.first(),
            username = userPrefs.usernameFlow.first(),
            password = userPrefs.passwordFlow.first(),
            isSynced = userPrefs.isPlaylistSyncedFlow.first(),
            lastSyncAt = userPrefs.lastSyncTimestampFlow.first()
        ) ?: return null

        add(defaultPl)
        setActive(DEFAULT_PLAYLIST_ID)
        return defaultPl
    }

    /**
     * Tüm listelerdeki HTTPS adreslerini HTTP adresine günceller (G-024 tek seferlik geçiş).
     * Geçiş bu çağrıda yapıldıysa true; daha önce yapıldıysa hiçbir adrese dokunmaz.
     */
    suspend fun migrateHttpsUrls(
        httpsUrl: String = AppConfig.SERVER_URL_HTTPS,
        httpUrl: String = AppConfig.SERVER_URL_HTTP
    ): Boolean {
        // Her açılışta depoya boşuna yazılmasın
        if (context.appDataStore.data.first()[KEY_HTTPS_MIGRATED] == true) return false
        var migrated = false
        context.appDataStore.edit { prefs ->
            // Kayıt okunamıyorsa üstüne yazılmaz
            val current = parsePlaylistsJson(prefs[KEY_PLAYLISTS], gson) ?: return@edit
            val updated = migrateHttpsToHttp(current, httpsUrl, httpUrl)
            if (updated != current) {
                backupUnreadable(prefs)
                prefs[KEY_PLAYLISTS] = gson.toJson(updated)
            }
            prefs[KEY_HTTPS_MIGRATED] = true
            migrated = true
        }
        return migrated
    }
}

/** G-057: Yutulan hatayı kaydeder. Mesajda adres/kimlik bilgisi olmasın diye yalnızca hata türü yazılır. */
private fun logSilentFailure(what: String, e: Throwable) {
    try {
        android.util.Log.w("PlaylistRepository", "$what (${e.javaClass.simpleName})")
    } catch (_: Throwable) {
        // sessiz: JVM birim test ortamında Android Log mock'lu olmayabilir
    }
}
