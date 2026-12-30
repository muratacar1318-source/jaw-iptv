package com.tivimax.player.data.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PlaylistAutoUpdateTest {
    private val hour = 3_600_000L
    private val now = 1_800_000_000_000L

    @Test
    fun `kapaliyken hicbir zaman guncellenmez`() {
        assertFalse(PlaylistAutoUpdate.isDue(0L, PlaylistAutoUpdate.OFF, now))
        assertFalse(PlaylistAutoUpdate.isDue(now - 1000 * hour, PlaylistAutoUpdate.OFF, now))
    }

    @Test
    fun `aralik dolunca guncellenir, dolmadan guncellenmez`() {
        assertFalse(PlaylistAutoUpdate.isDue(now - 24 * hour + 1, 24, now))
        assertTrue(PlaylistAutoUpdate.isDue(now - 24 * hour, 24, now))
        assertTrue(PlaylistAutoUpdate.isDue(now - 6 * hour, 6, now))
        assertFalse(PlaylistAutoUpdate.isDue(now - 24 * hour, 72, now))
    }

    @Test
    fun `son guncelleme bilinmiyorsa hemen guncellenir`() {
        assertTrue(PlaylistAutoUpdate.isDue(0L, 24, now))
    }

    @Test
    fun `cihaz saati geri alininca ayar kilitlenmez`() {
        assertFalse(PlaylistAutoUpdate.isDue(now + hour, 24, now))
        assertTrue(PlaylistAutoUpdate.isDue(now + 48 * hour, 24, now))
    }

    @Test
    fun `taninmayan aralik varsayilana doner`() {
        assertEquals(PlaylistAutoUpdate.DEFAULT_HOURS, PlaylistAutoUpdate.normalize(7))
        assertEquals("Her gün", PlaylistAutoUpdate.label(-1))
        assertEquals("Kapalı", PlaylistAutoUpdate.label(PlaylistAutoUpdate.OFF))
    }

    @Test
    fun `listenin kayitli tarihi okunur, bozuk tarih sifir sayilir`() {
        val minute = now - now % 60_000L
        val text = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(minute))
        assertEquals(minute, PlaylistAutoUpdate.parseSyncTime(text))
        assertEquals(0L, PlaylistAutoUpdate.parseSyncTime("dün"))
        assertEquals(0L, PlaylistAutoUpdate.parseSyncTime(""))
        assertEquals(0L, PlaylistAutoUpdate.parseSyncTime(null))
    }

    @Test
    fun `basarisiz denemede bekleme giderek uzar, bir saati gecmez`() {
        val minute = 60_000L
        assertEquals(5 * minute, PlaylistAutoUpdate.retryWaitMs(1))
        assertEquals(10 * minute, PlaylistAutoUpdate.retryWaitMs(2))
        assertEquals(60 * minute, PlaylistAutoUpdate.retryWaitMs(5))
        assertEquals(60 * minute, PlaylistAutoUpdate.retryWaitMs(Int.MAX_VALUE))
    }

    @Test
    fun `izlerken ertelenen guncelleme iki aralik gecince beklemez`() {
        val hour = 3_600_000L
        val now = 1_000L * hour
        org.junit.Assert.assertFalse(PlaylistAutoUpdate.isOverdue(now - 30 * hour, 24, now))
        org.junit.Assert.assertTrue(PlaylistAutoUpdate.isOverdue(now - 48 * hour, 24, now))
        // Uzun aralıklarda da en çok bir gün ertelenir
        org.junit.Assert.assertFalse(PlaylistAutoUpdate.isOverdue(now - 191 * hour, 168, now))
        org.junit.Assert.assertTrue(PlaylistAutoUpdate.isOverdue(now - 192 * hour, 168, now))
        org.junit.Assert.assertTrue(PlaylistAutoUpdate.isOverdue(now - 12 * hour, 6, now))
        org.junit.Assert.assertTrue(PlaylistAutoUpdate.isOverdue(0L, 24, now))
        org.junit.Assert.assertFalse(PlaylistAutoUpdate.isOverdue(0L, PlaylistAutoUpdate.OFF, now))
    }
}
