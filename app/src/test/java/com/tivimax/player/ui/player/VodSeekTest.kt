package com.tivimax.player.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class VodSeekTest {
    @Test
    fun `sarma basi ve sonu asmaz`() {
        assertEquals(30_000L, VodSeek.target(20_000L, forward = true, durationMs = 100_000L))
        assertEquals(100_000L, VodSeek.target(95_000L, forward = true, durationMs = 100_000L))
        assertEquals(0L, VodSeek.target(4_000L, forward = false, durationMs = 100_000L))
    }

    @Test
    fun `sure bilinmiyorken ileri sarma basa donmez`() =
        assertEquals(30_000L, VodSeek.target(20_000L, forward = true, durationMs = 0L))
}
