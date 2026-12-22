package com.tivimax.player.ui.catalog

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.tivimax.player.ui.vm.CatalogPositionStore
import com.tivimax.player.ui.vm.ShelfTarget

/** Raf listesinin dikey konumu; kategoriye girip çıkınca ya da sekme değişince kaldığı yerden sürer. */
@Composable
internal fun rememberShelfListState(store: CatalogPositionStore, key: String): LazyListState {
    val saved = remember(key) { store.get(key) }
    val state = rememberLazyListState(saved?.firstIndex ?: 0, saved?.offset ?: 0)
    DisposableEffect(key) {
        onDispose { store.save(key, state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset) }
    }
    return state
}

/** TV: detaydan ya da "Tümü"nden dönünce odağın verileceği raf öğesi. */
internal class ShelfFocusRestore(private val catalog: String, private val store: CatalogPositionStore, enabled: Boolean) {
    var target by mutableStateOf(if (enabled) store.openedShelf(catalog) else null)
        private set

    fun remember(shelfId: String, itemId: Int?) = store.rememberOpenedShelf(catalog, ShelfTarget(shelfId, itemId))

    fun done() {
        target = null
        store.clearOpenedShelf(catalog)
    }
}

/** [shelfIds] listedeki sırayla rafların kimlikleridir; hedef raf görünmüyorsa liste ona kaydırılır. */
@Composable
internal fun rememberShelfFocusRestore(
    catalog: String,
    store: CatalogPositionStore,
    enabled: Boolean,
    listState: LazyListState,
    shelfIds: List<String>
): ShelfFocusRestore {
    val restore = remember(catalog) { ShelfFocusRestore(catalog, store, enabled) }
    LaunchedEffect(Unit) {
        val target = restore.target ?: return@LaunchedEffect
        val index = shelfIds.indexOf(target.shelfId)
        if (index < 0) {
            restore.done()
            return@LaunchedEffect
        }
        withFrameNanos { }
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) listState.scrollToItem(index)
    }
    return restore
}
