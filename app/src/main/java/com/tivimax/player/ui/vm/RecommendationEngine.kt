package com.tivimax.player.ui.vm

import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import com.tivimax.player.util.splitMediaTitle
import kotlin.math.abs
import kotlin.math.exp

/** "Sana özel" önerileri ve "Benzerleri" rafının puanlaması. */
object RecommendationEngine {
    const val MAX_ITEMS = 20

    /** Bundan az film ya da diziyle zevk tahmin edilmez; raf boş kalır. */
    const val MIN_SIGNALS = 3

    /** Birkaç afişlik "Benzerleri" rafı gösterilmez. */
    private const val MIN_SIMILAR = 3

    class Item(
        val id: Int,
        val title: String,
        val categoryId: String,
        val year: Int? = null,
        /** 10 üzerinden; bilinmiyorsa 0. */
        val rating: Float = 0f,
        val genres: List<String> = emptyList(),
        val cast: List<String> = emptyList(),
        val directors: List<String> = emptyList()
    ) {
        val titleKey: String by lazy(LazyThreadSafetyMode.NONE) { titleKeyOf(title) }
    }

    class Signal(val item: Item, val weight: Double)

    class Scored(val item: Item, val score: Double)

    /** Geçmişten çıkan zevk: her değerin toplam ağırlık içindeki payı (0..1). */
    class Taste internal constructor(private val signals: List<Signal>) {
        private val total = signals.sumOf { it.weight }
        private val categories = shares { listOf(it.categoryId) }
        private val topCategoryShare = categories.values.maxOrNull() ?: 1.0
        private val genres = shares { it.genres }
        private val cast = shares { it.cast }
        private val directors = shares { it.directors }
        private val yearCloseness = HashMap<Int, Double>()

        private fun shares(valuesOf: (Item) -> List<String>): Map<String, Double> {
            val sums = HashMap<String, Double>()
            for (signal in signals) {
                for (value in valuesOf(signal.item)) if (value.isNotBlank()) sums[value] = (sums[value] ?: 0.0) + signal.weight / total
            }
            return sums
        }

        fun topCategories(limit: Int): List<String> =
            categories.entries.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
                .take(limit).map { it.key }

        fun score(item: Item, seed: Long): Double {
            fun match(values: List<String>, shares: Map<String, Double>) = values.sumOf { shares[it] ?: 0.0 }.coerceAtMost(1.0)
            return 3.0 * (categories[item.categoryId] ?: 0.0) / topCategoryShare +
                3.0 * match(item.genres, genres) +
                1.5 * (2 * match(item.cast, cast)).coerceAtMost(1.0) +
                1.0 * (2 * match(item.directors, directors)).coerceAtMost(1.0) +
                1.5 * (item.year?.let { closenessTo(it) } ?: 0.0) +
                1.5 * ratingScore(item.rating) +
                noise(seed, item.id)
        }

        private fun closenessTo(year: Int): Double = yearCloseness.getOrPut(year) {
            signals.sumOf { signal -> signal.item.year?.let { signal.weight * yearDecay(it, year) } ?: 0.0 } / total
        }
    }

    fun tasteOf(signals: List<Signal>): Taste? = if (signals.size < MIN_SIGNALS) null else Taste(signals)

    /** Puanı en yüksek [limit] kayıt; büyük kategoriler sırayla okunurken yalnız bunlar bellekte kalır. */
    fun best(items: List<Item>, taste: Taste, seed: Long, limit: Int): List<Scored> =
        items.map { Scored(it, taste.score(it, seed)) }.sortedWith(SCORE_ORDER).take(limit)

    /**
     * Son seçim: aynı kategoriden birkaç taneden fazlası ve aynı filmin öteki kopyaları alınmaz.
     * [seenTitles] izlenmiş ya da favori olanların [titleKeyOf] anahtarlarıdır.
     */
    fun pick(scored: List<Scored>, seenTitles: Set<String>): List<Item> {
        val categoryCount = scored.mapTo(HashSet()) { it.item.categoryId }.size.coerceAtLeast(1)
        // Az kategori izleyen kişinin rafı üç dört afişte kalmasın
        val perCategory = ((MAX_ITEMS + categoryCount - 1) / categoryCount).coerceIn(4, 6)
        val usedTitles = seenTitles.toHashSet()
        val usedCategories = HashMap<String, Int>()
        val result = ArrayList<Item>(MAX_ITEMS)
        for (candidate in scored.sortedWith(SCORE_ORDER)) {
            if (result.size == MAX_ITEMS) break
            val item = candidate.item
            val inCategory = usedCategories[item.categoryId] ?: 0
            if (inCategory >= perCategory || !usedTitles.add(item.titleKey)) continue
            usedCategories[item.categoryId] = inCategory + 1
            result += item
        }
        return result
    }

    /** [target] ile aynı kategorideki kayıtlardan en benzerleri; seri filmler önce gelir. */
    fun similar(target: Item, candidates: List<Item>): List<Item> {
        val targetWords = target.titleKey.split(' ')
        val usedTitles = hashSetOf(target.titleKey)
        return candidates.asSequence()
            .filter { it.id != target.id }
            .map { Scored(it, similarity(target, targetWords, it)) }
            .sortedWith(SCORE_ORDER)
            .filter { usedTitles.add(it.item.titleKey) }
            .take(MAX_ITEMS)
            .map { it.item }
            .toList()
            .takeIf { it.size >= MIN_SIMILAR }
            .orEmpty()
    }

    private fun similarity(target: Item, targetWords: List<String>, item: Item): Double {
        fun overlap(a: List<String>, b: List<String>, enough: Int): Double {
            val possible = minOf(a.size, enough)
            return if (possible == 0) 0.0 else (a.count { it in b }.toDouble() / possible).coerceAtMost(1.0)
        }
        val years = if (target.year != null && item.year != null) yearDecay(target.year, item.year) else 0.0
        return 3.0 * seriesNameMatch(targetWords, item.titleKey.split(' ')) +
            3.0 * overlap(target.genres, item.genres, enough = 3) +
            2.0 * overlap(target.cast, item.cast, enough = 3) +
            2.0 * overlap(target.directors, item.directors, enough = 1) +
            1.5 * years +
            1.2 * ratingScore(item.rating)
    }

    /** "Hızlı ve Öfkeli 5" ile "Hızlı ve Öfkeli 7" aynı seridir; yalnız ilk sözcüğün tutması ("Kara ...") yetmez. */
    private fun seriesNameMatch(a: List<String>, b: List<String>): Double {
        val shared = a.zip(b).takeWhile { (x, y) -> x == y }.size
        return if (shared >= 2 || (shared == 1 && minOf(a.size, b.size) == 1 && a[0].length >= 4)) 1.0 else 0.0
    }

    private fun yearDecay(a: Int, b: Int): Double = exp(-abs(a - b) / 6.0)

    private fun ratingScore(rating: Float): Double = ((rating - 5.0) / 4.0).coerceIn(0.0, 1.0)

    /** Aynı gün aynı, ertesi gün başka sıra veren 0..1 arası sayı. */
    private fun noise(seed: Long, id: Int): Double {
        var h = seed * 1_000_003L + id
        h = (h xor (h ushr 33)) * -0xae502812aa7333L
        h = (h xor (h ushr 33)) * -0x3b314601e57a13adL
        h = h xor (h ushr 33)
        return (h ushr 11).toDouble() / (1L shl 53).toDouble()
    }

    private val SCORE_ORDER = compareByDescending<Scored> { it.score }.thenBy { it.item.id }

    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val QUALITY_WORDS = setOf("4k", "uhd", "fhd", "hd", "hevc", "dublaj", "altyazi", "altyazili", "dual")

    /** Aynı filmin "4K", "(2024)" ve büyük harf farkı olan kopyaları aynı anahtarı alır. */
    fun titleKeyOf(title: String): String {
        val words = TurkishStringNormalizer.normalize(splitMediaTitle(title).name).split(NOT_WORD).filter { it.isNotEmpty() }
        return words.filter { it !in QUALITY_WORDS }.ifEmpty { words }.joinToString(" ")
    }
}
