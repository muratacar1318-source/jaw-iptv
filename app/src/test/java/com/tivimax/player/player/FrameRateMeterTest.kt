package com.tivimax.player.player

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameRateMeterTest {
    @Test
    fun `bir saniyede cizilen kareden olcer`() {
        val meter = FrameRateMeter()
        assertEquals(0, meter.sample(100, 1_000, true))
        assertEquals(50, meter.sample(149, 2_000, true))
    }

    @Test
    fun `kisa aralikta eski degeri korur ve pencereyi bozmaz`() {
        val meter = FrameRateMeter()
        meter.sample(0, 0, true)
        assertEquals(0, meter.sample(3, 100, true))
        assertEquals(25, meter.sample(25, 1_000, true))
    }

    @Test
    fun `duraklama ve uzun ara dusuk kare hizi sayilmaz`() {
        val meter = FrameRateMeter()
        meter.sample(0, 0, true)
        assertEquals(25, meter.sample(25, 1_000, true))
        assertEquals(25, meter.sample(26, 2_000, false))
        assertEquals(25, meter.sample(26, 3_000, true))
        assertEquals(25, meter.sample(60, 60_000, true))
        assertEquals(50, meter.sample(110, 61_000, true))
    }

    @Test
    fun `kanal degisip sayac sifirlaninca yeniden olcer`() {
        val meter = FrameRateMeter()
        meter.sample(500, 0, true)
        meter.sample(550, 1_000, true)
        assertEquals(50, meter.sample(5, 2_000, true))
        assertEquals(25, meter.sample(30, 3_000, true))
        meter.reset()
        assertEquals(0, meter.fps)
    }

    @Test
    fun `yaygin hizlara yuvarlar digerlerini oldugu gibi yazar`() {
        assertEquals(24, FrameRateMeter.snap(23.9f))
        assertEquals(30, FrameRateMeter.snap(29.4f))
        assertEquals(60, FrameRateMeter.snap(58f))
        assertEquals(100, FrameRateMeter.snap(100f))
        assertEquals(40, FrameRateMeter.snap(40f))
    }
}
