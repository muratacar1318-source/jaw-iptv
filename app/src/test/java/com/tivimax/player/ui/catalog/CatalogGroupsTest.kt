package com.tivimax.player.ui.catalog

import com.tivimax.player.data.preferences.EpisodeRef
import com.tivimax.player.data.preferences.WatchProgress
import com.tivimax.player.ui.main.alternate
import com.tivimax.player.ui.main.newContentSummary
import com.tivimax.player.ui.vm.thenByName
import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogGroupsTest {
    @Test
    fun `son izlenenler en ustte durur`() {
        assertEquals(CatalogGroups.RECENTS, CatalogGroups.rows(0).first().id)
    }

    @Test
    fun `son izlenen film basta, hemen kapatilan yok`() {
        val progress = listOf(
            WatchProgress(1, 60_000, 100_000, timestamp = 10),
            WatchProgress(2, 60_000, 100_000, timestamp = 30),
            WatchProgress(3, 2_000, 100_000, timestamp = 40),
            WatchProgress(4, 100_000, 100_000, timestamp = 20)
        ).associateBy { it.streamId.toString() }
        assertEquals(listOf(2, 4, 1), CatalogGroups.recentMovieIds(progress))
    }

    @Test
    fun `dizi bir kez, son acilan bolumune gore siralanir`() {
        val refs = listOf(
            EpisodeRef("a", seriesId = 7, savedAt = 1),
            EpisodeRef("b", seriesId = 8, savedAt = 2),
            EpisodeRef("c", seriesId = 7, savedAt = 3)
        ).associateBy { it.episodeId }
        assertEquals(listOf(7, 8), CatalogGroups.recentSeriesIds(refs))
    }

    @Test
    fun `kayitlar istenen siraya konur, silinen atlanir`() {
        assertEquals(listOf("3", "1"), CatalogGroups.inOrder(listOf(3, 2, 1), listOf("1", "3")) { it.toInt() })
    }

    @Test
    fun `ada gore siralama turkce alfabeye uyar`() {
        val byPin = compareByDescending<String> { it == "Sabit" }
        val names = listOf("Şov", "Sabit", "Spor", "Çocuk", "Dizi", "Cuma")
        assertEquals(listOf("Sabit", "Cuma", "Çocuk", "Dizi", "Spor", "Şov"), names.sortedWith(byPin.thenByName(true) { it }))
        assertEquals(listOf("Sabit", "Şov", "Spor", "Çocuk", "Dizi", "Cuma"), names.sortedWith(byPin.thenByName(false) { it }))
    }

    @Test
    fun `yeni icerik karti ozeti ve sirasi`() {
        assertEquals("3 film ve 1 dizi eklendi", newContentSummary(3, 1))
        assertEquals("2 dizi eklendi", newContentSummary(0, 2))
        assertEquals(listOf("f1", "d1", "f2", "f3"), alternate(listOf("f1", "f2", "f3"), listOf("d1"), 12))
        assertEquals(3, alternate(listOf("f1", "f2"), listOf("d1", "d2"), 3).size)
    }
}
