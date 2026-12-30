@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.tivimax.player.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.data.preferences.EpisodeRef
import com.tivimax.player.data.preferences.WatchProgress
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.MediaPosterCard
import com.tivimax.player.ui.components.PosterAmbience
import com.tivimax.player.ui.components.UncroppedPoster
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawEmptyState
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.search.ON_NOW_SHELF_ID
import com.tivimax.player.ui.search.OnNowShelf
import com.tivimax.player.ui.series.NewEpisodesShelf
import com.tivimax.player.ui.series.SHELF_NEW_EPISODES
import com.tivimax.player.util.LocalIsTvDevice
import com.tivimax.player.util.splitMediaTitle
import kotlinx.coroutines.delay

private const val EPG_REFRESH_MS = 3 * 60_000L

/** Kayıtlı raflar okunurken boş ana sayfa yazısı yanıp sönmesin. */
private const val EMPTY_HOME_DELAY_MS = 1_500L

internal sealed class ContinueWatchingItem {
    abstract val progress: WatchProgress
    abstract val key: String
    abstract val title: String
    abstract val imageUrl: String?

    fun toSpotlight(): SpotlightContent = when (this) {
        is Movie -> SpotlightContent.Progress(progress, movie)
        is Episode -> SpotlightContent.EpisodeProgress(progress, ref, series)
    }

    data class Movie(
        override val progress: WatchProgress,
        val movie: VodStream
    ) : ContinueWatchingItem() {
        override val key: String get() = "prog_vod_${movie.streamId}"
        override val title: String get() = splitMediaTitle(movie.name).name
        override val imageUrl: String? get() = movie.streamIcon
    }

    data class Episode(
        override val progress: WatchProgress,
        val ref: EpisodeRef,
        val series: SeriesStream
    ) : ContinueWatchingItem() {
        override val key: String get() = "prog_ep_${ref.episodeId}"
        override val title: String get() = "${splitMediaTitle(series.name).name} · S${ref.season} B${ref.episodeNum}"
        override val imageUrl: String?
            get() = series.backdropPath?.firstOrNull { it.isNotBlank() } ?: ref.image?.takeIf { it.isNotBlank() } ?: series.cover
    }
}

internal sealed class SpotlightContent {
    data class Movie(val movie: VodStream) : SpotlightContent()
    data class Series(val series: SeriesStream) : SpotlightContent()
    data class Progress(val progress: WatchProgress, val movie: VodStream) : SpotlightContent()
    data class EpisodeProgress(
        val progress: WatchProgress,
        val ref: EpisodeRef,
        val series: SeriesStream
    ) : SpotlightContent()

    val key: String
        get() = when (this) {
            is Movie -> "vod_${movie.streamId}"
            is Series -> "ser_${series.seriesId}"
            is Progress -> "prog_${movie.streamId}"
            is EpisodeProgress -> "prog_ep_${ref.episodeId}"
        }

    val title: String
        get() = when (this) {
            is Movie -> splitMediaTitle(movie.name).name
            is Series -> splitMediaTitle(series.name).name
            is Progress -> splitMediaTitle(movie.name).name
            is EpisodeProgress -> "${splitMediaTitle(series.name).name} · S${ref.season} B${ref.episodeNum}"
        }

    val movieId: Int?
        get() = when (this) {
            is Movie -> movie.streamId
            is Progress -> movie.streamId
            is Series, is EpisodeProgress -> null
        }

    /** Dikey (2:3) kapak; vitrinde kesilmeden gösterilir. */
    val posterUrl: String?
        get() = when (this) {
            is Movie -> movie.streamIcon
            is Series -> series.cover
            is Progress -> movie.streamIcon
            is EpisodeProgress -> series.cover
        }?.takeIf { it.isNotBlank() }

    /** Yatay görsel; film listesinde gelmez, film bilgisiyle sonradan gelir. */
    val backdropUrlOrNull: String?
        get() = when (this) {
            is Movie, is Progress -> null
            is Series -> series.backdropPath?.firstOrNull { it.isNotBlank() }
            is EpisodeProgress -> series.backdropPath?.firstOrNull { it.isNotBlank() } ?: ref.image?.takeIf { it.isNotBlank() }
        }

    val year: String?
        get() = when (this) {
            is Movie -> splitMediaTitle(movie.name).year
            is Series -> releaseYear(series.releaseDate, series.name)
            is Progress -> splitMediaTitle(movie.name).year
            is EpisodeProgress -> releaseYear(series.releaseDate, series.name)
        }

    val rating: String?
        get() = when (this) {
            is Movie -> formatSpotlightRating(movie.rating, movie.rating5Based)
            is Series -> formatSpotlightRating(series.rating, series.rating5Based)
            is Progress -> formatSpotlightRating(movie.rating, movie.rating5Based)
            is EpisodeProgress -> formatSpotlightRating(series.rating, series.rating5Based)
        }

    val eyebrow: String
        get() = when (this) {
            is Movie -> "Film"
            is Series -> "Dizi"
            is Progress, is EpisodeProgress -> "Kaldığın yerden"
        }

    val categorySubtitle: String?
        get() = when (this) {
            is Movie -> null
            is Series -> series.genre?.takeIf { it.isNotBlank() }?.substringBefore(",")?.trim()
            is Progress, is EpisodeProgress -> remainingText
        }

    val remainingText: String?
        get() = when (this) {
            is Progress -> formatRemainingDuration(progress)
            is EpisodeProgress -> formatRemainingDuration(progress)
            is Movie, is Series -> null
        }

    val description: String?
        get() = when (this) {
            is Movie -> null
            is Series -> series.plot?.takeIf { it.isNotBlank() }
            is Progress -> null
            is EpisodeProgress -> ref.title.takeIf { it.isNotBlank() }
                ?: series.plot?.takeIf { it.isNotBlank() }
        }

    val progressFraction: Float?
        get() = when (this) {
            is Progress -> progressFractionOf(progress)
            is EpisodeProgress -> progressFractionOf(progress)
            else -> null
        }

    val primaryActionLabel: String
        get() = when (this) {
            is Progress, is EpisodeProgress -> "Devam et"
            else -> "İzle"
        }
}

private fun releaseYear(releaseDate: String?, name: String): String? =
    releaseDate?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) } ?: splitMediaTitle(name).year

private fun formatRemainingDuration(progress: WatchProgress): String {
    return if (progress.durationMs > progress.positionMs) {
        val mins = ((progress.durationMs - progress.positionMs) / 60000L).toInt()
        if (mins >= 60) "${mins / 60} sa ${mins % 60} dk kaldı" else "$mins dk kaldı"
    } else {
        "İzlemeye devam et"
    }
}

internal fun progressFractionOf(progress: WatchProgress): Float? =
    if (progress.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }

internal fun epgProgressAt(epg: EpgProgram?, nowSec: Long): Float? {
    if (epg == null || epg.startTimestamp <= 0L || epg.stopTimestamp <= epg.startTimestamp) return null
    return when {
        nowSec in epg.startTimestamp..epg.stopTimestamp ->
            ((nowSec - epg.startTimestamp).toFloat() / (epg.stopTimestamp - epg.startTimestamp).toFloat()).coerceIn(0.05f, 0.98f)
        nowSec > epg.stopTimestamp -> 1.0f
        else -> 0.0f
    }
}

private fun formatSpotlightRating(raw: String?, rating5Based: Double?): String? {
    val source = raw?.trim()?.takeIf { it.isNotBlank() }
        ?: rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) }
        ?: return null
    val num = source.substringBefore("/").replace(',', '.').toFloatOrNull() ?: return null
    if (num <= 0f) return null
    return if (num == num.toInt().toFloat()) "${num.toInt()}" else String.format(java.util.Locale.US, "%.1f", num)
}

/**
 * JAW ANA SAYFA (STREAMVAULT RAF VE CANLI VİTRİN DÜZENİ)
 * Veriler burada toplanır; televizyonun düzeni [TvHomeScreen]'dedir, aşağıdaki düzen telefon ve tablet içindir.
 * Derin gece arka planı üzerinde kumanda odağına göre yumuşak Crossfade ile güncellenen vitrin kartı,
 * yatay rafları (Kaldığın Yerden, Favori Kanallar, Son İzlenen Kanallar, Son Eklenen Filmler,
 * Popüler Diziler, Favori Filmler, Favori Diziler).
 */
@Composable
fun DashboardScreen(viewModel: MainViewModel) {
    val isTvDevice = LocalIsTvDevice.current
    val continueWatchingMovies by viewModel.continueWatchingMovies.collectAsState()
    val continueWatchingEpisodes by viewModel.continueWatchingEpisodes.collectAsState()
    val recentChannels by viewModel.recentChannels.collectAsState()
    val favoriteChannelsAll by viewModel.favoriteLiveStreams.collectAsState()
    val newlyAddedVodList by viewModel.recentVodPreview.collectAsState()
    val newlyAddedSeriesList by viewModel.recentSeriesPreview.collectAsState()
    val favoriteVodList by viewModel.favoriteVodStreams.collectAsState()
    val favoriteSeriesList by viewModel.favoriteSeriesStreams.collectAsState()
    val vodCategories by viewModel.vodCategories.collectAsState()
    val seriesCategories by viewModel.seriesCategories.collectAsState()
    val favoriteLiveIds by viewModel.favoriteLiveIds.collectAsState()
    val favoriteVodIds by viewModel.favoriteVodIds.collectAsState()
    val favoriteSeriesIds by viewModel.favoriteSeriesIds.collectAsState()
    val watchProgressMap by viewModel.watchProgressMap.collectAsState()
    val epgSummaryMap by viewModel.epgSummaryMap.collectAsState()
    val newEpisodes by viewModel.seriesFollow.newEpisodeSeries.collectAsState()
    val onNow by viewModel.programDiscovery.onNow.collectAsState()
    val recommendedMovies by viewModel.recommendations.recommendedMovies.collectAsState()
    val recommendedSeries by viewModel.recommendations.recommendedSeries.collectAsState()

    // Paylaşılan 30 saniyelik saat: canlı kanal yayın ilerleme çubuklarını tek sayaçla günceller
    var clockNowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            clockNowSec = System.currentTimeMillis() / 1000L
        }
    }

    val favoriteChannels = remember(favoriteChannelsAll) { favoriteChannelsAll.take(15) }
    val recentChannelsLimited = remember(recentChannels) { recentChannels.take(14) }
    // Raflardaki kanalların program bilgisi; süresi dolmayanlar için yeniden istek çıkmaz
    val shelfChannelIds = remember(favoriteChannels, recentChannelsLimited) {
        (favoriteChannels + recentChannelsLimited).map { it.streamId }.distinct()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(shelfChannelIds, lifecycleOwner) {
        if (shelfChannelIds.isEmpty()) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.loadEpgSummariesBatch(shelfChannelIds)
                delay(EPG_REFRESH_MS)
            }
        }
    }
    val totalVodCount = remember(vodCategories, newlyAddedVodList) {
        vodCategories.firstOrNull { it.categoryId == "all" }?.itemCount?.takeIf { it > 0 } ?: newlyAddedVodList.size
    }
    val totalSeriesCount = remember(seriesCategories, newlyAddedSeriesList) {
        seriesCategories.firstOrNull { it.categoryId == "all" }?.itemCount?.takeIf { it > 0 } ?: newlyAddedSeriesList.size
    }

    // Kaldığın Yerden Devam Et: filmler + yarım kalan dizi bölümleri (dizi başına en son izlenen)
    val continueWatchingItems = remember(continueWatchingMovies, continueWatchingEpisodes) {
        val merged = mutableListOf<ContinueWatchingItem>()
        val usedStreamIds = HashSet<Int>()

        continueWatchingMovies.forEach { (progress, movie) ->
            merged.add(ContinueWatchingItem.Movie(progress, movie))
            usedStreamIds.add(movie.streamId)
        }

        continueWatchingEpisodes.forEach { (progress, ref, series) ->
            if (usedStreamIds.add(progress.streamId)) {
                merged.add(ContinueWatchingItem.Episode(progress, ref, series))
            }
        }

        merged.sortedByDescending { it.progress.timestamp }.take(12)
    }

    // Hero vitrin başlangıcı: yatay arkaplan görselli (backdrop) içeriği önceliklendir
    val initialSpotlight = remember(continueWatchingItems, newlyAddedVodList, newlyAddedSeriesList) {
        val firstContinue = continueWatchingItems.firstOrNull()
        when (firstContinue) {
            is ContinueWatchingItem -> firstContinue.toSpotlight()
            null -> {
                val seriesWithBackdrop = newlyAddedSeriesList.firstOrNull { ser ->
                    ser.backdropPath?.any { it.isNotBlank() } == true
                }
                when {
                    seriesWithBackdrop != null -> SpotlightContent.Series(seriesWithBackdrop)
                    newlyAddedVodList.isNotEmpty() -> SpotlightContent.Movie(newlyAddedVodList.first())
                    newlyAddedSeriesList.isNotEmpty() -> SpotlightContent.Series(newlyAddedSeriesList.first())
                    else -> null
                }
            }
        }
    }

    if (isTvDevice) {
        val shelves = remember(
            continueWatchingItems, favoriteChannels, recentChannelsLimited, newlyAddedVodList, newlyAddedSeriesList,
            favoriteVodList, favoriteSeriesList, favoriteChannelsAll, recentChannels, totalVodCount, totalSeriesCount,
            newEpisodes, onNow, recommendedMovies, recommendedSeries
        ) {
            TvHomeShelves(
                continueItems = continueWatchingItems,
                newEpisodes = newEpisodes,
                onNow = onNow,
                recommendedMovies = recommendedMovies.distinctBy { it.streamId },
                recommendedSeries = recommendedSeries.distinctBy { it.seriesId },
                favoriteChannels = favoriteChannels.distinctBy { it.streamId },
                recentChannels = recentChannelsLimited.distinctBy { it.streamId },
                newMovies = newlyAddedVodList.distinctBy { it.streamId },
                newSeries = newlyAddedSeriesList.distinctBy { it.seriesId },
                favoriteMovies = favoriteVodList.distinctBy { it.streamId },
                favoriteSeries = favoriteSeriesList.distinctBy { it.seriesId },
                favoriteChannelCount = favoriteChannelsAll.size,
                recentChannelCount = recentChannels.size,
                movieCount = totalVodCount,
                seriesCount = totalSeriesCount
            )
        }
        TvHomeScreen(viewModel = viewModel, shelves = shelves, initialSpotlight = initialSpotlight, nowSec = clockNowSec)
        return
    }

    var pendingSpotlight by remember { mutableStateOf<SpotlightContent?>(null) }
    var displayedSpotlight by remember { mutableStateOf<SpotlightContent?>(null) }

    LaunchedEffect(pendingSpotlight) {
        val target = pendingSpotlight ?: return@LaunchedEffect
        delay(120L)
        displayedSpotlight = target
    }

    // Raftan düşen bölüm (kilit kapandı, dizi gizlendi) vitrinde de kalmaz
    val activeSpotlight = displayedSpotlight?.takeUnless { shown ->
        shown is SpotlightContent.EpisodeProgress && continueWatchingItems.none { it.key == shown.key }
    } ?: initialSpotlight

    // G-034: Ana sayfa dikey kaydırma konumu korunur
    val positionStore = viewModel.catalogPositions
    val savedPos = remember { positionStore.get("home:scroll") }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = savedPos?.firstIndex ?: 0,
        initialFirstVisibleItemScrollOffset = savedPos?.offset ?: 0
    )
    DisposableEffect(Unit) {
        onDispose {
            positionStore.save("home:scroll", listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
    }

    // Vitrin raflardan sonra hazır olursa liste ona kaymaz, vitrin yukarıda gizli kalırdı
    val heroReady = activeSpotlight != null
    val heroCameLate = remember { !heroReady }
    LaunchedEffect(heroReady) {
        if (!heroReady || !heroCameLate) return@LaunchedEffect
        withFrameNanos { }
        if (listState.firstVisibleItemIndex <= 1 && !listState.isScrollInProgress) listState.scrollToItem(0)
    }

    // Yalnız kanal içeren listede, henüz hiçbir şey izlenmemişken bütün raflar boştur
    val isHomeEmpty = activeSpotlight == null && continueWatchingItems.isEmpty() &&
        recentChannelsLimited.isEmpty() && favoriteChannels.isEmpty() &&
        newlyAddedVodList.isEmpty() && newlyAddedSeriesList.isEmpty() &&
        favoriteVodList.isEmpty() && favoriteSeriesList.isEmpty() && newEpisodes.isEmpty() && onNow.isEmpty()
    var showEmptyHint by remember { mutableStateOf(false) }
    LaunchedEffect(isHomeEmpty) {
        if (isHomeEmpty) delay(EMPTY_HOME_DELAY_MS)
        showEmptyHint = isHomeEmpty
    }

    val posterWidth = 132.dp
    val shelfSpacing = 12.dp
    val rowItemSpacing = 12.dp
    // Kenar payı listenin değil satırların: raflar ekran kenarına kadar kayar, kartlar kenarda kesik durmaz
    val edge = JawSizes.ScreenEdge
    val rowPadding = PaddingValues(horizontal = edge)
    val rowModifier = Modifier.fillMaxWidth().focusRestorer()
    val headerModifier = Modifier.padding(start = edge, end = edge - 8.dp)

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = 12.dp,
            bottom = 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(shelfSpacing)
    ) {
        // 1. STREAMVAULT CANLI VİTRİN PANELİ (Alt raflardaki odakla Crossfade senkronlu)
        if (activeSpotlight != null) {
            item(key = "hero", contentType = "hero") {
                HeroPanel(
                    spotlight = activeSpotlight,
                    modifier = Modifier.padding(horizontal = edge),
                    onPlayClick = {
                        when (activeSpotlight) {
                            is SpotlightContent.Movie -> viewModel.playVod(activeSpotlight.movie, resume = false)
                            is SpotlightContent.Series -> viewModel.loadSeriesDetail(activeSpotlight.series)
                            is SpotlightContent.Progress -> viewModel.playVod(activeSpotlight.movie, resume = true)
                            is SpotlightContent.EpisodeProgress -> viewModel.resumeEpisode(activeSpotlight.ref, activeSpotlight.series)
                        }
                    },
                    onDetailClick = {
                        when (activeSpotlight) {
                            is SpotlightContent.Movie -> viewModel.loadVodDetail(activeSpotlight.movie)
                            is SpotlightContent.Series -> viewModel.loadSeriesDetail(activeSpotlight.series)
                            is SpotlightContent.Progress -> viewModel.loadVodDetail(activeSpotlight.movie)
                            is SpotlightContent.EpisodeProgress -> viewModel.loadSeriesDetail(activeSpotlight.series)
                        }
                    }
                )
            }
        }

        if (isHomeEmpty && showEmptyHint) {
            item(key = "home_empty", contentType = "empty") {
                Box(
                    modifier = Modifier.fillMaxWidth().fillParentMaxHeight(0.85f),
                    contentAlignment = Alignment.Center
                ) {
                    JawEmptyState(
                        icon = Icons.Default.Tv,
                        title = "Ana sayfan izledikçe dolacak",
                        message = "Son izlediğin kanallar, favorilerin ve yarım kalanlar burada görünür.",
                        actionLabel = "Canlı TV'yi aç",
                        onAction = { viewModel.setSelectedHomeTab(HomeTab.LIVE_TV) }
                    )
                }
            }
        }

        // 2. KALDIĞIN YERDEN DEVAM ET RAFI (Filmler + Diziler)
        // Telefonda ilk kayıt zaten vitrinde; aynı kart hemen altında tekrarlanmaz
        val continueShelf = if (displayedSpotlight != null) continueWatchingItems else continueWatchingItems.drop(1)
        if (continueShelf.isNotEmpty()) {
            item(key = "continue_watching", contentType = "progress_shelf") {
                Column {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Kaldığın yerden devam et",
                        count = continueShelf.size
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = rowModifier
                    ) {
                        items(continueShelf, key = { it.key }) { item ->
                            DashboardProgressCard(
                                title = item.title,
                                imageUrl = item.imageUrl,
                                progress = item.progress,
                                onFocusChange = { focused ->
                                    if (focused) {
                                        pendingSpotlight = item.toSpotlight()
                                    }
                                },
                                onClick = {
                                    when (item) {
                                        is ContinueWatchingItem.Movie -> viewModel.playVod(item.movie, resume = true)
                                        is ContinueWatchingItem.Episode -> viewModel.resumeEpisode(item.ref, item.series)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        if (newEpisodes.isNotEmpty()) {
            item(key = SHELF_NEW_EPISODES, contentType = "poster_shelf") {
                NewEpisodesShelf(
                    items = newEpisodes,
                    favoriteIds = favoriteSeriesIds,
                    onFocus = {
                        pendingSpotlight = SpotlightContent.Series(it)
                        viewModel.prefetchSeriesDetail(it)
                    },
                    onOpen = { viewModel.loadSeriesDetail(it) },
                    posterWidth = posterWidth
                )
            }
        }

        if (onNow.isNotEmpty()) {
            item(key = ON_NOW_SHELF_ID, contentType = "on_now_shelf") {
                OnNowShelf(
                    items = onNow,
                    nowMs = clockNowSec * 1000L,
                    onOpen = { viewModel.playLiveChannel(it.channel) },
                    headerModifier = headerModifier,
                    contentPadding = rowPadding
                )
            }
        }

        // 3. SON İZLENEN CANLI KANALLAR RAFI
        if (recentChannelsLimited.isNotEmpty()) {
            item(key = "recent_channels", contentType = "channel_shelf") {
                Column {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Son izlenen canlı kanallar",
                        count = recentChannels.size,
                        onSeeAllClick = { viewModel.openLiveGroup("recents") }
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = rowModifier
                    ) {
                        items(recentChannelsLimited.distinctBy { it.streamId }, key = { "recent_${it.streamId}" }) { channel ->
                            val epg = epgSummaryMap[channel.streamId]
                            DashboardChannelCard(
                                channel = channel,
                                programTitle = epg?.getDecodedTitle() ?: channel.currentProgram,
                                progress = epgProgressAt(epg, clockNowSec),
                                isFavorite = favoriteLiveIds.contains(channel.streamId.toString()),
                                onClick = { viewModel.playLiveChannel(channel) }
                            )
                        }
                    }
                }
            }
        }

        // 4. FAVORİ KANALLAR RAFI (DashboardChannelCard)
        if (favoriteChannels.isNotEmpty()) {
            item(key = "favorite_channels", contentType = "channel_shelf") {
                Column {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Favori kanallar",
                        count = favoriteChannelsAll.size,
                        onSeeAllClick = { viewModel.openLiveGroup("favorites") }
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = rowModifier
                    ) {
                        items(favoriteChannels.distinctBy { it.streamId }, key = { "fav_ch_${it.streamId}" }) { channel ->
                            val epg = epgSummaryMap[channel.streamId]
                            DashboardChannelCard(
                                channel = channel,
                                programTitle = epg?.getDecodedTitle() ?: channel.currentProgram,
                                progress = epgProgressAt(epg, clockNowSec),
                                isFavorite = true,
                                onClick = { viewModel.playLiveChannel(channel) }
                            )
                        }
                    }
                }
            }
        }

        if (recommendedMovies.isNotEmpty()) {
            item(key = "recommended_vod", contentType = "poster_shelf") {
                RecommendedShelf(
                    title = "Sana özel filmler",
                    items = recommendedMovies,
                    itemKey = { it.streamId },
                    headerModifier = headerModifier,
                    rowPadding = rowPadding,
                    rowModifier = rowModifier,
                    posterWidth = posterWidth
                ) { movie ->
                    MediaPosterCard(
                        imageUrl = movie.streamIcon,
                        title = movie.name,
                        subtitle = "",
                        rating = movie.rating ?: movie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                        isFavorite = false,
                        onFocusChange = { focused ->
                            if (focused) {
                                pendingSpotlight = SpotlightContent.Movie(movie)
                                viewModel.prefetchVodDetail(movie)
                            }
                        },
                        onClick = { viewModel.loadVodDetail(movie) }
                    )
                }
            }
        }

        if (recommendedSeries.isNotEmpty()) {
            item(key = "recommended_series", contentType = "poster_shelf") {
                RecommendedShelf(
                    title = "Sana özel diziler",
                    items = recommendedSeries,
                    itemKey = { it.seriesId },
                    headerModifier = headerModifier,
                    rowPadding = rowPadding,
                    rowModifier = rowModifier,
                    posterWidth = posterWidth
                ) { series ->
                    MediaPosterCard(
                        imageUrl = series.cover,
                        title = series.name,
                        subtitle = "",
                        rating = series.rating ?: series.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                        isFavorite = false,
                        onFocusChange = { focused ->
                            if (focused) {
                                pendingSpotlight = SpotlightContent.Series(series)
                                viewModel.prefetchSeriesDetail(series)
                            }
                        },
                        onClick = { viewModel.loadSeriesDetail(series) }
                    )
                }
            }
        }

        // 5. SON EKLENEN FİLMLER RAFI
        if (newlyAddedVodList.isNotEmpty()) {
            item(key = "recent_vod", contentType = "poster_shelf") {
                Column {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Son eklenen filmler",
                        count = totalVodCount,
                        onSeeAllClick = { viewModel.openNewestMovies() }
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = rowModifier
                    ) {
                        items(newlyAddedVodList, key = { "new_vod_${it.streamId}" }) { movie ->
                            val prog = watchProgressMap[movie.streamId.toString()]
                            val progFraction = if (prog != null && prog.durationMs > 0L) {
                                (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            Box(modifier = Modifier.width(posterWidth)) {
                                MediaPosterCard(
                                    imageUrl = movie.streamIcon,
                                    title = movie.name,
                                    subtitle = "",
                                    rating = movie.rating ?: movie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                    watchProgress = progFraction,
                                    isFavorite = favoriteVodIds.contains(movie.streamId.toString()),
                                    onFocusChange = { focused ->
                                        if (focused) {
                                            pendingSpotlight = SpotlightContent.Movie(movie)
                                            viewModel.prefetchVodDetail(movie)
                                        }
                                    },
                                    onClick = { viewModel.loadVodDetail(movie) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. POPÜLER VE YENİ DİZİLER RAFI
        if (newlyAddedSeriesList.isNotEmpty()) {
            item(key = "recent_series", contentType = "poster_shelf") {
                Column {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Popüler ve yeni diziler",
                        count = totalSeriesCount,
                        onSeeAllClick = { viewModel.openNewestSeries() }
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = rowModifier
                    ) {
                        items(newlyAddedSeriesList, key = { "new_series_${it.seriesId}" }) { series ->
                            Box(modifier = Modifier.width(posterWidth)) {
                                MediaPosterCard(
                                    imageUrl = series.cover,
                                    title = series.name,
                                    subtitle = "",
                                    rating = series.rating ?: series.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                    isFavorite = favoriteSeriesIds.contains(series.seriesId.toString()),
                                    onFocusChange = { focused ->
                                        if (focused) {
                                            pendingSpotlight = SpotlightContent.Series(series)
                                            viewModel.prefetchSeriesDetail(series)
                                        }
                                    },
                                    onClick = { viewModel.loadSeriesDetail(series) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 7. FAVORİ FİLMLER RAFI
        if (favoriteVodList.isNotEmpty()) {
            item(key = "favorite_vod", contentType = "poster_shelf") {
                Column {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Favori filmler",
                        count = favoriteVodList.size,
                        onSeeAllClick = {
                            viewModel.catalogPositions.save("fav:sekme", 1, 0)
                            viewModel.setSelectedHomeTab(HomeTab.FAVORITES)
                        }
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = rowModifier
                    ) {
                        items(favoriteVodList.take(18), key = { "fav_vod_${it.streamId}" }) { movie ->
                            val prog = watchProgressMap[movie.streamId.toString()]
                            val progFraction = if (prog != null && prog.durationMs > 0L) {
                                (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            Box(modifier = Modifier.width(posterWidth)) {
                                MediaPosterCard(
                                    imageUrl = movie.streamIcon,
                                    title = movie.name,
                                    subtitle = "",
                                    rating = movie.rating ?: movie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                    watchProgress = progFraction,
                                    isFavorite = true,
                                    onFocusChange = { focused ->
                                        if (focused) {
                                            pendingSpotlight = SpotlightContent.Movie(movie)
                                            viewModel.prefetchVodDetail(movie)
                                        }
                                    },
                                    onClick = { viewModel.loadVodDetail(movie) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 8. FAVORİ DİZİLER RAFI
        if (favoriteSeriesList.isNotEmpty()) {
            item(key = "favorite_series", contentType = "poster_shelf") {
                Column {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Favori diziler",
                        count = favoriteSeriesList.size,
                        onSeeAllClick = {
                            viewModel.catalogPositions.save("fav:sekme", 2, 0)
                            viewModel.setSelectedHomeTab(HomeTab.FAVORITES)
                        }
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = rowModifier
                    ) {
                        items(favoriteSeriesList.take(18), key = { "fav_series_${it.seriesId}" }) { series ->
                            Box(modifier = Modifier.width(posterWidth)) {
                                MediaPosterCard(
                                    imageUrl = series.cover,
                                    title = series.name,
                                    subtitle = "",
                                    rating = series.rating ?: series.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                                    isFavorite = true,
                                    onFocusChange = { focused ->
                                        if (focused) {
                                            pendingSpotlight = SpotlightContent.Series(series)
                                            viewModel.prefetchSeriesDetail(series)
                                        }
                                    },
                                    onClick = { viewModel.loadSeriesDetail(series) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> RecommendedShelf(
    title: String,
    items: List<T>,
    itemKey: (T) -> Any,
    headerModifier: Modifier,
    rowPadding: PaddingValues,
    rowModifier: Modifier,
    posterWidth: androidx.compose.ui.unit.Dp,
    card: @Composable (T) -> Unit
) {
    Column {
        ShelfSectionHeader(modifier = headerModifier, title = title)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = rowPadding,
            modifier = rowModifier
        ) {
            items(items, key = itemKey) { item ->
                Box(modifier = Modifier.width(posterWidth)) { card(item) }
            }
        }
    }
}

/**
 * Editorial raf başlığı: temiz tipografi, sade sayaç ve "Tümü ›" eylemi.
 */
@Composable
fun ShelfSectionHeader(
    title: String,
    subtitle: String? = null,
    count: Int? = null,
    modifier: Modifier = Modifier.padding(start = JawSizes.ScreenEdge, end = 8.dp),
    onSeeAllClick: (() -> Unit)? = null
) {
    val minHeight = if (LocalIsTvDevice.current) 0.dp else JawSizes.MinTouch
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (count != null && count > 0) {
                    Text(
                        text = count.toString(),
                        color = JawColors.TextMuted,
                        fontSize = JawText.Secondary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = JawColors.TextMuted,
                    fontSize = JawText.Caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (onSeeAllClick != null) {
            Spacer(modifier = Modifier.width(8.dp))
            var isFocused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .clip(JawShapes.Small)
                    .background(if (isFocused) JawColors.Accent.copy(alpha = 0.16f) else Color.Transparent)
                    .dpadFocusable(
                        shape = JawShapes.Small,
                        focusedBorderColor = JawColors.FocusBorder,
                        onClick = onSeeAllClick,
                        onFocusStateChange = { isFocused = it }
                    )
                    .heightIn(min = minHeight)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Tümü",
                        color = if (isFocused) JawColors.TextPrimary else JawColors.Accent,
                        fontSize = JawText.Secondary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = if (isFocused) JawColors.TextPrimary else JawColors.Accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Vitrin düğmesi: birincil dolu, ikincil tonlu. Yazı büyütülünce yükseklik uzar, ad sığmazsa kısalır.
 */
@Composable
private fun HeroButton(
    text: String,
    icon: ImageVector,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor = if (primary) JawColors.OnAccent else JawColors.TextPrimary
    Surface(
        shape = JawShapes.Medium,
        color = if (primary) JawColors.Accent else JawColors.TextPrimary.copy(alpha = 0.14f),
        modifier = modifier
            .heightIn(min = JawSizes.ButtonHeight)
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                isAccentFilled = primary,
                shape = JawShapes.Medium,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = text,
                color = contentColor,
                fontSize = JawText.Body,
                fontWeight = if (primary) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Vitrin paneli (telefon ve tablet): kapak bütün hâliyle solda, ad ve bilgiler yanında, düğmeler altta.
 * TV'nin vitrini ayrıdır: [TvHomeScreen].
 */
@Composable
private fun HeroPanel(
    spotlight: SpotlightContent,
    onPlayClick: () -> Unit,
    onDetailClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val poster = spotlight.posterUrl ?: spotlight.backdropUrlOrNull
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val posterWidth = if (wide) 152.dp else 116.dp
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(JawShapes.Hero)
            .background(JawColors.SurfaceElevated)
    ) {
        PosterAmbience(model = poster, modifier = Modifier.matchParentSize())
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UncroppedPoster(
                    model = poster,
                    contentDescription = null,
                    modifier = Modifier.width(posterWidth)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = spotlight.title,
                        color = JawColors.TextPrimary,
                        fontSize = JawText.ScreenTitle,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 27.sp
                    )
                    SpotlightMetadataLine(year = spotlight.year, rating = spotlight.rating)
                    if (wide) {
                        spotlight.description?.let { desc ->
                            Text(
                                text = desc,
                                color = JawColors.TextSecondary,
                                fontSize = JawText.Secondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 19.sp
                            )
                        }
                    }
                    spotlight.categorySubtitle?.let { info ->
                        Text(
                            text = info,
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    spotlight.progressFraction?.let { frac ->
                        JawProgressBar(
                            progress = { frac },
                            color = JawColors.Accent,
                            trackColor = JawColors.TextPrimary.copy(alpha = 0.2f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                        )
                    }
                    if (wide) {
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HeroButton(spotlight.primaryActionLabel, Icons.Default.PlayArrow, true, onPlayClick)
                            HeroButton("Detay", Icons.Default.Info, false, onDetailClick)
                        }
                    }
                }
            }
            if (!wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HeroButton(spotlight.primaryActionLabel, Icons.Default.PlayArrow, true, onPlayClick, Modifier.weight(1.3f))
                    HeroButton("Detay", Icons.Default.Info, false, onDetailClick, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun SpotlightMetadataLine(
    eyebrow: String? = null,
    year: String? = null,
    rating: String? = null,
    subtitle: String? = null
) {
    val hasParts = !eyebrow.isNullOrBlank() || !year.isNullOrBlank() || !rating.isNullOrBlank() || !subtitle.isNullOrBlank()
    if (!hasParts) return

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        var needsDot = false

        if (!eyebrow.isNullOrBlank()) {
            Text(
                text = eyebrow,
                color = JawColors.Accent,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            needsDot = true
        }

        if (!year.isNullOrBlank()) {
            if (needsDot) MetadataDot()
            Text(
                text = year,
                color = JawColors.TextSecondary,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            needsDot = true
        }

        if (!rating.isNullOrBlank()) {
            if (needsDot) MetadataDot()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = JawColors.Gold,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = rating,
                    color = JawColors.Gold,
                    fontSize = JawText.Secondary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
            needsDot = true
        }

        if (!subtitle.isNullOrBlank()) {
            if (needsDot) MetadataDot()
            Text(
                text = subtitle,
                color = JawColors.TextSecondary,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MetadataDot() {
    Text(
        text = "·",
        color = JawColors.TextMuted,
        fontSize = JawText.Secondary,
        fontWeight = FontWeight.Bold
    )
}

/**
 * KANAL KARTI (Logo + Canlı göstergesi + Program + İlerleme çubuğu)
 */
@Composable
internal fun DashboardChannelCard(
    channel: LiveStream,
    programTitle: String?,
    progress: Float?,
    isFavorite: Boolean,
    onFocusChange: (Boolean) -> Unit = {},
    onClick: () -> Unit
) {
    val isTv = LocalIsTvDevice.current
    val cardShape = JawShapes.Medium
    var isFocused by remember { mutableStateOf(false) }

    Card(
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (isFocused) JawColors.SurfaceVariant else JawColors.SurfaceElevated
        ),
        border = if (isFocused) {
            BorderStroke(2.dp, JawColors.FocusBorder)
        } else {
            BorderStroke(0.5.dp, JawColors.Border)
        },
        modifier = Modifier
            .width(if (isTv) 212.dp else 176.dp)
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = cardShape,
                onClick = onClick,
                onFocusStateChange = {
                    isFocused = it
                    onFocusChange(it)
                },
                drawFocusBorder = false
            )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AsyncShimmerImage(
                    model = channel.streamIcon,
                    contentDescription = null,
                    placeholderName = channel.name,
                    contentScale = ContentScale.Fit,
                    placeholderIcon = Icons.Default.Tv,
                    modifier = Modifier
                        .size(width = 60.dp, height = 42.dp)
                        .clip(JawShapes.Small)
                        .background(JawColors.SurfaceAccent)
                        .padding(5.dp)
                )
                Spacer(modifier = Modifier.weight(1f))
                if (isFavorite) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = "Favori",
                        tint = JawColors.Gold,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(JawColors.Live)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = channel.name,
                color = JawColors.TextPrimary,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = programTitle?.takeIf { it.isNotBlank() } ?: "Canlı",
                color = JawColors.TextSecondary,
                fontSize = JawText.Caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // Program bilgisi yoksa da çubuğun yeri korunur: raftaki kartlar aynı boyda kalır
            Spacer(modifier = Modifier.height(6.dp))
            if (progress != null) {
                JawProgressBar(progress = progress, modifier = Modifier.fillMaxWidth().height(3.dp))
            } else {
                Spacer(modifier = Modifier.height(3.dp))
            }
        }
    }
}

/**
 * KALDIĞIN YERDEN DEVAM ET KARTI: 16:9 görsel, altında ad ve kalan süre. Görselin üstüne yazı binmez.
 */
@Composable
internal fun DashboardProgressCard(
    title: String,
    imageUrl: String?,
    progress: WatchProgress,
    onFocusChange: (Boolean) -> Unit,
    onClick: () -> Unit
) {
    val cardShape = JawShapes.Medium
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .width(if (LocalIsTvDevice.current) 240.dp else 208.dp)
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = cardShape,
                onClick = onClick,
                onFocusStateChange = { focused ->
                    isFocused = focused
                    onFocusChange(focused)
                },
                drawFocusBorder = false
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(cardShape)
                .background(JawColors.Surface)
                .then(if (isFocused) Modifier.border(2.dp, JawColors.FocusBorder, cardShape) else Modifier)
        ) {
            AsyncShimmerImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // Dikey kapakta yüzler üst yarıdadır; ortadan kırpılınca kesiliyordu
                alignment = BiasAlignment(0f, -0.55f),
                placeholderIcon = Icons.Default.Movie,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 8.dp, bottom = 12.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (isFocused) JawColors.Accent else JawColors.OverlayPanel),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = if (isFocused) JawColors.OnAccent else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            JawProgressBar(
                progress = progressFractionOf(progress) ?: 0f,
                trackColor = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            color = JawColors.TextPrimary,
            fontSize = JawText.Secondary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        Text(
            text = formatRemainingDuration(progress),
            color = JawColors.TextMuted,
            fontSize = JawText.Caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp)
        )
    }
}
