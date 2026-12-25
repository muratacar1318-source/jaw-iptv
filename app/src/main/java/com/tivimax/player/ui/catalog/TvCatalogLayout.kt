package com.tivimax.player.ui.catalog

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.components.CategoryUiItem
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.tv.guide.TvListRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Kategori sütunu dururken afiş ızgarasının sütun sayısı. */
const val TV_CATALOG_COLUMNS = 5

private const val CATEGORY_DWELL_MS = 350L

/**
 * TV'de filmler ve diziler: solda kategoriler, sağda seçili kategorinin afişleri (TV rehberiyle aynı düzen).
 * Kategoride durunca afişleri gelir; OK ya da Sağ afişlere, Geri kategorilere döner. Menü ya da uzun OK
 * kategorileri düzenlemeyi açar.
 */
@Composable
internal fun TvCatalogLayout(
    title: String,
    countText: String,
    allLabel: String,
    totalCount: Int,
    categories: List<CategoryUiItem>,
    selectedCategoryId: String,
    isContentReady: Boolean,
    isSearching: Boolean,
    onCategorySelected: (String) -> Unit,
    onManageCategories: () -> Unit,
    categoryFooter: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable () -> Unit
) {
    val rows = remember(categories, allLabel, totalCount) {
        listOf(CategoryUiItem(id = "all", name = allLabel, count = totalCount)) + categories
    }
    val selectedId = selectedCategoryId.ifEmpty { "all" }
    val selectedIndex = rows.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 3).coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    val selectedRequester = remember { FocusRequester() }
    val contentRequester = remember { FocusRequester() }
    var isPaneFocused by remember { mutableStateOf(false) }
    var isContentFocused by remember { mutableStateOf(false) }
    var focusedId by remember { mutableStateOf<String?>(null) }
    // Odak ekran açılırken bir kategoriye kendiliğinden düşebilir; yalnız kullanıcı gezerken kategori değişir
    var isBrowsing by remember { mutableStateOf(false) }
    var isContentRequested by remember { mutableStateOf(false) }
    val currentSelect by rememberUpdatedState(onCategorySelected)
    val currentReady by rememberUpdatedState(isContentReady)

    LaunchedEffect(focusedId, isBrowsing) {
        val id = focusedId ?: return@LaunchedEffect
        if (!isBrowsing || id == selectedId) return@LaunchedEffect
        delay(CATEGORY_DWELL_MS)
        currentSelect(id)
    }

    // Afişler yeni kategoriyle gelene kadar beklenir; eski listeye verilen odak liste değişince kaybolurdu
    LaunchedEffect(isContentRequested) {
        if (!isContentRequested) return@LaunchedEffect
        withFrameNanos { }
        for (attempt in 0 until 100) {
            if (isContentFocused) break
            if (currentReady && contentRequester.requestFocusSafely()) break
            delay(50)
        }
        isContentRequested = false
    }

    fun isSelectedVisible() = listState.layoutInfo.visibleItemsInfo.any { it.index == selectedIndex }

    fun openCategory(id: String) {
        isBrowsing = false
        if (id != selectedId) onCategorySelected(id)
        isContentRequested = true
    }

    fun clickCategory(id: String) {
        // Arama sonucundayken seçili kategoriye basmak da o kategorinin kendi listesini açar
        if (isSearching && id == selectedId) onCategorySelected(id)
        openCategory(id)
    }

    fun focusCategories() {
        scope.launch {
            if (!isSelectedVisible()) {
                listState.scrollToItem((selectedIndex - 3).coerceAtLeast(0))
                withFrameNanos { }
            }
            selectedRequester.requestFocusSafely()
        }
    }

    BackHandler(enabled = isPaneFocused) { focusCategories() }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.keyCode != AndroidKeyEvent.KEYCODE_MENU) return@onPreviewKeyEvent false
                if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 0) onManageCategories()
                true
            }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxHeight()
                .width(250.dp)
                .background(JawColors.BackgroundElevated)
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    if (native.action != AndroidKeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                    when (native.keyCode) {
                        AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                            isBrowsing = true
                            isContentRequested = false
                            false
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                            isContentRequested = false
                            false
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                            val id = focusedId
                            when {
                                native.repeatCount > 0 -> Unit
                                id == null -> focusManager.moveFocus(FocusDirection.Right)
                                else -> openCategory(id)
                            }
                            true
                        }
                        else -> false
                    }
                }
                .focusProperties {
                    onEnter = { if (isSelectedVisible()) selectedRequester.requestFocusSafely() }
                },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(rows, key = { index, row -> "${row.id}_$index" }) { _, row ->
                val isSelected = row.id == selectedId
                var isFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .then(if (isSelected) Modifier.focusRequester(selectedRequester) else Modifier)
                        .dpadFocusable(
                            shape = JawShapes.Pill,
                            drawFocusBorder = false,
                            onClick = { clickCategory(row.id) },
                            onLongClick = onManageCategories,
                            onFocusStateChange = { focused ->
                                isFocused = focused
                                if (focused) focusedId = row.id else if (focusedId == row.id) focusedId = null
                            }
                        )
                ) {
                    TvListRow(
                        label = row.name,
                        isFocused = isFocused,
                        isSelected = isSelected,
                        trailing = if (row.count > 0) row.count.toString() else "",
                        onTap = { clickCategory(row.id) }
                    )
                }
            }
            item(key = "category_footer") { categoryFooter() }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 14.dp, top = 14.dp)
                .onFocusChanged { isPaneFocused = it.hasFocus }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = title,
                        color = JawColors.TextPrimary,
                        fontSize = JawText.ScreenTitle,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = countText,
                        color = JawColors.TextMuted,
                        fontSize = JawText.Secondary,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                actions()
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onFocusChanged { isContentFocused = it.hasFocus }
                    .focusRequester(contentRequester)
                    .focusRestorer()
                    .focusGroup()
            ) {
                content()
            }
        }
    }
}
