package com.tivimax.player.player

import androidx.media3.common.text.Cue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitlePlacementTest {
    private fun numbered(text: String, line: Float, position: Float) = Cue.Builder()
        .setText(text)
        .setLine(line, Cue.LINE_TYPE_NUMBER)
        .setPosition(position)
        .setPositionAnchor(Cue.ANCHOR_TYPE_START)
        .build()

    private fun groupTexts(cues: List<Cue>) = SubtitlePlacement.bottomGroups(cues).map { group -> group.map { it.text.toString() } }

    @Test
    fun `girintisi farkli alt satirlar satir sirasiyla tek grupta toplanir`() {
        val cues = listOf(numbered("dort", -1f, 0.4f), numbered("bir", -4f, 0.1f), numbered("uc", -2f, 0.3f), numbered("iki", -3f, 0.2f))
        assertEquals(listOf(listOf("bir", "iki", "uc", "dort")), groupTexts(cues))
    }

    @Test
    fun `ustteki satir ve tek basina yukaridaki satir gruba girmez`() {
        val cues = listOf(numbered("ust", 0f, 0.1f), numbered("alt", -2f, 0.3f), numbered("uzak", -9f, 0.2f))
        assertEquals(listOf(listOf("alt")), groupTexts(cues))
        assertEquals(emptyList<List<String>>(), groupTexts(listOf(numbered("yalniz", -5f, 0.1f))))
    }

    @Test
    fun `satir numarasi olmayan yazilar yatay yerine gore ayri kalir`() {
        val left = Cue.Builder().setText("sol").setPosition(0.2f).build()
        val right = Cue.Builder().setText("sag").setPosition(0.8f).build()
        assertEquals(listOf(listOf("sol"), listOf("sag")), groupTexts(listOf(left, right)))
    }

    @Test
    fun `alttan kesintisiz blok`() {
        assertEquals(-5f, SubtitlePlacement.bottomBlockTop(listOf(-2f to 1, -3f to 1, -4f to 1, -5f to 1))!!, 0f)
        // İki satırlık yazı bir üstteki satırı da kaplar
        assertEquals(-5f, SubtitlePlacement.bottomBlockTop(listOf(-3f to 2, -5f to 1))!!, 0f)
        assertEquals(-3f, SubtitlePlacement.bottomBlockTop(listOf(-3f to 1, -5f to 1))!!, 0f)
        assertNull(SubtitlePlacement.bottomBlockTop(listOf(-4f to 1, 2f to 1)))
    }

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
