package com.tivimax.player.ui.vm

import org.junit.Assert.assertEquals
import org.junit.Test

class ZapDigitsTest {
    @Test
    fun `bes haneli kanal numarasi girilebilir`() {
        assertEquals("12345", listOf(1, 2, 3, 4, 5).fold("", ::appendZapDigit))
    }

    @Test
    fun `altinci rakam yeni numara baslatir`() {
        assertEquals("6", appendZapDigit("12345", 6))
    }
}
