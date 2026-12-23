package com.tivimax.player.data.repository

import com.tivimax.player.data.local.entity.LiveStreamEntity
import com.tivimax.player.data.local.entity.VodStreamEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangedRowsTest {

    private fun live(id: Int, name: String = "K$id", num: Int = id) =
        LiveStreamEntity(streamId = id, num = num, name = name, categoryId = "1")

    private fun changed(incoming: List<LiveStreamEntity>, vararg existing: LiveStreamEntity) =
        changedRows(incoming, existing.associateBy { it.streamId }, { it.streamId })

    @Test
    fun `ayni kayitlar atilir yeni ve degisen kalir`() {
        val result = changed(listOf(live(1), live(2, "Yeni ad"), live(3)), live(1), live(2))
        assertEquals(listOf(live(2, "Yeni ad"), live(3)), result)
    }

    @Test
    fun `bos veritabaninda hepsi yazilir`() {
        assertEquals(listOf(live(1), live(2)), changed(listOf(live(1), live(2))))
    }

    @Test
    fun `kanal numarasi degisirse yazilir`() {
        assertEquals(listOf(live(1, num = 9)), changed(listOf(live(1, num = 9)), live(1)))
    }

    @Test
    fun `ayni kimlik iki kez gelirse sonuncusu gecerlidir`() {
        assertEquals(listOf(live(1, "B")), changed(listOf(live(1, "A"), live(1, "B")), live(1, "A")))
        assertEquals(emptyList<LiveStreamEntity>(), changed(listOf(live(1, "A"), live(1, "B")), live(1, "B")))
    }

    @Test
    fun `filmde yalniz sira kaymasi degisiklik sayilmaz`() {
        val old = VodStreamEntity(streamId = 5, num = 10, name = "Film", rating5Based = 4.5)
        assertTrue(sameVodRow(old, old.copy(num = 11)))
        assertFalse(sameVodRow(old, old.copy(num = 11, categoryId = "7")))
        assertFalse(sameVodRow(old, old.copy(rating5Based = null)))
    }
}
