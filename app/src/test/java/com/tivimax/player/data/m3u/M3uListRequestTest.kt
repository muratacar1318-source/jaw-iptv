package com.tivimax.player.data.m3u

import okhttp3.Credentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uListRequestTest {
    @Test
    fun `adresteki giris bilgisi baslikla gonderilir`() {
        val request = M3uSync.listRequest(" http://ad:p%40s@liste.test/a.m3u ")
        assertEquals(Credentials.basic("ad", "p@s"), request.header("Authorization"))
    }

    @Test
    fun `giris bilgisi yoksa baslik eklenmez`() {
        assertNull(M3uSync.listRequest("http://liste.test/a.m3u?username=a&password=b").header("Authorization"))
    }
}
