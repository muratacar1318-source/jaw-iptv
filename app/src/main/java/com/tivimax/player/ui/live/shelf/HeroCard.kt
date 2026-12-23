package com.tivimax.player.ui.live.shelf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.R
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.LocalLightMode
import com.tivimax.player.ui.player.components.LiveProgramNow
import com.tivimax.player.util.LocalIsTvDevice

/**
 * Raf düzeni sade öne çıkan kanal kartı.
 * Dekoratif rozet ve gereksiz çerçeveler olmadan temiz etkileşim sunar.
 */
@Composable
fun HeroCard(
    channel: LiveStream,
    epg: EpgProgram? = null,
    isFavorite: Boolean,
    onPlay: (LiveStream) -> Unit,
    onFavoriteToggle: (LiveStream) -> Unit,
    onLoadEpg: () -> Unit,
    modifier: Modifier = Modifier,
    nowEpochSec: Long = System.currentTimeMillis() / 1000L
) {
    val isTv = LocalIsTvDevice.current

    // Program bitince kart eski programda kalmasın (en çok 5 dakikada bir yeniden istenir)
    LaunchedEffect(channel.streamId, LiveProgramNow.reloadKey(epg, nowEpochSec)) {
        onLoadEpg()
    }

    val programTitle = remember(epg, channel.currentProgram) {
        epg?.getDecodedTitle()?.takeIf { it.isNotBlank() && it != "Canlı Yayın" && it != "Canlı yayın" }
            ?: channel.currentProgram?.takeIf { it.isNotBlank() }
    }

    val progress = remember(epg, channel.programProgress, nowEpochSec) {
        if (epg != null && epg.startTimestamp > 0 && epg.stopTimestamp > epg.startTimestamp) {
            when {
                nowEpochSec in epg.startTimestamp..epg.stopTimestamp ->
                    ((nowEpochSec - epg.startTimestamp).toFloat() / (epg.stopTimestamp - epg.startTimestamp).toFloat())
                        .coerceIn(0.05f, 0.98f)
                nowEpochSec > epg.stopTimestamp -> 1.0f
                else -> 0.0f
            }
        } else if (channel.programProgress > 0f) {
            channel.programProgress
        } else {
            null
        }
    }

    val timeText = remember(epg, channel.programStart, channel.programEnd, nowEpochSec) {
        val formattedTime = epg?.getFormattedTime()
            ?.takeIf { it.isNotBlank() && it != "Canlı Yayın" && it != "Canlı yayın" }
            ?: (if (!channel.programStart.isNullOrBlank() && !channel.programEnd.isNullOrBlank()) {
                "${channel.programStart} - ${channel.programEnd}"
            } else "")

        val remainingMinutes = if (epg?.stopTimestamp != null && epg.stopTimestamp > 0) {
            ((epg.stopTimestamp - nowEpochSec) / 60).coerceAtLeast(0)
        } else null

        when {
            formattedTime.isNotBlank() && remainingMinutes != null && remainingMinutes > 0 ->
                "$formattedTime · $remainingMinutes dk kaldı"
            formattedTime.isNotBlank() -> formattedTime
            else -> null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(204.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (!isTv) {
                        Modifier
                            .clip(JawShapes.Large)
                            .clickable { onPlay(channel) }
                    } else {
                        Modifier
                    }
                ),
            shape = JawShapes.Large,
            color = JawColors.SurfaceElevated
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (!channel.streamIcon.isNullOrBlank()) {
                    AsyncShimmerImage(
                        model = channel.streamIcon,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (LocalLightMode.current) Modifier else Modifier.blur(32.dp)),
                        placeholderIcon = Icons.Default.Tv
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.50f),
                                    Color.Black.copy(alpha = 0.78f),
                                    Color.Black.copy(alpha = 0.94f)
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Üst satır: Sadece sade Canlı göstergesi
                    Row(
                        modifier = Modifier
                            .clip(JawShapes.Small)
                            .background(JawColors.Live.copy(alpha = 0.90f))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(Color.White, CircleShape)
                        )
                        Text(
                            text = stringResource(R.string.live_shelf_live_badge),
                            color = Color.White,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Orta kısım: Logo + Kanal ve Program Bilgisi
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(JawShapes.Medium)
                                .background(JawColors.SurfaceAccent)
                                .padding(6.dp),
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

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = channel.name,
                                color = JawColors.TextPrimary,
                                fontSize = JawText.SectionTitle,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (programTitle != null) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = programTitle,
                                    color = JawColors.TextSecondary,
                                    fontSize = JawText.Secondary,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (timeText != null) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = timeText,
                                    color = JawColors.TextMuted,
                                    fontSize = JawText.Caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Alt kısım: İlerleme çubuğu + İzle butonu
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (progress != null) {
                            JawProgressBar(
                                progress = progress,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = JawShapes.Medium,
                                color = JawColors.Accent,
                                modifier = Modifier
                                    .height(38.dp)
                                    .then(
                                        if (isTv) {
                                            Modifier.dpadFocusable(
                                                focusedBorderColor = Color.White,
                                                shape = JawShapes.Medium,
                                                onClick = { onPlay(channel) }
                                            )
                                        } else {
                                            Modifier
                                        }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = JawColors.OnAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.live_shelf_watch),
                                        color = JawColors.OnAccent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = JawText.Secondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sağ Üst: Kardeş Favori Butonu
        var isFavFocused by remember { mutableStateOf(false) }
        // Dokunma alanı 48dp, görünen daire 36dp ve eski yerinde
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(JawSizes.MinTouch)
                .dpadFocusable(
                    shape = JawShapes.Pill,
                    drawFocusBorder = false,
                    onClick = { onFavoriteToggle(channel) },
                    onFocusStateChange = { isFavFocused = it }
                ),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = JawShapes.Pill,
                color = if (isFavFocused) JawColors.SurfaceVariant else JawColors.OverlayPill,
                border = if (isFavFocused) BorderStroke(2.dp, JawColors.FocusBorder) else null,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = if (isFavorite) "Favorilerden çıkar" else "Favorilere ekle",
                        tint = if (isFavorite) JawColors.Gold else JawColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
