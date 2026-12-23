package com.tivimax.player.ui.tv

import com.tivimax.player.ui.tv.guide.TvKey
import com.tivimax.player.ui.tv.guide.TvKeyDispatcher
import com.tivimax.player.ui.tv.guide.TvPlayerCounts
import com.tivimax.player.ui.tv.guide.TvPlayerIntent
import com.tivimax.player.ui.tv.guide.TvPlayerLayer
import com.tivimax.player.ui.tv.guide.TvPlayerPanelState
import com.tivimax.player.ui.tv.guide.TvRemoteAction
import com.tivimax.player.ui.tv.guide.TvRemoteMap
import com.tivimax.player.ui.tv.guide.TvRemoteSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvRemoteMapTest {
    private val counts = TvPlayerCounts(channels = 30, playingChannelIndex = 7)

    @Test
    fun `yazilip okunan duzen ayni kalir`() {
        val map = TvRemoteMap()
            .with(TvRemoteSlot.UP, TvRemoteAction.INFO)
            .with(TvRemoteSlot.DOWN_LONG, TvRemoteAction.NONE)
        assertEquals("up=info;down_long=none", map.encode())
        assertEquals(map, TvRemoteMap.decode(map.encode()))
    }

    @Test
    fun `bos ve bozuk kayit varsayilan duzeni verir`() {
        listOf(null, "", "up", "up=", "=info", "up=yok;bilinmeyen=info", ";;=").forEach {
            assertEquals("kayit: $it", TvRemoteMap(), TvRemoteMap.decode(it))
        }
        val partlyBroken = TvRemoteMap.decode("up=yok;left=guide")
        assertEquals(TvRemoteAction.NEXT_CHANNEL, partlyBroken.action(TvRemoteSlot.UP))
        assertEquals(TvRemoteAction.GUIDE, partlyBroken.action(TvRemoteSlot.LEFT))
    }

    @Test
    fun `ilk isine donen tus degismis sayilmaz`() {
        val map = TvRemoteMap().with(TvRemoteSlot.UP, TvRemoteAction.INFO).with(TvRemoteSlot.UP, TvRemoteAction.NEXT_CHANNEL)
        assertTrue(map.isDefault)
        assertEquals("", map.encode())
    }

    @Test
    fun `kanal ipucu yalniz iki yon de kanal geziyorsa gosterilir`() {
        assertTrue(TvRemoteMap().canZapWithArrows)
        assertFalse(TvRemoteMap().with(TvRemoteSlot.UP, TvRemoteAction.INFO).canZapWithArrows)
        assertFalse(TvRemoteMap().with(TvRemoteSlot.DOWN, TvRemoteAction.QUICK_MENU).canZapWithArrows)
        val swapped = TvRemoteMap()
            .with(TvRemoteSlot.UP, TvRemoteAction.PREVIOUS_CHANNEL)
            .with(TvRemoteSlot.DOWN, TvRemoteAction.NEXT_CHANNEL)
        assertTrue(swapped.canZapWithArrows)
    }

    @Test
    fun `atanan is panel yokken calisir`() {
        val state = TvPlayerPanelState()
        state.remote = TvRemoteMap()
            .with(TvRemoteSlot.UP, TvRemoteAction.CHANNEL_LIST)
            .with(TvRemoteSlot.LEFT, TvRemoteAction.AUDIO)
            .with(TvRemoteSlot.OK_LONG, TvRemoteAction.GUIDE)
        assertEquals(TvPlayerIntent.RunAction(TvRemoteAction.AUDIO), state.onKey(TvKey.LEFT, false, counts))
        assertEquals(TvPlayerIntent.OpenGuide, state.onKey(TvKey.OK, true, counts))
        assertEquals(TvPlayerIntent.ChannelsOpened, state.onKey(TvKey.UP, false, counts))
        assertEquals(TvPlayerLayer.CHANNELS, state.layer)
        assertEquals(7, state.channelIndex)
    }

    @Test
    fun `panel icinde yon tuslari atamadan etkilenmez`() {
        val state = TvPlayerPanelState()
        state.remote = TvRemoteMap().with(TvRemoteSlot.DOWN, TvRemoteAction.SEARCH)
        state.showChannels(3)
        assertNull(state.onKey(TvKey.DOWN, false, counts))
        assertEquals(4, state.channelIndex)
    }

    @Test
    fun `renkli tus yayinda calisir, listede calismaz`() {
        val state = TvPlayerPanelState()
        assertEquals(TvPlayerIntent.RunAction(TvRemoteAction.FAVORITE), state.onKey(TvKey.RED, false, counts))
        state.showInfo()
        assertEquals(TvPlayerIntent.OpenSearch, state.onKey(TvKey.BLUE, false, counts))
        state.showChannels(0)
        assertNull(state.onKey(TvKey.RED, false, counts))
        assertEquals(TvPlayerLayer.CHANNELS, state.layer)
    }

    @Test
    fun `uzun isi bos birakilan tus hemen calisir`() {
        val state = TvPlayerPanelState()
        assertTrue(state.hasLongPress(TvKey.DOWN))
        assertFalse(state.hasLongPress(TvKey.UP))
        state.remote = TvRemoteMap()
            .with(TvRemoteSlot.DOWN_LONG, TvRemoteAction.NONE)
            .with(TvRemoteSlot.UP_LONG, TvRemoteAction.INFO)
        assertFalse(state.hasLongPress(TvKey.DOWN))
        assertTrue(state.hasLongPress(TvKey.UP))
    }

    @Test
    fun `basili tutunca yalniz kanal gezme tekrarlanir`() {
        val state = TvPlayerPanelState()
        state.remote = TvRemoteMap().with(TvRemoteSlot.RIGHT_LONG, TvRemoteAction.NONE)
        val presses = mutableListOf<TvKey>()
        val dispatcher = TvKeyDispatcher(
            hasLongPress = { state.hasLongPress(it) },
            currentLayer = { state.layer },
            canRepeat = { state.canRepeat(it) }
        ) { key, _ -> presses.add(key) }
        listOf(TvKey.RIGHT, TvKey.UP).forEach { key ->
            dispatcher.onDown(key, 0, isRepeat = false)
            dispatcher.onDown(key, 500, isRepeat = true)
            dispatcher.onDown(key, 550, isRepeat = true)
            dispatcher.onUp(key, 600)
        }
        assertEquals(listOf(TvKey.RIGHT, TvKey.UP, TvKey.UP, TvKey.UP), presses)
    }
}
