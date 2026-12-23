package com.tivimax.player.ui.series

import com.tivimax.player.data.model.SeriesEpisode
import com.tivimax.player.data.preferences.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesResumeTest {
    // 1. sezon: 11, 12, 13 · 2. sezon: 21, 22
    private val all = listOf(11, 12, 13, 21, 22).map {
        SeriesEpisode(id = it.toString(), episodeNum = it % 10, season = it / 10)
    }

    private fun watched(id: Int, at: Long) = id.toString() to WatchProgress(id, 100L, 100L, at)
    private fun half(id: Int, at: Long) = id.toString() to WatchProgress(id, 40L, 100L, at)
    private fun resume(vararg progress: Pair<String, WatchProgress>) = resumeEpisodeOf(all, mapOf(*progress))?.id

    @Test
    fun `kayit yoksa kalinan bolum yok`() = assertNull(resume())

    @Test
    fun `yarim bolumde kalinir`() = assertEquals("12", resume(watched(11, 1L), half(12, 2L)))

    @Test
    fun `biten bolumden sonrakine gecilir`() = assertEquals("12", resume(watched(11, 1L)))

    @Test
    fun `ayni anda izlendi yapilan sezondan sonra yeni sezon gelir`() =
        assertEquals("21", resume(watched(11, 5L), watched(12, 5L), watched(13, 5L)))

    @Test
    fun `eski bolum izlendi yapilinca izlenmis bolumler atlanir`() =
        assertEquals("13", resume(watched(12, 1L), watched(11, 2L)))

    @Test
    fun `hepsi izlendiyse son izlenende kalinir`() = assertEquals(
        "22",
        resume(watched(11, 1L), watched(12, 2L), watched(13, 3L), watched(21, 4L), watched(22, 5L))
    )

    @Test
    fun `ozel bolumler ve sayi olmayan sezon sona gider`() {
        assertEquals(listOf("1", "2", "0"), sortSeasonKeys(listOf("0", "1", "2")))
        assertEquals(listOf("0"), sortSeasonKeys(listOf("0")))
        assertEquals(listOf("2", "10"), sortSeasonKeys(listOf("10", "2")))
        assertEquals(listOf("1", "ek"), sortSeasonKeys(listOf("ek", "1")))
    }
}
