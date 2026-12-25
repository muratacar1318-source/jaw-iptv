package com.tivimax.player.data.m3u

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {

    private fun parse(text: String): Pair<M3uParseResult, List<M3uEntry>> {
        val list = ArrayList<M3uEntry>()
        val result = M3uParser.parse(text.reader().buffered()) { list.add(it) }
        return result to list
    }

    @Test
    fun `oznitelikli EXTINF okunur`() {
        val (res, list) = parse(
            """
            #EXTM3U
            #EXTINF:-1 tvg-id="trt1.tr" tvg-name="TRT 1" tvg-logo="http://logo.example/trt1.png" group-title="Ulusal",TRT 1 HD
            http://stream.example/live/trt1.m3u8
            """.trimIndent()
        )
        assertTrue(res.isValid)
        assertEquals(1, res.entryCount)
        val e = list.single()
        assertEquals("TRT 1 HD", e.name)
        assertEquals("trt1.tr", e.tvgId)
        assertEquals("TRT 1", e.tvgName)
        assertEquals("http://logo.example/trt1.png", e.tvgLogo)
        assertEquals("Ulusal", e.groupTitle)
        assertEquals("http://stream.example/live/trt1.m3u8", e.url)
        assertFalse(e.isMovie)
    }

    @Test
    fun `ozniteliksiz EXTINF okunur ve grup Diger olur`() {
        val (_, list) = parse("#EXTM3U\n#EXTINF:-1,Kanal A\nhttp://s.example/a.ts\n")
        val e = list.single()
        assertEquals("Kanal A", e.name)
        assertEquals("", e.tvgId)
        assertEquals(M3uParser.DEFAULT_GROUP, e.groupTitle)
    }

    @Test
    fun `tirnaksiz ve tek tirnakli degerler okunur`() {
        val (_, list) = parse("#EXTM3U\n#EXTINF:-1 tvg-id=abc.tr group-title='Spor, Canlı',Spor 1\nhttp://s.example/s1\n")
        val e = list.single()
        assertEquals("abc.tr", e.tvgId)
        assertEquals("Spor, Canlı", e.groupTitle)
        assertEquals("Spor 1", e.name)
    }

    @Test
    fun `tirnak icindeki virgul adi bolmez`() {
        val (_, list) = parse("#EXTM3U\n#EXTINF:-1 tvg-name=\"A, B\" group-title=\"X\",Ad, Soyad\nhttp://s.example/x\n")
        val e = list.single()
        assertEquals("A, B", e.tvgName)
        assertEquals("Ad, Soyad", e.name)
    }

    @Test
    fun `BOM ve CRLF desteklenir`() {
        val (res, list) = parse("\uFEFF#EXTM3U\r\n#EXTINF:-1 group-title=\"Haber\",Haber TV\r\nhttp://s.example/h.m3u8\r\n")
        assertTrue(res.isValid)
        val e = list.single()
        assertEquals("Haber TV", e.name)
        assertEquals("Haber", e.groupTitle)
        assertEquals("http://s.example/h.m3u8", e.url)
    }

    @Test
    fun `url-tvg ve x-tvg-url okunur`() {
        assertEquals(
            "http://epg.example/guide.xml.gz",
            parse("#EXTM3U url-tvg=\"http://epg.example/guide.xml.gz,http://yedek.example/g.xml\"\n").first.epgUrl
        )
        assertEquals("http://epg.example/x.xml", parse("#EXTM3U x-tvg-url=\"http://epg.example/x.xml\"\n").first.epgUrl)
        assertNull(parse("#EXTM3U\n").first.epgUrl)
    }

    @Test
    fun `bos group-title Diger olur, EXTGRP kullanilir`() {
        val (_, list) = parse(
            "#EXTM3U\n#EXTINF:-1 group-title=\"\",A\nhttp://s.example/a\n#EXTINF:-1,B\n#EXTGRP:Belgesel\nhttp://s.example/b\n"
        )
        assertEquals(M3uParser.DEFAULT_GROUP, list[0].groupTitle)
        assertEquals("Belgesel", list[1].groupTitle)
    }

    @Test
    fun `film uzantisi ve movie yolu ayrilir`() {
        val (_, list) = parse(
            """
            #EXTM3U
            #EXTINF:-1 group-title="Filmler",Film 1
            http://s.example/vod/film1.MKV?token=1
            #EXTINF:-1,Film 2
            http://s.example/movie/u/p/123.avi
            #EXTINF:-1,Film 3
            http://s.example/movie/u/p/456
            #EXTINF:-1,Canlı
            http://s.example/live/u/p/789.ts
            #EXTINF:-1,Video
            http://s.example/a/b.m4v
            """.trimIndent()
        )
        assertTrue(list[0].isMovie); assertEquals("mkv", list[0].containerExtension)
        assertTrue(list[1].isMovie); assertEquals("avi", list[1].containerExtension)
        assertTrue(list[2].isMovie); assertEquals("mp4", list[2].containerExtension)
        assertFalse(list[3].isMovie)
        assertTrue(list[4].isMovie); assertEquals("m4v", list[4].containerExtension)
    }

    @Test
    fun `bozuk satirlar atlanir`() {
        val (res, list) = parse(
            """
            #EXTM3U
            #EXTINF:-1,Adressiz kanal
            #EXTINF:-1,İyi kanal
            #EXTVLCOPT:http-user-agent=Test
            http://s.example/iyi
            http://s.example/sahipsiz
            #EXTINF:-1,Bozuk adres
            bu bir adres değil
            #EXTINF:-1 tvg-name="",
            http://s.example/adsiz
            #EXTINF:-1,Son
            """.trimIndent()
        )
        assertEquals(listOf("İyi kanal"), list.map { it.name })
        assertEquals(1, res.entryCount)
        assertEquals(5, res.skippedCount)
    }

    @Test
    fun `EXTM3U ile baslamayan dosya gecersiz`() {
        val (res, list) = parse("<html>Hata</html>\n#EXTINF:-1,A\nhttp://s.example/a\n")
        assertFalse(res.isValid)
        assertTrue(list.isEmpty())
        assertTrue(M3uParser.isM3uHeader("\uFEFF#EXTM3U url-tvg=\"x\""))
        assertFalse(M3uParser.isM3uHeader("#EXTINF:-1,A"))
    }

    @Test
    fun `kararli kimlik ayni adres icin ayni ve pozitif`() {
        val url = "http://s.example/live/u/p/123.ts"
        assertEquals(M3uParser.stableId(url), M3uParser.stableId(String(url.toCharArray())))
        assertTrue(M3uParser.stableId(url) > 0)
        assertEquals(M3uParser.categoryIdFor("Spor"), M3uParser.categoryIdFor("Spor"))
        // Çakışma: aynı adres ikinci kez gelirse +1 kaydırılır; yeni ayırıcı aynı sırayla aynı kimlikleri verir
        val a = M3uParser.IdAllocator()
        val first = a.allocate(url)
        val second = a.allocate(url)
        assertEquals(first + 1, second)
        val b = M3uParser.IdAllocator()
        assertEquals(first, b.allocate(url))
        assertEquals(second, b.allocate(url))
    }

    @Test
    fun `cekme okuyucu kayitlari sirayla verir`() {
        val stream = M3uParser.Stream("#EXTM3U\n#EXTINF:-1,A\nhttp://s/a\n#EXTINF:-1,B\nhttp://s/b.mp4\n".lineSequence().iterator())
        assertEquals("A", stream.next()?.name)
        assertEquals("B", stream.next()?.name)
        assertNull(stream.next())
        assertEquals(2, stream.result().entryCount)
    }

    @Test
    fun `kanalin istedigi basliklar oynatma adresine eklenir`() {
        val (_, list) = parse(
            """
            #EXTM3U
            #EXTINF:-1,A
            #EXTVLCOPT:http-user-agent=Mozilla/5.0 (X)
            #EXTVLCOPT:http-referrer=https://r.example/
            #EXTVLCOPT:network-caching=1000
            http://s.example/a.m3u8
            #EXTINF:-1,B
            http://s.example/b.m3u8
            #EXTINF:-1,Film
            http://s.example/f.mkv|User-Agent=Kodi
            """.trimIndent()
        )
        assertEquals(
            StreamAddress("http://s.example/a.m3u8", mapOf("User-Agent" to "Mozilla/5.0 (X)", "Referer" to "https://r.example/")),
            StreamAddress.parse(list[0].playbackAddress)
        )
        // Kimlik adresten üretilir: listedeki adres aynen kalmazsa favoriler kaybolur
        assertEquals("http://s.example/a.m3u8", list[0].url)
        // Önceki kanalın başlıkları sonrakine geçmez
        assertEquals("http://s.example/b.m3u8", list[1].playbackAddress)
        assertTrue(list[2].isMovie)
        assertEquals("mkv", list[2].containerExtension)
        assertEquals(mapOf("User-Agent" to "Kodi"), StreamAddress.parse(list[2].playbackAddress).headers)
    }

    @Test
    fun `ayni adli kanal ve film grubunun kimligi farklidir`() {
        assertEquals(M3uParser.movieCategoryIdFor("Spor"), M3uParser.movieCategoryIdFor("Spor"))
        assertTrue(M3uParser.categoryIdFor("Spor") != M3uParser.movieCategoryIdFor("Spor"))
    }

    @Test
    fun `kapanmamis tirnak kanali kaybettirmez`() {
        val (_, list) = parse(
            "#EXTM3U\n#EXTINF:-1 tvg-id=\"trt.tr\" group-title=\"Haber,TRT 1\nhttp://s.example/1\n" +
                "#EXTINF:-1 group-title=\"Spor,Kanal \"2\"\nhttp://s.example/2\n"
        )
        assertEquals(listOf("TRT 1", "Kanal \"2\""), list.map { it.name })
        assertEquals("trt.tr", list[0].tvgId)
    }
}
