package com.tivimax.player.ui.vod

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VodDurationTest {
    private fun format(duration: String?) = formatVodDuration(duration, null, null)

    @Test
    fun `sifir sure gosterilmez`() {
        assertNull(format("00:00:00"))
        assertNull(format("0"))
        assertNull(format(""))
        assertNull(formatVodDuration("00:00:00", "0", 0L))
    }

    @Test
    fun `bilinen sure saat ve dakika olarak yazilir`() {
        assertEquals("1 sa 35 dk", format("01:35:00"))
        assertEquals("45 dk", format("00:45:00"))
        assertEquals("00:00:40", format("00:00:40"))
    }
}
