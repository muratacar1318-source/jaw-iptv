package com.tivimax.player.ui.catalog

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.vm.ShelfTarget
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText

/** TV'de raf satırlarının yatay kaydırması için asıl (varsayılan) kaydırma davranışı. */
@OptIn(ExperimentalFoundationApi::class)
private val LocalRowBringIntoViewSpec = staticCompositionLocalOf<BringIntoViewSpec?> { null }

/** TV raflarında satır başına en fazla afiş (kategorinin tamamı başlığa basınca açılır). */
const val TV_SHELF_MAX_ITEMS = 16

/**
 * TV raf listesi için sabitlenmiş dikey kaydırma: odaklanan raf her zaman ekranın üstüne
 * ([topOffset] kadar aşağıya) oturur, alttaki raflar görünür kalır. Ek animasyon veya
 * coroutine yoktur; yalnız Compose'un kendi odak kaydırmasının hedefi değişir.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvPinnedShelfScroll(
    enabled: Boolean,
    topOffset: Dp = 44.dp,
    content: @Composable () -> Unit
) {
    if (!enabled) {
        content()
        return
    }
    val defaultSpec = LocalBringIntoViewSpec.current
    val topPx = with(LocalDensity.current) { topOffset.toPx() }
    val pinnedSpec = remember(topPx) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                offset - topPx
        }
    }
    CompositionLocalProvider(
        LocalBringIntoViewSpec provides pinnedSpec,
        LocalRowBringIntoViewSpec provides defaultSpec,
        content = content
    )
}

/**
 * TV ana sayfası: odak vitrindeyken liste en üstte durur. Varsayılan davranış düğmeyi ekranın üst
 * bölümüne çeker ve vitrinin üstünü keser; öteki satırlarda varsayılan davranış sürer.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvHeroTopScroll(
    enabled: Boolean,
    listState: LazyListState,
    isHeroFocused: () -> Boolean,
    content: @Composable () -> Unit
) {
    if (!enabled) {
        content()
        return
    }
    val defaultSpec = LocalBringIntoViewSpec.current
    val spec = remember(defaultSpec, listState) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                if (isHeroFocused() && listState.firstVisibleItemIndex == 0) {
                    -listState.firstVisibleItemScrollOffset.toFloat()
                } else {
                    defaultSpec.calculateScrollDistance(offset, size, containerSize)
                }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** TV içerik alanının sağ boşluğu (HomeScreen). */
val TvContentEndPadding = 24.dp

/** TV rafını sağdaki boşluğun üstünden ekran kenarına uzatır; son afiş boşlukta dik kesilmez. */
fun Modifier.tvBleedEnd(): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth + TvContentEndPadding.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(0, 0) }
}

/** TV rafının ekran kenarına uzaklığı; afişler kenardan kenara kayar, kenarda kesik durmaz. */
private val TvShelfEdge = 24.dp

/**
 * Netflix benzeri TV rafı: başlık bir düğmedir (kategori adı + sayı + "Tümü ›" yazısı); basınca
 * kategorinin bütün içeriği açılır. Altında tek satır afiş.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> TvPosterShelf(
    title: String,
    count: Int?,
    items: List<T>,
    itemKey: (Int, T) -> Any,
    posterWidth: Dp,
    onSeeAllClick: (() -> Unit)?,
    restoreIndex: Int? = null,
    onFocusRestored: () -> Unit = {},
    itemContent: @Composable (T) -> Unit
) {
    val restoreRequester = remember { FocusRequester() }
    LaunchedEffect(restoreIndex) {
        if (restoreIndex == null) return@LaunchedEffect
        repeat(20) {
            withFrameNanos { }
            if (restoreRequester.requestFocusSafely()) {
                onFocusRestored()
                return@LaunchedEffect
            }
        }
        onFocusRestored()
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        var headerFocused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .padding(horizontal = TvShelfEdge - 2.dp)
                .clip(JawShapes.Small)
                .then(
                    if (onSeeAllClick != null) {
                        Modifier
                            .background(if (headerFocused) JawColors.Accent.copy(alpha = 0.16f) else Color.Transparent)
                            .then(
                                if (restoreIndex == ShelfTarget.HEADER) Modifier.focusRequester(restoreRequester) else Modifier
                            )
                            .dpadFocusable(
                                shape = JawShapes.Small,
                                focusedBorderColor = JawColors.FocusBorder,
                                scale = 1.02f,
                                onClick = onSeeAllClick,
                                onFocusStateChange = { headerFocused = it }
                            )
                    } else Modifier
                )
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                color = JawColors.TextPrimary,
                fontSize = JawText.SectionTitle,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (count != null && count > 0) {
                Text(
                    text = count.toString(),
                    color = JawColors.TextMuted,
                    fontSize = JawText.Secondary,
                    maxLines = 1
                )
            }
            if (onSeeAllClick != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Tümü",
                        color = JawColors.Accent,
                        fontSize = JawText.Secondary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = JawColors.Accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        val rowSpec = LocalRowBringIntoViewSpec.current
        val rowState = rememberLazyListState(initialFirstVisibleItemIndex = restoreIndex?.coerceAtLeast(0) ?: 0)
        val row: @Composable () -> Unit = {
            LazyRow(
                state = rowState,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(
                    start = TvShelfEdge + 4.dp,
                    end = TvShelfEdge + 4.dp + TvContentEndPadding,
                    top = 6.dp,
                    bottom = 6.dp
                ),
                modifier = Modifier.tvBleedEnd().fillMaxWidth().focusRestorer()
            ) {
                itemsIndexed(items, key = { idx, item -> itemKey(idx, item) }) { idx, item ->
                    Box(
                        modifier = Modifier
                            .width(posterWidth)
                            .then(if (idx == restoreIndex) Modifier.focusRequester(restoreRequester) else Modifier)
                    ) {
                        itemContent(item)
                    }
                }
            }
        }
        if (rowSpec != null) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec, content = row)
        } else {
            row()
        }
    }
}
