package com.tivimax.player.ui.player.components

import com.tivimax.player.data.model.EpgProgram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveProgramNowTest {

    private fun program(title: String, start: Long, stop: Long) =
        EpgProgram(title = title, startTimestamp = start, stopTimestamp = stop)

    private val a = program("A", 1_000L, 2_000L)
    private val b = program("B", 2_000L, 3_000L)
    private val c = program("C", 4_000L, 5_000L)

    @Test
    fun `süren program şimdiki, kalanlar sonraki olur`() {
        assertEquals(a to listOf(b, c), LiveProgramNow.split(listOf(a, b, c), 1_500L))
    }

    @Test
    fun `ilk program bitince sıradaki şimdiki olur`() {
        assertEquals(b to listOf(c), LiveProgramNow.split(listOf(a, b, c), 2_000L))
        assertEquals(b to listOf(c), LiveProgramNow.split(listOf(a, b, c), 2_500L))
    }

    @Test
    fun `yayın boşluğunda şimdiki yok, sıradaki sonrakilerde kalır`() {
        val (now, next) = LiveProgramNow.split(listOf(a, b, c), 3_500L)
        assertNull(now)
        assertEquals(listOf(c), next)
    }

    @Test
    fun `bütün programlar bitince ve boş listede sonuç boştur`() {
        val empty = null to emptyList<EpgProgram>()
        assertEquals(empty, LiveProgramNow.split(listOf(a, b, c), 6_000L))
        assertEquals(empty, LiveProgramNow.split(emptyList(), 6_000L))
    }

    @Test
    fun `saat bilgisi yoksa sıra korunur`() {
        val x = program("X", 0L, 0L)
        val y = program("Y", 0L, 0L)
        assertEquals(x to listOf(y), LiveProgramNow.split(listOf(x, y), 6_000L))
        assertEquals(0L, LiveProgramNow.reloadKey(x, 6_000L))
    }

    @Test
    fun `yeniden yükleme anahtarı yalnız bitmiş programda beş dakikada bir değişir`() {
        assertEquals(0L, LiveProgramNow.reloadKey(null, 1_500L))
        assertEquals(0L, LiveProgramNow.reloadKey(a, 1_500L))
        assertEquals(0L, LiveProgramNow.reloadKey(a, 2_000L))
        val key = LiveProgramNow.reloadKey(a, 2_100L)
        assertNotEquals(0L, key)
        assertEquals(key, LiveProgramNow.reloadKey(a, 2_399L))
        assertEquals(key + 1L, LiveProgramNow.reloadKey(a, 2_400L))
    }
}
