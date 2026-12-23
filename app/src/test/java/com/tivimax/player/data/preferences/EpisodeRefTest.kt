package com.tivimax.player.data.preferences

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeRefTest {
    private val gson = Gson()

    @Test
    fun `kayit JSON gidis donusunde ayni kalir`() {
        val map = mapOf(
            "31" to EpisodeRef("31", 7, 3, 1, "Dönüş", "mkv", "kapak", 5L),
            "32" to EpisodeRef("32", 7, 3, 2, "Son", "mp4", null, 6L)
        )
        assertEquals(map, parseEpisodeRefs(gson, gson.toJson(map)))
    }

    @Test
    fun `eksik alanlar varsayilan deger alir`() {
        val ref = parseEpisodeRefs(gson, """{"31":{"episodeId":"31","seriesId":7}}""").getValue("31")
        assertEquals(EpisodeRef(episodeId = "31", seriesId = 7), ref)
    }

    @Test
    fun `bozuk ya da bos kayitta bos harita doner`() {
        listOf("{bozuk", "[]", "", "null", "{}").forEach {
            assertTrue("$it boş harita vermeli", parseEpisodeRefs(gson, it).isEmpty())
        }
    }

    @Test
    fun `en yeni 100 kayit kalir`() {
        var map = emptyMap<String, EpisodeRef>()
        (1..101).forEach { i -> map = addEpisodeRef(map, "$i", EpisodeRef(episodeId = "$i", savedAt = i.toLong())) }
        assertEquals(100, map.size)
        assertFalse(map.containsKey("1"))
        assertTrue(map.containsKey("2"))
        assertTrue(map.containsKey("101"))
    }

    @Test
    fun `ayni bolum yeniden acilinca baska kayit atilmaz`() {
        val full = (1..100).associate { "$it" to EpisodeRef(episodeId = "$it", savedAt = it.toLong()) }
        val map = addEpisodeRef(full, "50", EpisodeRef(episodeId = "50", savedAt = 500L))
        assertEquals(full.keys, map.keys)
        assertEquals(500L, map.getValue("50").savedAt)
    }

    @Test
    fun `yeni kayit saati geride olsa bile kalir`() {
        val full = (1..100).associate { "$it" to EpisodeRef(episodeId = "$it", savedAt = it.toLong()) }
        val map = addEpisodeRef(full, "yeni", EpisodeRef(episodeId = "yeni", savedAt = 0L))
        assertEquals(100, map.size)
        assertTrue(map.containsKey("yeni"))
        assertFalse(map.containsKey("1"))
    }
}
