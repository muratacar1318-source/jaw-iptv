package com.tivimax.player.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Test

class TvComfortOptionsTest {
    @Test
    fun `tus sesi kaydi yoksa ya da bozuksa kapalidir`() {
        listOf(null, "", "bilinmeyen").forEach { assertEquals("kayit: $it", KeySoundMode.OFF, KeySoundMode.fromKey(it)) }
    }

    @Test
    fun `yazilan secenek ayni okunur`() {
        KeySoundMode.entries.forEach { assertEquals(it, KeySoundMode.fromKey(it.key)) }
        ControlsTimeout.entries.forEach { assertEquals(it, ControlsTimeout.fromKey(it.key)) }
    }

    @Test
    fun `dugme suresi normalde degismez, uzunda iki katina cikar`() {
        assertEquals(ControlsTimeout.NORMAL, ControlsTimeout.fromKey(null))
        assertEquals(4_000L, ControlsTimeout.NORMAL.scale(4_000L))
        assertEquals(2_400L, ControlsTimeout.SHORT.scale(4_000L))
        assertEquals(14_000L, ControlsTimeout.LONG.scale(7_000L))
    }
}
