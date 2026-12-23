package com.tivimax.player.ui.tv.guide

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText

@Immutable
data class TvRailItemUi(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val value: String = ""
)

val TvRailCollapsedWidth = 64.dp
private val TvRailExpandedWidth = 230.dp

/**
 * TV ana menüsü: kapalıyken dar simge şeridi, odak gelince adlarıyla açılır.
 * İçeriğin üstüne açılır; içerik yerinden oynamaz.
 *
 * [canTakeFocus] false iken hiçbir satır odak alamaz: ekran değişirken odağı kaybolan içerik yerine sistem
 * ilk odaklanabilir öğeyi, yani menüyü seçiyor ve menü bir an açılıp kapanıyordu.
 */
@Composable
fun TvSideRail(
    items: List<TvRailItemUi>,
    footerItems: List<TvRailItemUi>,
    selectedKey: String,
    selectedFocusRequester: FocusRequester,
    canTakeFocus: () -> Boolean,
    onSelect: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }
    // Genişlik yalnız yerleşimde okunur; açılıp kapanırken menü her karede yeniden çizilmez
    val width = animateDpAsState(
        targetValue = if (isExpanded) TvRailExpandedWidth else TvRailCollapsedWidth,
        animationSpec = tween(140),
        label = "tvRailWidth"
    )
    val focusManager = LocalFocusManager.current
    Column(
        modifier = modifier
            .fillMaxHeight()
            .layout { measurable, constraints ->
                val widthPx = width.value.roundToPx()
                val placeable = measurable.measure(constraints.copy(minWidth = widthPx, maxWidth = widthPx))
                layout(widthPx, placeable.height) { placeable.place(0, 0) }
            }
            .background(JawColors.Surface)
            .onFocusChanged {
                isExpanded = it.hasFocus
                onFocusChanged(it.hasFocus)
            }
            // Yukarı/Aşağı menünün içinde kalır; en alttaki ya da en üstteki satırda içeriğe geçilmez
            .onKeyEvent { event ->
                val direction = when (event.key) {
                    Key.DirectionUp -> FocusDirection.Up
                    Key.DirectionDown -> FocusDirection.Down
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(direction)
                true
            }
            .focusProperties {
                onExit = {
                    if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                        cancelFocusChange()
                    }
                }
            }
            // Üst ve alt satırlar tek grup: aralarında geçerken menü odağı bir an bile kaybetmiş görünmez
            .focusGroup()
            .padding(horizontal = 8.dp, vertical = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items.forEach { item ->
                RailItem(item, item.key == selectedKey, isExpanded, selectedFocusRequester, canTakeFocus, onSelect)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            footerItems.forEach { item ->
                RailItem(item, item.key == selectedKey, isExpanded, selectedFocusRequester, canTakeFocus, onSelect)
            }
        }
    }
}

@Composable
private fun RailItem(
    item: TvRailItemUi,
    isSelected: Boolean,
    isExpanded: Boolean,
    selectedFocusRequester: FocusRequester,
    canTakeFocus: () -> Boolean,
    onSelect: (String) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val content = when {
        isFocused -> JawColors.OnAccent
        isSelected -> JawColors.TextPrimary
        else -> JawColors.TextSecondary
    }
    Row(
        modifier = Modifier
            .then(if (isSelected) Modifier.focusRequester(selectedFocusRequester) else Modifier)
            .focusProperties { canFocus = canTakeFocus() }
            .dpadFocusable(
                shape = JawShapes.Pill,
                drawFocusBorder = false,
                onClick = { onSelect(item.key) },
                onFocusStateChange = { isFocused = it }
            )
            .fillMaxWidth()
            .height(48.dp)
            .clip(JawShapes.Pill)
            .background(
                when {
                    isFocused -> JawColors.Accent
                    isSelected -> JawColors.SurfaceAccent
                    else -> Color.Transparent
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = item.icon,
                contentDescription = item.label,
                tint = content,
                modifier = Modifier.size(22.dp)
            )
        }
        if (isExpanded) {
            Text(
                text = item.label,
                color = content,
                fontSize = JawText.BodyProminent,
                fontWeight = if (isFocused || isSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (item.value.isNotBlank()) {
                Text(
                    text = item.value,
                    color = content.copy(alpha = 0.7f),
                    fontSize = JawText.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp, end = 14.dp)
                )
            }
        }
    }
}
