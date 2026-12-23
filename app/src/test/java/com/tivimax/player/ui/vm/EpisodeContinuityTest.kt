package com.tivimax.player.ui.vm

import com.tivimax.player.data.model.SeriesEpisode
import com.tivimax.player.data.model.SeriesInfoResponse
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.preferences.EpisodeRef
import com.tivimax.player.data.preferences.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeContinuityTest {
    private fun ep(id: String, season: Int) = SeriesEpisode(id = id, season = season)

    private val episodes = mapOf(
        "10" to listOf(ep("100", 10)),
        "01" to listOf(ep("11", 1), ep("12", 1)),
        "2" to emptyList(),
        "3" to listOf(ep("31", 3), ep("32", 3))
    )

    @Test
    fun `ayni sezonda sonraki ve onceki bolum`() {
        assertEquals("12", EpisodeOrder.next(episodes, "11")?.id)
        assertEquals("11", EpisodeOrder.previous(episodes, "12")?.id)
    }

    @Test
    fun `sezon gecisinde bos sezon atlanir`() {
        assertEquals("31", EpisodeOrder.next(episodes, "12")?.id)
        assertEquals("12", EpisodeOrder.previous(episodes, "31")?.id)
    }

    @Test
    fun `sezonlar sayi sirasiyla gezilir`() {
        assertEquals("100", EpisodeOrder.next(episodes, "32")?.id)
        assertEquals("32", EpisodeOrder.previous(episodes, "100")?.id)
    }

    @Test
    fun `ilk bolumun oncesi son bolumun sonrasi yok`() {
        assertNull(EpisodeOrder.previous(episodes, "11"))
        assertNull(EpisodeOrder.next(episodes, "100"))
    }

    @Test
    fun `dizide olmayan bolum icin sonuc yok`() {
        assertNull(EpisodeOrder.next(episodes, "999"))
        assertNull(EpisodeOrder.previous(episodes, "999"))
        assertNull(EpisodeOrder.next(emptyMap(), "11"))
    }

    @Test
    fun `bolumun dizide olup olmadigi bulunur`() {
        assertTrue(containsEpisode(SeriesInfoResponse(episodes = episodes), "31"))
        assertFalse(containsEpisode(SeriesInfoResponse(episodes = episodes), "999"))
        assertFalse(containsEpisode(SeriesInfoResponse(), "31"))
        assertFalse(containsEpisode(null, "31"))
    }

    @Test
    fun `kayittan oynatilabilir bolum kurulur`() {
        val episode = EpisodeRef(
            episodeId = "31", seriesId = 7, season = 3, episodeNum = 1, title = "Dönüş", ext = "mkv", image = "kapak"
        ).toEpisode()
        assertEquals("31", episode.id)
        assertEquals(3, episode.season)
        assertEquals(1, episode.episodeNum)
        assertEquals("Dönüş", episode.title)
        assertEquals("mkv", episode.containerExtension)
        assertEquals("kapak", episode.info?.movieImage)
    }

    private fun progress(id: Int, positionMs: Long = 60_000L, timestamp: Long = 1L) =
        id.toString() to WatchProgress(id, positionMs, 100_000L, timestamp)

    private fun ref(id: Int, seriesId: Int) = id.toString() to EpisodeRef(episodeId = id.toString(), seriesId = seriesId)

    private val series = listOf(
        SeriesStream(seriesId = 7, name = "A", categoryId = "dram"),
        SeriesStream(seriesId = 8, name = "B", categoryId = "yetiskin")
    )

    private fun ids(
        progress: Map<String, WatchProgress>,
        refs: Map<String, EpisodeRef>,
        blocked: Set<String> = emptySet()
    ) = continueEpisodes(progress, refs, series, blocked).map { it.second.episodeId }

    @Test
    fun `yarim kalan bolumler en yeniden eskiye siralanir`() {
        val result = continueEpisodes(
            mapOf(progress(1, timestamp = 1L), progress(2, timestamp = 2L)),
            mapOf(ref(1, 7), ref(2, 8)),
            series,
            emptySet()
        )
        assertEquals(listOf("2", "1"), result.map { it.second.episodeId })
        assertEquals(listOf("B", "A"), result.map { it.third.name })
    }

    @Test
    fun `bitmis bolum ve on saniyenin alti cikmaz`() {
        assertEquals(emptyList<String>(), ids(mapOf(progress(1, positionMs = 95_000L)), mapOf(ref(1, 7))))
        assertEquals(emptyList<String>(), ids(mapOf(progress(1, positionMs = 10_000L)), mapOf(ref(1, 7))))
    }

    @Test
    fun `dizi basina yalniz en yeni bolum cikar`() {
        val watched = mapOf(progress(1, timestamp = 5L), progress(2, timestamp = 9L), progress(3, timestamp = 7L))
        assertEquals(listOf("2"), ids(watched,mapOf(ref(1, 7), ref(2, 7), ref(3, 7))))
    }

    @Test
    fun `engelli kategorideki dizinin bolumu cikmaz`() {
        val watched = mapOf(progress(1), progress(2))
        assertEquals(listOf("1"), ids(watched,mapOf(ref(1, 7), ref(2, 8)), blocked = setOf("yetiskin")))
    }

    @Test
    fun `dizisi ya da ilerlemesi olmayan kayit cikmaz`() {
        assertEquals(emptyList<String>(), ids(mapOf(progress(1)), mapOf(ref(1, 99))))
        assertEquals(emptyList<String>(), ids(emptyMap(), mapOf(ref(1, 7))))
        // Dizi bilgisi olmayan ilerleme (film ya da eski kayıt)
        assertEquals(emptyList<String>(), ids(mapOf(progress(7)), emptyMap()))
    }

    private val drama = series[0]
    private val adult = series[1]

    @Test
    fun `kategoriler okunmadan karttaki bolum acilmaz`() {
        assertFalse(canResumeEpisode(drama, filter = null, blockedNow = emptySet()))
    }

    @Test
    fun `engelli kategorideki dizinin bolumu karttan acilmaz`() {
        assertFalse(canResumeEpisode(adult, filter = setOf("yetiskin"), blockedNow = setOf("yetiskin")))
        // Süzgeç akışı kilidin kapandığını henüz görmemiş olsa da o anki kilit durumu geçerlidir
        assertFalse(canResumeEpisode(adult, filter = emptySet(), blockedNow = setOf("yetiskin")))
        assertFalse(canResumeEpisode(adult, filter = setOf("yetiskin"), blockedNow = emptySet()))
    }

    @Test
    fun `serbest kategorideki dizinin bolumu karttan acilir`() {
        assertTrue(canResumeEpisode(drama, filter = emptySet(), blockedNow = emptySet()))
        assertTrue(canResumeEpisode(drama, filter = setOf("yetiskin"), blockedNow = setOf("yetiskin")))
    }
}
