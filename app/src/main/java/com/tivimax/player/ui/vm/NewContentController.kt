package com.tivimax.player.ui.vm

import android.util.Log
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.data.preferences.NewContentRecord
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.repository.XtreamRepository
import com.tivimax.player.ui.AdultFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Kartta gösterilecek yenilikler; kilitli ve gizli kategoriler süzülmüş, en yeni başta. */
data class NewContent(
    val movies: List<VodStream> = emptyList(),
    val series: List<SeriesStream> = emptyList()
) {
    val isEmpty: Boolean get() = movies.isEmpty() && series.isEmpty()
}

/**
 * Liste güncellemesinde ilk kez görülen filmleri ve dizileri bulur, karta hazırlar.
 * Güncelleme yarıda kesilip sürerse karşılaştırma ilk başlangıçtaki listeyle yapılır; arada yazılanlar kaçmaz.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NewContentController(
    private val scope: CoroutineScope,
    private val repository: XtreamRepository,
    private val preferences: UserPreferences,
    private val movieFilter: StateFlow<Set<String>?>,
    private val seriesFilter: StateFlow<Set<String>?>
) {
    private class Baseline(val playlistId: String, val ids: Set<Int>)

    private var movieBaseline: Baseline? = null
    private var seriesBaseline: Baseline? = null

    suspend fun beginMovies(playlistId: String) {
        if (movieBaseline?.playlistId == playlistId) return
        movieBaseline = quietly { Baseline(playlistId, repository.database?.vodDao()?.getAllStreamIds().orEmpty().toHashSet()) }
    }

    suspend fun finishMovies(playlistId: String) {
        val before = movieBaseline?.takeIf { it.playlistId == playlistId }
        movieBaseline = null
        if (before == null) return
        quietly {
            val added = NewContentRecord.newIds(before.ids, repository.database?.vodDao()?.getAllStreamIds().orEmpty())
            if (added.isNotEmpty()) preferences.updateNewContent(playlistId) { it.plus(movies = added) }
        }
    }

    suspend fun beginSeries(playlistId: String) {
        if (seriesBaseline?.playlistId == playlistId) return
        seriesBaseline = quietly { Baseline(playlistId, repository.database?.seriesDao()?.getAllSeriesIds().orEmpty().toHashSet()) }
    }

    suspend fun finishSeries(playlistId: String) {
        val before = seriesBaseline?.takeIf { it.playlistId == playlistId }
        seriesBaseline = null
        if (before == null) return
        quietly {
            val added = NewContentRecord.newIds(before.ids, repository.database?.seriesDao()?.getAllSeriesIds().orEmpty())
            if (added.isNotEmpty()) preferences.updateNewContent(playlistId) { it.plus(series = added) }
        }
    }

    /** Yenilikler yalnız bir kolaylıktır; hesaplanamazsa liste güncellemesi bundan etkilenmez. */
    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Log.w("NewContent", "Yeni içerik hesaplanamadı (${e.javaClass.simpleName})")
        null
    }

    private val record = combine(preferences.newContentFlow, preferences.showNewContentFlow) { record, isEnabled ->
        if (isEnabled) record else NewContentRecord()
    }

    /** Gösterilmeyi bekleyen yenilikler; yoksa null. Süre koşulu [isDue] ile gösterme anında sorulur. */
    val pending: StateFlow<NewContent?> = record
        .distinctUntilChanged()
        .flatMapLatest { current -> if (current.isSeen || current.isEmpty) flowOf(null) else contentOf(current) }
        // Liste değişirken kapanan veritabanı hata verebilir; akış yeni veritabanıyla baştan kurulur
        .restartOnDatabaseChange(repository.activeDbFlow) { e ->
            Log.w("NewContent", "Yeni içerik okunamadı (${e.javaClass.simpleName})")
            null
        }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    private fun contentOf(record: NewContentRecord): Flow<NewContent?> = combine(
        repository.getVodStreamsByIdsFlow(record.movieIds),
        repository.getSeriesStreamsByIdsFlow(record.seriesIds),
        movieFilter,
        seriesFilter
    ) { movies, series, blockedMovies, blockedSeries ->
        filtered(
            NewContent(
                movies.sortedByDescending { it.added?.toLongOrNull() ?: 0L },
                series.sortedByDescending { it.lastModified?.toLongOrNull() ?: it.added?.toLongOrNull() ?: 0L }
            ),
            blockedMovies, blockedSeries
        )
    }

    private fun filtered(content: NewContent, blockedMovies: Set<String>?, blockedSeries: Set<String>?): NewContent? = NewContent(
        if (blockedMovies == null) emptyList() else AdultFilter.filterBlocked(content.movies, blockedMovies) { it.categoryId },
        if (blockedSeries == null) emptyList() else AdultFilter.filterBlocked(content.series, blockedSeries) { it.categoryId }
    ).takeUnless { it.isEmpty }

    private val shown = MutableStateFlow<NewContent?>(null)

    /** Ekrandaki kart; açıkken +18 kilidi kapanırsa kilitli içerik karttan da düşer. */
    val visible: StateFlow<NewContent?> = combine(shown, movieFilter, seriesFilter) { content, movies, series ->
        content?.let { filtered(it, movies, series) }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    val isVisible: StateFlow<Boolean> = visible.map { it != null }.stateIn(scope, SharingStarted.Eagerly, false)

    /**
     * Kartı açar ve aynı yeniliklerin bir daha açılmaması için kaydeder. Kayıt yazılınca bekleyen yenilik boşalır ve
     * çağıran iş iptal edilir; kart gösterilmeden "görüldü" sayılmasın diye ikisi birlikte tamamlanır.
     */
    suspend fun showIfDue(playlistId: String, content: NewContent, nowMs: Long = System.currentTimeMillis()) =
        withContext(NonCancellable) {
            var isDue = false
            preferences.updateNewContent(playlistId) { record ->
                isDue = NewContentRecord.canShow(record, nowMs)
                if (isDue) record.copy(isSeen = true, shownAt = nowMs) else record
            }
            if (isDue) shown.value = content
        }

    fun dismiss() {
        shown.value = null
    }

    fun setEnabled(enabled: Boolean) {
        scope.launch { preferences.setShowNewContent(enabled) }
    }
}
