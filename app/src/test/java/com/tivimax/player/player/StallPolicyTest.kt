package com.tivimax.player.player

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class StallPolicyTest {
    @Test
    fun `yuklenirken basinca duraklatir`() {
        assertEquals(true, PlayToggle.isPauseRequest(playWhenReady = true, playbackState = Player.STATE_BUFFERING))
        assertEquals(true, PlayToggle.isPauseRequest(playWhenReady = true, playbackState = Player.STATE_READY))
        assertEquals(false, PlayToggle.isPauseRequest(playWhenReady = false, playbackState = Player.STATE_BUFFERING))
        assertEquals(false, PlayToggle.isPauseRequest(playWhenReady = true, playbackState = Player.STATE_IDLE))
        assertEquals(false, PlayToggle.isPauseRequest(playWhenReady = true, playbackState = Player.STATE_ENDED))
    }

    @Test
    fun `az bellekte geri tampon kisalir`() {
        assertEquals(5_000, BufferPolicy.vodBackBufferMs(32 * 1024 * 1024))
        assertEquals(20_000, BufferPolicy.vodBackBufferMs(100 * 1024 * 1024))
        assertEquals(20_000, BufferPolicy.vodBackBufferMs(200 * 1024 * 1024))
    }

    @Test
    fun `canli ilk kare yokken 20 sn`() {
        assertEquals(20_000L, StallPolicy.timeoutMs(isLive = true, firstFrameShown = false))
    }

    @Test
    fun `canli ilk kare varken 10 sn`() {
        assertEquals(10_000L, StallPolicy.timeoutMs(isLive = true, firstFrameShown = true))
    }

    @Test
    fun `film acilisinda veri gelmezse 30 sn ve tek yeniden baglanma`() {
        assertEquals(30_000L, StallPolicy.timeoutMs(isLive = false, firstFrameShown = false))
        assertEquals(1, StallPolicy.maxRecoveries(isLive = false, firstFrameShown = false))
        assertEquals(3, StallPolicy.maxRecoveries(isLive = false, firstFrameShown = true))
        assertEquals(3, StallPolicy.maxRecoveries(isLive = true, firstFrameShown = false))
    }

    @Test
    fun `film ilk kare varken 15 sn`() {
        assertEquals(15_000L, StallPolicy.timeoutMs(isLive = false, firstFrameShown = true))
    }

    @Test
    fun `film sarmadan 1 sn sonra takilirsa 5 sn`() {
        assertEquals(5_000L, StallPolicy.timeoutMs(isLive = false, firstFrameShown = true, msSinceSeek = 1_000L))
        assertEquals(5_000L, StallPolicy.timeoutMs(isLive = false, firstFrameShown = true, msSinceSeek = 3_000L))
    }

    @Test
    fun `film sarmadan 10 sn sonra takilirsa 15 sn`() {
        assertEquals(15_000L, StallPolicy.timeoutMs(isLive = false, firstFrameShown = true, msSinceSeek = 10_000L))
        assertEquals(15_000L, StallPolicy.timeoutMs(isLive = false, firstFrameShown = true, msSinceSeek = 3_001L))
    }

    @Test
    fun `film sarma hic olmadiysa 15 sn`() {
        assertEquals(15_000L, StallPolicy.timeoutMs(isLive = false, firstFrameShown = true, msSinceSeek = null))
    }

    @Test
    fun `film ilk kare yokken sarma acilis suresini kisaltmaz`() {
        assertEquals(30_000L, StallPolicy.timeoutMs(isLive = false, firstFrameShown = false, msSinceSeek = 500L))
    }

    @Test
    fun `canlida sarma suresi etkisiz`() {
        assertEquals(10_000L, StallPolicy.timeoutMs(isLive = true, firstFrameShown = true, msSinceSeek = 500L))
        assertEquals(20_000L, StallPolicy.timeoutMs(isLive = true, firstFrameShown = false, msSinceSeek = 500L))
    }

    @Test
    fun `sarma kaynakli takilma penceresi`() {
        assertEquals(true, StallPolicy.isSeekRelated(0L))
        assertEquals(true, StallPolicy.isSeekRelated(3_000L))
        assertEquals(false, StallPolicy.isSeekRelated(3_001L))
        assertEquals(false, StallPolicy.isSeekRelated(null))
    }
}
