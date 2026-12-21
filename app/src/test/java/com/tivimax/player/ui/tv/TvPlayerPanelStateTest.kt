package com.tivimax.player.ui.tv

import com.tivimax.player.ui.tv.guide.TvKey
import com.tivimax.player.ui.tv.guide.TvPlayerCounts
import com.tivimax.player.ui.tv.guide.TvPlayerIntent
import com.tivimax.player.ui.tv.guide.TvPlayerLayer
import com.tivimax.player.ui.tv.guide.TvPlayerPanelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvPlayerPanelStateTest {
    private val state = TvPlayerPanelState()
    private val counts = TvPlayerCounts(
        cards = 5, quickItems = 10, channels = 30, playingChannelIndex = 7,
        programs = 12, currentProgramIndex = 3, groups = 4, selectedGroupIndex = 1, options = 3, pageSize = 8
    )

    private fun press(key: TvKey, isLong: Boolean = false) = state.onKey(key, isLong, counts)

    @Test
    fun `panel yokken tuslar`() {
        assertEquals(TvPlayerIntent.ChannelUp, press(TvKey.UP))
        assertEquals(TvPlayerIntent.ChannelDown, press(TvKey.DOWN))
        assertEquals(TvPlayerIntent.OpenSearch, press(TvKey.DOWN, isLong = true))
        assertEquals(TvPlayerIntent.PreviousChannel, press(TvKey.RIGHT))
        assertEquals(TvPlayerIntent.OpenGuide, press(TvKey.BACK))
        assertEquals(TvPlayerLayer.NONE, state.layer)
    }

    @Test
    fun `ok bilgi, uzun ok ve menu hizli menu, uzun sag program bilgisi`() {
        press(TvKey.OK)
        assertEquals(TvPlayerLayer.INFO, state.layer)
        press(TvKey.BACK)
        press(TvKey.OK, isLong = true)
        assertEquals(TvPlayerLayer.QUICK_MENU, state.layer)
        press(TvKey.MENU)
        assertEquals(TvPlayerLayer.NONE, state.layer)
        press(TvKey.RIGHT, isLong = true)
        assertEquals(TvPlayerLayer.PROGRAM_INFO, state.layer)
        assertNull(press(TvKey.BACK))
        assertEquals(TvPlayerLayer.NONE, state.layer)
    }

    @Test
    fun `bilgi panelinde kartlar ve altinda secenekler`() {
        press(TvKey.OK)
        press(TvKey.RIGHT)
        assertEquals(TvPlayerIntent.CardSelected(1), press(TvKey.OK))
        press(TvKey.DOWN)
        press(TvKey.RIGHT)
        press(TvKey.RIGHT)
        assertEquals(TvPlayerIntent.QuickSelected(2), press(TvKey.OK))
        press(TvKey.UP)
        assertEquals(0, state.infoRow)
        press(TvKey.UP)
        assertEquals(TvPlayerLayer.NONE, state.layer)
    }

    @Test
    fun `sol kanal listesini oynayan kanalda acar, bir daha sol gruplari`() {
        assertEquals(TvPlayerIntent.ChannelsOpened, press(TvKey.LEFT))
        assertEquals(7, state.channelIndex)
        press(TvKey.DOWN)
        assertEquals(TvPlayerIntent.ChannelSelected(8), press(TvKey.OK))
        assertEquals(TvPlayerIntent.ChannelMenu(8), press(TvKey.OK, isLong = true))
        press(TvKey.LEFT)
        assertEquals(TvPlayerLayer.GROUPS, state.layer)
        press(TvKey.DOWN)
        assertEquals(TvPlayerIntent.GroupSelected(2), press(TvKey.OK))
        press(TvKey.BACK)
        assertEquals(TvPlayerLayer.CHANNELS, state.layer)
    }

    @Test
    fun `kanal listesinde sag, yayindaki programdan baslar`() {
        press(TvKey.LEFT)
        press(TvKey.RIGHT)
        press(TvKey.DOWN)
        assertEquals(TvPlayerIntent.ProgramSelected(4), press(TvKey.OK))
        press(TvKey.LEFT)
        assertEquals(0, state.channelColumn)
        assertEquals(TvPlayerLayer.CHANNELS, state.layer)
    }

    @Test
    fun `kanal tuslari listede sayfa kaydirir, baska yerde kanal degistirir`() {
        press(TvKey.OK)
        assertEquals(TvPlayerIntent.ChannelUp, press(TvKey.CHANNEL_UP))
        press(TvKey.BACK)
        press(TvKey.LEFT)
        assertNull(press(TvKey.CHANNEL_DOWN))
        assertEquals(15, state.channelIndex)
    }

    @Test
    fun `secenek listesi kapaninca acildigi panele doner`() {
        press(TvKey.MENU)
        state.showOptions(1)
        assertEquals(TvPlayerIntent.OptionSelected(1), press(TvKey.OK))
        press(TvKey.BACK)
        assertEquals(TvPlayerLayer.QUICK_MENU, state.layer)
    }
}
