package com.tivimax.player.ui.vm

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transformWhile

/**
 * Liste güncellenirken tablo binlerce kayıtlık parçalarla yazılır ve veritabanı her parçada bütün listeyi
 * yeniden yayınlar. [writing] açıkken yalnız ilk dolu liste geçer; yazma bitince liste bir kez tazelenir.
 * Dolu liste zaten geçtiyse yazma boyunca kaynağa hiç abone olunmaz: abone olmak bütün listeyi baştan okutur.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> Flow<List<T>>.holdWhile(writing: Flow<Boolean>): Flow<List<T>> {
    val source = this
    return flow {
        var hasContent = false
        emitAll(writing.distinctUntilChanged().flatMapLatest { isWriting ->
            if (isWriting && hasContent) {
                emptyFlow()
            } else {
                source.transformWhile { list ->
                    emit(list)
                    hasContent = list.isNotEmpty()
                    !isWriting || list.isEmpty()
                }
            }
        })
    }
}

/**
 * [holdWhile] gibi, ama "henüz okunmadı" ile "boş" ayrılır: yazma sürerken elde dolu liste yoksa null yayınlanır ve
 * tabloya bir kez bakılır: kayıt varsa o liste geçer, yoksa yazma bitince okunur. Elde dolu liste varsa yazma boyunca o kalır.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> Flow<List<T>>.nullUntilRead(writing: Flow<Boolean>): Flow<List<T>?> {
    val source = this
    return flow {
        var hasContent = false
        emitAll(writing.distinctUntilChanged().flatMapLatest { isWriting ->
            when {
                !isWriting -> source.onEach { hasContent = it.isNotEmpty() }
                hasContent -> emptyFlow()
                else -> flow<List<T>?> {
                    emit(null)
                    source.firstOrNull()?.takeIf { it.isNotEmpty() }?.let {
                        hasContent = true
                        emit(it)
                    }
                }
            }
        })
    }
}

/**
 * Veritabanı kapanırken süren okuma hata verebilir. Hata [fallback] ile karşılanır, akış ölmez:
 * [database] değişince kaynağa yeniden abone olunur.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> Flow<T>.restartOnDatabaseChange(database: Flow<Any?>, fallback: (Throwable) -> T): Flow<T> {
    val source = this
    return database.distinctUntilChanged().flatMapLatest { source.catch { e -> emit(fallback(e)) } }
}
