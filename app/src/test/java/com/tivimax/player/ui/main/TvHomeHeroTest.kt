package com.tivimax.player.ui.main

import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.VodDetailInfo
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.data.preferences.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvHomeHeroTest {
    private val movie = VodStream(streamId = 7, name = "Deneme Filmi", streamIcon = "kapak")

    @Test
    fun `film bilgisi gelmeden kapakla yetinilir`() {
        val hero = tvHomeHeroOf(SpotlightContent.Movie(movie))
        assertEquals("Film", hero.label)
        assertEquals("kapak", hero.posterUrl)
        assertNull(hero.backdropUrl)
        assertNull(hero.description)
        assertEquals(emptyList<String>(), hero.details)
    }

    @Test
    fun `film bilgisi gelince konu, sure, tur, yil ve yatay gorsel eklenir`() {
        val info = VodDetailInfo(
            plot = " Konu ",
            genre = "Dram, Aile",
            durationSecs = 6_000L,
            releaseDate = "2019-04-01",
            backdropPath = listOf("", "yatay")
        )
        val hero = tvHomeHeroOf(SpotlightContent.Movie(movie), info)
        assertEquals("Konu", hero.description)
        assertEquals(listOf("1 sa 40 dk", "Dram"), hero.details)
        assertEquals("2019", hero.year)
        assertEquals("yatay", hero.backdropUrl)
    }

    @Test
    fun `yarim kalan filmde ilerleme ve kalan sure gorunur`() {
        val progress = WatchProgress(streamId = 7, positionMs = 1_800_000L, durationMs = 7_200_000L)
        val hero = tvHomeHeroOf(SpotlightContent.Progress(progress, movie))
        assertEquals("Kaldığın yerden", hero.label)
        assertEquals(0.25f, hero.progress!!, 0.001f)
        assertEquals("1 sa 30 dk kaldı", hero.progressText)
    }

    @Test
    fun `dizi kendi gorselini ve konusunu kullanir`() {
        val series = SeriesStream(seriesId = 3, name = "Dizi", plot = "Dizi konusu", genre = "Komedi", backdropPath = listOf("genis"))
        val hero = tvHomeHeroOf(SpotlightContent.Series(series))
        assertEquals("genis", hero.backdropUrl)
        assertEquals("Dizi konusu", hero.description)
        assertEquals(listOf("Komedi"), hero.details)
        assertNull(hero.progress)
    }

    @Test
    fun `program bilgisi olmayan kanalda yalniz ad ve logo vardir`() {
        val hero = tvHomeHeroOf(LiveStream(streamId = 1, name = "Kanal", streamIcon = "logo"), epg = null, nowSec = 100L)
        assertEquals("Canlı", hero.label)
        assertEquals("logo", hero.logoUrl)
        assertEquals(emptyList<String>(), hero.details)
        assertNull(hero.progress)
    }

    @Test
    fun `kanalda oynayan programin ne kadari gectigi gorunur`() {
        val epg = EpgProgram(title = "Akşam Haberleri", startTimestamp = 1_000L, stopTimestamp = 2_000L)
        val hero = tvHomeHeroOf(LiveStream(streamId = 1, name = "Kanal"), epg, nowSec = 1_500L)
        assertEquals("Akşam Haberleri", hero.details.last())
        assertEquals(2, hero.details.size)
        assertEquals(0.5f, hero.progress!!, 0.001f)
    }
}
