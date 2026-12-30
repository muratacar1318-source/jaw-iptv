package com.tivimax.player.ui.catalog

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.FiberNew
import androidx.compose.material.icons.filled.History
import androidx.compose.runtime.Composable
import com.tivimax.player.data.preferences.EpisodeRef
import com.tivimax.player.data.preferences.WatchProgress
import com.tivimax.player.ui.components.CategoryUiItem
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawEmptyState

/**
 * Filmler ve Dizilerin en üstündeki hazır gruplar. Sunucu kategorisi değildirler: içerikleri izleme geçmişinden,
 * favorilerden ve eklenme tarihinden gelir; sıraları bellidir, sıralama düğmesi onları değiştirmez.
 */
object CatalogGroups {
    const val RECENTS = "recents"
    const val FAVORITES = "favorites"
    const val NEWEST = "newest"

    /** "Son izlenenler" ve "Son eklenenler"de gösterilen en fazla kayıt. */
    const val MAX_ITEMS = 100

    /** Bu süreden kısa açılıp kapatılan film izlenmiş sayılmaz. */
    private const val MIN_WATCHED_MS = 10_000L

    fun isGroup(categoryId: String): Boolean =
        categoryId == RECENTS || categoryId == FAVORITES || categoryId == NEWEST

    fun nameOf(categoryId: String): String? = when (categoryId) {
        RECENTS -> "Son izlenenler"
        FAVORITES -> "Favoriler"
        NEWEST -> "Son eklenenler"
        else -> null
    }

    /**
     * Kategori listesinin başına konan satırlar; en üstte her zaman son izlenenler durur.
     * [hasAddedDates]: M3U listede eklenme tarihi yoktur, "Son eklenenler" rastgele içerik gösterirdi.
     */
    fun rows(favoriteCount: Int, hasAddedDates: Boolean = true): List<CategoryUiItem> = listOfNotNull(
        CategoryUiItem(RECENTS, "Son izlenenler", 0, Icons.Default.History, JawColors.Accent),
        CategoryUiItem(FAVORITES, "Favoriler", favoriteCount, Icons.Default.Bookmark, JawColors.Accent),
        CategoryUiItem(NEWEST, "Son eklenenler", 0, Icons.Default.FiberNew, JawColors.Accent).takeIf { hasAddedDates }
    )

    /** İzlenen içeriklerin kimlikleri, en son izlenen başta. Bölüm kayıtları da gelir; film tablosunda karşılıkları yoktur. */
    fun recentMovieIds(progress: Map<String, WatchProgress>): List<Int> =
        progress.values
            .filter { it.positionMs > MIN_WATCHED_MS || it.isWatched }
            .sortedByDescending { it.timestamp }
            .map { it.streamId }
            .distinct()

    /** Bölümü açılan dizilerin kimlikleri, en son açılan başta. */
    fun recentSeriesIds(refs: Map<String, EpisodeRef>): List<Int> =
        refs.values
            .sortedByDescending { it.savedAt }
            .map { it.seriesId }
            .filter { it != 0 }
            .distinct()

    /** Veritabanından karışık sırada gelen kayıtları [ids] sırasına koyar; karşılığı olmayan kimlik atlanır. */
    fun <T> inOrder(ids: List<Int>, rows: List<T>, idOf: (T) -> Int): List<T> {
        val byId = rows.associateBy(idOf)
        return ids.mapNotNull { byId[it] }
    }
}

/** Hazır grup boşken gösterilen açıklama. */
@Composable
internal fun CatalogGroupEmptyState(categoryId: String, isSeries: Boolean) {
    val item = if (isSeries) "dizi" else "film"
    when (categoryId) {
        CatalogGroups.RECENTS -> JawEmptyState(
            icon = Icons.Default.History,
            title = "Henüz $item izlemedin",
            message = "İzlediklerin burada, en son izlediğin başta durur."
        )
        CatalogGroups.FAVORITES -> JawEmptyState(
            icon = Icons.Default.Bookmark,
            title = "Henüz favori ${item}in yok",
            message = if (isSeries) "Dizi sayfasındaki yıldızla buraya ekleyebilirsin." else "Film sayfasındaki yıldızla buraya ekleyebilirsin."
        )
        else -> JawEmptyState(
            icon = Icons.Default.FiberNew,
            title = if (isSeries) "Bu listede dizi yok" else "Bu listede film yok"
        )
    }
}
