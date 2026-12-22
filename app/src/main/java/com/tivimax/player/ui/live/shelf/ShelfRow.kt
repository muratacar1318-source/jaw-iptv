package com.tivimax.player.ui.live.shelf

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tivimax.player.R
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText

/**
 * Tek bir yatay raf bileşeni (Shelf Row).
 * Başlık, kanal sayısı, "Tümünü Gör >" butonu ve en fazla 30 kanallık LazyRow içerir.
 */
@Composable
fun ShelfRow(
    title: String,
    channels: List<LiveStream>,
    epgSummaryMap: Map<Int, EpgProgram>,
    favoriteIds: Set<String>,
    currentPlayingId: Int?,
    onChannelClick: (LiveStream) -> Unit,
    onFavoriteToggle: (LiveStream) -> Unit,
    onLoadEpg: (Int) -> Unit,
    onSeeAllClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onHideChannel: ((LiveStream) -> Unit)? = null,
    nowEpochSec: Long = System.currentTimeMillis() / 1000L
) {
    if (channels.isEmpty()) return

    val displayedChannels = remember(channels) { channels.take(30) }
    val rowState = rememberLazyListState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    ) {
        // Başlık ve "Tümünü Gör" Satırı
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = JawSizes.MinTouch)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Sol: Kategori Adı ve Kanal Sayısı
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = "(${channels.size})",
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.Medium
                )
            }

            // Sağ: Tümünü Gör Butonu (Tek odak ve tıklama hedefi)
            if (onSeeAllClick != null && channels.size > 1) {
                Row(
                    modifier = Modifier
                        .heightIn(min = JawSizes.MinTouch)
                        .clip(JawShapes.Small)
                        .dpadFocusable(
                            focusedBorderColor = JawColors.FocusBorder,
                            shape = JawShapes.Small,
                            scale = 1.03f,
                            onClick = onSeeAllClick
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.live_shelf_see_all),
                        color = JawColors.Accent,
                        fontSize = JawText.Caption,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                        contentDescription = "Tümünü gör",
                        tint = JawColors.Accent,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }

        // Yatay Kart Listesi (LazyRow)
        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = displayedChannels,
                key = { index, ch -> "shelf_row_${title}_${ch.streamId}_${ch.categoryId}_$index" }
            ) { _, channel ->
                val isFav = favoriteIds.contains(channel.streamId.toString())
                val isPlaying = currentPlayingId == channel.streamId

                ShelfChannelCard(
                    channel = channel,
                    epg = epgSummaryMap[channel.streamId],
                    isFavorite = isFav,
                    isPlaying = isPlaying,
                    onChannelClick = { onChannelClick(channel) },
                    onFavoriteToggle = { onFavoriteToggle(channel) },
                    onLoadEpg = { onLoadEpg(channel.streamId) },
                    onHideChannel = if (onHideChannel != null) { { onHideChannel(channel) } } else null,
                    nowEpochSec = nowEpochSec
                )
            }
        }
    }
}
