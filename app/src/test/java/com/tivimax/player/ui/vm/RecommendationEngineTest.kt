package com.tivimax.player.ui.vm

import com.tivimax.player.ui.vm.RecommendationEngine.Item
import com.tivimax.player.ui.vm.RecommendationEngine.Signal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationEngineTest {
    private fun movie(id: Int, category: String, title: String = "Film $id", year: Int? = null, rating: Float = 0f) =
        Item(id, title, category, year, rating)

    private fun signals(vararg items: Item) = items.map { Signal(it, 1.0) }

    @Test
    fun `yeterli gecmis yoksa zevk cikarilmaz`() {
        assertNull(RecommendationEngine.tasteOf(signals(movie(1, "a"), movie(2, "a"))))
    }

    @Test
    fun `cok izlenen kategori, yakin yil ve yuksek puan one gecer`() {
        val taste = RecommendationEngine.tasteOf(
            signals(movie(1, "aksiyon", year = 2022), movie(2, "aksiyon", year = 2023), movie(3, "komedi", year = 2022))
        )!!
        assertEquals(listOf("aksiyon", "komedi"), taste.topCategories(5))
        val good = taste.score(movie(10, "aksiyon", year = 2023, rating = 8.5f), 1L)
        assertTrue(good > taste.score(movie(10, "komedi", year = 2023, rating = 8.5f), 1L))
        assertTrue(good > taste.score(movie(10, "aksiyon", year = 1970, rating = 8.5f), 1L))
        assertTrue(good > taste.score(movie(10, "aksiyon", year = 2023, rating = 4f), 1L))
    }

    @Test
    fun `dizide tur, oyuncu ve yonetmen puan getirir`() {
        fun series(id: Int, genre: String, actor: String, director: String) =
            Item(id, "Dizi $id", "a", genres = listOf(genre), cast = listOf(actor), directors = listOf(director))
        val taste = RecommendationEngine.tasteOf(
            signals(series(1, "Suç", "x", "y"), series(2, "Suç", "x", "y"), series(3, "Suç", "x", "y"))
        )!!
        val match = taste.score(series(9, "Suç", "x", "y"), 1L)
        assertEquals(3.0 + 1.5 + 1.0, match - taste.score(series(9, "Komedi", "p", "q"), 1L), 0.0001)
    }

    @Test
    fun `ayni gun ayni sira, ertesi gun baska sira gelir`() {
        val taste = RecommendationEngine.tasteOf(signals(movie(1, "a"), movie(2, "a"), movie(3, "a")))!!
        val candidates = (100..160).map { movie(it, "a") }
        fun order(seed: Long) = RecommendationEngine.best(candidates, taste, seed, 20).map { it.item.id }
        assertEquals(order(7L), order(7L))
        assertNotEquals(order(7L), order(8L))
    }

    @Test
    fun `ayni kategoriden birkac tane, ayni film bir kez secilir`() {
        val taste = RecommendationEngine.tasteOf(signals(movie(1, "k0"), movie(2, "k1"), movie(3, "k2")))!!
        val candidates = (0..7).flatMap { c -> (0..9).map { movie(1000 + c * 100 + it, "k$c") } } +
            movie(5000, "k0", "Baskı (2024)") + movie(5001, "k1", "BASKI 4K (2024)") + movie(5002, "k2", "İzlenen")
        val picked = RecommendationEngine.pick(
            RecommendationEngine.best(candidates, taste, 3L, 200), setOf(RecommendationEngine.titleKeyOf("izlenen (2020)"))
        )
        assertEquals(RecommendationEngine.MAX_ITEMS, picked.size)
        assertTrue(picked.groupBy { it.categoryId }.values.all { it.size <= 4 })
        assertEquals(picked.size, picked.map { it.titleKey }.toSet().size)
        assertTrue(picked.none { it.id == 5002 })
    }

    @Test
    fun `benzerlerde seri filmler once gelir, filmin kendisi ve kopyasi gelmez`() {
        val target = movie(1, "a", "Hızlı ve Öfkeli 5 (2011)", 2011)
        val result = RecommendationEngine.similar(
            target,
            listOf(
                target, movie(2, "a", "Hızlı ve Öfkeli 5 4K (2011)", 2011), movie(3, "a", "Başka (2011)", 2011, 9f),
                movie(4, "a", "Hızlı ve Öfkeli 7 (2015)", 2015), movie(5, "a", "Eski (1950)", 1950)
            )
        )
        assertEquals(listOf(4, 3, 5), result.map { it.id })
    }

    @Test
    fun `yalniz ilk sozcugun tutmasi seri sayilmaz, birkac kayitlik raf gosterilmez`() {
        val result = RecommendationEngine.similar(
            movie(1, "a", "Kara Şahin"),
            listOf(movie(2, "a", "Kara Murat", rating = 5f), movie(3, "a", "Zor Ölüm", rating = 9f), movie(4, "a", "Truva", rating = 8f))
        )
        assertEquals(listOf(3, 4, 2), result.map { it.id })
        assertEquals(emptyList<Item>(), RecommendationEngine.similar(movie(1, "a"), listOf(movie(2, "a"), movie(3, "a"))))
    }
}
