package com.tivimax.player.data.network

import com.tivimax.player.data.epg.CatchupUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlPartsTest {
    @Test
    fun `sade bilgiler aynen kalir`() {
        for (v in listOf("ali", "Ali_Veli-42.x", "0123456789", "ABCxyz", "")) {
            assertEquals(v, UrlParts.query(v))
            assertEquals(v, UrlParts.path(v))
        }
    }

    @Test
    fun `ozel karakterler kodlanir`() {
        assertEquals("p%26s%23w%2Bd+x", UrlParts.query("p&s#w+d x"))
        assertEquals("p&s%23w+d%20x", UrlParts.path("p&s#w+d x"))
        assertEquals("a%25b%3Fc%2Fd", UrlParts.path("a%b?c/d"))
        assertEquals("a%25b%3Fc%2Fd", UrlParts.query("a%b?c/d"))
    }

    @Test
    fun `geri izleme adresinde sifre yolu bolmez`() {
        val url = CatchupUrl.build("http://sunucu.test", "ali", "a/b#c", 5, 0L, 60_000L, "UTC")
        assertTrue(url, url.startsWith("http://sunucu.test/timeshift/ali/a%2Fb%23c/6/"))
    }
}
