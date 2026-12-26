package com.tivimax.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoQualityTest {

    @Test
    fun `kayitli deger ayni secenege doner`() {
        VideoQuality.entries.forEach { assertEquals(it, VideoQuality.fromHeight(it.maxHeight)) }
    }

    @Test
    fun `bilinmeyen kayit otomatik sayilir`() {
        assertEquals(VideoQuality.AUTO, VideoQuality.fromHeight(-1))
        assertEquals(VideoQuality.AUTO, VideoQuality.fromHeight(576))
    }

    @Test
    fun `tek kalite notu yalniz kalite kesin bilinince cikar`() {
        assertTrue(VideoQuality.hasSingleQuality(listOf(1080)))
        assertTrue(VideoQuality.hasSingleQuality(listOf(720, 720)))
        assertFalse(VideoQuality.hasSingleQuality(listOf(1080, 720)))
        assertFalse(VideoQuality.hasSingleQuality(emptyList()))
        assertFalse(VideoQuality.hasSingleQuality(listOf(-1, -1)))
    }
}
