package com.tivimax.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DecoderPolicyTest {
    @Test
    fun `yazilim cozuculeri basa gelir donanim yedek kalir`() {
        val list = listOf("hw1", "sw1", "hw2", "sw2")
        assertEquals(listOf("sw1", "sw2", "hw1", "hw2"), DecoderPolicy.softwareFirst(list) { it.startsWith("sw") })
        assertEquals(listOf("hw1"), DecoderPolicy.softwareFirst(listOf("hw1")) { false })
    }

    @Test
    fun `ikinci hatada ve en cok 1080 yukseklikte yazilima gecilir`() {
        assertFalse(DecoderPolicy.shouldUseSoftware(1, 1080))
        assertTrue(DecoderPolicy.shouldUseSoftware(2, 1080))
        assertTrue(DecoderPolicy.shouldUseSoftware(2, 576))
        assertFalse(DecoderPolicy.shouldUseSoftware(2, 2160))
        assertFalse(DecoderPolicy.shouldUseSoftware(2, 0))
    }
}
