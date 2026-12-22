package com.tivimax.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RefreshRatePickerTest {
    private fun uhd(id: Int, hz: Float) = ModeInfo(id, 3840, 2160, hz)
    private fun fhd(id: Int, hz: Float) = ModeInfo(id, 1920, 1080, hz)

    private val uhd60 = uhd(1, 60f)

    @Test
    fun `cozunurluk degistiren kip secilmez`() {
        assertNull(RefreshRatePicker.pick(uhd60, listOf(uhd60, fhd(2, 24f)), 24f))
        assertEquals(3, RefreshRatePicker.pick(uhd60, listOf(uhd60, fhd(2, 24f), uhd(3, 24f)), 24f))
    }

    @Test
    fun `25 fps yayina 50 Hz secilir`() {
        assertEquals(2, RefreshRatePicker.pick(uhd60, listOf(uhd60, uhd(2, 50f), uhd(3, 24f)), 25f))
        assertEquals(2, RefreshRatePicker.pick(uhd60, listOf(uhd60, uhd(4, 25f), uhd(2, 50f)), 25f))
    }

    @Test
    fun `film kare hizina 24 Hz secilir`() {
        assertEquals(2, RefreshRatePicker.pick(uhd60, listOf(uhd60, uhd(2, 24f)), 23.976f))
    }

    @Test
    fun `mevcut kip uygunsa degismez`() {
        assertNull(RefreshRatePicker.pick(uhd60, listOf(uhd60), 30f))
        assertNull(RefreshRatePicker.pick(uhd60, listOf(uhd60, uhd(2, 30f)), 29.97f))
        assertNull(RefreshRatePicker.pick(uhd60, listOf(uhd60, uhd(2, 59.94f)), 59.94f))
    }

    @Test
    fun `50 Hz kipinden 60 fps yayina donulur`() {
        val uhd50 = uhd(2, 50f)
        assertEquals(1, RefreshRatePicker.pick(uhd50, listOf(uhd60, uhd50), 59.94f))
    }

    @Test
    fun `uygun kip ya da gecerli kare hizi yoksa null`() {
        assertNull(RefreshRatePicker.pick(uhd60, listOf(uhd60, uhd(2, 24f)), 25f))
        assertNull(RefreshRatePicker.pick(uhd60, listOf(uhd60, uhd(2, 50f)), 0f))
        assertNull(RefreshRatePicker.pick(uhd60, listOf(uhd60, uhd(2, 50f)), -1f))
        assertNull(RefreshRatePicker.pick(uhd60, emptyList(), 25f))
    }
}
