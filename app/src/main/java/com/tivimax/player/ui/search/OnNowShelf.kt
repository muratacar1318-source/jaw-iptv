package com.tivimax.player.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.catalog.TvPosterShelf
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.main.ShelfSectionHeader
import com.tivimax.player.ui.vm.OnNowItem
import com.tivimax.player.ui.vm.ProgramTimeText

/** Rafın ana sayfa listesindeki kimliği; TV'de dönüşte odak bu kimlikle aynı rafa verilir. */
const val ON_NOW_SHELF_ID = "on_now"

private const val SHELF_TITLE = "Şimdi yayında"
private val TvCardWidth = 240.dp
private val PhoneCardWidth = 208.dp

/** Telefon ve tablet rafı. [items] boşsa çağıran rafı hiç koymaz. */
@Composable
fun OnNowShelf(
    items: List<OnNowItem>,
    nowMs: Long,
    onOpen: (OnNowItem) -> Unit,
    modifier: Modifier = Modifier,
    headerModifier: Modifier = Modifier.padding(start = JawSizes.ScreenEdge, end = 8.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = JawSizes.ScreenEdge)
) {
    Column(modifier = modifier) {
        ShelfSectionHeader(title = SHELF_TITLE, modifier = headerModifier)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxWidth()
        ) {
            items(items, key = { it.channel.streamId }) { item ->
                OnNowCard(item = item, nowMs = nowMs, width = PhoneCardWidth, onClick = { onOpen(item) })
            }
        }
    }
}

/** TV rafı. [restoreIndex]: dönüşte odağı alacak kartın sırası. */
@Composable
fun OnNowTvShelf(
    items: List<OnNowItem>,
    nowMs: Long,
    restoreIndex: Int?,
    onFocusRestored: () -> Unit,
    onFocus: (OnNowItem) -> Unit,
    onOpen: (OnNowItem) -> Unit
) {
    TvPosterShelf(
        title = SHELF_TITLE,
        count = null,
        items = items,
        itemKey = { _, item -> item.channel.streamId },
        posterWidth = TvCardWidth,
        onSeeAllClick = null,
        restoreIndex = restoreIndex,
        onFocusRestored = onFocusRestored
    ) { item ->
        OnNowCard(
            item = item,
            nowMs = nowMs,
            width = TvCardWidth,
            onFocusChange = { if (it) onFocus(item) },
            onClick = { onOpen(item) }
        )
    }
}

/** Program adı önde, kanal arkada: raf "ne izlesem" sorusuna cevap verir. */
@Composable
private fun OnNowCard(
    item: OnNowItem,
    nowMs: Long,
    width: Dp,
    onFocusChange: (Boolean) -> Unit = {},
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val program = item.program
    val timeRange = remember(program) { ProgramTimeText.range(program.startMs, program.endMs) }

    Column(
        modifier = Modifier
            .width(width)
            .clip(JawShapes.Medium)
            .background(if (isFocused) JawColors.SurfaceVariant else JawColors.SurfaceElevated)
            .then(if (isFocused) Modifier else Modifier.border(0.5.dp, JawColors.Border, JawShapes.Medium))
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = JawShapes.Medium,
                onClick = onClick,
                onFocusStateChange = {
                    isFocused = it
                    onFocusChange(it)
                }
            )
            .padding(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AsyncShimmerImage(
                model = item.channel.streamIcon,
                contentDescription = null,
                placeholderName = item.channel.name,
                contentScale = ContentScale.Fit,
                placeholderIcon = Icons.Default.Tv,
                modifier = Modifier
                    .size(width = 44.dp, height = 32.dp)
                    .clip(JawShapes.Small)
                    .background(JawColors.SurfaceAccent)
                    .padding(4.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.channel.name,
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = timeRange,
                    color = JawColors.TextMuted,
                    fontSize = JawText.Caption,
                    maxLines = 1
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        // Tek satırlık adda da iki satır yer tutulur: raftaki kartlar aynı boyda kalır
        Text(
            text = program.title,
            color = JawColors.TextPrimary,
            fontSize = JawText.Body,
            fontWeight = FontWeight.SemiBold,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(8.dp))
        JawProgressBar(progress = item.progressAt(nowMs), modifier = Modifier.fillMaxWidth().height(3.dp))
    }
}
