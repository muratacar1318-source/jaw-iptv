package com.tivimax.player.ui.vm

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.transformWhile

/**
 * Liste güncellenirken tablo binlerce kayıtlık parçalarla yazılır ve veritabanı her parçada bütün listeyi
 * yeniden yayınlar. [writing] açıkken yalnız ilk dolu liste geçer; yazma bitince liste bir kez tazelenir.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> Flow<List<T>>.holdWhile(writing: Flow<Boolean>): Flow<List<T>> {
    val source = this
    return writing.distinctUntilChanged().flatMapLatest { isWriting ->
        if (isWriting) {
            source.transformWhile { list ->
                emit(list)
                list.isEmpty()
            }
        } else {
            source
        }
    }
}
