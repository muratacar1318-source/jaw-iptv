package com.tivimax.player.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.vm.OnNowItem
import com.tivimax.player.ui.vm.ProgramResult
import com.tivimax.player.ui.vm.ProgramTimeText

/** Bu programa hatırlatma kurulmuş kanal; anahtar biçimi `ProgramReminder.key` ile aynıdır (saniyeye yuvarlı). */
internal fun ProgramResult.remindedChannel(reminderKeys: Set<String>): LiveStream? {
    val startMs = program.startMs / 1000L * 1000L
    return channels.firstOrNull { "${it.streamId}:$startMs" in reminderKeys }
}

/** Program arama sonucu: yayındaysa kanalı açar, ilerideyse hatırlatma kurar ya da kaldırır. */
@Composable
internal fun ProgramResultRow(
    result: ProgramResult,
    nowMs: Long,
    hasReminder: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val program = result.program
    val channel = result.channel
    val isOnNow = program.startMs <= nowMs
    val timeLabel = remember(program, nowMs) { ProgramTimeText.label(program.startMs, program.endMs, nowMs) }

    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            shape = JawShapes.Small,
            color = if (isFocused) JawColors.SurfaceElevated else Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .dpadFocusable(
                    shape = JawShapes.Small,
                    focusedBorderColor = JawColors.FocusBorder,
                    onClick = onClick,
                    onFocusStateChange = { isFocused = it }
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 64.dp)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(JawShapes.Small)
                        .background(JawColors.SurfaceVariant)
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncShimmerImage(
                        model = channel.streamIcon,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        placeholderIcon = Icons.Default.Tv,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = program.title,
                        color = JawColors.TextPrimary,
                        fontSize = JawText.Body,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = timeLabel,
                            color = if (isOnNow) JawColors.Accent else JawColors.TextPrimary,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = channel.name,
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    val description = program.description?.trim().orEmpty()
                    if (description.isNotEmpty()) {
                        Text(
                            text = description,
                            color = JawColors.TextMuted,
                            fontSize = JawText.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isOnNow) {
                        JawProgressBar(
                            progress = OnNowItem(channel, program).progressAt(nowMs),
                            modifier = Modifier.padding(top = 3.dp).fillMaxWidth().height(3.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Icon(
                    imageVector = when {
                        isOnNow -> Icons.Default.PlayArrow
                        hasReminder -> Icons.Default.NotificationsActive
                        else -> Icons.Default.NotificationsNone
                    },
                    contentDescription = when {
                        isOnNow -> "Kanalı aç"
                        hasReminder -> "Hatırlatma kurulu, kaldır"
                        else -> "Başlayınca haber ver"
                    },
                    tint = if (isFocused || (hasReminder && !isOnNow)) JawColors.Accent else JawColors.TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 66.dp, end = 16.dp),
                color = JawColors.Hairline,
                thickness = 0.5.dp
            )
        }
    }
}
