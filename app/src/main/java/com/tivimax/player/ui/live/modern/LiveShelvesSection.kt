package com.tivimax.player.ui.live.modern

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText

/**
 * Sade "Son İzlenenler" ve "Favori Kanallar" üst yatay rafları.
 * Sadece "Tümü" kategorisi seçiliyken ve arama yapılmıyorken gösterilir.
 */
@Composable
fun LiveShelvesSection(
    recentChannels: List<LiveStream>,
    favoriteChannels: List<LiveStream>,
    epgSummaryMap: Map<Int, EpgProgram>,
    currentPlayingId: Int?,
    onChannelClick: (LiveStream) -> Unit,
    modifier: Modifier = Modifier
) {
    if (recentChannels.isEmpty() && favoriteChannels.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (recentChannels.isNotEmpty()) {
            ShelfBlock(
                title = "Son İzlenenler",
                channels = recentChannels,
                epgSummaryMap = epgSummaryMap,
                currentPlayingId = currentPlayingId,
                onChannelClick = onChannelClick
            )
        }

        if (favoriteChannels.isNotEmpty()) {
            ShelfBlock(
                title = "Favori Kanallar",
                channels = favoriteChannels,
                epgSummaryMap = epgSummaryMap,
                currentPlayingId = currentPlayingId,
                onChannelClick = onChannelClick
            )
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = JawColors.Hairline,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun ShelfBlock(
    title: String,
    channels: List<LiveStream>,
    epgSummaryMap: Map<Int, EpgProgram>,
    currentPlayingId: Int?,
    onChannelClick: (LiveStream) -> Unit
) {
    val limitedChannels = remember(channels) { channels.take(20) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                color = JawColors.TextPrimary,
                fontSize = JawText.BodyProminent,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = channels.size.toString(),
                color = JawColors.TextMuted,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = limitedChannels,
                key = { index, ch -> "shelf_${title}_${ch.streamId}_${ch.categoryId}_$index" }
            ) { _, channel ->
                val isPlaying = currentPlayingId == channel.streamId
                val epg = epgSummaryMap[channel.streamId]
                val programTitle = epg?.getDecodedTitle()?.takeIf { it.isNotBlank() && it != "Canlı Yayın" && it != "Canlı yayın" }
                    ?: channel.currentProgram?.takeIf { it.isNotBlank() }
                val progress = epg?.getProgressFraction() ?: (if (channel.programProgress > 0f) channel.programProgress else null)
                var isFocused by remember { mutableStateOf(false) }

                Card(
                    shape = JawShapes.Medium,
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            isFocused -> JawColors.SurfaceVariant
                            isPlaying -> JawColors.Accent.copy(alpha = 0.14f)
                            else -> JawColors.SurfaceElevated
                        }
                    ),
                    border = when {
                        isFocused -> null
                        isPlaying -> BorderStroke(1.dp, JawColors.Accent.copy(alpha = 0.7f))
                        else -> BorderStroke(0.5.dp, JawColors.Border)
                    },
                    modifier = Modifier
                        .width(146.dp)
                        .height(82.dp)
                        .dpadFocusable(
                            focusedBorderColor = JawColors.FocusBorder,
                            shape = JawShapes.Medium,
                            onClick = { onChannelClick(channel) },
                            onFocusStateChange = { isFocused = it }
                        )
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(JawShapes.Small)
                                        .background(JawColors.SurfaceAccent)
                                        .padding(4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncShimmerImage(
                                        model = channel.streamIcon,
                                        contentDescription = channel.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                        placeholderIcon = Icons.Default.Tv
                                    )
                                }

                                if (isPlaying) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(JawColors.Live, CircleShape)
                                    )
                                }
                            }

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = channel.name,
                                    color = if (isPlaying) JawColors.Accent else JawColors.TextPrimary,
                                    fontSize = JawText.Caption,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (programTitle != null) {
                                    Text(
                                        text = programTitle,
                                        color = JawColors.TextMuted,
                                        fontSize = JawText.Caption,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (progress != null) {
                            JawProgressBar(
                                progress = { progress },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(2.dp),
                                color = JawColors.Accent,
                                trackColor = JawColors.SurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
