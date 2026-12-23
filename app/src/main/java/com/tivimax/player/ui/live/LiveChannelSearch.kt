package com.tivimax.player.ui.live

import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.SortOption
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import java.text.Collator
import java.util.Locale

/** Bütün kanallarda ada göre arama. Büyük/küçük ve Türkçe harf farkı gözetilmez, seçili sıralama korunur. */
internal object LiveChannelSearch {
    fun search(channels: List<LiveStream>, query: String, sort: SortOption): List<LiveStream> {
        val found = channels.filter { TurkishStringNormalizer.matches(it.name, query) }
        return when (sort) {
            SortOption.NAME_ASC -> found.sortedWith(compareBy<LiveStream, String>(turkishOrder()) { it.name })
            SortOption.NAME_DESC -> found.sortedWith(compareByDescending<LiveStream, String>(turkishOrder()) { it.name })
            SortOption.ADDED_DESC -> found.sortedByDescending { it.added.orEmpty() }
            SortOption.DEFAULT, SortOption.RATING_DESC -> found
        }
    }

    /** Türkçe alfabe sırası: Ç, İ, Ş gibi harfler Z'den sonraya düşmez. */
    private fun turkishOrder(): Comparator<String> {
        val collator = Collator.getInstance(Locale.forLanguageTag("tr-TR"))
        return Comparator { a, b -> collator.compare(a, b) }
    }
}
