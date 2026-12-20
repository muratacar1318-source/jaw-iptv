package com.tivimax.player.data.epg

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

class CatchupUrlTest {
    private val istanbul = ZoneId.of("Europe/Istanbul")
    private lateinit var savedDefault: TimeZone

    private fun ms(zone: ZoneId, y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    // 13 Kasım 2026 20:00–21:45 (İstanbul) programı
    private val start = ms(istanbul, 2026, 11, 13, 20, 0)
    private val end = ms(istanbul, 2026, 11, 13, 21, 45)

    @Before
    fun setUp() {
        savedDefault = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Istanbul"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(savedDefault)
    }

    @Test
    fun istanbulDilimindeAdresVeSure() {
        val url = CatchupUrl.build("http://sunucu.test:8080/", "ali", "sifre", 123, start, end, "Europe/Istanbul")
        assertEquals("http://sunucu.test:8080/timeshift/ali/sifre/110/2026-11-13:20-00/123.ts", url)
    }

    @Test
    fun sunucuUtcCihazIstanbulIseSaatSunucuyaGoreYazilir() {
        val url = CatchupUrl.build("http://sunucu.test", "ali", "sifre", 123, start, end, "UTC")
        assertTrue(url, url.endsWith("/110/2026-11-13:17-00/123.ts"))
    }

    @Test
    fun dilimBossaCihazDilimiKullanilir() {
        val bos = CatchupUrl.build("http://sunucu.test", "ali", "sifre", 123, start, end, "")
        val yok = CatchupUrl.build("http://sunucu.test", "ali", "sifre", 123, start, end, null)
        assertTrue(bos, bos.endsWith("/2026-11-13:20-00/123.ts"))
        assertEquals(bos, yok)
    }

    @Test
    fun tanimsizDilimCihazDiliminaDuser() {
        val url = CatchupUrl.build("http://sunucu.test", "ali", "sifre", 123, start, end, "Bilinmeyen/Yer")
        assertTrue(url, url.endsWith("/2026-11-13:20-00/123.ts"))
    }

    @Test
    fun m3u8Bicimi() {
        val url = CatchupUrl.build("http://sunucu.test", "ali", "sifre", 123, start, end, "Europe/Istanbul", "m3u8")
        assertTrue(url, url.endsWith("/123.m3u8"))
    }

    @Test
    fun sureYukariYuvarlanir() {
        // 60 dk 30 sn → 61 + 5
        assertEquals(66, CatchupUrl.durationMinutes(0L, 60L * 60_000L + 30_000L))
        assertEquals(65, CatchupUrl.durationMinutes(0L, 60L * 60_000L))
    }

    @Test
    fun arsivPenceresiDisindaUygunDegil() {
        val now = ms(istanbul, 2026, 11, 16, 12, 0) // program 3 gün önce
        assertFalse(CatchupUrl.isAvailable(1, 1, start, end, now))
        assertTrue(CatchupUrl.isAvailable(1, 7, start, end, now))
    }

    @Test
    fun arsivsizKanalVeBitmemisProgramUygunDegil() {
        val now = ms(istanbul, 2026, 11, 13, 22, 0)
        assertTrue(CatchupUrl.isAvailable(1, 3, start, end, now))
        assertFalse(CatchupUrl.isAvailable(0, 3, start, end, now))
        val duringProgram = ms(istanbul, 2026, 11, 13, 21, 0)
        assertFalse(CatchupUrl.isAvailable(1, 3, start, end, duringProgram))
    }
}
