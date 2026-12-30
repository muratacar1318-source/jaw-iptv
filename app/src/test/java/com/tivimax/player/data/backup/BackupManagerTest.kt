package com.tivimax.player.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.google.gson.Gson
import com.tivimax.player.data.playlist.Playlist
import com.tivimax.player.data.playlist.PlaylistRepository
import com.tivimax.player.data.preferences.LiveChannelGroup
import com.tivimax.player.data.preferences.WatchProgress
import com.tivimax.player.data.profile.Profile
import com.tivimax.player.data.profile.ProfileRepository
import com.tivimax.player.data.reminder.ProgramReminder
import com.tivimax.player.data.reminder.ReminderRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupManagerTest {
    private class MemoryStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private val gson = Gson()
    private val source = MemoryStore()
    private val target = MemoryStore()

    private fun account(id: String, user: String, server: String = "http://ornek.test:8080") = Playlist(
        id = id, name = user, serverUrl = server, username = user, password = "s", dbName = PlaylistRepository.dbNameFor(id),
        createdAt = 1L, isSynced = true, lastSyncAt = "01.01.2026 10:00"
    )

    private fun MemoryStore.set(name: String, value: String) {
        runBlocking { edit { it[stringPreferencesKey(name)] = value } }
    }
    private fun MemoryStore.set(name: String, value: Set<String>) {
        runBlocking { edit { it[stringSetPreferencesKey(name)] = value } }
    }
    private fun MemoryStore.lists(vararg lists: Playlist) = set("playlists_json", gson.toJson(lists.toList()))
    private fun MemoryStore.profiles(vararg profiles: Profile) = set("profiles_json", gson.toJson(profiles.toList()))
    private fun MemoryStore.text(name: String): String? = data.value[stringPreferencesKey(name)]
    private fun MemoryStore.texts(name: String): Set<String>? = data.value[stringSetPreferencesKey(name)]
    private fun MemoryStore.readLists() = PlaylistRepository.parsePlaylistsJson(text("playlists_json"), gson).orEmpty()

    private fun transfer(): BackupSummary = runBlocking { BackupManager(target).import(BackupManager(source).export()).getOrThrow() }

    @Test
    fun `bos cihaza her sey gelir ve liste kurulmamis sayilir`() {
        source.lists(account("default", "ali"), account("ab-1", "veli"))
        source.profiles(Profile("main", "Murat", 2), Profile("c3", "Çocuk", 1, true))
        source.set("active_playlist_id", "ab-1")
        source.set("active_profile_id", "c3")
        source.set("fav_live", setOf("1", "2"))
        source.set("fav_vod__ab-1__p_c3", setOf("9"))
        source.set("app_theme", "AMOLED")

        val summary = transfer()

        assertEquals("ab-1", summary.openPlaylistId)
        assertEquals("Yedek geri yüklendi: 2 liste, 2 profil, 3 favori.", summary.message)
        assertEquals("ab-1", target.text("active_playlist_id"))
        assertEquals("c3", target.text("active_profile_id"))
        assertEquals(listOf("default", "ab-1"), target.readLists().map { it.id })
        assertTrue(target.readLists().none { it.isSynced || it.lastSyncAt.isNotEmpty() })
        assertEquals("Murat", ProfileRepository.parseProfiles(target.text("profiles_json")).first().name)
        assertEquals(setOf("1", "2"), target.texts("fav_live"))
        assertEquals(setOf("9"), target.texts("fav_vod__ab-1__p_c3"))
        assertEquals("AMOLED", target.text("app_theme"))
    }

    @Test
    fun `ayni liste cift eklenmez, favoriler birlesir`() {
        source.lists(account("default", "ali", "HTTP://ornek.test:8080/"))
        source.set("fav_live", setOf("1", "2"))
        target.lists(account("zz-9", "ali"))
        target.set("active_playlist_id", "zz-9")
        target.set("fav_live__zz-9", setOf("2", "3"))

        val summary = transfer()

        assertNull(summary.openPlaylistId)
        assertEquals(listOf(account("zz-9", "ali")), target.readLists())
        assertEquals("zz-9", target.text("active_playlist_id"))
        assertEquals(setOf("1", "2", "3"), target.texts("fav_live__zz-9"))
        assertNull(target.texts("fav_live"))
    }

    @Test
    fun `kimligi cakisan baska liste yeni kimlikle eklenir`() {
        source.lists(account("default", "veli"))
        source.set("fav_live", setOf("7"))
        target.lists(account("default", "ali"))
        target.set("fav_live", setOf("1"))

        transfer()

        val added = target.readLists().single { it.username == "veli" }
        assertFalse(added.id == "default")
        assertEquals(PlaylistRepository.dbNameFor(added.id), added.dbName)
        assertEquals(setOf("1"), target.texts("fav_live"))
        assertEquals(setOf("7"), target.texts("fav_live__${added.id}"))
    }

    @Test
    fun `dosyadaki kotu kimlik dosya adina girmez`() {
        source.lists(account("../../x", "ali"))
        transfer()
        assertFalse(target.readLists().single().dbName.contains("/"))
    }

    @Test
    fun `iki kez geri yuklemek hicbir seyi degistirmez`() {
        source.lists(account("default", "ali"), account("ab-1", "ali"))
        source.profiles(Profile("main", "Ana profil"), Profile("c3", "Ece"))
        source.set("fav_live__ab-1", setOf("4"))
        source.set("watch_progress_json", gson.toJson(mapOf("5" to WatchProgress(5, 10, 100, 50))))
        transfer()
        val first = target.data.value
        transfer()
        assertEquals(first.asMap(), target.data.value.asMap())
    }

    @Test
    fun `m3u listesi adresiyle taninir`() {
        fun m3u(id: String, url: String) = account(id, "").copy(serverUrl = "", type = Playlist.TYPE_M3U, m3uUrl = url)
        source.lists(m3u("a-1", "http://ornek.test/1.m3u"), m3u("a-2", "http://ornek.test/2.m3u"))
        target.lists(m3u("b-1", "http://ornek.test/1.m3u"))
        transfer()
        assertEquals(listOf("b-1", "a-2"), target.readLists().map { it.id })
    }

    @Test
    fun `ebeveyn sifresi ve cihaz turu tasinmaz, cihazdaki kalir`() {
        source.lists(account("default", "ali"))
        source.set("parental_pin", "1111")
        source.set("device_mode", "TV")
        runBlocking { source.edit { it[booleanPreferencesKey("light_mode")] = true } }
        target.set("parental_pin", "2222")
        val text = runBlocking { BackupManager(source).export() }
        assertFalse(text.contains("parental_pin") || text.contains("device_mode") || text.contains("light_mode"))
        transfer()
        assertEquals("2222", target.text("parental_pin"))
        assertNull(target.text("device_mode"))
    }

    @Test
    fun `izleme gecmisinde en yeni kayit kalir`() {
        source.lists(account("default", "ali"))
        target.lists(account("default", "ali"))
        source.set("watch_progress_json", gson.toJson(mapOf("1" to WatchProgress(1, 10, 100, 5), "2" to WatchProgress(2, 90, 100, 9))))
        target.set("watch_progress_json", gson.toJson(mapOf("1" to WatchProgress(1, 50, 100, 7), "2" to WatchProgress(2, 20, 100, 3))))
        transfer()
        val json = target.text("watch_progress_json")!!
        assertTrue(json.contains("\"positionMs\":50") && json.contains("\"positionMs\":90"))
        assertFalse(json.contains("\"positionMs\":10,") || json.contains("\"positionMs\":20,"))
    }

    @Test
    fun `gruplar birlesir, bozuk kayit geri yuklemeyi durdurmaz`() {
        source.lists(account("default", "ali"))
        target.lists(account("default", "ali"))
        source.set("live_channel_groups_json", gson.toJson(listOf(LiveChannelGroup("g1", "Spor", listOf("1", "2")), LiveChannelGroup("g2", "Haber"))))
        target.set("live_channel_groups_json", gson.toJson(listOf(LiveChannelGroup("g1", "Maç", listOf("2", "3")))))
        source.set("episode_refs_json", "{bozuk")
        transfer()
        assertEquals(
            gson.toJson(listOf(LiveChannelGroup("g1", "Maç", listOf("2", "3", "1")), LiveChannelGroup("g2", "Haber"))),
            target.text("live_channel_groups_json")
        )
    }

    @Test
    fun `hatirlatici yeni liste kimligini alir, gecmisi atilir`() {
        val soon = System.currentTimeMillis() + 3_600_000L
        source.lists(account("default", "ali"))
        target.lists(account("zz-9", "ali"))
        source.set(
            "program_reminders_json",
            ReminderRules.toJson(listOf(ProgramReminder(1, "K", "P", soon, soon + 1, "default"), ProgramReminder(2, "K", "P", 1_000L, 2_000L, "default")))
        )
        transfer()
        val reminders = ReminderRules.fromJson(target.text("program_reminders_json__zz-9"))
        assertEquals(listOf(1 to "zz-9"), reminders.map { it.streamId to it.playlistId })
    }

    @Test
    fun `profil siniri asilmaz ve kullaniciya soylenir`() {
        source.lists(account("default", "ali"))
        source.profiles(Profile("main", "Ana profil"), Profile("s1", "Ece"), Profile("s2", "Can"))
        source.set("fav_live__p_s1", setOf("1"))
        source.set("fav_live__p_s2", setOf("2"))
        target.lists(account("default", "ali"))
        target.profiles(Profile("main", "Ana profil"), Profile("t1", "ece"), Profile("t2", "B"), Profile("t3", "C"), Profile("t4", "D"))

        val summary = transfer()

        assertEquals(1, summary.skippedProfiles)
        assertTrue(summary.message.contains("1 profil eklenmedi"))
        assertEquals(5, ProfileRepository.parseProfiles(target.text("profiles_json")).size)
        assertEquals(setOf("1"), target.texts("fav_live__p_t1"))
        assertNull(target.texts("fav_live__p_s2"))
    }

    @Test
    fun `okunamayan yedek ve onizleme cihaza dokunmaz`() {
        target.lists(account("default", "ali"))
        source.set("playlists_json", "{bozuk")
        val before = target.data.value
        val manager = BackupManager(target)
        runBlocking {
            val text = BackupManager(source).export()
            assertTrue(manager.import(text).exceptionOrNull() is BackupException)
            assertTrue(manager.import("rastgele").exceptionOrNull() is BackupException)
            source.lists(account("ab-1", "veli"))
            assertEquals("1 liste", manager.preview(BackupManager(source).export()).getOrThrow().contents)
        }
        assertEquals(before, target.data.value)
    }
}
