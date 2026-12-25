package com.tivimax.player.ui.design

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import org.junit.Assert.assertEquals
import org.junit.Test

class FocusRingInsetTest {
    @Test
    fun `halka iceri cekilir ve kosesi es merkezli kalir`() {
        val ring = RoundRect(0f, 0f, 200f, 48f, CornerRadius(12f)).insetBy(4f)
        assertEquals(RoundRect(4f, 4f, 196f, 44f, CornerRadius(8f)), ring)
    }

    @Test
    fun `cok kucuk ogede kose ve kenar eksiye dusmez`() {
        val ring = RoundRect(0f, 0f, 10f, 4f, CornerRadius(2f)).insetBy(6f)
        assertEquals(5f, ring.left, 0f)
        assertEquals(5f, ring.right, 0f)
        assertEquals(2f, ring.top, 0f)
        assertEquals(2f, ring.bottom, 0f)
        assertEquals(CornerRadius.Zero, ring.topLeftCornerRadius)
    }
}
