package com.tivimax.player.ui.catalog

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText

/** TV'de raf satırlarının yatay kaydırması için asıl (varsayılan) kaydırma davranışı. */
@OptIn(ExperimentalFoundationApi::class)
private val LocalRowBringIntoViewSpec = staticCompositionLocalOf<BringIntoViewSpec?> { null }

/** TV raflarında satır başına en fazla afiş: sondaki "Tümünü gör" kutusuna az basışla ulaşılır. */
const val TV_SHELF_MAX_ITEMS = 12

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
 * Netflix benzeri TV rafı: odaklanmayan başlık + tek satır afiş + sonda "Tümünü gör" kutusu.
 * Başlıkta odaklanabilir öğe yoktur; aşağı/yukarı tuşu doğrudan bir sonraki rafın afişine geçer.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> TvPosterShelf(
    title: String,
    count: Int?,
    items: List<T>,
    itemKey: (Int, T) -> Any,
    posterWidth: Dp,
    countUnit: String,
    onSeeAllClick: (() -> Unit)?,
    itemContent: @Composable (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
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
        }

        val rowSpec = LocalRowBringIntoViewSpec.current
        val row: @Composable () -> Unit = {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                modifier = Modifier.fillMaxWidth().focusRestorer()
            ) {
                itemsIndexed(items, key = { idx, item -> itemKey(idx, item) }) { _, item ->
                    Box(modifier = Modifier.width(posterWidth)) {
                        itemContent(item)
                    }
                }
                if (onSeeAllClick != null) {
                    item(key = "see_all") {
                        TvSeeAllTile(
                            width = posterWidth,
                            count = count,
                            countUnit = countUnit,
                            onClick = onSeeAllClick
                        )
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

@Composable
private fun TvSeeAllTile(
    width: Dp,
    count: Int?,
    countUnit: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(2f / 3f)
            .clip(JawShapes.Medium)
            .background(JawColors.SurfaceVariant)
            .dpadFocusable(
                shape = JawShapes.Medium,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.GridView,
                contentDescription = null,
                tint = JawColors.Accent,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "Tümünü gör",
                color = JawColors.TextPrimary,
                fontSize = JawText.Body,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            if (count != null && count > 0) {
                Text(
                    text = "$count $countUnit",
                    color = JawColors.TextMuted,
                    fontSize = JawText.Caption,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
