package com.tivimax.player.ui.vm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class ContentFilterFlowTest {
    private val firstList = listOf("all" to "Tümü", "1" to "Belgesel", "2" to "+18 Filmler")
    private val secondList = listOf("all" to "Tümü", "7" to "Yetişkin", "8" to "Spor")

    private class Inputs(categories: List<Pair<String, String>>, hidden: Set<String> = emptySet()) {
        val categories = MutableStateFlow(categories)
        val hidden = MutableStateFlow(hidden)
        val unlocked = MutableStateFlow(false)
        val categoryLessAt = MutableStateFlow(-1)
        val sessionEpoch = MutableStateFlow(0)
    }

    /** Akışı uygulamadaki gibi (aynı değer yinelenmeden) toplar; adımlar sırayla uygulanınca görülen değerleri döner. */
    private fun valuesSeen(inputs: Inputs, vararg steps: Inputs.() -> Unit): List<Set<String>?> = runBlocking {
        val seen = mutableListOf<Set<String>?>()
        val job = launch(Dispatchers.Unconfined) {
            contentFilterFlow(inputs.categories, inputs.hidden, inputs.unlocked, inputs.categoryLessAt, inputs.sessionEpoch)
                .distinctUntilChanged()
                .collect { seen.add(it) }
        }
        yield()
        for (step in steps) {
            inputs.step()
            yield()
        }
        job.cancel()
        seen
    }

    @Test
    fun `kategoriler gelene dek suzgec kapalidir`() {
        val seen = valuesSeen(Inputs(emptyList()), { categories.value = firstList })
        assertEquals(listOf(null, setOf("2")), seen)
    }

    @Test
    fun `liste degisince suzgec yeni kategoriler okunana dek kapanir`() {
        val seen = valuesSeen(
            Inputs(firstList),
            { sessionEpoch.value = 1 }, // oturum sıfırlanır: önce sayaç artar
            { categories.value = emptyList() }, // sonra kategoriler boşalır
            { categories.value = secondList } // yeni listenin kategorileri okundu
        )
        assertEquals(listOf(setOf("2"), null, setOf("7")), seen)
    }

    @Test
    fun `kategoriler bosalinca suzgec sayac artmasa da kapanir`() {
        val seen = valuesSeen(Inputs(firstList), { categories.value = emptyList() })
        assertEquals(listOf(setOf("2"), null), seen)
    }

    @Test
    fun `listeden kalkan yetiskin kategori eski icerik ekrandayken engelli kalir`() {
        val seen = valuesSeen(
            Inputs(firstList),
            { categories.value = listOf("all" to "Tümü", "1" to "Belgesel", "5" to "XXX") }, // "2" kalktı, "5" geldi
            { categories.value = listOf("all" to "Tümü", "1" to "Belgesel", "2" to "Spor") } // "2" artık sıradan bir ad
        )
        assertEquals(listOf(setOf("2"), setOf("2", "5"), setOf("5")), seen)
    }

    @Test
    fun `kategorisiz dogrulamasi yalniz yapildigi oturumda gecerlidir`() {
        val seen = valuesSeen(
            Inputs(emptyList(), hidden = setOf("9")),
            { categoryLessAt.value = 0 }, // bu listede kategorisiz içerik doğrulandı
            { sessionEpoch.value = 1 }, // liste değişti: doğrulama yeni listeye taşınmaz
            { categoryLessAt.value = 1 } // yeni listede de doğrulandı
        )
        assertEquals(listOf(null, setOf("9"), null, setOf("9")), seen)
    }

    @Test
    fun `kilit acilinca yetiskin kategori serbest kalir gizlenen kalir`() {
        val seen = valuesSeen(
            Inputs(firstList, hidden = setOf("1")),
            { unlocked.value = true },
            { unlocked.value = false }
        )
        assertEquals(listOf(setOf("1", "2"), setOf("1"), setOf("1", "2")), seen)
    }
}
