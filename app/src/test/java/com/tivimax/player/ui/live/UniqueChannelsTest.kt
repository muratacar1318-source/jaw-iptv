package com.tivimax.player.ui.live

import com.tivimax.player.data.model.LiveStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class UniqueChannelsTest {
    @Test
    fun `kucuk listede yinelenen kanal bir kez kalir`() {
        val channels = listOf(1, 2, 1, 3).map { LiveStream(streamId = it, name = "K$it") }
        assertEquals(listOf(1, 2, 3), UniqueChannels.of(channels).map { it.streamId })
    }

    @Test
    fun `buyuk liste kopyalanmadan doner`() {
        val channels = List(UniqueChannels.HAND_MADE_LIMIT + 1) { LiveStream(streamId = it + 1, name = "K") }
        assertSame(channels, UniqueChannels.of(channels))
    }
}
