package com.tivimax.player.ui.series

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.ui.catalog.TvPosterShelf
import com.tivimax.player.ui.components.MediaPosterCard
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.main.ShelfSectionHeader
import com.tivimax.player.ui.vm.NewEpisodeInfo

/** Raf kimliği; dönüşte odak aynı rafa verilir. */
const val SHELF_NEW_EPISODES = "new_episodes"

private const val SHELF_TITLE = "Yeni bölümler"

/** Telefon ve tablet ana sayfası rafı. */
@Composable
fun NewEpisodesShelf(
    items: List<NewEpisodeInfo>,
    favoriteIds: Set<String>,
    onFocus: (SeriesStream) -> Unit,
    onOpen: (SeriesStream) -> Unit,
    posterWidth: Dp = 132.dp
) {
    val edge = JawSizes.ScreenEdge
    Column {
        ShelfSectionHeader(
            title = SHELF_TITLE,
            count = items.size,
            modifier = Modifier.padding(start = edge, end = edge - 8.dp)
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = edge),
            modifier = Modifier.fillMaxWidth().focusRestorer()
        ) {
            items(items, key = { it.series.seriesId }) { item ->
                Box(modifier = Modifier.width(posterWidth)) { NewEpisodeCard(item, favoriteIds, onFocus, onOpen) }
            }
        }
    }
}

/** TV ana sayfası rafı. */
@Composable
fun NewEpisodesShelfTv(
    items: List<NewEpisodeInfo>,
    favoriteIds: Set<String>,
    restoreIndex: Int?,
    onFocusRestored: () -> Unit,
    onFocus: (SeriesStream) -> Unit,
    onOpen: (SeriesStream) -> Unit,
    posterWidth: Dp = 120.dp
) {
    TvPosterShelf(
        title = SHELF_TITLE,
        count = items.size,
        items = items,
        itemKey = { _, item -> item.series.seriesId },
        posterWidth = posterWidth,
        onSeeAllClick = null,
        // Açılan dizi raftan düşmüş olabilir; başlık odak almadığı için ilk karta dönülür
        restoreIndex = restoreIndex?.coerceAtLeast(0),
        onFocusRestored = onFocusRestored
    ) { item ->
        NewEpisodeCard(item, favoriteIds, onFocus, onOpen)
    }
}

@Composable
private fun NewEpisodeCard(
    item: NewEpisodeInfo,
    favoriteIds: Set<String>,
    onFocus: (SeriesStream) -> Unit,
    onOpen: (SeriesStream) -> Unit
) {
    MediaPosterCard(
        imageUrl = item.series.cover,
        title = item.series.name,
        subtitle = item.episodeLabel,
        isFavorite = item.series.seriesId.toString() in favoriteIds,
        badge = item.countLabel,
        onFocusChange = { focused -> if (focused) onFocus(item.series) },
        onClick = { onOpen(item.series) }
    )
}
