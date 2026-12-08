package com.tivimax.player.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CastMediaFormatTest {
    @Test
    fun mp4_videoMp4OlarakGonderilir() {
        assertEquals(CastMediaKind.MP4, CastMediaFormat.kindForExtension("mp4"))
        assertEquals("video/mp4", CastMediaFormat.kindForExtension(".MP4")?.contentType)
    }

    @Test
    fun m3u8_hlsOlarakGonderilir() {
        assertEquals(CastMediaKind.HLS, CastMediaFormat.kindForExtension("m3u8"))
        assertEquals("application/x-mpegURL", CastMediaKind.HLS.contentType)
    }

    @Test
    fun mkvAviTs_gonderilmez() {
        assertNull(CastMediaFormat.kindForExtension("mkv"))
        assertNull(CastMediaFormat.kindForExtension("avi"))
        assertNull(CastMediaFormat.kindForExtension("ts"))
        assertNull(CastMediaFormat.kindForExtension(""))
    }

    @Test
    fun adresten_uzantiCikarilir() {
        assertEquals(CastMediaKind.MP4, CastMediaFormat.kindForUrl("http://s.tv/movie/u/p/12.mp4"))
        assertEquals(CastMediaKind.HLS, CastMediaFormat.kindForUrl("http://s.tv/live/u/p/7.m3u8?x=1"))
        assertNull(CastMediaFormat.kindForUrl("http://s.tv/movie/u/p/12.mkv"))
        assertNull(CastMediaFormat.kindForUrl("http://s.tv/live/u/p/7"))
    }
}
