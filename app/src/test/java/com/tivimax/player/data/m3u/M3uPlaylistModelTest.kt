package com.tivimax.player.data.m3u

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.tivimax.player.data.playlist.Playlist
import com.tivimax.player.data.playlist.PlaylistRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** G-082: Liste türü alanları eski kayıtları bozmamalı (eski listeler Xtream olarak okunur). */
class M3uPlaylistModelTest {
    private val gson = Gson()
    private val type = object : TypeToken<List<Playlist>>() {}.type

    @Test
    fun `tur alani olmayan eski kayit Xtream olarak okunur`() {
        val eski = """[{"id":"p1","name":"Evim","serverUrl":"http://s.example","username":"u","password":"p",
            |"dbName":"jaw_pl_p1","createdAt":1,"isSynced":true,"lastSyncAt":"dün"}]""".trimMargin()
        val raw: List<Playlist> = gson.fromJson(eski, type)
        val p = PlaylistRepository.normalizeM3uFields(raw.single())
        assertEquals(Playlist.TYPE_XTREAM, p.type)
        assertEquals("", p.m3uUrl)
        assertEquals("", p.epgUrl)
        assertFalse(p.isM3u)
        assertEquals("http://s.example", p.serverUrl)
    }

    @Test
    fun `M3U liste yazilip geri okunur`() {
        val p = Playlist(
            id = "p2", name = "Liste", serverUrl = "", username = "", password = "", dbName = "jaw_pl_p2",
            createdAt = 2L, type = Playlist.TYPE_M3U, m3uUrl = "http://l.example/list.m3u", epgUrl = "http://e.example/g.xml"
        )
        val json = gson.toJson(listOf(p))
        assertTrue(json.contains("\"type\":\"m3u\""))
        assertFalse(json.contains("isM3u"))
        val geri: List<Playlist> = gson.fromJson(json, type)
        assertEquals(p, PlaylistRepository.normalizeM3uFields(geri.single()))
        assertTrue(geri.single().isM3u)
    }
}
