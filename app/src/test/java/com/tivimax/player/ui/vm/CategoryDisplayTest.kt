package com.tivimax.player.ui.vm

import com.tivimax.player.data.model.LiveCategory
import com.tivimax.player.data.preferences.CategoryKind
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryDisplayTest {
    private val categories = listOf(
        LiveCategory("all", "Tüm kanallar"),
        LiveCategory("1", "TR | Spor"),
        LiveCategory("2", "Yetişkin"),
        LiveCategory("3", "Belgesel"),
        LiveCategory("4", "Haber")
    )

    private fun shown(
        hidden: Set<String> = emptySet(),
        pinned: Set<String> = emptySet(),
        isUnlocked: Boolean = false,
        byName: Boolean = false,
        names: Map<String, String> = emptyMap()
    ) = CategoryDisplay(hidden, pinned, isUnlocked, byName, names)
        .arrange(categories, CategoryKind.LIVE, { it.categoryId }, { it.categoryName }) { cat, name -> cat.copy(categoryName = name) }
        .map { it.categoryName }

    @Test
    fun `verilen ad gorunur ve siralama ona gore yapilir`() {
        val names = mapOf("live:1" to "Zirve Spor")
        assertEquals(listOf("Tüm kanallar", "Zirve Spor", "Belgesel", "Haber"), shown(names = names))
        assertEquals(listOf("Tüm kanallar", "Belgesel", "Haber", "Zirve Spor"), shown(names = names, byName = true))
    }

    @Test
    fun `adi degisen yetiskin kategori kilitten cikmaz`() {
        val names = mapOf("live:2" to "Diğer")
        assertEquals(listOf("Tüm kanallar", "TR | Spor", "Belgesel", "Haber"), shown(names = names))
        assertEquals(listOf("Tüm kanallar", "TR | Spor", "Diğer", "Belgesel", "Haber"), shown(names = names, isUnlocked = true))
    }

    @Test
    fun `film adi ayni numarali kanal kategorisine gecmez`() {
        assertEquals(listOf("Tüm kanallar", "TR | Spor", "Belgesel", "Haber"), shown(names = mapOf("vod:1" to "Aksiyon")))
    }

    @Test
    fun `gizli cikar, sabit uste gelir`() {
        assertEquals(listOf("Tüm kanallar", "Haber", "TR | Spor"), shown(hidden = setOf("3"), pinned = setOf("4")))
    }
}
