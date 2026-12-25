package com.tivimax.player.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelInitialsTest {

    @Test
    fun `ulke kodu ve kalite sozcugu atlanir`() {
        listOf("TR: TRT 1 HD", "TR | TRT 1", "|TR| TRT 1 FHD", "[TR] TRT 1 4K", "TR - TRT 1").forEach {
            assertEquals(it, "T1", ChannelInitials.of(it))
        }
    }

    @Test
    fun `kisa ad oldugu gibi uzun ad iki harfle yazilir`() {
        assertEquals("ATV", ChannelInitials.of("ATV HD"))
        assertEquals("SHOW", ChannelInitials.of("Show"))
        assertEquals("EU", ChannelInitials.of("Eurosport"))
    }

    @Test
    fun `iki sozcukten bas harf ve kanal numarasi alinir`() {
        assertEquals("BS", ChannelInitials.of("beIN Sports 2"))
        assertEquals("K360", ChannelInitials.of("Kanal 360"))
        assertEquals("İT", ChannelInitials.of("idman tv"))
        // TRT ülke kodu değildir
        assertEquals("TS", ChannelInitials.of("TRT - Spor"))
    }

    @Test
    fun `yalniz kalite ya da kod olan ad bos kalmaz`() {
        assertEquals("4K", ChannelInitials.of("4K"))
        assertEquals("TR", ChannelInitials.of("TR:"))
        assertNull(ChannelInitials.of(" --- "))
        assertNull(ChannelInitials.of(""))
    }

    @Test
    fun `suslu harf ortadan bolunmez`() {
        assertEquals("\uD835\uDC13\uD835\uDC12", ChannelInitials.of("\uD835\uDC13\uD835\uDC11 \uD835\uDC12\uD835\uDC0F"))
    }
}
