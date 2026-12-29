package com.tivimax.player.data.preferences

import com.tivimax.player.data.preferences.CategoryKind.LIVE
import com.tivimax.player.data.preferences.CategoryKind.MOVIE
import org.junit.Assert.assertEquals
import org.junit.Test

class SeenCategoriesTest {
    private val nothing = emptySet<String>()

    @Test
    fun `ilk kurulumda hicbiri yeni degil`() {
        val first = SeenCategories.register(nothing, mapOf(LIVE to listOf("1", "2", "all", "")), emptyMap())
        assertEquals(nothing, first.added)
        assertEquals(setOf("live:1", "live:2"), first.record)
    }

    @Test
    fun `kayit yokken tablodakiler bilinir`() {
        val update = SeenCategories.register(nothing, mapOf(LIVE to listOf("1", "3")), mapOf(LIVE to listOf("1", "2")))
        assertEquals(setOf("3"), update.added)
        assertEquals(setOf("live:1", "live:2", "live:3"), update.record)
    }

    @Test
    fun `listeden cikip donen kategori yeni sayilmaz`() {
        var record = SeenCategories.register(nothing, mapOf(LIVE to listOf("1", "2")), emptyMap()).record
        record = SeenCategories.register(record, mapOf(LIVE to listOf("1")), mapOf(LIVE to listOf("1", "2"))).record
        assertEquals(nothing, SeenCategories.register(record, mapOf(LIVE to listOf("1", "2")), mapOf(LIVE to listOf("1"))).added)
    }

    @Test
    fun `adres degisince ilk gelenler yeni sayilmaz, sonrakiler sayilir`() {
        val old = mapOf(LIVE to listOf("1", "2"))
        val first = SeenCategories.register(SeenCategories.restarted, mapOf(LIVE to listOf("8", "9")), old)
        assertEquals(nothing, first.added)
        val second = SeenCategories.register(first.record, mapOf(LIVE to listOf("8", "9", "10")), mapOf(LIVE to listOf("8", "9")))
        assertEquals(setOf("10"), second.added)
        // Öteki türün işareti kendi kategorileri gelene dek durur
        assertEquals(nothing, SeenCategories.register(second.record, mapOf(MOVIE to listOf("20")), mapOf(MOVIE to listOf("5"))).added)
    }

    @Test
    fun `bos yanit isareti tuketmez`() {
        assertEquals(SeenCategories.restarted, SeenCategories.register(SeenCategories.restarted, mapOf(LIVE to emptyList()), emptyMap()).record)
    }

    @Test
    fun `numarasi baska turde kullanilan kategori gizlenmez`() {
        val existing = mapOf(LIVE to listOf("1"), MOVIE to listOf("5"))
        assertEquals(setOf("6"), SeenCategories.register(nothing, mapOf(LIVE to listOf("1", "5", "6")), existing).added)
    }
}
