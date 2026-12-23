package com.tivimax.player.ui.tv

import com.tivimax.player.ui.tv.guide.GuideBlock
import com.tivimax.player.ui.tv.guide.GuideProgram
import com.tivimax.player.ui.tv.guide.GuideTimeline
import com.tivimax.player.ui.tv.guide.TvGuideData
import com.tivimax.player.ui.tv.guide.TvGuideIntent
import com.tivimax.player.ui.tv.guide.TvGuideLayer
import com.tivimax.player.ui.tv.guide.TvGuideState
import com.tivimax.player.ui.tv.guide.TvKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TvGuideStateTest {
    private val base = 1_000_000L * GuideTimeline.SLOT_SEC
    private val data = object : TvGuideData {
        override val nowSec = base + 300
        override var rowCount = 20
        override val groupCount = 6
        override val menuCount = 3
        override val selectedGroupIndex = 2
        override val visibleRows = 5
        override fun blocks(row: Int): List<GuideBlock> = GuideTimeline.blocks(
            listOf(GuideProgram(base, base + 3600, "Şimdi"), GuideProgram(base + 3600, base + 7200, "Sonra")),
            base - 3600, base + 8 * 3600
        )
        override fun oldestSec(row: Int) = nowSec
    }
    private val state = TvGuideState()

    @Before
    fun setUp() = state.resetTo(0, data.nowSec)

    private fun press(key: TvKey, isLong: Boolean = false) = state.onKey(key, isLong, data)

    @Test
    fun `ok yayindaki programi secer, uzun ok ve menu kanal menusunu acar`() {
        val selected = press(TvKey.OK) as TvGuideIntent.ProgramSelected
        assertEquals("Şimdi", selected.block?.program?.title)
        assertEquals(TvGuideIntent.ChannelMenu(0), press(TvKey.OK, isLong = true))
        assertEquals(TvGuideIntent.ChannelMenu(0), press(TvKey.MENU))
    }

    @Test
    fun `sol once gruplari sonra ana menuyu acar`() {
        assertNull(press(TvKey.LEFT))
        assertEquals(TvGuideLayer.GROUPS, state.layer)
        assertEquals(2, state.groupIndex)
        assertEquals(TvGuideIntent.OpenRail, press(TvKey.LEFT))
    }

    @Test
    fun `geri gruplari sonra ana menuyu acar, uzun geri yayina doner`() {
        press(TvKey.RIGHT)
        assertEquals(TvGuideIntent.ReturnToPlaying, press(TvKey.BACK, isLong = true))
        assertNull(press(TvKey.BACK))
        assertEquals(TvGuideLayer.GROUPS, state.layer)
        assertEquals(GuideTimeline.home(data.nowSec), state.cursor)
        assertEquals(TvGuideIntent.OpenRail, press(TvKey.BACK))
    }

    @Test
    fun `grupta gezinme ve secme`() {
        press(TvKey.LEFT)
        assertEquals(TvGuideIntent.GroupFocused(3), press(TvKey.DOWN))
        assertEquals(TvGuideIntent.GroupSelected(3), press(TvKey.OK))
        assertEquals(TvGuideIntent.GroupMenu(3), press(TvKey.OK, isLong = true))
        assertEquals(TvGuideIntent.GroupFocused(5), press(TvKey.PAGE_DOWN))
        assertNull(press(TvKey.DOWN))
    }

    @Test
    fun `grupta sag secmez, rehbere gecmek ister`() {
        press(TvKey.LEFT)
        press(TvKey.DOWN)
        assertEquals(TvGuideIntent.GroupEntered(3), press(TvKey.RIGHT))
        assertEquals(TvGuideIntent.GroupSelected(3), press(TvKey.OK))
    }

    @Test
    fun `kanal tuslari sayfa kaydirir`() {
        press(TvKey.CHANNEL_DOWN)
        assertEquals(5, state.cursor.row)
        press(TvKey.CHANNEL_UP)
        assertEquals(0, state.cursor.row)
    }

    @Test
    fun `menu dongulu gezilir ve kapaninca eski yerine doner`() {
        press(TvKey.LEFT)
        state.openMenu()
        press(TvKey.UP)
        assertEquals(TvGuideIntent.MenuSelected(2), press(TvKey.OK))
        press(TvKey.BACK)
        assertEquals(TvGuideLayer.GROUPS, state.layer)
    }

    @Test
    fun `bos grupta sol yine gruplari acar`() {
        data.rowCount = 0
        assertNull(press(TvKey.OK))
        press(TvKey.LEFT)
        assertTrue(state.layer == TvGuideLayer.GROUPS)
    }
}
