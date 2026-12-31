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
    fun `semasiz adrese http eklenir`() {
        assertEquals("http://ornek.test", UrlParts.withScheme("ornek.test"))
        assertEquals("http://ornek.test:8080", UrlParts.withScheme("  ornek.test:8080 "))
        assertEquals("http://ornek.test/get.php?u=http://x.test", UrlParts.withScheme("ornek.test/get.php?u=http://x.test"))
    }

    @Test
    fun `semali ve bos adres degismez`() {
        assertEquals("http://ornek.test:8080", UrlParts.withScheme("http://ornek.test:8080"))
        assertEquals("HTTPS://ornek.test", UrlParts.withScheme(" HTTPS://ornek.test"))
        assertEquals("", UrlParts.withScheme(""))
        assertEquals("", UrlParts.withScheme("   "))
    }

    @Test
    fun `geri izleme adresinde sifre yolu bolmez`() {
        val url = CatchupUrl.build("http://sunucu.test", "ali", "a/b#c", 5, 0L, 60_000L, "UTC")
        assertTrue(url, url.startsWith("http://sunucu.test/timeshift/ali/a%2Fb%23c/6/"))
    }

    @Test
    fun `secilen baglanti turu adrese uygulanir`() {
        assertEquals("https://ornek.test:8443", UrlParts.withSecurity(" ornek.test:8443 ", true))
        assertEquals("http://ornek.test", UrlParts.withSecurity("ornek.test", false))
        assertEquals("https://ornek.test/a", UrlParts.withSecurity("HTTP://ornek.test/a", true))
        assertEquals("http://ornek.test", UrlParts.withSecurity("https://ornek.test", false))
        assertEquals("HTTP://Ornek.test", UrlParts.withSecurity("HTTP://Ornek.test", false))
        assertEquals("", UrlParts.withSecurity("  ", true))
        assertEquals("rtmp://ornek.test", UrlParts.withSecurity("rtmp://ornek.test", true))
    }

    @Test
    fun `adreste yazan baglanti turu taninir`() {
        assertEquals(true, UrlParts.secureChoiceIn(" HTTPS://ornek.test"))
        assertEquals(false, UrlParts.secureChoiceIn("http://ornek.test"))
        assertEquals(null, UrlParts.secureChoiceIn("ornek.test"))
        assertEquals(null, UrlParts.secureChoiceIn("http"))
    }
}
