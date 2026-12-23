package com.tivimax.player.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShrunkSyncTest {

    private val hour = 3600_000L
    private val first = ShrunkSync(seenCount = 1000, atMs = 10 * hour)

    @Test
    fun `kuculme esigi yaridan azdir ve bos liste kuculme sayilmaz`() {
        assertTrue(isShrunk(10, 4))
        assertFalse(isShrunk(10, 5))
        assertFalse(isShrunk(10, 0))
        assertFalse(isShrunk(0, 3))
    }

    @Test
    fun `ilk kuculme yalniz hatirlanir`() {
        assertEquals(ShrinkDecision.REMEMBER, shrinkDecision(null, 1000, 10 * hour))
    }

    @Test
    fun `bir saat gecmeden silinmez`() {
        assertEquals(ShrinkDecision.WAIT, shrinkDecision(first, 1000, 10 * hour + hour - 1))
    }

    @Test
    fun `ayni sayi bir saat sonra dogrulanir`() {
        assertEquals(ShrinkDecision.CONFIRMED, shrinkDecision(first, 1000, 11 * hour))
        assertEquals(ShrinkDecision.CONFIRMED, shrinkDecision(first, 1050, 34 * hour))
        assertEquals(ShrinkDecision.CONFIRMED, shrinkDecision(first, 950, 34 * hour))
    }

    @Test
    fun `sayi yuzde besten cok degistiyse yeniden hatirlanir`() {
        assertEquals(ShrinkDecision.REMEMBER, shrinkDecision(first, 1051, 34 * hour))
        assertEquals(ShrinkDecision.REMEMBER, shrinkDecision(first, 949, 34 * hour))
    }

    @Test
    fun `kayit metni geri okunur bozuk metin yok sayilir`() {
        assertEquals(first, ShrunkSync.decode(first.encode()))
        assertNull(ShrunkSync.decode(null))
        assertNull(ShrunkSync.decode("12"))
        assertNull(ShrunkSync.decode("a:b"))
    }

    @Test
    fun `dogrulanan kuculmede eski kayitlar silinir bos listede silinmez`() {
        val existing = (1..10).toList()
        assertEquals((4..10).toList(), XtreamRepository.safeStaleIds(existing, setOf(1, 2, 3), "Test", shrinkConfirmed = true))
        assertTrue(XtreamRepository.safeStaleIds(existing, emptySet(), "Test", shrinkConfirmed = true).isEmpty())
    }

    @Test
    fun `yalniz bos kalan eski kategoriler silinir`() {
        val categories = listOf("eski-bos" to 0, "eski-dolu" to 3, "yeni" to 0)
        assertEquals(listOf("eski-bos"), emptyStaleCategories(categories, setOf("yeni")))
    }
}
