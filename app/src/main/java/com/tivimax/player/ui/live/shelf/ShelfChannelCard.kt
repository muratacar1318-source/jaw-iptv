package com.tivimax.player.ui.live.shelf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.player.components.LiveProgramNow
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

/**
 * 16:9 Yatay Raf Kanal Kartı (~165x98dp).
 * Çift odak ve iç içe tıklama çakışması yoktur.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShelfChannelCard(
    channel: LiveStream,
    epg: EpgProgram? = null,
    isFavorite: Boolean,
    isPlaying: Boolean,
    onChannelClick: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onLoadEpg: () -> Unit,
    modifier: Modifier = Modifier,
    onHideChannel: (() -> Unit)? = null,
    nowEpochSec: Long = System.currentTimeMillis() / 1000L
) {
    val isTv = LocalIsTvDevice.current
    var showContextMenu by remember { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }

    // Program bitince kart eski programda kalmasın (en çok 5 dakikada bir yeniden istenir)
    LaunchedEffect(channel.streamId, LiveProgramNow.reloadKey(epg, nowEpochSec)) {
        delay(200L)
        onLoadEpg()
    }

    val programTitle = remember(epg, channel.currentProgram) {
        val raw = epg?.getDecodedTitle() ?: channel.currentProgram
        raw?.takeIf { it.isNotBlank() && it != "Canlı Yayın" && it != "Canlı yayın" }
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

    Box(
        modifier = modifier
            .width(168.dp)
            .height(98.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isTv) {
                        Modifier.dpadFocusable(
                            focusedBorderColor = JawColors.FocusBorder,
                            shape = JawShapes.Medium,
                            scale = 1.05f,
                            onClick = onChannelClick,
                            onFocusStateChange = { isFocused = it }
                        )
                    } else {
                        Modifier
                            .clip(JawShapes.Medium)
                            .combinedClickable(
                                onClick = onChannelClick,
                                onLongClick = { showContextMenu = true }
                            )
                    }
                ),
            shape = JawShapes.Medium,
            color = when {
                isFocused -> JawColors.SurfaceVariant
                isPlaying -> JawColors.Accent.copy(alpha = 0.14f)
                else -> JawColors.SurfaceElevated
            },
            border = when {
                isFocused -> null
                isPlaying -> BorderStroke(1.5.dp, JawColors.Accent.copy(alpha = 0.8f))
                else -> BorderStroke(0.5.dp, JawColors.Border)
            }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Kare logo kutusu
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 34.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(JawShapes.Small)
                            .background(JawColors.SurfaceAccent)
                            .padding(5.dp),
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
                }

                // Alt Kısım Karartma Gradyanı
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.82f),
                                    Color.Black.copy(alpha = 0.96f)
                                )
                            )
                        )
                )

                // Sol Üst: Sadece oynatılıyorken canlı göstergesi
                if (isPlaying) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clip(JawShapes.Small)
                            .background(JawColors.OverlayPill)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .background(JawColors.Live, CircleShape)
                        )
                        Text(
                            text = stringResource(R.string.live_shelf_playing),
                            color = JawColors.Accent,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // TV'de salt favori göstergesi
                if (isTv && isFavorite) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = JawColors.Gold,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                            .size(14.dp)
                    )
                }

                // Alt Kısım Metinleri
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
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
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // En Altta İnce 2dp İlerleme Çubuğu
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

        // Mobilde dış Box içinde kardeş favori butonu (iç içe tıklama yok)
        if (!isTv) {
            IconButton(
                onClick = onFavoriteToggle,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .padding(4.dp)
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "Favori",
                    tint = if (isFavorite) JawColors.Gold else JawColors.TextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Uzun Basma Hızlı Menüsü
        DropdownMenu(
            expanded = showContextMenu,
            onDismissRequest = { showContextMenu = false },
            modifier = Modifier.background(JawColors.SurfaceElevated)
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (isFavorite) "Favorilerden çıkar" else "Favorilere ekle",
                        color = JawColors.TextPrimary,
                        fontSize = JawText.Secondary
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.StarBorder else Icons.Default.Star,
                        contentDescription = null,
                        tint = if (isFavorite) JawColors.TextSecondary else JawColors.Gold
                    )
                },
                onClick = {
                    showContextMenu = false
                    onFavoriteToggle()
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = "Tam ekran oynat",
                        color = JawColors.TextPrimary,
                        fontSize = JawText.Secondary
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = JawColors.Accent
                    )
                },
                onClick = {
                    showContextMenu = false
                    onChannelClick()
                }
            )
            if (onHideChannel != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Kanalı gizle",
                            color = JawColors.Danger,
                            fontSize = JawText.Secondary
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = null,
                            tint = JawColors.Danger
                        )
                    },
                    onClick = {
                        showContextMenu = false
                        onHideChannel()
                    }
                )
            }
        }
    }
}
