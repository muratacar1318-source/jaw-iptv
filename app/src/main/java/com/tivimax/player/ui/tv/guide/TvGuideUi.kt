package com.tivimax.player.ui.tv.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText

/** Grup sütunundaki satır; [isHeader] olanlar bölüm başlığıdır ve odak almaz. */
@Immutable
data class TvGroupUi(
    val id: String,
    val name: String,
    val count: Int = 0,
    val icon: ImageVector? = null,
    val isIndented: Boolean = false
)

internal val GuideRowHeight = 50.dp
private val ChannelColumnWidth = 320.dp
private val GuideHeaderHeight = 30.dp

/** Grup listesi: üstte Favoriler ve Son izlenenler, altında oynatma listesinin adı ve grupları. */
@Composable
fun TvGroupsPanel(
    groups: List<TvGroupUi>,
    playlistName: String,
    playlistStartIndex: Int,
    focusedIndex: Int,
    selectedIndex: Int,
    onTap: (Int) -> Unit,
    onLongTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    KeepRowVisible(listState, focusedIndex, groups.size)
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxHeight()
            .width(250.dp)
            .background(JawColors.BackgroundElevated)
            .padding(horizontal = 10.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        itemsIndexed(groups, key = { _, group -> group.id }) { index, group ->
            Column {
                if (index == playlistStartIndex && playlistName.isNotBlank()) {
                    Text(
                        text = playlistName,
                        color = JawColors.TextMuted,
                        fontSize = JawText.Secondary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp)
                    )
                }
                TvListRow(
                    label = group.name,
                    icon = group.icon,
                    isFocused = index == focusedIndex,
                    isSelected = index == selectedIndex,
                    trailing = if (group.count > 0) group.count.toString() else "",
                    onTap = { onTap(index) },
                    onLongTap = { onLongTap(index) }
                )
            }
        }
    }
}

/** Rehberin üst bölümü: solda küçük yayın, sağda imlecin üstündeki programın bilgisi. */
@Composable
fun TvGuideHeader(
    program: TvProgramUi?,
    channelName: String,
    preview: @Composable BoxScope.() -> Unit,
    onPreviewTap: () -> Unit,
    modifier: Modifier = Modifier,
    isPreviewTransparent: Boolean = false
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(16f / 9f, matchHeightConstraintsFirst = true)
                .clip(JawShapes.Medium)
                .then(if (isPreviewTransparent) Modifier else Modifier.background(Color.Black))
                .tvTap(onTap = onPreviewTap),
            content = preview
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(top = 6.dp, end = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = program?.title.orEmpty(),
                color = JawColors.TextPrimary,
                fontSize = JawText.ScreenTitle,
                lineHeight = 27.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (program != null) TvProgramTimeRow(program)
            if (channelName.isNotBlank()) {
                Text(
                    text = channelName,
                    color = JawColors.TextMuted,
                    fontSize = JawText.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!program?.description.isNullOrBlank()) {
                Text(
                    text = program?.description.orEmpty(),
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Body,
                    lineHeight = 19.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Kanal satırları ve zaman çizelgesi. Bütün genişlikler görünen iki saatlik pencereye oranlıdır. */
@Composable
fun TvGuideGrid(
    channels: List<TvChannelUi>,
    playingChannelId: Int?,
    cursor: GuideCursor,
    isFocused: Boolean,
    nowSec: Long,
    dateText: String,
    slotLabels: List<String>,
    blocksFor: @Composable (row: Int, channel: TvChannelUi) -> List<GuideBlock>,
    listState: LazyListState,
    onTapProgram: (row: Int, block: GuideBlock) -> Unit,
    onLongTapChannel: (row: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    KeepRowVisible(listState, cursor.row, channels.size)
    // Satırlara hep aynı işlev verilir; imleç gezerken yalnız odağı değişen iki satır yeniden çizilir
    val currentTapProgram by rememberUpdatedState(onTapProgram)
    val currentLongTapChannel by rememberUpdatedState(onLongTapChannel)
    val tapProgram = remember { { row: Int, block: GuideBlock -> currentTapProgram(row, block) } }
    val longTapChannel = remember { { row: Int -> currentLongTapChannel(row) } }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val timelineWidth = maxWidth - ChannelColumnWidth
        val dpPerSec = timelineWidth.value / GuideTimeline.WINDOW_SEC
        val nowOffset = ((nowSec - cursor.windowStartSec) * dpPerSec).dp
        val isNowVisible = nowSec in cursor.windowStartSec until cursor.windowStartSec + GuideTimeline.WINDOW_SEC

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(GuideHeaderHeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dateText,
                    color = JawColors.OnAir,
                    fontSize = JawText.Body,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    style = TabularNumbers,
                    modifier = Modifier
                        .width(ChannelColumnWidth)
                        .padding(start = 14.dp)
                )
                slotLabels.forEach { label ->
                    Text(
                        text = label,
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Body,
                        maxLines = 1,
                        style = TabularNumbers,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(channels, key = { index, channel -> "${channel.id}_$index" }) { row, channel ->
                    val isRowFocused = row == cursor.row
                    GuideRow(
                        row = row,
                        channel = channel,
                        blocks = blocksFor(row, channel),
                        isPlaying = channel.id == playingChannelId,
                        isRowFocused = isRowFocused,
                        isGridFocused = isRowFocused && isFocused,
                        anchorSec = if (isRowFocused) cursor.anchorSec else 0L,
                        windowStartSec = cursor.windowStartSec,
                        nowSec = nowSec,
                        timelineWidth = timelineWidth,
                        dpPerSec = dpPerSec,
                        onTapProgram = tapProgram,
                        onLongTapChannel = longTapChannel
                    )
                }
            }
        }

        if (isNowVisible && channels.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .offset(x = ChannelColumnWidth + nowOffset - 1.dp, y = GuideHeaderHeight - 2.dp)
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(JawColors.OnAir)
            )
            Box(
                modifier = Modifier
                    .offset(x = ChannelColumnWidth + nowOffset - 4.dp, y = GuideHeaderHeight - 6.dp)
                    .size(8.dp)
                    .clip(JawShapes.Pill)
                    .background(JawColors.OnAir)
            )
        }
    }
}

/** Tek kanal satırı. İmleç bilgisi yalnız odaktaki satıra verilir; öteki satırlar tuşlarda yeniden çizilmez. */
@Composable
private fun GuideRow(
    row: Int,
    channel: TvChannelUi,
    blocks: List<GuideBlock>,
    isPlaying: Boolean,
    isRowFocused: Boolean,
    isGridFocused: Boolean,
    anchorSec: Long,
    windowStartSec: Long,
    nowSec: Long,
    timelineWidth: Dp,
    dpPerSec: Float,
    onTapProgram: (row: Int, block: GuideBlock) -> Unit,
    onLongTapChannel: (row: Int) -> Unit
) {
    val windowEnd = windowStartSec + GuideTimeline.WINDOW_SEC
    val focusedBlock = if (isRowFocused) GuideTimeline.blockAt(blocks, anchorSec) else null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(GuideRowHeight)
            .background(if (isRowFocused) JawColors.Surface else Color.Transparent),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GuideChannelCell(
            channel = channel,
            isPlaying = isPlaying,
            isRowFocused = isRowFocused,
            onLongTap = { onLongTapChannel(row) }
        )
        Box(
            modifier = Modifier
                .width(timelineWidth)
                .fillMaxHeight()
                .clipToBounds()
        ) {
            blocks.forEach { block ->
                if (block.endSec <= windowStartSec || block.startSec >= windowEnd) return@forEach
                val start = maxOf(block.startSec, windowStartSec)
                val end = minOf(block.endSec, windowEnd)
                key(block.startSec) {
                    GuideProgramCell(
                        block = block,
                        width = ((end - start) * dpPerSec).dp,
                        pastFraction = pastFraction(block, start, end, nowSec),
                        isFocused = isGridFocused && block === focusedBlock,
                        isMarked = !isGridFocused && block === focusedBlock,
                        onTap = { onTapProgram(row, block) },
                        modifier = Modifier.offset(x = ((start - windowStartSec) * dpPerSec).dp)
                    )
                }
            }
        }
    }
}

private fun pastFraction(block: GuideBlock, visibleStart: Long, visibleEnd: Long, nowSec: Long): Float {
    if (block.program == null || !block.contains(nowSec) || visibleEnd <= visibleStart) return 0f
    return ((nowSec - visibleStart).toFloat() / (visibleEnd - visibleStart)).coerceIn(0f, 1f)
}

@Composable
private fun GuideChannelCell(
    channel: TvChannelUi,
    isPlaying: Boolean,
    isRowFocused: Boolean,
    onLongTap: () -> Unit
) {
    val nameColor = when {
        isPlaying -> JawColors.OnAir
        isRowFocused -> JawColors.TextPrimary
        else -> JawColors.TextPrimary.copy(alpha = 0.86f)
    }
    Row(
        modifier = Modifier
            .width(ChannelColumnWidth)
            .fillMaxHeight()
            .tvTap(onLongTap = onLongTap, onTap = onLongTap)
            .padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = if (channel.number > 0) channel.number.toString() else "",
            color = if (isPlaying) JawColors.OnAir else JawColors.TextMuted,
            fontSize = JawText.Secondary,
            maxLines = 1,
            style = TabularNumbers,
            modifier = Modifier.width(30.dp)
        )
        TvChannelLogo(channel.logo, channel.name, width = 48.dp, height = 36.dp)
        Text(
            text = channel.name,
            color = nameColor,
            fontSize = JawText.Body,
            fontWeight = if (isPlaying || isRowFocused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        when {
            isPlaying -> Icon(Icons.Default.PlayArrow, "Oynuyor", tint = JawColors.OnAir, modifier = Modifier.size(16.dp))
            channel.isFavorite -> Icon(Icons.Default.Star, "Favori", tint = JawColors.Gold, modifier = Modifier.size(13.dp))
            channel.hasArchive -> Icon(Icons.Default.History, "Arşivi var", tint = JawColors.TextMuted, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun GuideProgramCell(
    block: GuideBlock,
    width: Dp,
    pastFraction: Float,
    isFocused: Boolean,
    isMarked: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val program = block.program
    Box(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .padding(end = 3.dp, top = 2.dp, bottom = 2.dp)
            .clip(JawShapes.Small)
            .background(
                when {
                    isFocused -> JawColors.Accent
                    program == null -> JawColors.Surface.copy(alpha = 0.6f)
                    else -> JawColors.SurfaceElevated
                }
            )
            .then(if (isMarked) Modifier.border(1.dp, JawColors.TextMuted, JawShapes.Small) else Modifier)
            .tvTap(onTap = onTap)
    ) {
        if (pastFraction > 0f && !isFocused) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(pastFraction)
                    .background(JawColors.OnAir.copy(alpha = 0.20f))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (width < 40.dp) 4.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val tint = when {
                isFocused -> JawColors.OnAccent
                program == null -> JawColors.TextMuted
                else -> JawColors.TextPrimary
            }
            if (width >= 26.dp) {
                Text(
                    text = program?.title ?: "Program bilgisi yok",
                    color = tint,
                    fontSize = JawText.Body,
                    fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            if (width >= 70.dp && program?.hasReminder == true) {
                Icon(Icons.Default.NotificationsActive, "Hatırlatma var", tint = tint, modifier = Modifier.size(14.dp))
            }
            if (width >= 70.dp && program?.hasArchive == true) {
                Icon(Icons.Default.History, "Arşivden izlenebilir", tint = tint, modifier = Modifier.size(14.dp))
            }
        }
    }
}
