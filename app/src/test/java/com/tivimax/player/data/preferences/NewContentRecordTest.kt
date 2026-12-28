package com.tivimax.player.data.preferences

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewContentRecordTest {
    private val hour = 3_600_000L

    @Test
    fun `yalniz onceden olmayanlar yenidir`() {
        val before = (1..100).toSet()
        assertEquals(listOf(101, 102), NewContentRecord.newIds(before, (1..102).toList()))
        assertEquals(emptyList<Int>(), NewContentRecord.newIds(before, (1..90).toList()))
    }

    @Test
    fun `ilk kurulum ve butunuyle degisen liste yeni sayilmaz`() {
        assertEquals(emptyList<Int>(), NewContentRecord.newIds(emptySet(), (1..500).toList()))
        assertEquals(emptyList<Int>(), NewContentRecord.newIds((1..100).toSet(), (201..300).toList()))
    }

    @Test
    fun `gorulmemis yenilikler birikir, gorulenler bastan baslar`() {
        val waiting = NewContentRecord().plus(movies = listOf(1)).plus(movies = listOf(2), series = listOf(9))
        assertEquals(listOf(2, 1), waiting.movieIds)
        assertEquals(listOf(9), waiting.seriesIds)
        val next = waiting.copy(isSeen = true, shownAt = 5L).plus(series = listOf(10))
        assertEquals(emptyList<Int>(), next.movieIds)
        assertEquals(listOf(10), next.seriesIds)
        assertEquals(5L, next.shownAt)
    }

    @Test
    fun `kart yarim gunde bir acilir`() {
        val record = NewContentRecord(movieIds = listOf(1), isSeen = false, shownAt = 100 * hour)
        assertFalse(NewContentRecord.canShow(record, 105 * hour))
        assertTrue(NewContentRecord.canShow(record, 113 * hour))
        assertFalse(NewContentRecord.canShow(record.copy(isSeen = true), 113 * hour))
        assertFalse(NewContentRecord.canShow(NewContentRecord(isSeen = false), 113 * hour))
        // Cihazın saati geri alındıysa kart sonsuza dek beklemez
        assertTrue(NewContentRecord.canShow(record, 50 * hour))
    }

    @Test
    fun `eksik alanli kayit okunur`() {
        val record = Gson().fromJson("{}", NewContentRecord::class.java)
        assertTrue(record.isEmpty)
        assertTrue(record.isSeen)
    }
}
