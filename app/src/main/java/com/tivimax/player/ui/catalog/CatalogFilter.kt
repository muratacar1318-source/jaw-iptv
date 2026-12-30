package com.tivimax.player.ui.catalog

import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import com.tivimax.player.util.splitMediaTitle
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow

/** Tek yıl ya da on yıllık dönem ("2024", "1990'lar"). */
data class YearSpan(val from: Int, val to: Int = from) {
    val label: String
        get() = if (from == to) from.toString() else from.toString() + when (from % 100) {
            10, 30, 40, 60, 90 -> "'lar"
            else -> "'ler"
        }

    operator fun contains(year: Int): Boolean = year in from..to
}

/** Filmler ve Diziler ekranının süzgeci. Aynı başlıktaki seçimlerden biri, farklı başlıkların hepsi tutmalıdır. */
data class CatalogFilter(
    val years: Set<YearSpan> = emptySet(),
    /** 10 üzerinden en düşük puan; 0 ise bakılmaz. */
    val minRating: Int = 0,
    val genres: Set<String> = emptySet(),
    /** Bitirilen filmler ya da başlanmış diziler gösterilmez. */
    val hideSeen: Boolean = false
) {
    val activeCount: Int
        get() = listOf(years.isNotEmpty(), minRating > 0, genres.isNotEmpty(), hideSeen).count { it }
    val isActive: Boolean get() = activeCount > 0

    /** Her süzgecin kaydırma konumu ayrı saklanır; yeni süzgeç listenin başından açılır. */
    val positionSuffix: String get() = if (isActive) ":f:$this" else ""

    fun <T> matches(item: T, reader: CatalogReader<T>, seenIds: Set<Int>): Boolean {
        if (hideSeen && reader.id(item) in seenIds) return false
        if (minRating > 0 && reader.rating(item) < minRating) return false
        if (years.isNotEmpty()) {
            val year = reader.year(item) ?: return false
            if (years.none { year in it }) return false
        }
        return genres.isEmpty() || reader.genres(item).any { it in genres }
    }
}

/** Listede gerçekten bulunan değerler; karşılığı olmayan başlık pencerede hiç görünmez. */
data class CatalogFilterOptions(
    val years: List<YearSpan> = emptyList(),
    val ratings: List<Int> = emptyList(),
    val genres: List<String> = emptyList()
) {
    companion object {
        private val RATING_STEPS = listOf(6, 7, 8)
        private const val SINGLE_YEARS = 6
        private const val MAX_GENRES = 24

        fun <T> of(items: List<T>, reader: CatalogReader<T>): CatalogFilterOptions {
            val years = HashSet<Int>()
            val genreCounts = HashMap<String, Int>()
            var best = 0f
            for (item in items) {
                reader.year(item)?.let { years.add(it) }
                best = maxOf(best, reader.rating(item))
                for (genre in reader.genres(item)) genreCounts[genre] = (genreCounts[genre] ?: 0) + 1
            }
            return CatalogFilterOptions(
                years = yearSpans(years),
                ratings = RATING_STEPS.filter { best >= it },
                genres = genreCounts.entries
                    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                    .take(MAX_GENRES)
                    .map { it.key }
            )
        }

        /** Son yıllar tek tek, eskiler onar yıllık: kumandayla elli yıl düğmesi gezilmesin. */
        internal fun yearSpans(years: Collection<Int>): List<YearSpan> {
            val newestFirst = years.distinct().sortedDescending()
            if (newestFirst.size <= SINGLE_YEARS + 2) return newestFirst.map { YearSpan(it) }
            return newestFirst.take(SINGLE_YEARS).map { YearSpan(it) } +
                newestFirst.drop(SINGLE_YEARS).map { it / 10 * 10 }.distinct().map { YearSpan(it, it + 9) }
        }
    }
}

/** Kaydın süzgece giren alanları. Dizi okuyucusu tür yazılarını önbellekler; her tarama kendi okuyucusunu kurar. */
class CatalogReader<T>(
    val id: (T) -> Int,
    val year: (T) -> Int?,
    val rating: (T) -> Float,
    val genres: (T) -> List<String>
) {
    companion object {
        fun movies(): CatalogReader<VodStream> = CatalogReader<VodStream>(
            id = { it.streamId },
            year = { titleYear(it.name) },
            rating = { ratingOutOfTen(it.rating, it.rating5Based) },
            genres = { emptyList() }
        )

        fun series(): CatalogReader<SeriesStream> {
            val known = HashMap<String, List<String>>()
            return CatalogReader<SeriesStream>(
                id = { it.seriesId },
                year = { titleYear(it.name) ?: dateYear(it.releaseDate) },
                rating = { ratingOutOfTen(it.rating, it.rating5Based) },
                genres = { series -> series.genre?.let { raw -> known.getOrPut(raw) { GenreNames.split(raw) } }.orEmpty() }
            )
        }
    }
}

/** Adın sonundaki "(2024)"; on binlerce adda düzenli ifade boşuna çalışmasın diye önce son harfe bakılır. */
internal fun titleYear(name: String): Int? {
    val last = name.lastOrNull { !it.isWhitespace() }
    return if (last == ')' || last == ']') splitMediaTitle(name).year?.toIntOrNull() else null
}

private val DATE_YEAR = Regex("""(?<!\d)(?:19|20)\d{2}(?!\d)""")

internal fun dateYear(date: String?): Int? = date?.let { DATE_YEAR.find(it)?.value?.toIntOrNull() }

/** Puan 10 üzerinden; "7,5" ve "7.5/10" da okunur. Puansız kayıt 0 döner. */
internal fun ratingOutOfTen(rating: String?, rating5Based: Double?): Float {
    val direct = rating?.substringBefore('/')?.trim()?.replace(',', '.')?.toFloatOrNull()
    return if (direct != null && direct > 0f) direct else ((rating5Based ?: 0.0) * 2).toFloat()
}

/** Sunucuların İngilizce/Türkçe, birleşik ya da büyük harfli tür yazılarını tek Türkçe ada indirir. */
internal object GenreNames {
    private val SEPARATOR = Regex("""[,/|;&•]|\s+(?:ve|and)\s+""", RegexOption.IGNORE_CASE)
    private val TURKISH: Locale = Locale.forLanguageTag("tr-TR")
    private val JUNK = setOf("n/a", "yok", "unknown", "bilinmiyor", "none", "null")

    private val NAMES: Map<String, String> = listOf(
        "Aksiyon" to listOf("aksiyon", "action"),
        "Macera" to listOf("macera", "adventure"),
        "Animasyon" to listOf("animasyon", "animation", "cizgi film"),
        "Komedi" to listOf("komedi", "comedy"),
        "Suç" to listOf("suc", "crime", "polisiye"),
        "Belgesel" to listOf("belgesel", "documentary"),
        "Dram" to listOf("dram", "drama"),
        "Aile" to listOf("aile", "family"),
        "Fantastik" to listOf("fantastik", "fantasy", "fantezi", "fantazi"),
        "Tarih" to listOf("tarih", "tarihi", "history"),
        "Korku" to listOf("korku", "horror"),
        "Müzik" to listOf("muzik", "music", "musical", "muzikal"),
        "Gizem" to listOf("gizem", "mystery"),
        "Romantik" to listOf("romantik", "romance", "romantic", "ask"),
        "Bilim kurgu" to listOf("bilim kurgu", "bilim-kurgu", "bilimkurgu", "science fiction", "sci-fi", "scifi"),
        "Gerilim" to listOf("gerilim", "thriller"),
        "Savaş" to listOf("savas", "war"),
        "Politik" to listOf("politik", "politika", "politics"),
        "Western" to listOf("western", "vahsi bati", "kovboy"),
        "Çocuk" to listOf("cocuk", "cocuklar", "kids", "children"),
        "Gerçeklik" to listOf("gerceklik", "reality", "reality tv", "realite"),
        "Pembe dizi" to listOf("pembe dizi", "soap"),
        "Söyleşi" to listOf("soylesi", "talk", "talk show"),
        "Haber" to listOf("haber", "news"),
        "Biyografi" to listOf("biyografi", "biography"),
        "Spor" to listOf("spor", "sport", "sports"),
        "TV filmi" to listOf("tv filmi", "tv film", "tv movie")
    ).flatMap { (name, keys) -> keys.map { it to name } }.toMap()

    fun split(raw: String): List<String> = raw.split(SEPARATOR).mapNotNull { part ->
        val text = part.trim()
        val key = TurkishStringNormalizer.normalize(text)
        when {
            key.length !in 2..24 || key in JUNK || key.none { it.isLetter() } -> null
            else -> NAMES[key] ?: text.lowercase(TURKISH).replaceFirstChar { it.titlecase(TURKISH) }
        }
    }.distinct()
}

/** Süzgeçler oturum boyunca tür başına durur; kategori değişince kalır, liste değişince [clear] çağrılır. */
class CatalogFilterStore {
    val movies = MutableStateFlow(CatalogFilter())
    val series = MutableStateFlow(CatalogFilter())

    fun clear() {
        movies.value = CatalogFilter()
        series.value = CatalogFilter()
    }
}
