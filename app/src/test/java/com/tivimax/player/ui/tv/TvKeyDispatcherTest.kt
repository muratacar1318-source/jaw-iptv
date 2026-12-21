package com.tivimax.player.ui.tv

import com.tivimax.player.ui.tv.guide.TvKey
import com.tivimax.player.ui.tv.guide.TvKeyDispatcher
import org.junit.Assert.assertEquals
import org.junit.Test

class TvKeyDispatcherTest {
    private val presses = mutableListOf<String>()
    private var layer = "yayin"
    private val dispatcher = TvKeyDispatcher(
        hasLongPress = { layer == "yayin" && (it == TvKey.OK || it == TvKey.DOWN) },
        currentLayer = { layer }
    ) { key, isLong -> presses.add(if (isLong) "uzun $key" else "$key") }

    @Test
    fun `kisa ok birakilinca calisir`() {
        dispatcher.onDown(TvKey.OK, 0, isRepeat = false)
        assertEquals(emptyList<String>(), presses)
        dispatcher.onUp(TvKey.OK, 120)
        assertEquals(listOf("OK"), presses)
    }

    @Test
    fun `uzun ok sure dolunca bir kez calisir, birakinca tekrar calismaz`() {
        dispatcher.onDown(TvKey.OK, 0, isRepeat = false)
        dispatcher.onDown(TvKey.OK, 400, isRepeat = true)
        dispatcher.onDown(TvKey.OK, 520, isRepeat = true)
        dispatcher.onDown(TvKey.OK, 700, isRepeat = true)
        dispatcher.onUp(TvKey.OK, 900)
        assertEquals(listOf("uzun OK"), presses)
    }

    @Test
    fun `tekrar gondermeyen kumandada uzun basis birakinca anlasilir`() {
        dispatcher.onDown(TvKey.DOWN, 0, isRepeat = false)
        dispatcher.onUp(TvKey.DOWN, 800)
        assertEquals(listOf("uzun DOWN"), presses)
    }

    @Test
    fun `yon tusu hemen calisir ve basili tutunca tekrarlar`() {
        dispatcher.onDown(TvKey.UP, 0, isRepeat = false)
        dispatcher.onDown(TvKey.UP, 400, isRepeat = true)
        dispatcher.onDown(TvKey.UP, 450, isRepeat = true)
        dispatcher.onUp(TvKey.UP, 460)
        assertEquals(listOf("UP", "UP", "UP"), presses)
    }

    @Test
    fun `basili tutarken panel degisirse tekrar yeni paneli gecmez`() {
        dispatcher.onDown(TvKey.LEFT, 0, isRepeat = false)
        layer = "kanallar"
        dispatcher.onDown(TvKey.LEFT, 400, isRepeat = true)
        assertEquals(listOf("LEFT"), presses)
    }

    @Test
    fun `baska ekranda baslayan basisin tekrari ve birakilmasi yok sayilir`() {
        dispatcher.onDown(TvKey.BACK, 600, isRepeat = true)
        dispatcher.onUp(TvKey.BACK, 700)
        assertEquals(emptyList<String>(), presses)
    }

    @Test
    fun `menude ok birakilinca calisir ve uzun sayilmaz`() {
        layer = "menu"
        dispatcher.onDown(TvKey.OK, 0, isRepeat = false)
        dispatcher.onDown(TvKey.OK, 600, isRepeat = true)
        dispatcher.onUp(TvKey.OK, 700)
        assertEquals(listOf("OK"), presses)
    }
}
