package com.tivimax.player.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.catalog.TvContentEndPadding
import com.tivimax.player.ui.catalog.TvPinnedShelfScroll
import com.tivimax.player.ui.catalog.TvPosterShelf
import com.tivimax.player.ui.catalog.rememberShelfFocusRestore
import com.tivimax.player.ui.catalog.rememberShelfListState
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.MediaPosterCard
import com.tivimax.player.ui.components.PosterAmbience
import com.tivimax.player.ui.components.UncroppedPoster
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawButton
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.LocalLightMode
import com.tivimax.player.ui.search.ON_NOW_SHELF_ID
import com.tivimax.player.ui.search.OnNowTvShelf
import com.tivimax.player.ui.series.NewEpisodesShelfTv
import com.tivimax.player.ui.series.SHELF_NEW_EPISODES
import com.tivimax.player.ui.vm.NewEpisodeInfo
import com.tivimax.player.ui.vm.OnNowItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/** Ana sayfa raflarının içeriği; boş raf çizilmez. */
internal data class TvHomeShelves(
    val continueItems: List<ContinueWatchingItem>,
    val newEpisodes: List<NewEpisodeInfo>,
    val onNow: List<OnNowItem>,
    val recommendedMovies: List<VodStream>,
    val recommendedSeries: List<SeriesStream>,
    val favoriteChannels: List<LiveStream>,
    val recentChannels: List<LiveStream>,
    val newMovies: List<VodStream>,
    val newSeries: List<SeriesStream>,
    val favoriteMovies: List<VodStream>,
    val favoriteSeries: List<SeriesStream>,
    val favoriteChannelCount: Int,
    val recentChannelCount: Int,
    val movieCount: Int,
    val seriesCount: Int
)

private sealed interface TvHomeFocus {
    data class Media(val content: SpotlightContent) : TvHomeFocus
    data class Channel(val channel: LiveStream) : TvHomeFocus
}

// Raf kimlikleri; dönüşte odak aynı rafa verilir
private const val SHELF_CONTINUE = "continue"
private const val SHELF_FAV_CHANNELS = "fav_channels"
private const val SHELF_RECENT_CHANNELS = "recent_channels"
private const val SHELF_FOR_YOU_MOVIES = "for_you_movies"
private const val SHELF_FOR_YOU_SERIES = "for_you_series"
private const val SHELF_NEW_MOVIES = "new_movies"
private const val SHELF_NEW_SERIES = "new_series"
private const val SHELF_FAV_MOVIES = "fav_movies"
private const val SHELF_FAV_SERIES = "fav_series"

private const val FAVORITE_SHELF_ITEMS = 18

/** Hızlı gezerken her kart için vitrin değişmez, imleç durunca değişir. */
private const val HERO_SETTLE_MS = 120L

/** Liste açılırken "burası boş" yazısı bir an görünüp kaybolmasın. */
private const val EMPTY_HINT_DELAY_MS = 1_500L

private val HeroHeight = 236.dp
private val BackdropHeight = 372.dp
private val ContentEdge = 28.dp // TvPosterShelf başlığı ve ilk kartıyla aynı hiza
private val PosterWidth = 120.dp

/**
 * TV ana sayfası (G-035): üstte yerinde duran büyük vitrin, altında kayan raflar. Vitrin odak almaz; imleç hangi
 * karttaysa onu anlatır. Odaktaki raf hep vitrinin hemen altına oturur.
 */
@Composable
internal fun TvHomeScreen(
    viewModel: MainViewModel,
    shelves: TvHomeShelves,
    initialSpotlight: SpotlightContent?,
    nowSec: Long
) {
    val epgSummaryMap by viewModel.epgSummaryMap.collectAsState()
    val focusedVodInfo by viewModel.focusedVodInfo.collectAsState()

    var pendingFocus by remember { mutableStateOf<TvHomeFocus?>(null) }
    var shownFocus by remember { mutableStateOf<TvHomeFocus?>(null) }
    LaunchedEffect(pendingFocus) {
        val target = pendingFocus ?: return@LaunchedEffect
        delay(HERO_SETTLE_MS)
        shownFocus = target
    }

    // Raftan düşen bölüm (kilit kapandı, dizi gizlendi) vitrinde de kalmaz
    val activeFocus = shownFocus?.takeUnless { shown ->
        val episode = (shown as? TvHomeFocus.Media)?.content as? SpotlightContent.EpisodeProgress
        episode != null && shelves.continueItems.none { it.key == episode.key }
    } ?: initialSpotlight?.let { TvHomeFocus.Media(it) }
        ?: (shelves.favoriteChannels.firstOrNull() ?: shelves.recentChannels.firstOrNull())?.let { TvHomeFocus.Channel(it) }

    val hero = when (activeFocus) {
        is TvHomeFocus.Media -> {
            val info = focusedVodInfo?.takeIf { it.first == activeFocus.content.movieId }?.second
            remember(activeFocus, info) { tvHomeHeroOf(activeFocus.content, info) }
        }
        is TvHomeFocus.Channel -> {
            val epg = epgSummaryMap[activeFocus.channel.streamId]
            remember(activeFocus, epg, nowSec) { tvHomeHeroOf(activeFocus.channel, epg, nowSec) }
        }
        null -> null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (hero != null) {
            TvHomeBackdrop(
                hero = hero,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxWidth(0.74f)
                    .height(BackdropHeight)
            )
        }
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HeroHeight)
                    .padding(start = ContentEdge, top = 24.dp, bottom = 14.dp),
                contentAlignment = Alignment.BottomStart
            ) {
                if (hero != null) TvHomeHeroText(hero, Modifier.fillMaxWidth(0.58f))
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(end = TvContentEndPadding)
            ) {
                TvHomeShelfList(viewModel = viewModel, shelves = shelves, nowSec = nowSec, onFocus = { pendingFocus = it })
            }
        }
        TvHomeClock(
            nowSec = nowSec,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 22.dp, end = ContentEdge)
        )
    }
}

@Composable
private fun TvHomeClock(nowSec: Long, modifier: Modifier = Modifier) {
    val format = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    Text(
        text = format.format(Date(nowSec * 1000L)),
        color = JawColors.TextPrimary,
        fontSize = JawText.BodyProminent,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = modifier
            .clip(JawShapes.Pill)
            .background(JawColors.OverlayPill)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    )
}

/** Vitrin görseli: sol ve alt kenarı zemine karışır, yazı ve raflar düz zeminde okunur. */
@Composable
private fun TvHomeBackdrop(hero: TvHomeHero, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val isLightMode = LocalLightMode.current
    val background = JawColors.Background
    val sideFade = remember(background) {
        Brush.horizontalGradient(
            0.0f to background,
            0.3f to background.copy(alpha = 0.78f),
            0.75f to background.copy(alpha = 0f)
        )
    }
    val bottomFade = remember(background) {
        Brush.verticalGradient(
            0.35f to background.copy(alpha = 0f),
            0.72f to background.copy(alpha = 0.82f),
            1.0f to background
        )
    }
    Box(modifier = modifier) {
        if (hero.backdropUrl != null) {
            val request = remember(hero.backdropUrl, isLightMode) {
                ImageRequest.Builder(context)
                    .data(hero.backdropUrl)
                    .crossfade(!isLightMode)
                    .allowRgb565(isLightMode)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize()
            )
        } else if (hero.posterUrl != null) {
            PosterAmbience(model = hero.posterUrl, modifier = Modifier.fillMaxSize())
        }
        Box(modifier = Modifier.fillMaxSize().background(sideFade))
        Box(modifier = Modifier.fillMaxSize().background(bottomFade))

        // Yatay görsel yoksa kapak ya da kanal logosu bütün hâliyle sağda durur
        val side = Modifier
            .align(Alignment.TopEnd)
            .padding(end = 128.dp)
        if (hero.backdropUrl == null && hero.posterUrl != null) {
            UncroppedPoster(
                model = hero.posterUrl,
                contentDescription = null,
                modifier = side.padding(top = 24.dp).height(198.dp)
            )
        } else if (hero.logoUrl != null) {
            AsyncShimmerImage(
                model = hero.logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                placeholderIcon = Icons.Default.Tv,
                modifier = side
                    .padding(top = 56.dp)
                    .size(width = 224.dp, height = 126.dp)
                    .clip(JawShapes.Large)
                    .background(JawColors.SurfaceElevated)
                    .padding(22.dp)
            )
        }
    }
}

@Composable
private fun TvHomeHeroText(hero: TvHomeHero, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = hero.title,
            color = JawColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.4).sp,
            lineHeight = 31.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        SpotlightMetadataLine(
            eyebrow = hero.label,
            year = hero.year,
            rating = hero.rating,
            subtitle = hero.details.joinToString(" · ")
        )
        if (hero.description != null) {
            Text(
                text = hero.description,
                color = JawColors.TextSecondary,
                fontSize = JawText.Body,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (hero.progress != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                JawProgressBar(
                    progress = { hero.progress },
                    color = JawColors.Accent,
                    trackColor = JawColors.TextPrimary.copy(alpha = 0.2f),
                    modifier = Modifier
                        .width(200.dp)
                        .height(4.dp)
                )
                if (hero.progressText != null) {
                    Text(
                        text = hero.progressText,
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Secondary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun TvHomeShelfList(
    viewModel: MainViewModel,
    shelves: TvHomeShelves,
    nowSec: Long,
    onFocus: (TvHomeFocus) -> Unit
) {
    val store = viewModel.catalogPositions
    val shelfIds = remember(shelves) {
        listOfNotNull(
            SHELF_CONTINUE.takeIf { shelves.continueItems.isNotEmpty() },
            SHELF_NEW_EPISODES.takeIf { shelves.newEpisodes.isNotEmpty() },
            ON_NOW_SHELF_ID.takeIf { shelves.onNow.isNotEmpty() },
            SHELF_RECENT_CHANNELS.takeIf { shelves.recentChannels.isNotEmpty() },
            SHELF_FAV_CHANNELS.takeIf { shelves.favoriteChannels.isNotEmpty() },
            SHELF_FOR_YOU_MOVIES.takeIf { shelves.recommendedMovies.isNotEmpty() },
            SHELF_FOR_YOU_SERIES.takeIf { shelves.recommendedSeries.isNotEmpty() },
            SHELF_NEW_MOVIES.takeIf { shelves.newMovies.isNotEmpty() },
            SHELF_NEW_SERIES.takeIf { shelves.newSeries.isNotEmpty() },
            SHELF_FAV_MOVIES.takeIf { shelves.favoriteMovies.isNotEmpty() },
            SHELF_FAV_SERIES.takeIf { shelves.favoriteSeries.isNotEmpty() }
        )
    }
    if (shelfIds.isEmpty()) {
        TvHomeEmpty(onOpenGuide = { viewModel.setSelectedHomeTab(HomeTab.LIVE_TV) })
        return
    }

    val listState = rememberShelfListState(store, "home:tv")
    val restore = rememberShelfFocusRestore("home", store, true, listState, shelfIds)

    // Raflar ayrı ayrı yüklenir. En üstteki raf sonradan gelirse liste ona kaymaz, raf yukarıda gizli kalırdı;
    // kullanıcı henüz tuşa basmadıysa liste ve imleç başa alınır.
    var hasMoved by remember { mutableStateOf(false) }
    var listHasFocus by remember { mutableStateOf(false) }
    var lateFirstShelf by remember { mutableStateOf<String?>(null) }
    val firstShelf = shelfIds.first()
    val openingShelf = remember { mutableStateOf(firstShelf) }
    LaunchedEffect(firstShelf) {
        if (firstShelf == openingShelf.value) return@LaunchedEffect
        openingShelf.value = firstShelf
        if (hasMoved || restore.target != null) return@LaunchedEffect
        listState.scrollToItem(0)
        if (listHasFocus) lateFirstShelf = firstShelf
    }
    val restoreIndexOf: (String, List<Int>) -> Int? = { shelfId, itemIds ->
        // Raf başlıkları odak almaz: açılan kart raftan düştüyse ilk karta dönülür
        if (lateFirstShelf != null) 0.takeIf { shelfId == lateFirstShelf }
        else restore.target?.indexIn(shelfId, itemIds)?.coerceAtLeast(0)
    }
    val onRestored: () -> Unit = { if (lateFirstShelf != null) lateFirstShelf = null else restore.done() }

    TvPinnedShelfScroll(enabled = true) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { listHasFocus = it.hasFocus }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) hasMoved = true
                    false
                },
            // Son raf da vitrinin altına oturabilsin
            contentPadding = PaddingValues(bottom = 56.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (shelves.continueItems.isNotEmpty()) {
                item(key = SHELF_CONTINUE, contentType = "progress_shelf") {
                    TvPosterShelf(
                        title = "Kaldığın yerden devam et",
                        count = null,
                        items = shelves.continueItems,
                        itemKey = { _, item -> item.key },
                        posterWidth = 240.dp,
                        onSeeAllClick = null,
                        restoreIndex = restoreIndexOf(SHELF_CONTINUE, shelves.continueItems.map { it.progress.streamId }),
                        onFocusRestored = onRestored
                    ) { item ->
                        DashboardProgressCard(
                            title = item.title,
                            imageUrl = item.imageUrl,
                            progress = item.progress,
                            onFocusChange = { focused ->
                                if (focused) {
                                    onFocus(TvHomeFocus.Media(item.toSpotlight()))
                                    if (item is ContinueWatchingItem.Movie) viewModel.prefetchVodDetail(item.movie)
                                }
                            },
                            onClick = {
                                restore.remember(SHELF_CONTINUE, item.progress.streamId)
                                when (item) {
                                    is ContinueWatchingItem.Movie -> viewModel.playVod(item.movie, resume = true)
                                    is ContinueWatchingItem.Episode -> viewModel.resumeEpisode(item.ref, item.series)
                                }
                            }
                        )
                    }
                }
            }
            if (shelves.newEpisodes.isNotEmpty()) {
                item(key = SHELF_NEW_EPISODES, contentType = "poster_shelf") {
                    val favoriteIds by viewModel.favoriteSeriesIds.collectAsState()
                    NewEpisodesShelfTv(
                        items = shelves.newEpisodes,
                        favoriteIds = favoriteIds,
                        restoreIndex = restoreIndexOf(SHELF_NEW_EPISODES, shelves.newEpisodes.map { it.series.seriesId }),
                        onFocusRestored = onRestored,
                        onFocus = {
                            onFocus(TvHomeFocus.Media(SpotlightContent.Series(it)))
                            viewModel.prefetchSeriesDetail(it)
                        },
                        onOpen = { series ->
                            // Tek kartsa raf kapanır; dönüşte odak başka rafa verilir
                            val other = shelfIds.firstOrNull { it != SHELF_NEW_EPISODES }
                            if (shelves.newEpisodes.size == 1 && other != null) restore.remember(other, null)
                            else restore.remember(SHELF_NEW_EPISODES, series.seriesId)
                            viewModel.loadSeriesDetail(series)
                        }
                    )
                }
            }
            if (shelves.onNow.isNotEmpty()) {
                item(key = ON_NOW_SHELF_ID, contentType = "on_now_shelf") {
                    OnNowTvShelf(
                        items = shelves.onNow,
                        nowMs = nowSec * 1000L,
                        restoreIndex = restoreIndexOf(ON_NOW_SHELF_ID, shelves.onNow.map { it.channel.streamId }),
                        onFocusRestored = onRestored,
                        onFocus = {
                            // Vitrin program bilgisini buradan okur; raftaki kanal önceden yüklenmemiş olabilir
                            viewModel.loadEpgSummariesBatch(listOf(it.channel.streamId))
                            onFocus(TvHomeFocus.Channel(it.channel))
                        },
                        onOpen = {
                            restore.remember(ON_NOW_SHELF_ID, it.channel.streamId)
                            viewModel.playLiveChannel(it.channel)
                        }
                    )
                }
            }
            if (shelves.recentChannels.isNotEmpty()) {
                item(key = SHELF_RECENT_CHANNELS, contentType = "channel_shelf") {
                    TvHomeChannelShelf(
                        viewModel = viewModel,
                        title = "Son izlenen canlı kanallar",
                        count = shelves.recentChannelCount,
                        channels = shelves.recentChannels,
                        nowSec = nowSec,
                        restoreIndex = restoreIndexOf(SHELF_RECENT_CHANNELS, shelves.recentChannels.map { it.streamId }),
                        onFocusRestored = onRestored,
                        onFocus = onFocus,
                        onOpen = { restore.remember(SHELF_RECENT_CHANNELS, it.streamId) },
                        onSeeAll = { viewModel.openLiveGroup("recents") }
                    )
                }
            }
            if (shelves.favoriteChannels.isNotEmpty()) {
                item(key = SHELF_FAV_CHANNELS, contentType = "channel_shelf") {
                    TvHomeChannelShelf(
                        viewModel = viewModel,
                        title = "Favori kanallar",
                        count = shelves.favoriteChannelCount,
                        channels = shelves.favoriteChannels,
                        nowSec = nowSec,
                        restoreIndex = restoreIndexOf(SHELF_FAV_CHANNELS, shelves.favoriteChannels.map { it.streamId }),
                        onFocusRestored = onRestored,
                        onFocus = onFocus,
                        onOpen = { restore.remember(SHELF_FAV_CHANNELS, it.streamId) },
                        onSeeAll = { viewModel.openLiveGroup("favorites") }
                    )
                }
            }
            if (shelves.recommendedMovies.isNotEmpty()) {
                item(key = SHELF_FOR_YOU_MOVIES, contentType = "poster_shelf") {
                    TvHomeMovieShelf(
                        viewModel = viewModel,
                        title = "Sana özel filmler",
                        count = null,
                        movies = shelves.recommendedMovies,
                        restoreIndex = restoreIndexOf(SHELF_FOR_YOU_MOVIES, shelves.recommendedMovies.map { it.streamId }),
                        onFocusRestored = onRestored,
                        onFocus = onFocus,
                        onOpen = { restore.remember(SHELF_FOR_YOU_MOVIES, it.streamId) },
                        onSeeAll = null
                    )
                }
            }
            if (shelves.recommendedSeries.isNotEmpty()) {
                item(key = SHELF_FOR_YOU_SERIES, contentType = "poster_shelf") {
                    TvHomeSeriesShelf(
                        viewModel = viewModel,
                        title = "Sana özel diziler",
                        count = null,
                        series = shelves.recommendedSeries,
                        restoreIndex = restoreIndexOf(SHELF_FOR_YOU_SERIES, shelves.recommendedSeries.map { it.seriesId }),
                        onFocusRestored = onRestored,
                        onFocus = onFocus,
                        onOpen = { restore.remember(SHELF_FOR_YOU_SERIES, it.seriesId) },
                        onSeeAll = null
                    )
                }
            }
            if (shelves.newMovies.isNotEmpty()) {
                item(key = SHELF_NEW_MOVIES, contentType = "poster_shelf") {
                    TvHomeMovieShelf(
                        viewModel = viewModel,
                        title = "Son eklenen filmler",
                        count = shelves.movieCount,
                        movies = shelves.newMovies,
                        restoreIndex = restoreIndexOf(SHELF_NEW_MOVIES, shelves.newMovies.map { it.streamId }),
                        onFocusRestored = onRestored,
                        onFocus = onFocus,
                        onOpen = { restore.remember(SHELF_NEW_MOVIES, it.streamId) },
                        onSeeAll = { viewModel.openNewestMovies() }
                    )
                }
            }
            if (shelves.newSeries.isNotEmpty()) {
                item(key = SHELF_NEW_SERIES, contentType = "poster_shelf") {
                    TvHomeSeriesShelf(
                        viewModel = viewModel,
                        title = "Popüler ve yeni diziler",
                        count = shelves.seriesCount,
                        series = shelves.newSeries,
                        restoreIndex = restoreIndexOf(SHELF_NEW_SERIES, shelves.newSeries.map { it.seriesId }),
                        onFocusRestored = onRestored,
                        onFocus = onFocus,
                        onOpen = { restore.remember(SHELF_NEW_SERIES, it.seriesId) },
                        onSeeAll = { viewModel.openNewestSeries() }
                    )
                }
            }
            if (shelves.favoriteMovies.isNotEmpty()) {
                item(key = SHELF_FAV_MOVIES, contentType = "poster_shelf") {
                    TvHomeMovieShelf(
                        viewModel = viewModel,
                        title = "Favori filmler",
                        count = shelves.favoriteMovies.size,
                        movies = remember(shelves.favoriteMovies) { shelves.favoriteMovies.take(FAVORITE_SHELF_ITEMS) },
                        restoreIndex = restoreIndexOf(SHELF_FAV_MOVIES, shelves.favoriteMovies.map { it.streamId }),
                        onFocusRestored = onRestored,
                        onFocus = onFocus,
                        onOpen = { restore.remember(SHELF_FAV_MOVIES, it.streamId) },
                        onSeeAll = {
                            store.save("fav:sekme", 1, 0)
                            viewModel.setSelectedHomeTab(HomeTab.FAVORITES)
                        }
                    )
                }
            }
            if (shelves.favoriteSeries.isNotEmpty()) {
                item(key = SHELF_FAV_SERIES, contentType = "poster_shelf") {
                    TvHomeSeriesShelf(
                        viewModel = viewModel,
                        title = "Favori diziler",
                        count = shelves.favoriteSeries.size,
                        series = remember(shelves.favoriteSeries) { shelves.favoriteSeries.take(FAVORITE_SHELF_ITEMS) },
                        restoreIndex = restoreIndexOf(SHELF_FAV_SERIES, shelves.favoriteSeries.map { it.seriesId }),
                        onFocusRestored = onRestored,
                        onFocus = onFocus,
                        onOpen = { restore.remember(SHELF_FAV_SERIES, it.seriesId) },
                        onSeeAll = {
                            store.save("fav:sekme", 2, 0)
                            viewModel.setSelectedHomeTab(HomeTab.FAVORITES)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TvHomeChannelShelf(
    viewModel: MainViewModel,
    title: String,
    count: Int,
    channels: List<LiveStream>,
    nowSec: Long,
    restoreIndex: Int?,
    onFocusRestored: () -> Unit,
    onFocus: (TvHomeFocus) -> Unit,
    onOpen: (LiveStream) -> Unit,
    onSeeAll: () -> Unit
) {
    val epgSummaryMap by viewModel.epgSummaryMap.collectAsState()
    val favoriteIds by viewModel.favoriteLiveIds.collectAsState()
    TvPosterShelf(
        title = title,
        count = count,
        items = channels,
        itemKey = { _, channel -> channel.streamId },
        posterWidth = 212.dp,
        onSeeAllClick = null,
        restoreIndex = restoreIndex,
        onFocusRestored = onFocusRestored,
        trailingContent = { SeeAllCard(width = 132.dp, height = 118.dp, onClick = onSeeAll) }
    ) { channel ->
        val epg = epgSummaryMap[channel.streamId]
        DashboardChannelCard(
            channel = channel,
            programTitle = epg?.getDecodedTitle() ?: channel.currentProgram,
            progress = epgProgressAt(epg, nowSec),
            isFavorite = favoriteIds.contains(channel.streamId.toString()),
            onFocusChange = { if (it) onFocus(TvHomeFocus.Channel(channel)) },
            onClick = {
                onOpen(channel)
                viewModel.playLiveChannel(channel)
            }
        )
    }
}

@Composable
private fun TvHomeMovieShelf(
    viewModel: MainViewModel,
    title: String,
    count: Int?,
    movies: List<VodStream>,
    restoreIndex: Int?,
    onFocusRestored: () -> Unit,
    onFocus: (TvHomeFocus) -> Unit,
    onOpen: (VodStream) -> Unit,
    onSeeAll: (() -> Unit)?
) {
    val watchProgressMap by viewModel.watchProgressMap.collectAsState()
    val favoriteIds by viewModel.favoriteVodIds.collectAsState()
    TvPosterShelf(
        title = title,
        count = count,
        items = movies,
        itemKey = { _, movie -> movie.streamId },
        posterWidth = PosterWidth,
        onSeeAllClick = null,
        restoreIndex = restoreIndex,
        onFocusRestored = onFocusRestored,
        trailingContent = onSeeAll?.let { { SeeAllCard(width = PosterWidth, height = PosterWidth * 1.5f, onClick = it) } }
    ) { movie ->
        MediaPosterCard(
            imageUrl = movie.streamIcon,
            title = movie.name,
            subtitle = "",
            rating = movie.rating ?: movie.rating5Based?.let { String.format(Locale.US, "%.1f", it * 2) },
            watchProgress = watchProgressMap[movie.streamId.toString()]?.let { progressFractionOf(it) } ?: 0f,
            isFavorite = favoriteIds.contains(movie.streamId.toString()),
            onFocusChange = { focused ->
                if (focused) {
                    onFocus(TvHomeFocus.Media(SpotlightContent.Movie(movie)))
                    viewModel.prefetchVodDetail(movie)
                }
            },
            onClick = {
                onOpen(movie)
                viewModel.loadVodDetail(movie)
            }
        )
    }
}

@Composable
private fun TvHomeSeriesShelf(
    viewModel: MainViewModel,
    title: String,
    count: Int?,
    series: List<SeriesStream>,
    restoreIndex: Int?,
    onFocusRestored: () -> Unit,
    onFocus: (TvHomeFocus) -> Unit,
    onOpen: (SeriesStream) -> Unit,
    onSeeAll: (() -> Unit)?
) {
    val favoriteIds by viewModel.favoriteSeriesIds.collectAsState()
    TvPosterShelf(
        title = title,
        count = count,
        items = series,
        itemKey = { _, item -> item.seriesId },
        posterWidth = PosterWidth,
        onSeeAllClick = null,
        restoreIndex = restoreIndex,
        onFocusRestored = onFocusRestored,
        trailingContent = onSeeAll?.let { { SeeAllCard(width = PosterWidth, height = PosterWidth * 1.5f, onClick = it) } }
    ) { item ->
        MediaPosterCard(
            imageUrl = item.cover,
            title = item.name,
            subtitle = "",
            rating = item.rating ?: item.rating5Based?.let { String.format(Locale.US, "%.1f", it * 2) },
            isFavorite = favoriteIds.contains(item.seriesId.toString()),
            onFocusChange = { focused ->
                if (focused) {
                    onFocus(TvHomeFocus.Media(SpotlightContent.Series(item)))
                    viewModel.prefetchSeriesDetail(item)
                }
            },
            onClick = {
                onOpen(item)
                viewModel.loadSeriesDetail(item)
            }
        )
    }
}

/** Rafın sonundaki "Tümünü gör" kartı; başlıkta ayrı düğme olmadığı için raflar arasında tek basışla geçilir. */
@Composable
private fun SeeAllCard(width: Dp, height: Dp, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(JawShapes.Medium)
            .background(if (isFocused) JawColors.SurfaceVariant else JawColors.SurfaceElevated)
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = JawShapes.Medium,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isFocused) JawColors.Accent else JawColors.SurfaceAccent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = if (isFocused) JawColors.OnAccent else JawColors.TextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
        Text(
            text = "Tümünü gör",
            color = JawColors.TextPrimary,
            fontSize = JawText.Secondary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/** Henüz hiçbir şey izlenmemiş ve film ya da dizi de yoksa (ör. yalnız kanal içeren liste). */
@Composable
private fun TvHomeEmpty(onOpenGuide: () -> Unit) {
    var isVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(EMPTY_HINT_DELAY_MS)
        isVisible = true
    }
    if (!isVisible) return
    Column(
        modifier = Modifier.padding(start = ContentEdge),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Ana sayfan izledikçe dolacak",
            color = JawColors.TextPrimary,
            fontSize = JawText.ScreenTitle,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Son izlediğin kanallar, favorilerin ve yarım kalanlar burada görünür.",
            color = JawColors.TextSecondary,
            fontSize = JawText.Body
        )
        Spacer(modifier = Modifier.height(8.dp))
        JawButton(text = "TV rehberini aç", icon = Icons.Default.Tv, onClick = onOpenGuide)
    }
}
