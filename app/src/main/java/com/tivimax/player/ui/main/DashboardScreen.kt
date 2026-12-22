@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.tivimax.player.ui.main

import android.os.Build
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.SeriesEpisode
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.data.preferences.WatchProgress
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.MediaPosterCard
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.util.LocalIsTvDevice
import com.tivimax.player.util.splitMediaTitle
import kotlinx.coroutines.delay

private sealed class ContinueWatchingItem {
    abstract val progress: WatchProgress
    abstract val key: String
    abstract val title: String
    abstract val imageUrl: String?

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
        val episode: SeriesEpisode,
        val seriesTitle: String,
        val backdropUrl: String?,
        val coverUrl: String?
    ) : ContinueWatchingItem() {
        override val key: String get() = "prog_ep_${episode.id}"
        override val title: String get() = "${splitMediaTitle(seriesTitle).name} · S${episode.season} B${episode.episodeNum}"
        override val imageUrl: String?
            get() = backdropUrl?.takeIf { it.isNotBlank() } ?: episode.info?.movieImage?.takeIf { it.isNotBlank() }
    }

    data class Series(
        override val progress: WatchProgress,
        val series: SeriesStream
    ) : ContinueWatchingItem() {
        override val key: String get() = "prog_ser_${series.seriesId}"
        override val title: String get() = splitMediaTitle(series.name).name
        override val imageUrl: String?
            get() = series.backdropPath?.firstOrNull { it.isNotBlank() } ?: series.cover
    }
}

private sealed class SpotlightContent {
    data class Movie(val movie: VodStream) : SpotlightContent()
    data class Series(val series: SeriesStream) : SpotlightContent()
    data class Progress(val progress: WatchProgress, val movie: VodStream) : SpotlightContent()
    data class EpisodeProgress(
        val progress: WatchProgress,
        val episode: SeriesEpisode,
        val seriesTitle: String,
        val backdropUrl: String?,
        val coverUrl: String?
    ) : SpotlightContent()
    data class SeriesProgress(val progress: WatchProgress, val series: SeriesStream) : SpotlightContent()

    val key: String
        get() = when (this) {
            is Movie -> "vod_${movie.streamId}"
            is Series -> "ser_${series.seriesId}"
            is Progress -> "prog_${movie.streamId}"
            is EpisodeProgress -> "prog_ep_${episode.id}"
            is SeriesProgress -> "prog_ser_${series.seriesId}"
        }

    val title: String
        get() = when (this) {
            is Movie -> splitMediaTitle(movie.name).name
            is Series -> splitMediaTitle(series.name).name
            is Progress -> splitMediaTitle(movie.name).name
            is EpisodeProgress -> "${splitMediaTitle(seriesTitle).name} · S${episode.season} B${episode.episodeNum}"
            is SeriesProgress -> splitMediaTitle(series.name).name
        }

    /** Dikey (2:3) kapak; vitrinde kesilmeden gösterilir. */
    val posterUrl: String?
        get() = when (this) {
            is Movie -> movie.streamIcon
            is Series -> series.cover
            is Progress -> movie.streamIcon
            is EpisodeProgress -> coverUrl
            is SeriesProgress -> series.cover
        }?.takeIf { it.isNotBlank() }

    /** Yatay görsel; filmlerde sunucu vermez. */
    val backdropUrlOrNull: String?
        get() = when (this) {
            is Movie, is Progress -> null
            is Series -> series.backdropPath?.firstOrNull { it.isNotBlank() }
            is EpisodeProgress -> backdropUrl?.takeIf { it.isNotBlank() } ?: episode.info?.movieImage?.takeIf { it.isNotBlank() }
            is SeriesProgress -> series.backdropPath?.firstOrNull { it.isNotBlank() }
        }

    val year: String?
        get() = when (this) {
            is Movie -> splitMediaTitle(movie.name).year
            is Series -> releaseYear(series.releaseDate, series.name)
            is Progress -> splitMediaTitle(movie.name).year
            is EpisodeProgress -> splitMediaTitle(seriesTitle).year
            is SeriesProgress -> releaseYear(series.releaseDate, series.name)
        }

    val rating: String?
        get() = when (this) {
            is Movie -> formatSpotlightRating(movie.rating, movie.rating5Based)
            is Series -> formatSpotlightRating(series.rating, series.rating5Based)
            is Progress -> formatSpotlightRating(movie.rating, movie.rating5Based)
            is EpisodeProgress -> formatSpotlightRating(episode.info?.rating, null)
            is SeriesProgress -> formatSpotlightRating(series.rating, series.rating5Based)
        }

    val eyebrow: String
        get() = when (this) {
            is Movie -> "Film"
            is Series -> "Dizi"
            is Progress, is EpisodeProgress, is SeriesProgress -> "Kaldığın yerden"
        }

    val categorySubtitle: String?
        get() = when (this) {
            is Movie -> null
            is Series -> series.genre?.takeIf { it.isNotBlank() }?.substringBefore(",")?.trim()
            is Progress -> formatRemainingDuration(progress)
            is EpisodeProgress -> formatRemainingDuration(progress)
            is SeriesProgress -> formatRemainingDuration(progress)
        }

    val description: String?
        get() = when (this) {
            is Movie -> null
            is Series -> series.plot?.takeIf { it.isNotBlank() }
            is Progress -> null
            is EpisodeProgress -> episode.info?.plot?.takeIf { it.isNotBlank() }
                ?: episode.title.takeIf { it.isNotBlank() }
            is SeriesProgress -> series.plot?.takeIf { it.isNotBlank() }
        }

    val progressFraction: Float?
        get() = when (this) {
            is Progress -> progressFractionOf(progress)
            is EpisodeProgress -> progressFractionOf(progress)
            is SeriesProgress -> progressFractionOf(progress)
            else -> null
        }

    val primaryActionLabel: String
        get() = when (this) {
            is Progress, is EpisodeProgress, is SeriesProgress -> "Devam et"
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

private fun progressFractionOf(progress: WatchProgress): Float? =
    if (progress.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }

private fun epgProgressAt(epg: EpgProgram?, nowSec: Long): Float? {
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
 * Derin gece arka planı üzerinde kumanda odağına göre yumuşak Crossfade ile güncellenen vitrin kartı,
 * yatay rafları (Kaldığın Yerden, Favori Kanallar, Son İzlenen Kanallar, Son Eklenen Filmler,
 * Popüler Diziler, Favori Filmler, Favori Diziler).
 */
@Composable
fun DashboardScreen(viewModel: MainViewModel) {
    val isTvDevice = LocalIsTvDevice.current
    val continueWatchingMovies by viewModel.continueWatchingMovies.collectAsState()
    val currentPlayingEpisode by viewModel.currentPlayingEpisode.collectAsState()
    val currentSeriesInfo by viewModel.currentSeriesInfo.collectAsState()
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
    val totalVodCount = remember(vodCategories, newlyAddedVodList) {
        vodCategories.firstOrNull { it.categoryId == "all" }?.itemCount?.takeIf { it > 0 } ?: newlyAddedVodList.size
    }
    val totalSeriesCount = remember(seriesCategories, newlyAddedSeriesList) {
        seriesCategories.firstOrNull { it.categoryId == "all" }?.itemCount?.takeIf { it > 0 } ?: newlyAddedSeriesList.size
    }

    // Kaldığın Yerden Devam Et: filmler + varsa aktif dizi bölümü / kayıtlı dizi ilerlemeleri
    val continueWatchingItems = remember(
        continueWatchingMovies,
        currentPlayingEpisode,
        currentSeriesInfo,
        watchProgressMap,
        favoriteSeriesList,
        newlyAddedSeriesList
    ) {
        val merged = mutableListOf<ContinueWatchingItem>()
        val usedStreamIds = HashSet<Int>()

        continueWatchingMovies.forEach { (progress, movie) ->
            merged.add(ContinueWatchingItem.Movie(progress, movie))
            usedStreamIds.add(movie.streamId)
        }

        currentPlayingEpisode?.let { (episode, seriesTitle) ->
            val epId = episode.id.toIntOrNull()
            val prog = epId?.let { watchProgressMap[it.toString()] }
            if (prog != null && prog.positionMs > 10_000L && !prog.isWatched && usedStreamIds.add(prog.streamId)) {
                val backdrop = currentSeriesInfo?.info?.backdropPath?.firstOrNull { it.isNotBlank() }
                    ?: episode.info?.movieImage
                merged.add(ContinueWatchingItem.Episode(prog, episode, seriesTitle, backdrop, currentSeriesInfo?.info?.cover))
            }
        }

        val knownSeries = (favoriteSeriesList + newlyAddedSeriesList).distinctBy { it.seriesId }
        knownSeries.forEach { series ->
            val prog = watchProgressMap[series.seriesId.toString()]
            if (prog != null && prog.positionMs > 10_000L && !prog.isWatched && usedStreamIds.add(prog.streamId)) {
                merged.add(ContinueWatchingItem.Series(prog, series))
            }
        }

        merged.sortedByDescending { it.progress.timestamp }.take(12)
    }

    // Hero vitrin başlangıcı: yatay arkaplan görselli (backdrop) içeriği önceliklendir
    val initialSpotlight = remember(continueWatchingItems, newlyAddedVodList, newlyAddedSeriesList) {
        val firstContinue = continueWatchingItems.firstOrNull()
        when (firstContinue) {
            is ContinueWatchingItem.Movie -> SpotlightContent.Progress(firstContinue.progress, firstContinue.movie)
            is ContinueWatchingItem.Episode -> SpotlightContent.EpisodeProgress(
                firstContinue.progress,
                firstContinue.episode,
                firstContinue.seriesTitle,
                firstContinue.backdropUrl,
                firstContinue.coverUrl
            )
            is ContinueWatchingItem.Series -> SpotlightContent.SeriesProgress(firstContinue.progress, firstContinue.series)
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

    var pendingSpotlight by remember { mutableStateOf<SpotlightContent?>(null) }
    var displayedSpotlight by remember { mutableStateOf<SpotlightContent?>(null) }

    LaunchedEffect(pendingSpotlight) {
        val target = pendingSpotlight ?: return@LaunchedEffect
        delay(120L)
        displayedSpotlight = target
    }

    val activeSpotlight = displayedSpotlight ?: initialSpotlight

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

    val posterWidth = if (isTvDevice) 160.dp else 132.dp
    val shelfSpacing = if (isTvDevice) 24.dp else 12.dp
    val rowItemSpacing = if (isTvDevice) 14.dp else 12.dp
    // Kenar payı listenin değil satırların: raflar ekran kenarına kadar kayar, kartlar kenarda kesik durmaz
    val edge = if (isTvDevice) 12.dp else JawSizes.ScreenEdge
    val headerGap = if (isTvDevice) 10.dp else 0.dp
    val rowPadding = PaddingValues(horizontal = edge, vertical = if (isTvDevice) 8.dp else 0.dp)
    val headerModifier = Modifier.padding(start = edge, end = edge - 8.dp)

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = if (isTvDevice) 10.dp else 12.dp,
            bottom = if (isTvDevice) 28.dp else 24.dp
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
                            is SpotlightContent.EpisodeProgress -> viewModel.playSeriesEpisode(
                                activeSpotlight.episode,
                                activeSpotlight.seriesTitle,
                                resume = true
                            )
                            is SpotlightContent.SeriesProgress -> viewModel.loadSeriesDetail(activeSpotlight.series)
                        }
                    },
                    onDetailClick = {
                        when (activeSpotlight) {
                            is SpotlightContent.Movie -> viewModel.loadVodDetail(activeSpotlight.movie)
                            is SpotlightContent.Series -> viewModel.loadSeriesDetail(activeSpotlight.series)
                            is SpotlightContent.Progress -> viewModel.loadVodDetail(activeSpotlight.movie)
                            is SpotlightContent.EpisodeProgress -> viewModel.playSeriesEpisode(
                                activeSpotlight.episode,
                                activeSpotlight.seriesTitle,
                                resume = true
                            )
                            is SpotlightContent.SeriesProgress -> viewModel.loadSeriesDetail(activeSpotlight.series)
                        }
                    }
                )
            }
        }

        // 2. KALDIĞIN YERDEN DEVAM ET RAFI (Filmler + Diziler)
        // Telefonda ilk kayıt zaten vitrinde; aynı kart hemen altında tekrarlanmaz
        val continueShelf = if (isTvDevice || displayedSpotlight != null) continueWatchingItems else continueWatchingItems.drop(1)
        if (continueShelf.isNotEmpty()) {
            item(key = "continue_watching", contentType = "progress_shelf") {
                Column(verticalArrangement = Arrangement.spacedBy(headerGap)) {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Kaldığın yerden devam et",
                        count = continueShelf.size
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = Modifier.fillMaxWidth().focusRestorer()
                    ) {
                        items(continueShelf, key = { it.key }) { item ->
                            DashboardProgressCard(
                                title = item.title,
                                imageUrl = item.imageUrl,
                                progress = item.progress,
                                onFocusChange = { focused ->
                                    if (focused) {
                                        pendingSpotlight = when (item) {
                                            is ContinueWatchingItem.Movie -> SpotlightContent.Progress(item.progress, item.movie)
                                            is ContinueWatchingItem.Episode -> SpotlightContent.EpisodeProgress(
                                                item.progress,
                                                item.episode,
                                                item.seriesTitle,
                                                item.backdropUrl,
                                                item.coverUrl
                                            )
                                            is ContinueWatchingItem.Series -> SpotlightContent.SeriesProgress(item.progress, item.series)
                                        }
                                    }
                                },
                                onClick = {
                                    when (item) {
                                        is ContinueWatchingItem.Movie -> viewModel.playVod(item.movie, resume = true)
                                        is ContinueWatchingItem.Episode -> viewModel.playSeriesEpisode(
                                            item.episode,
                                            item.seriesTitle,
                                            resume = true
                                        )
                                        is ContinueWatchingItem.Series -> viewModel.loadSeriesDetail(item.series)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        // 3. FAVORİ KANALLAR RAFI (DashboardChannelCard)
        if (favoriteChannels.isNotEmpty()) {
            item(key = "favorite_channels", contentType = "channel_shelf") {
                Column(verticalArrangement = Arrangement.spacedBy(headerGap)) {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Favori kanallar",
                        count = favoriteChannelsAll.size,
                        onSeeAllClick = {
                            viewModel.selectedLiveCategory.value = "favorites"
                            viewModel.setSelectedHomeTab(HomeTab.LIVE_TV)
                        }
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = Modifier.fillMaxWidth().focusRestorer()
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

        // 4. SON İZLENEN CANLI KANALLAR RAFI
        if (recentChannelsLimited.isNotEmpty()) {
            item(key = "recent_channels", contentType = "channel_shelf") {
                Column(verticalArrangement = Arrangement.spacedBy(headerGap)) {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Son izlenen canlı kanallar",
                        count = recentChannels.size,
                        onSeeAllClick = { viewModel.setSelectedHomeTab(HomeTab.LIVE_TV) }
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = Modifier.fillMaxWidth().focusRestorer()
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

        // 5. SON EKLENEN FİLMLER RAFI
        if (newlyAddedVodList.isNotEmpty()) {
            item(key = "recent_vod", contentType = "poster_shelf") {
                Column(verticalArrangement = Arrangement.spacedBy(headerGap)) {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Son eklenen filmler",
                        count = totalVodCount,
                        onSeeAllClick = { viewModel.setSelectedHomeTab(HomeTab.MOVIES) }
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = Modifier.fillMaxWidth().focusRestorer()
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
                Column(verticalArrangement = Arrangement.spacedBy(headerGap)) {
                    ShelfSectionHeader(
                        modifier = headerModifier,
                        title = "Popüler ve yeni diziler",
                        count = totalSeriesCount,
                        onSeeAllClick = { viewModel.setSelectedHomeTab(HomeTab.SERIES) }
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(rowItemSpacing),
                        contentPadding = rowPadding,
                        modifier = Modifier.fillMaxWidth().focusRestorer()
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
                Column(verticalArrangement = Arrangement.spacedBy(headerGap)) {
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
                        modifier = Modifier.fillMaxWidth().focusRestorer()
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
                Column(verticalArrangement = Arrangement.spacedBy(headerGap)) {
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
                        modifier = Modifier.fillMaxWidth().focusRestorer()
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
                        scale = 1.03f,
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
                focusedBorderColor = if (primary) Color.White else JawColors.FocusBorder,
                shape = JawShapes.Medium,
                scale = 1.03f,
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
 * Kapağın kendi renklerinden zemin: çok küçük örneklenen kapak büyütülüp yumuşatılır, üstü karartılır.
 * Yazı kapağın değil bu düz zeminin üstüne geldiği için parlak kapakta da okunur.
 */
@Composable
private fun PosterAmbience(
    model: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val saturate = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.35f) }) }
    Box(modifier = modifier.clip(JawShapes.Hero)) {
        if (!model.isNullOrBlank()) {
            val request = remember(model) {
                ImageRequest.Builder(context)
                    .data(model)
                    .size(18, 27)
                    .precision(Precision.EXACT)
                    .memoryCacheKey("zemin:$model")
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = saturate,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(32.dp) else Modifier)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(JawColors.Background.copy(alpha = 0.66f))
        )
    }
}

/** Kesilmeden gösterilen 2:3 kapak. */
@Composable
private fun HeroPoster(
    model: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    AsyncShimmerImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        placeholderIcon = Icons.Default.Movie,
        modifier = modifier
            .aspectRatio(2f / 3f)
            .clip(JawShapes.Medium)
            .border(0.5.dp, JawColors.Border, JawShapes.Medium)
    )
}

/**
 * Vitrin paneli:
 * - Telefon ve tablet: kapak bütün hâliyle solda, ad ve bilgiler yanında, düğmeler altta.
 * - TV: yatay görsel varsa tam zemin; yoksa kapağın renkleri zemin, kapağın kendisi sağda.
 */
@Composable
private fun HeroPanel(
    spotlight: SpotlightContent,
    onPlayClick: () -> Unit,
    onDetailClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isTvDevice = LocalIsTvDevice.current
    val poster = spotlight.posterUrl ?: spotlight.backdropUrlOrNull

    if (!isTvDevice) {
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
                    HeroPoster(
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
                        Text(
                            text = spotlight.categorySubtitle ?: spotlight.eyebrow,
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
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
        return
    }

    // TV Yatay Vitrin (Crossfade yok -> hızlı D-pad kaydırmada 60fps akıcılık)
    val backdrop = spotlight.backdropUrlOrNull
    Card(
        shape = JawShapes.Hero,
        colors = CardDefaults.cardColors(containerColor = JawColors.SurfaceElevated),
        border = BorderStroke(0.5.dp, JawColors.Border),
        modifier = modifier
            .fillMaxWidth()
            .height(288.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (backdrop != null) {
                AsyncShimmerImage(
                    model = backdrop,
                    contentDescription = spotlight.title,
                    contentScale = ContentScale.Crop,
                    placeholderIcon = Icons.Default.Movie,
                    modifier = Modifier.fillMaxSize()
                )
                // Yazının geldiği sol ve alt bölge için karartma
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.0f to JawColors.Background.copy(alpha = 0.92f),
                                    0.45f to JawColors.Background.copy(alpha = 0.72f),
                                    0.8f to Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.4f to Color.Transparent,
                                    1.0f to JawColors.Background.copy(alpha = 0.7f)
                                )
                            )
                        )
                )
            } else {
                PosterAmbience(model = poster, modifier = Modifier.fillMaxSize())
                HeroPoster(
                    model = poster,
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(vertical = 22.dp)
                        .padding(end = 28.dp)
                        .fillMaxHeight()
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SpotlightMetadataLine(
                        eyebrow = spotlight.eyebrow,
                        year = spotlight.year,
                        rating = spotlight.rating,
                        subtitle = spotlight.categorySubtitle
                    )

                    Text(
                        text = spotlight.title,
                        color = JawColors.TextPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 31.sp,
                        modifier = Modifier.fillMaxWidth(0.68f)
                    )

                    spotlight.description?.let { desc ->
                        Text(
                            text = desc,
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Secondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 18.sp,
                            modifier = Modifier.fillMaxWidth(0.62f)
                        )
                    }

                    spotlight.progressFraction?.let { frac ->
                        JawProgressBar(
                            progress = { frac },
                            color = JawColors.Accent,
                            trackColor = JawColors.SurfaceAccent,
                            modifier = Modifier
                                .fillMaxWidth(0.35f)
                                .height(3.dp)
                                .clip(JawShapes.Pill)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HeroButton(spotlight.primaryActionLabel, Icons.Default.PlayArrow, true, onPlayClick)
                    HeroButton("Detay", Icons.Default.Info, false, onDetailClick)
                }
            }
        }
    }
}

@Composable
private fun SpotlightMetadataLine(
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
private fun DashboardChannelCard(
    channel: LiveStream,
    programTitle: String?,
    progress: Float?,
    isFavorite: Boolean,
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
                scale = 1.045f,
                onClick = onClick,
                onFocusStateChange = { isFocused = it },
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
private fun DashboardProgressCard(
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
                scale = 1.045f,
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
