package com.tivimax.player.data.m3u

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XtreamAccountUrlTest {

    @Test
    fun `hesap adresi ayristirilir`() {
        assertEquals(
            XtreamAccountUrl("http://ornek.com:8080", "ali", "1234"),
            XtreamAccountUrl.parse("http://ornek.com:8080/get.php?username=ali&password=1234&type=m3u_plus&output=ts")
        )
        assertEquals(
            XtreamAccountUrl("http://ornek.com", "ali", "1234"),
            XtreamAccountUrl.parse(" ornek.com/get.php?password=1234&username=ali ")
        )
    }

    @Test
    fun `alt klasor ve kodlanmis sifre korunur`() {
        assertEquals(
            XtreamAccountUrl("https://ornek.com/panel", "a@b.c", "p&ş"),
            XtreamAccountUrl.parse("https://ornek.com/panel/get.php?username=a%40b.c&password=p%26%C5%9F")
        )
    }

    @Test
    fun `hesap olmayan adresler null doner`() {
        assertNull(XtreamAccountUrl.parse("http://ornek.com/liste.m3u"))
        assertNull(XtreamAccountUrl.parse("http://ornek.com/get.php?username=ali"))
        assertNull(XtreamAccountUrl.parse("http://ornek.com/get.php?username=&password=1"))
        assertNull(XtreamAccountUrl.parse("http://ornek.com/liste.m3u?username=ali&password=1"))
        assertNull(XtreamAccountUrl.parse(""))
    }

    @Test
    fun `baska adresteki rehber hesaba cevrilmez`() {
        val account = XtreamAccountUrl("http://ornek.com:8080", "ali", "1234")
        assertTrue(XtreamAccountUrl.isOwnGuide("", account))
        assertTrue(XtreamAccountUrl.isOwnGuide("http://ornek.com:8080/xmltv.php?username=ali&password=1234", account))
        assertFalse(XtreamAccountUrl.isOwnGuide("http://rehber.com/tr.xml.gz", account))
        assertFalse(XtreamAccountUrl.isOwnGuide("http://ornek.com:8080/ozel.xml", account))
    }

    @Test
    fun `sunucu kutusuna yapistirilan tam baglantidan sunucu alinir`() {
        assertEquals(
            "http://ornek.com:8080",
            XtreamAccountUrl.serverUrlFrom("http://ornek.com:8080/get.php?username=ali&password=1234&type=m3u_plus")
        )
        assertEquals("https://ornek.com/panel", XtreamAccountUrl.serverUrlFrom("https://ornek.com/panel/player_api.php?username=ali"))
        assertEquals("http://ornek.com", XtreamAccountUrl.serverUrlFrom(" ornek.com/xmltv.php "))
    }

    @Test
    fun `duz sunucu adresi degismez`() {
        assertEquals("http://ornek.com:8080", XtreamAccountUrl.serverUrlFrom("ornek.com:8080/"))
        assertEquals("http://ornek.com:80/panel", XtreamAccountUrl.serverUrlFrom("http://ornek.com:80/panel/"))
        assertEquals("http://Ornek.com", XtreamAccountUrl.serverUrlFrom("http://Ornek.com"))
    }
}
