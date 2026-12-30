package com.tivimax.player.ui.vm

import android.util.Log
import com.tivimax.player.data.local.entity.SeriesStreamEntity
import com.tivimax.player.data.local.entity.VodStreamEntity
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.repository.XtreamRepository
import com.tivimax.player.ui.AdultFilter
import com.tivimax.player.ui.catalog.CatalogGroups
import com.tivimax.player.ui.catalog.GenreNames
import com.tivimax.player.ui.catalog.dateYear
import com.tivimax.player.ui.catalog.ratingOutOfTen
import com.tivimax.player.ui.catalog.titleYear
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import java.util.TimeZone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

/** İzleme geçmişi ve favorilerden film/dizi önerir, detay sayfasındaki "Benzerleri" rafını hazırlar. */
@OptIn(ExperimentalCoroutinesApi::class)
class RecommendationController(
    scope: CoroutineScope,
    private val repository: XtreamRepository,
    private val preferences: UserPreferences,
    private val movieFilter: StateFlow<Set<String>?>,
    private val seriesFilter: StateFlow<Set<String>?>
) {
    /** [weights]: zevki gösteren kayıtlar; [seen]: bir daha önerilmeyecek olanlar. */
    private data class History(val weights: Map<Int, Double>, val seen: Set<Int>)

    private data class Request(val history: History, val blocked: Set<String>?, val hasContent: Boolean)

    /** Günün seçimi. Gün içinde geçmiş yalnız büyüdüyse yeniden hesaplanmaz, izlenenler çıkarılır. */
    private class Daily(val database: Any, val day: Long, val profileId: String, val request: Request, val ids: List<Int>)

    private var dailyMovies: Daily? = null
    private var dailySeries: Daily? = null

    private val movieHistory: Flow<History> = combine(
        preferences.favoriteVodFlow, preferences.watchProgressMapFlow, preferences.episodeRefsFlow
    ) { favorites, progress, episodes ->
        historyOf(favorites, CatalogGroups.recentMovieIds(progress - episodes.keys))
    }

    private val seriesHistory: Flow<History> = combine(
        preferences.favoriteSeriesFlow, preferences.episodeRefsFlow
    ) { favorites, episodes -> historyOf(favorites, CatalogGroups.recentSeriesIds(episodes)) }

    private fun historyOf(favorites: Set<String>, recentIds: List<Int>): History {
        val favoriteIds = favorites.mapNotNull { it.toIntOrNull() }
        val weights = HashMap<Int, Double>()
        // Yeni izlenen, aylar önce izlenenden daha çok şey söyler
        recentIds.take(MAX_SIGNALS).forEachIndexed { index, id -> weights[id] = 2.0 / (1.0 + index * 0.03) }
        favoriteIds.take(MAX_SIGNALS).forEach { id -> weights[id] = (weights[id] ?: 0.0) + 2.5 }
        return History(weights, (recentIds + favoriteIds).toHashSet())
    }

    val recommendedMovies: StateFlow<List<VodStream>> = requests(movieHistory, movieFilter, repository.hasVodStreamsFlow())
        .mapLatest { request ->
            daily(request, dailyMovies, { dailyMovies = it }) { signalIds, blocked, seed ->
                val dao = repository.database?.vodDao() ?: return@daily emptyList()
                pickIds(
                    request, signalIds, blocked, seed,
                    rowsByIds = { dao.getStreamRows(it) },
                    rowsByCategory = { dao.getStreamsByCategory(it).first() },
                    toItem = { it.toItem() }
                )
            }
        }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(emptyList())
            else repository.getVodStreamsByIdsFlow(ids).map { rows -> CatalogGroups.inOrder(ids, rows) { it.streamId } }
        }
        .combine(movieFilter) { list, blocked ->
            if (blocked == null) emptyList() else AdultFilter.filterBlocked(list, blocked) { it.categoryId }
        }
        .restartOnDatabaseChange(repository.activeDbFlow) { logged(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recommendedSeries: StateFlow<List<SeriesStream>> = requests(seriesHistory, seriesFilter, repository.hasSeriesStreamsFlow())
        .mapLatest { request ->
            daily(request, dailySeries, { dailySeries = it }) { signalIds, blocked, seed ->
                val dao = repository.database?.seriesDao() ?: return@daily emptyList()
                pickIds(
                    request, signalIds, blocked, seed,
                    rowsByIds = { dao.getSeriesRows(it) },
                    rowsByCategory = { dao.getStreamsByCategory(it).first() },
                    toItem = { it.toItem() }
                )
            }
        }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(emptyList())
            else repository.getSeriesStreamsByIdsFlow(ids).map { rows -> CatalogGroups.inOrder(ids, rows) { it.seriesId } }
        }
        .combine(seriesFilter) { list, blocked ->
            if (blocked == null) emptyList() else AdultFilter.filterBlocked(list, blocked) { it.categoryId }
        }
        .restartOnDatabaseChange(repository.activeDbFlow) { logged(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Dizilerdeki "İzlenmemişler" süzgeci için; ekrana dönünce hemen hazır olsun diye hep dinlenir. */
    val startedSeriesIds: StateFlow<Set<Int>> = preferences.episodeRefsFlow
        .map { refs -> CatalogGroups.recentSeriesIds(refs).toSet() }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    private fun requests(history: Flow<History>, filter: Flow<Set<String>?>, hasContent: Flow<Boolean>): Flow<Request> =
        combine(history, filter, hasContent) { h, blocked, has -> Request(h, blocked, has) }.distinctUntilChanged()

    private suspend fun daily(
        request: Request,
        last: Daily?,
        remember: (Daily) -> Unit,
        compute: suspend (signalIds: List<Int>, blocked: Set<String>, seed: Long) -> List<Int>
    ): List<Int> {
        val database = repository.database
        val blocked = request.blocked
        if (database == null || blocked == null || !request.hasContent) return emptyList()
        if (request.history.weights.size < RecommendationEngine.MIN_SIGNALS) return emptyList()
        val now = System.currentTimeMillis()
        val day = (now + TimeZone.getDefault().getOffset(now)) / 86_400_000L
        val profileId = preferences.getActiveProfileId()
        if (last != null && last.database === database && last.day == day && last.profileId == profileId &&
            last.request.blocked == blocked && request.history.seen.containsAll(last.request.history.seen)
        ) {
            val left = last.ids.filter { it !in request.history.seen }
            if (left.size >= MIN_LEFT) return left
        }
        val signalIds = request.history.weights.entries.sortedByDescending { it.value }.take(MAX_SIGNALS).map { it.key }
        val ids = compute(signalIds, blocked, day * 31 + profileId.hashCode())
        if (ids.isNotEmpty()) remember(Daily(database, day, profileId, request, ids))
        return ids
    }

    /** Adaylar yalnız çok izlenen kategorilerden, sırayla okunur: bütün liste zayıf kutuda belleğe sığmayabilir. */
    private suspend fun <E> pickIds(
        request: Request,
        signalIds: List<Int>,
        blocked: Set<String>,
        seed: Long,
        rowsByIds: suspend (List<Int>) -> List<E>,
        rowsByCategory: suspend (String) -> List<E>,
        toItem: (E) -> RecommendationEngine.Item
    ): List<Int> {
        val signals = rowsByIds(signalIds).map(toItem)
            .filter { it.categoryId !in blocked }
            .map { RecommendationEngine.Signal(it, request.history.weights[it.id] ?: 0.0) }
        val taste = RecommendationEngine.tasteOf(signals) ?: return emptyList()
        val scored = ArrayList<RecommendationEngine.Scored>()
        for (category in taste.topCategories(MAX_CATEGORIES)) {
            val unseen = rowsByCategory(category).map(toItem).filter { it.id !in request.history.seen }
            scored += RecommendationEngine.best(unseen, taste, seed, BEST_PER_CATEGORY)
        }
        return RecommendationEngine.pick(scored, signals.mapTo(HashSet()) { it.item.titleKey }).map { it.id }
    }

    private class Similar<T>(val database: Any?, val id: Int, val categoryId: String, val items: List<T>)

    // Benzerden benzere geçip dönünce raf aynı anda yerinde olsun; yoksa sayfa konumu ve kumanda odağı kayar
    private val similarMovies = ArrayDeque<Similar<VodStream>>()
    private val similarSeries = ArrayDeque<Similar<SeriesStream>>()

    private fun <T> ArrayDeque<Similar<T>>.find(id: Int, categoryId: String, blocked: Set<String>?): List<T>? =
        if (blocked == null || categoryId in blocked) null
        else synchronized(this) {
            firstOrNull { it.id == id && it.categoryId == categoryId && it.database === repository.database }?.items
        }

    private fun <T> ArrayDeque<Similar<T>>.keep(entry: Similar<T>) = synchronized(this) {
        addLast(entry)
        if (size > MAX_SIMILAR_KEPT) removeFirst()
    }

    /** Hazır "Benzerleri" listesi; daha hesaplanmadıysa boş. */
    fun readySimilarMovies(movie: VodStream): List<VodStream> =
        similarMovies.find(movie.streamId, movie.categoryId, movieFilter.value).orEmpty()

    fun readySimilarSeries(series: SeriesStream): List<SeriesStream> =
        similarSeries.find(series.seriesId, series.categoryId, seriesFilter.value).orEmpty()

    fun similarMoviesFlow(movie: VodStream): Flow<List<VodStream>> = movieFilter.mapLatest { blocked ->
        if (blocked == null || movie.categoryId.isBlank() || movie.categoryId in blocked) return@mapLatest emptyList()
        similarMovies.find(movie.streamId, movie.categoryId, blocked)?.let { return@mapLatest it }
        val database = repository.database ?: return@mapLatest emptyList()
        val rows = database.vodDao().getStreamsByCategory(movie.categoryId).first()
        val target = RecommendationEngine.Item(
            movie.streamId, movie.name, movie.categoryId, titleYear(movie.name), ratingOutOfTen(movie.rating, movie.rating5Based)
        )
        val ids = RecommendationEngine.similar(target, rows.take(MAX_SIMILAR_CANDIDATES).map { it.toItem() }).map { it.id }
        CatalogGroups.inOrder(ids, rows) { it.streamId }.map { it.toModel() }
            .also { similarMovies.keep(Similar(database, movie.streamId, movie.categoryId, it)) }
    }.restartOnDatabaseChange(repository.activeDbFlow) { logged(it) }.flowOn(Dispatchers.Default)

    fun similarSeriesFlow(series: SeriesStream): Flow<List<SeriesStream>> = seriesFilter.mapLatest { blocked ->
        if (blocked == null || series.categoryId.isBlank() || series.categoryId in blocked) return@mapLatest emptyList()
        similarSeries.find(series.seriesId, series.categoryId, blocked)?.let { return@mapLatest it }
        val database = repository.database ?: return@mapLatest emptyList()
        val rows = database.seriesDao().getStreamsByCategory(series.categoryId).first()
        // Detaya başka yerden gelen kayıtta tür ve oyuncular eksik olabilir; tablodaki satır tamdır
        val target = rows.firstOrNull { it.seriesId == series.seriesId }?.toItem() ?: return@mapLatest emptyList()
        val ids = RecommendationEngine.similar(target, rows.take(MAX_SIMILAR_CANDIDATES).map { it.toItem() }).map { it.id }
        CatalogGroups.inOrder(ids, rows) { it.seriesId }.map { it.toModel() }
            .also { similarSeries.keep(Similar(database, series.seriesId, series.categoryId, it)) }
    }.restartOnDatabaseChange(repository.activeDbFlow) { logged(it) }.flowOn(Dispatchers.Default)

    private fun <T> logged(e: Throwable): List<T> {
        Log.w("Recommendations", "Öneriler hazırlanamadı (${e.javaClass.simpleName})")
        return emptyList()
    }

    private fun VodStreamEntity.toItem() = RecommendationEngine.Item(
        id = streamId,
        title = name,
        categoryId = categoryId,
        year = titleYear(name),
        rating = ratingOutOfTen(rating, rating5Based)
    )

    private fun SeriesStreamEntity.toItem() = RecommendationEngine.Item(
        id = seriesId,
        title = name,
        categoryId = categoryId,
        year = titleYear(name) ?: dateYear(releaseDate),
        rating = ratingOutOfTen(rating, rating5Based),
        genres = genre?.let { GenreNames.split(it) }.orEmpty(),
        cast = people(cast),
        directors = people(director)
    )

    private fun people(raw: String?): List<String> =
        raw?.split(',', ';')?.take(6)?.map { TurkishStringNormalizer.normalize(it) }?.filter { it.isNotEmpty() }.orEmpty()

    private companion object {
        const val MAX_SIGNALS = 100
        const val MAX_CATEGORIES = 8
        const val BEST_PER_CATEGORY = 30
        const val MAX_SIMILAR_KEPT = 8
        /** Bütün filmleri tek kategoride veren listede zayıf TV kutusu yorulmasın. */
        const val MAX_SIMILAR_CANDIDATES = 8_000
        /** İzlenenler çıkınca bundan az öneri kaldıysa gün bitmeden yenileri seçilir. */
        const val MIN_LEFT = 8
    }
}
