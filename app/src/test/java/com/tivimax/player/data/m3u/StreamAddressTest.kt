package com.tivimax.player.data.m3u

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamAddressTest {
    private val agent = "Mozilla/5.0 (X11; Linux) a+b & c=d %41"

    @Test
    fun `basliklar yazilip aynen geri okunur`() {
        val address = StreamAddress("http://s.example/a.m3u8?x=1&y=2", mapOf("User-Agent" to agent, "Referer" to "https://r.example/p?q=1"))
        assertEquals(address, StreamAddress.parse(address.encode()))
    }

    @Test
    fun `basliksiz adres degismez`() {
        val url = "http://s.example/live/u/p/1.ts?a=b"
        assertEquals(url, StreamAddress(url).encode())
        assertEquals(StreamAddress(url), StreamAddress.parse(url))
        // Boru işareti adresin parçasıysa dokunulmaz
        val piped = "http://s.example/a|b.ts?c=d"
        assertEquals(StreamAddress(piped), StreamAddress.parse(piped))
    }

    @Test
    fun `kodlanmamis deger ve farkli yazim okunur`() {
        val parsed = StreamAddress.parse("http://s.example/a.ts|user-agent=Kodi/20 (a+b)&referrer=http://r.example/&verifypeer=false")
        assertEquals("http://s.example/a.ts", parsed.url)
        assertEquals(mapOf("User-Agent" to "Kodi/20 (a+b)", "Referer" to "http://r.example/"), parsed.headers)
    }

    @Test
    fun `gonderilemeyecek deger atilir ama adres temizlenir`() {
        assertEquals(StreamAddress("http://s.example/a"), StreamAddress.parse("http://s.example/a|User-Agent=Tarayıcı"))
        assertEquals(StreamAddress("http://s.example/a"), StreamAddress.parse("http://s.example/a|User-Agent=a%0D%0Ab"))
    }

    @Test
    fun `bozuk yuzde kodu cokertmez`() {
        assertEquals("100%", StreamAddress.parse("http://s.example/a|User-Agent=100%").headers["User-Agent"])
    }
}
