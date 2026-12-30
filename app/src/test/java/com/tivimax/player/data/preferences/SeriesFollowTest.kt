package com.tivimax.player.data.preferences

import com.google.gson.Gson
import com.tivimax.player.data.model.SeriesEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesFollowTest {

    /** 1. sezondan başlayarak sezon başına bölüm sayısı. */
    private fun seasons(vararg counts: Int): List<EpisodePosition> =
        counts.flatMapIndexed { index, count -> (1..count).map { EpisodePosition(index + 1, it) } }

    private fun check(old: SeriesFollowEntry?, current: List<EpisodePosition>, now: Long = 1L) =
        SeriesFollow.afterCheck(old, current, "100", now)

    @Test
    fun `ilk gorulus yalniz taban yazar`() {
        val entry = check(null, seasons(10, 3))
        assertEquals(0, entry.newCount)
        assertEquals(13, entry.count)
        assertEquals(EpisodePosition(2, 3), EpisodePosition(entry.season, entry.episode))
        assertEquals("100", entry.lastModified)
    }

    @Test
    fun `degisme zamani artsa da bolum ayniysa yeni sayilmaz`() {
        val entry = check(check(null, seasons(10)), seasons(10), now = 5L)
        assertEquals(0, entry.newCount)
        assertEquals(5L, entry.checkedAt)
    }

    @Test
    fun `eklenen bolumler sayilir ve acilana kadar birikir`() {
        val base = check(null, seasons(10, 3))
        val first = check(base, seasons(10, 5), now = 5L)
        assertEquals(2, first.newCount)
        assertEquals(EpisodePosition(2, 5), EpisodePosition(first.latestSeason, first.latestEpisode))
        assertEquals(5L, first.foundAt)
        assertEquals(5L, check(first, seasons(10, 5), now = 6L).foundAt)
        val second = check(first, seasons(10, 5, 1), now = 7L)
        assertEquals(3, second.newCount)
        assertEquals(7L, second.foundAt)
    }

    @Test
    fun `eksik gelen yanit sonra bolumleri yeni gostermez`() {
        val base = check(null, seasons(10, 3))
        val partial = check(base, seasons(4))
        assertEquals(13, partial.count)
        assertEquals(0, check(partial, seasons(10, 3)).newCount)
        // Yanıt hiç gelmezse yalnız sıra ilerler, değişme zamanı yazılmaz
        val failed = SeriesFollow.afterCheck(base, emptyList(), "200", 9L)
        assertEquals(base.copy(checkedAt = 9L), failed)
        assertFalse(SeriesFollow.afterCheck(null, emptyList(), "200", 9L).hasBaseline)
    }

    @Test
    fun `araya eklenen eski bolum ve yeniden numaralama yeni sayilmaz`() {
        val base = check(null, listOf(EpisodePosition(1, 1), EpisodePosition(1, 3)))
        val filled = check(base, seasons(3))
        assertEquals(0, filled.newCount)
        assertEquals(3, filled.count)

        val split = check(check(null, seasons(24)), seasons(12, 12))
        assertEquals(0, split.newCount)
        assertEquals(1, check(split, seasons(12, 13)).newCount)
    }

    @Test
    fun `bolum numarasi vermeyen sunucuda sayi karsilastirilir`() {
        val base = check(null, List(5) { EpisodePosition(1, 0) })
        assertEquals(2, check(base, List(7) { EpisodePosition(1, 0) }).newCount)
        assertEquals(0, check(base, List(4) { EpisodePosition(1, 0) }).newCount)
    }

    @Test
    fun `dizi acilinca isaret kalkar`() {
        val marked = check(check(null, seasons(3)), seasons(5))
        val seen = SeriesFollow.afterOpen(marked, emptyList(), 8L)!!
        assertEquals(0, seen.newCount)
        assertEquals(0, check(seen, seasons(5)).newCount)
        assertEquals(1, check(seen, seasons(6)).newCount)
        // Açılan sayfada daha da yeni bölüm varsa taban odur
        assertEquals(0, check(SeriesFollow.afterOpen(marked, seasons(6), 8L), seasons(6)).newCount)
        assertNull(SeriesFollow.afterOpen(null, emptyList(), 8L))
        assertEquals(6, SeriesFollow.afterOpen(null, seasons(6), 8L)!!.count)
    }

    @Test
    fun `son izlenenler onde, favoriler arkada takip edilir`() {
        val refs = mapOf(
            "1" to EpisodeRef(seriesId = 7, savedAt = 1L),
            "2" to EpisodeRef(seriesId = 8, savedAt = 2L),
            "3" to EpisodeRef(seriesId = 0, savedAt = 3L)
        )
        assertEquals(listOf(8, 7, 9), SeriesFollow.followedIds(linkedSetOf("7", "9", "bozuk"), refs))
        assertEquals(200, SeriesFollow.followedIds((1..300).map { "$it" }.toSet(), emptyMap()).size)
    }

    @Test
    fun `yalniz degisen dizilere bakilir`() {
        val known = SeriesFollowEntry(count = 3, season = 1, episode = 3, lastModified = "100", checkedAt = 5L)
        val entries = mapOf(1 to known, 2 to known, 3 to known, 4 to known.copy(checkedAt = 2L), 5 to known)
        val modified = mapOf(1 to "100", 2 to "101", 3 to "99", 4 to "", 6 to "50")
        // 5 listede yok; 4'ün zamanı bilinmiyor; 6 ilk kez görülüyor
        assertEquals(listOf(6, 4, 2), SeriesFollow.toCheck(listOf(1, 2, 3, 4, 5, 6), entries, modified))
    }

    @Test
    fun `her guncellemede hepsi degisse de sira butun dizilere gelir`() {
        val ids = (1..40).toList()
        var entries = emptyMap<Int, SeriesFollowEntry>()
        val checked = HashSet<Int>()
        for (round in 1..3) {
            val batch = SeriesFollow.toCheck(ids, entries, ids.associateWith { "${round * 100}" })
            assertEquals(SeriesFollow.MAX_CHECKS, batch.size)
            checked += batch
            entries = entries + batch.associateWith { SeriesFollow.afterCheck(entries[it], seasons(3), "${round * 100}", round.toLong()) }
        }
        assertEquals(ids.toSet(), checked)
    }

    @Test
    fun `ayni bolumun ikinci kopyasi sayilmaz`() {
        val episodes = mapOf(
            "2" to listOf(
                SeriesEpisode(id = "a", episodeNum = 1), SeriesEpisode(id = "b", episodeNum = 1),
                SeriesEpisode(id = "c", episodeNum = 0), SeriesEpisode(id = "d", episodeNum = 0)
            )
        )
        val positions = SeriesFollow.positionsOf(episodes)
        assertEquals(listOf(EpisodePosition(2, 1), EpisodePosition(2, 0), EpisodePosition(2, 0)), positions)
        assertEquals(emptyList<EpisodePosition>(), SeriesFollow.positionsOf(null))
    }

    @Test
    fun `kayit sinirinda en eski bakilanlar atilir`() {
        val entries = (1..250).associateWith { SeriesFollowEntry(count = 1, checkedAt = it.toLong()) }
        assertEquals((51..250).toSet(), SeriesFollow.trimmed(entries).keys)
    }

    @Test
    fun `kayit yazilip okunur, bozuk kayit bos sayilir`() {
        val gson = Gson()
        val entries = mapOf(5 to check(null, seasons(3)))
        assertEquals(entries, parseSeriesFollow(gson, gson.toJson(entries)))
        assertTrue(parseSeriesFollow(gson, "").isEmpty())
        assertTrue(parseSeriesFollow(gson, "{bozuk").isEmpty())
        assertEquals(mapOf(6 to SeriesFollowEntry()), parseSeriesFollow(gson, """{"5":null,"x":{},"6":{}}"""))
    }
}
