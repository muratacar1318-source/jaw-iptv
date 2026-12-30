package com.tivimax.player.ui.catalog

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember

/**
 * Afişlerin anahtarı içeriğin kendisidir: arka planda liste güncellenip araya kayıt girince TV'de odaktaki afiş ekranda
 * kalır. Odak listede değilken (telefon, sıralama değişimi) ekran ilk görünen afişi takip etmesin, konumunu korusun.
 */
@Composable
internal fun KeepScrollPosition(state: LazyGridState, items: List<*>, isFocusInside: Boolean) {
    OnListReplaced(items) {
        if (!isFocusInside) state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
    }
}

@Composable
internal fun KeepScrollPosition(state: LazyListState, items: List<*>, isFocusInside: Boolean) {
    OnListReplaced(items) {
        if (!isFocusInside) state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
    }
}

@Composable
private fun OnListReplaced(items: List<*>, onReplaced: () -> Unit) {
    val last = remember { arrayOf(items) }
    SideEffect {
        if (last[0] != items) {
            last[0] = items
            onReplaced()
        }
    }
}
