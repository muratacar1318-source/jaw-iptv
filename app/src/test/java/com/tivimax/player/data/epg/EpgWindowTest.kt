package com.tivimax.player.data.epg

import com.tivimax.player.data.epg.EpgWindow.ArchiveChannel
import com.tivimax.player.data.epg.EpgWindow.DAY_MS
import com.tivimax.player.data.epg.EpgWindow.DEFAULT_PAST_MS
import com.tivimax.player.data.epg.EpgWindow.HOUR_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpgWindowTest {
    private val now = 1_800_000_000_000L

    @Test
    fun `arşivsiz kanal 6 saat geri tutulur`() {
        assertEquals(0, EpgWindow.archiveDays(0, 5))
        assertEquals(DEFAULT_PAST_MS, EpgWindow.pastWindowMs(0, 5))
    }

    @Test
    fun `arşivli kanal arşiv süresi kadar tutulur`() {
        assertEquals(3, EpgWindow.archiveDays(1, 3))
        assertEquals(3 * DAY_MS, EpgWindow.pastWindowMs(1, 3))
    }

    @Test
    fun `arşiv süresi 7 günle sınırlı`() {
        assertEquals(7, EpgWindow.archiveDays(1, 30))
        assertEquals(7 * DAY_MS, EpgWindow.pastWindowMs(1, 30))
    }

    @Test
    fun `arşiv süresi 0 veya bilinmiyorsa 2 gün`() {
        assertEquals(2, EpgWindow.archiveDays(1, 0))
        assertEquals(2, EpgWindow.archiveDays(1, -1))
        assertEquals(2 * DAY_MS, EpgWindow.pastWindowMs(1, 0))
    }

    @Test
    fun `kanal kimliği normalize edilir ve en geniş pencere alınır`() {
        val map = EpgWindow.pastWindowsByChannel(
            listOf(
                ArchiveChannel(" TRT1.tr ", 1, 1),
                ArchiveChannel("trt1.tr", 1, 4),
                ArchiveChannel("show.tr", 1, 0),
                ArchiveChannel("yok.tr", 0, 7),
                ArchiveChannel("  ", 1, 3)
            )
        )
        assertEquals(4 * DAY_MS, map["trt1.tr"])
        assertEquals(2 * DAY_MS, map["show.tr"])
        assertNull(map["yok.tr"])
        assertEquals(2, map.size)
    }

    @Test
    fun `ayrıştırıcı penceresi en geniş arşiv kadar ve 7 günü aşmaz`() {
        assertEquals(DEFAULT_PAST_MS, EpgWindow.widestPastMs(emptyMap()))
        assertEquals(3 * DAY_MS, EpgWindow.widestPastMs(mapOf("a" to 2 * DAY_MS, "b" to 3 * DAY_MS)))
        assertEquals(7 * DAY_MS, EpgWindow.widestPastMs(mapOf("a" to 30 * DAY_MS)))
    }

    @Test
    fun `dünkü program arşivli kanalda tutulur, arşivsiz kanalda atılır`() {
        val start = now - 26 * HOUR_MS
        val end = now - 24 * HOUR_MS
        assertTrue(EpgWindow.keep(start, end, now, EpgWindow.pastWindowMs(1, 2)))
        assertFalse(EpgWindow.keep(start, end, now, EpgWindow.pastWindowMs(0, 0)))
    }

    @Test
    fun `pencere sınırları`() {
        val past = 6 * HOUR_MS
        // 6 saatten önce biten atılır, sınırı aşan tutulur
        assertFalse(EpgWindow.keep(now - 8 * HOUR_MS, now - 6 * HOUR_MS, now, past))
        assertTrue(EpgWindow.keep(now - 7 * HOUR_MS, now - 5 * HOUR_MS, now, past))
        // İleri 48 saat
        assertTrue(EpgWindow.keep(now + 47 * HOUR_MS, now + 49 * HOUR_MS, now, past))
        assertFalse(EpgWindow.keep(now + 48 * HOUR_MS, now + 50 * HOUR_MS, now, past))
    }
}
