package com.tivimax.player.player

import androidx.media3.common.text.Cue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitlePlacementTest {
    @Test
    fun `butun boylar yuzde yirmi buyuk`() {
        assertEquals(16.8f, SubtitlePlacement.textSp("14"), 0.01f)
        assertEquals(21.6f, SubtitlePlacement.textSp("ORTA"), 0.01f)
        assertEquals(26.4f, SubtitlePlacement.textSp("22"), 0.01f)
        assertEquals(31.2f, SubtitlePlacement.textSp("COK_BUYUK"), 0.01f)
        assertEquals(21.6f, SubtitlePlacement.textSp("bilinmeyen"), 0.01f)
    }

    @Test
    fun `sigan goruntude bosluk sabit`() {
        assertEquals(0.12f, SubtitlePlacement.bottomPadding(1080, 1080, 1f), 0.001f)
        assertEquals(0.12f, SubtitlePlacement.bottomPadding(800, 1080, 1f), 0.001f)
        assertEquals(0.12f, SubtitlePlacement.bottomPadding(0, 0, 1f), 0.001f)
    }

    @Test
    fun `yakinlastirmada altyazi ekranin dibinden ayni uzaklikta kalir`() {
        for (frame in listOf(1080, 1440)) {
            val scale = 1.18f
            val shown = frame * scale
            val padding = SubtitlePlacement.bottomPadding(frame, 1080, scale)
            val gapOnScreen = padding * shown - (shown - 1080) / 2f
            assertEquals(0.12f * 1080, gapOnScreen, 0.5f)
        }
    }

    @Test
    fun `dibe sabitlenen satirlar alt yazi sayilir`() {
        val unset = Cue.TYPE_UNSET
        assertTrue(SubtitlePlacement.isBottomLine(Cue.DIMEN_UNSET, unset, unset))
        assertTrue(SubtitlePlacement.isBottomLine(-1f, Cue.LINE_TYPE_NUMBER, unset))
        assertTrue(SubtitlePlacement.isBottomLine(0.95f, Cue.LINE_TYPE_FRACTION, Cue.ANCHOR_TYPE_END))
        assertTrue(SubtitlePlacement.isBottomLine(0.85f, Cue.LINE_TYPE_FRACTION, Cue.ANCHOR_TYPE_START))
    }

    @Test
    fun `ustteki ve ortadaki yazilarin yeri degismez`() {
        assertFalse(SubtitlePlacement.isBottomLine(0f, Cue.LINE_TYPE_NUMBER, Cue.TYPE_UNSET))
        assertFalse(SubtitlePlacement.isBottomLine(-10f, Cue.LINE_TYPE_NUMBER, Cue.TYPE_UNSET))
        assertFalse(SubtitlePlacement.isBottomLine(0.08f, Cue.LINE_TYPE_FRACTION, Cue.ANCHOR_TYPE_START))
        assertFalse(SubtitlePlacement.isBottomLine(0.5f, Cue.LINE_TYPE_FRACTION, Cue.ANCHOR_TYPE_MIDDLE))
    }
}
