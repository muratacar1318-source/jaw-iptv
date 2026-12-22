package com.tivimax.player.ui

import com.tivimax.player.ui.vm.CatalogPositionStore
import com.tivimax.player.ui.vm.ShelfTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CatalogPositionStoreTest {
    @Test
    fun `kaydedilen konum okunur`() {
        val store = CatalogPositionStore()
        store.save("vod:12", firstIndex = 87, offset = 40)
        val saved = store.get("vod:12")!!
        assertEquals(87, saved.firstIndex)
        assertEquals(40, saved.offset)
    }

    @Test
    fun `farkli anahtarlar karismaz`() {
        val store = CatalogPositionStore()
        store.save("vod:1", 10, 0)
        store.save("series:1", 20, 5)
        assertEquals(10, store.get("vod:1")!!.firstIndex)
        assertEquals(20, store.get("series:1")!!.firstIndex)
        assertNull(store.get("vod:2"))
    }

    @Test
    fun `ayni anahtara yeniden kaydetmek eskisini degistirir`() {
        val store = CatalogPositionStore()
        store.save("vod:1", 10, 0)
        store.save("vod:1", 30, 2)
        assertEquals(30, store.get("vod:1")!!.firstIndex)
        assertEquals(2, store.get("vod:1")!!.offset)
    }

    @Test
    fun `clear konumlari ve son acilan ogeyi siler`() {
        val store = CatalogPositionStore()
        store.save("vod:1", 10, 0)
        store.lastOpenedItemKey = "5_5"
        store.clear()
        assertNull(store.get("vod:1"))
        assertNull(store.lastOpenedItemKey)
    }

    @Test
    fun `son acilan oge anahtari saklanir`() {
        val store = CatalogPositionStore()
        store.lastOpenedItemKey = "42_7"
        assertEquals("42_7", store.lastOpenedItemKey)
    }

    @Test
    fun `raflarda acilan son oge katalog basina saklanir ve temizlenir`() {
        val store = CatalogPositionStore()
        store.rememberOpenedShelf("vod", ShelfTarget("12", 5))
        store.rememberOpenedShelf("series", ShelfTarget("7", null))
        assertEquals(ShelfTarget("12", 5), store.openedShelf("vod"))
        store.clearOpenedShelf("vod")
        assertNull(store.openedShelf("vod"))
        assertEquals(ShelfTarget("7", null), store.openedShelf("series"))
        store.clear()
        assertNull(store.openedShelf("series"))
    }

    @Test
    fun `odak yalniz acilan rafa ve afise doner`() {
        val poster = ShelfTarget("12", 5)
        assertEquals(2, poster.indexIn("12", listOf(3, 4, 5)))
        assertNull(poster.indexIn("13", listOf(3, 4, 5)))
        // Afiş listeden çıktıysa ya da "Tümü" açıldıysa rafın başlığı
        assertEquals(ShelfTarget.HEADER, poster.indexIn("12", listOf(3, 4)))
        assertEquals(ShelfTarget.HEADER, ShelfTarget("12", null).indexIn("12", listOf(3)))
    }
}
