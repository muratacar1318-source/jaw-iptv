package com.tivimax.player.ui.tv.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText

/** Rehber, kanal listesi ve oynatıcı panellerinde bir kanalın görünen hâli. */
@Immutable
data class TvChannelUi(
    val id: Int,
    val number: Int,
    val name: String,
    val logo: String?,
    val isFavorite: Boolean = false,
    val hasArchive: Boolean = false
)

/** Şu an yayında olan (ya da imlecin üstünde durduğu) programın metinleri. */
@Immutable
data class TvProgramUi(
    val title: String,
    val timeText: String = "",
    val remainingText: String = "",
    val description: String = "",
    val progress: Float? = null
)

/** Yan menü ve seçenek satırı. */
@Immutable
data class TvMenuItemUi(
    val key: String,
    val label: String,
    val icon: ImageVector? = null,
    val isSelected: Boolean = false,
    val value: String = ""
)

internal val TabularNumbers = TextStyle(fontFeatureSettings = "tnum")

/**
 * Fare/hava kumandası için dokunma; Compose odağı almaz, böylece kumanda odağı tek yerde kalır.
 * Rehberde ekranda yüzden fazla hücre bunu kullanır; bu yüzden her hücrede ayrı composition açmaz.
 */
internal fun Modifier.tvTap(onLongTap: (() -> Unit)? = null, onTap: () -> Unit): Modifier =
    this then TvTapElement(onTap, onLongTap)

private data class TvTapElement(
    private val onTap: () -> Unit,
    private val onLongTap: (() -> Unit)?
) : ModifierNodeElement<TvTapNode>() {
    override fun create() = TvTapNode(onTap, onLongTap)

    override fun update(node: TvTapNode) {
        node.currentTap = onTap
        node.currentLongTap = onLongTap
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "tvTap"
    }
}

private class TvTapNode(
    var currentTap: () -> Unit,
    var currentLongTap: (() -> Unit)?
) : DelegatingNode() {
    init {
        delegate(
            SuspendingPointerInputModifierNode {
                detectTapGestures(
                    onTap = { currentTap() },
                    onLongPress = { currentLongTap?.invoke() }
                )
            }
        )
    }
}

@Composable
internal fun TvChannelLogo(logo: String?, name: String, width: Dp, height: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(width, height)
            .clip(JawShapes.Small)
            .background(JawColors.SurfaceVariant)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        AsyncShimmerImage(
            model = logo,
            contentDescription = name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
            placeholderIcon = Icons.Default.Tv
        )
    }
}

@Composable
internal fun TvThinProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = JawColors.OnAir,
    trackColor: Color = Color.White.copy(alpha = 0.18f)
) {
    Box(
        modifier = modifier
            .height(3.dp)
            .clip(JawShapes.Pill)
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(color)
        )
    }
}

/** Saat aralığı, ilerleme çubuğu ve kalan süre: rehberin üstünde ve oynatıcı bilgisinde aynı satır. */
@Composable
internal fun TvProgramTimeRow(program: TvProgramUi, modifier: Modifier = Modifier) {
    if (program.timeText.isBlank() && program.progress == null) return
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = program.timeText,
            color = JawColors.TextSecondary,
            fontSize = JawText.Body,
            maxLines = 1,
            style = TabularNumbers
        )
        program.progress?.let { TvThinProgress(it, Modifier.weight(1f, fill = false).width(160.dp)) }
        if (program.remainingText.isNotBlank()) {
            Text(
                text = program.remainingText,
                color = JawColors.TextSecondary,
                fontSize = JawText.Body,
                maxLines = 1,
                style = TabularNumbers
            )
        }
    }
}

/** Odaktaki satır kırık beyaz zemin ve koyu yazı; seçili ama odaksız satır gri zemin alır. */
@Composable
internal fun TvListRow(
    label: String,
    isFocused: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    icon: ImageVector? = null,
    trailing: String = "",
    showCheck: Boolean = false,
    indent: Dp = 0.dp,
    onLongTap: (() -> Unit)? = null
) {
    val content = if (isFocused) JawColors.OnAccent else JawColors.TextPrimary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(JawShapes.Pill)
            .background(
                when {
                    isFocused -> JawColors.Accent
                    isSelected -> JawColors.SurfaceAccent
                    else -> Color.Transparent
                }
            )
            .semantics { selected = isFocused }
            .tvTap(onLongTap = onLongTap, onTap = onTap)
            .padding(start = 14.dp + indent, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isFocused) JawColors.OnAccent else JawColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = label,
            color = content,
            fontSize = JawText.BodyProminent,
            fontWeight = if (isFocused || isSelected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing.isNotBlank()) {
            Text(
                text = trailing,
                color = if (isFocused) JawColors.OnAccent.copy(alpha = 0.7f) else JawColors.TextMuted,
                fontSize = JawText.Secondary,
                maxLines = 1,
                style = TabularNumbers
            )
        }
        if (showCheck) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Seçili",
                tint = content,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Sağdan açılan dikey menü (kanal, grup ve oynatıcı seçenekleri). */
@Composable
fun TvSideMenu(
    title: String,
    items: List<TvMenuItemUi>,
    focusedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = ""
) {
    val listState = rememberLazyListState()
    KeepRowVisible(listState, focusedIndex)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(320.dp)
            .background(JawColors.BackgroundElevated)
            .padding(horizontal = 12.dp, vertical = 20.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp)) {
            Text(
                text = title,
                color = JawColors.TextPrimary,
                fontSize = JawText.SectionTitle,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
                TvListRow(
                    label = item.label,
                    icon = item.icon,
                    isFocused = index == focusedIndex,
                    trailing = item.value,
                    showCheck = item.isSelected,
                    onTap = { onSelect(index) }
                )
            }
        }
    }
}

/** Odaktaki satır görünür alanın dışına çıkınca listeyi, bir satır pay bırakarak hemen kaydırır. */
@Composable
internal fun KeepRowVisible(listState: LazyListState, index: Int, itemCount: Int = Int.MAX_VALUE) {
    LaunchedEffect(listState, index, itemCount) {
        if (index < 0 || itemCount == 0) return@LaunchedEffect
        val info = listState.layoutInfo
        val full = info.visibleItemsInfo.filter {
            it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset
        }
        if (full.isEmpty()) {
            listState.scrollToItem((index - 2).coerceAtLeast(0))
            return@LaunchedEffect
        }
        val first = full.first().index
        val last = full.last().index
        when {
            index < first + 1 -> listState.scrollToItem((index - 1).coerceAtLeast(0))
            index > last - 1 -> listState.scrollToItem((index - full.size + 2).coerceAtLeast(0))
        }
    }
}
