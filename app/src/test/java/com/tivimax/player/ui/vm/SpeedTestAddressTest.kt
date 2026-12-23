package com.tivimax.player.ui.vm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SpeedTestAddressTest {
    @Test
    fun `yol ve sorgu atilir port korunur`() {
        assertEquals("http://liste.test:8080/", testAddress("http://liste.test:8080/get.php?username=a&password=b"))
        assertEquals("https://liste.test/", testAddress("https://liste.test/klasor/liste.m3u"))
    }

    @Test
    fun `bozuk adres istisna atar`() {
        assertThrows(IllegalArgumentException::class.java) { testAddress("") }
        assertThrows(IllegalArgumentException::class.java) { testAddress("liste.test/a.m3u") }
    }
}
