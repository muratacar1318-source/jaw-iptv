@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.tivimax.player.ui.series

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.data.model.SeriesEpisode
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.preferences.WatchProgress
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.MediaPosterCard
import com.tivimax.player.ui.components.PosterAmbience
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.extractQualityBadges
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawButton
import com.tivimax.player.ui.design.JawButtonVariant
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.isWideLayout
import com.tivimax.player.ui.design.jawBackdrop
import com.tivimax.player.ui.vod.DetailDotMetadataRow
import com.tivimax.player.ui.vod.DetailHairlineMetaList
import com.tivimax.player.ui.vod.DetailMobileBackButton
import com.tivimax.player.ui.vod.DetailPosterHero
import com.tivimax.player.ui.vod.DetailScrolledBar
import com.tivimax.player.ui.vod.DetailSimilarShelf
import com.tivimax.player.ui.vod.MobileSecondaryActionButton
import com.tivimax.player.ui.vod.JawBackButton
import com.tivimax.player.ui.vod.DetailHeading
import com.tivimax.player.ui.vod.DetailFullPlot
import com.tivimax.player.ui.vod.DetailInfoPanel
import com.tivimax.player.ui.vod.DetailFactRow
import com.tivimax.player.ui.vod.formatVodDuration
import com.tivimax.player.util.LocalIsTvDevice
import com.tivimax.player.util.UserMessages
import com.tivimax.player.util.episodeNameOnly
import com.tivimax.player.util.splitMediaTitle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeriesDetailScreen(
    series: SeriesStream,
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    // Benzerlerden açılan sayfadan geri dönünce bilgi alanında kapanan sayfanın bilgisi kalırdı
    val goBack: () -> Unit = {
        onBack()
        (viewModel.currentScreen.value as? Screen.SeriesDetail)?.let { viewModel.loadSeriesDetail(it.seriesStream) }
    }
    BackHandler { goBack() }

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isTv = LocalIsTvDevice.current
    val isWideScreen = isWideLayout()
    val isMobilePortrait = !isTv && !isWideScreen
    // Küçük tablette boşluk ve afiş küçülür ki başlık, düğmeler ve özet sığsın
    val isCompactWide = !isTv && configuration.screenWidthDp < 840

    val seriesInfoResponse by viewModel.currentSeriesInfo.collectAsState()
    val isDetailLoading by viewModel.seriesDetailLoading.collectAsState()
    val detailError by viewModel.seriesDetailError.collectAsState()
    val episodesMap = seriesInfoResponse?.episodes ?: emptyMap()
    val watchProgressMap by viewModel.watchProgressMap.collectAsState()
    val favoriteSeriesIds by viewModel.favoriteSeriesIds.collectAsState()
    val isFavorite = favoriteSeriesIds.contains(series.seriesId.toString())

    val playButtonFocusRequester = remember { FocusRequester() }

    val seasonKeys = remember(episodesMap) {
        sortSeasonKeys(episodesMap.keys)
    }
    val totalEpisodeCount = remember(episodesMap) {
        episodesMap.values.sumOf { it.size }
    }

    val resumeEpisode = remember(episodesMap, seasonKeys, watchProgressMap) {
        resumeEpisodeOf(seasonKeys.flatMap { episodesMap[it] ?: emptyList() }, watchProgressMap)
    }

    var selectedSeason by remember(seasonKeys) {
        mutableStateOf(
            viewModel.lastSelectedSeasonBySeries[series.seriesId]?.takeIf { it in seasonKeys }
                ?: resumeEpisode?.season?.toString()?.takeIf { it in seasonKeys }
                ?: seasonKeys.firstOrNull() ?: "1"
        )
    }
    LaunchedEffect(selectedSeason, seasonKeys) {
        if (selectedSeason in seasonKeys) {
            viewModel.lastSelectedSeasonBySeries[series.seriesId] = selectedSeason
        }
    }

    val episodesForSeason = remember(episodesMap, selectedSeason) {
        episodesMap[selectedSeason] ?: emptyList()
    }
    val primaryEp = resumeEpisode ?: episodesForSeason.firstOrNull()
    val primaryProg = primaryEp?.let { watchProgressMap[it.id] }
    val hasPrimaryProg = primaryProg != null &&
        !primaryProg.isWatched &&
        primaryProg.positionMs > 10_000L &&
        primaryProg.durationMs > 0L

    // Dizi bölümü akıllı ön ısıtma (primaryEp hedeflenir)
    DisposableEffect(series.seriesId, primaryEp?.id) {
        if (primaryEp != null && series.seriesId !in listOf(101, 102, 103, 201)) {
            val urls = viewModel.repository.buildSeriesStreamUrls(primaryEp.id, primaryEp.containerExtension)
            val firstUrl = urls.firstOrNull()
            if (!firstUrl.isNullOrBlank()) {
                viewModel.vodPrewarmer.schedulePrewarm(firstUrl, primaryEp.id.toIntOrNull())
            }
        }
        onDispose {
            viewModel.vodPrewarmer.cancelAll("ekrandan çıkıldı / bölüm değişti")
        }
    }

    // G-080: Elle izlendi işareti. Bölüme uzun basınca (TV'de OK'a uzun basınca) küçük menü açılır.
    var watchMenuEpisode by remember(series.seriesId) { mutableStateOf<SeriesEpisode?>(null) }
    val seasonAllWatched = remember(episodesForSeason, watchProgressMap) {
        episodesForSeason.isNotEmpty() && episodesForSeason.all { watchProgressMap[it.id]?.isWatched == true }
    }
    val onToggleSeasonWatched: () -> Unit = {
        viewModel.setEpisodesWatched(episodesForSeason, watched = !seasonAllWatched)
    }
    watchMenuEpisode?.let { menuEpisode ->
        val menuProgress = watchProgressMap[menuEpisode.id]
        val menuIsWatched = menuProgress?.isWatched == true
        val confirmFocusRequester = remember(menuEpisode.id) { FocusRequester() }
        LaunchedEffect(menuEpisode.id) {
            delay(120)
            confirmFocusRequester.requestFocusSafely()
        }
        val menuTitle = menuEpisode.title.trim().takeIf { it.isNotBlank() }
        val menuTextSlot: (@Composable () -> Unit)? = menuTitle?.let { titleText ->
            @Composable {
                Text(
                    text = titleText,
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        AlertDialog(
            onDismissRequest = { watchMenuEpisode = null },
            containerColor = JawColors.SurfaceElevated,
            shape = JawShapes.Large,
            title = {
                Text(
                    text = "${seasonLabel(menuEpisode.season.toString())} · Bölüm ${menuEpisode.episodeNum}",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold
                )
            },
            text = menuTextSlot,
            confirmButton = {
                JawButton(
                    text = if (menuIsWatched) "İzlenmedi yap" else "İzlendi olarak işaretle",
                    icon = if (menuIsWatched) Icons.Default.RemoveCircleOutline else Icons.Default.CheckCircleOutline,
                    variant = JawButtonVariant.PRIMARY,
                    modifier = Modifier.focusRequester(confirmFocusRequester),
                    onClick = {
                        val epId = menuEpisode.id.toIntOrNull()
                        if (epId != null) {
                            val knownDuration = menuProgress?.durationMs?.takeIf { it > 0L }
                                ?: menuEpisode.info?.durationSecs?.takeIf { it > 0L }?.times(1000L)
                                ?: 0L
                            viewModel.setWatched(epId, watched = !menuIsWatched, durationMs = knownDuration, isEpisode = true)
                        }
                        watchMenuEpisode = null
                    }
                )
            },
            dismissButton = {
                JawButton(
                    text = "Vazgeç",
                    variant = JawButtonVariant.TEXT,
                    onClick = { watchMenuEpisode = null }
                )
            }
        )
    }

    // 1-Tık Kumanda Garantisi: TV / geniş ekranda kullanıcı odağı başka öğeye taşımadıysa Oynat / Devam et butonuna güvenli odak ver
    val isTvDevice = com.tivimax.player.util.LocalIsTvDevice.current
    val detailListState = rememberLazyListState()
    val returnEpisodeFocusRequester = remember { FocusRequester() }
    val returnEpisodeId = remember(series.seriesId, episodesForSeason) {
        viewModel.returnToEpisode?.takeIf { it.first == series.seriesId }?.second?.let { openedId ->
            // Kendiliğinden sonraki bölüme geçildiyse en son oynayan bölüm esas alınır
            val lastPlayedId = viewModel.currentPlayingEpisode.value?.first?.id
            episodesForSeason.firstOrNull { it.id == lastPlayedId }?.id ?: openedId
        }
    }
    var userMovedFocus by remember(series.seriesId) { mutableStateOf(false) }
    var initialFocusApplied by remember(series.seriesId) { mutableStateOf(false) }
    val similarItems by remember(series.seriesId) { viewModel.recommendations.similarSeriesFlow(series) }
        .collectAsState(initial = viewModel.recommendations.readySimilarSeries(series))
    // Basılan benzer ayrı saklanır: sayfa kapanmadan bir kare daha çizilirse dönüş odağı erkenden harcanmasın
    var clickedSimilarId by rememberSaveable(series.seriesId) { mutableStateOf<Int?>(null) }
    var openedSimilarId by remember(series.seriesId) { mutableStateOf(clickedSimilarId) }
    val similarFocusRequester = remember { FocusRequester() }
    LaunchedEffect(series.seriesId, primaryEp?.id, isMobilePortrait) {
        if (isMobilePortrait || openedSimilarId != null) return@LaunchedEffect
        if (primaryEp != null && !initialFocusApplied && !userMovedFocus) {
            // Bölümden dönüldüyse odak o bölümde kalır; bölüm listede değilse en üstteki Oynat düğmesine gidilir
            if (isTvDevice && returnEpisodeId != null) {
                repeat(12) {
                    withFrameNanos { }
                    if (returnEpisodeFocusRequester.requestFocusSafely()) {
                        initialFocusApplied = true
                        viewModel.returnToEpisode = null
                        return@LaunchedEffect
                    }
                }
                viewModel.returnToEpisode = null
            }
            // Sayfa önceki ziyaretin sonundan açılabilir; ekranda olmayan Oynat düğmesi odak alamaz
            if (isTvDevice) detailListState.scrollToItem(0)
            repeat(6) {
                withFrameNanos { }
                delay(80)
                if (userMovedFocus) return@LaunchedEffect
                if (playButtonFocusRequester.requestFocusSafely()) {
                    initialFocusApplied = true
                    return@LaunchedEffect
                }
            }
        }
    }

    // Benzerlerden açılan sayfadan dönülünce kumanda aynı afişte kalır; raf yoksa Oynat düğmesine gidilir
    LaunchedEffect(openedSimilarId) {
        if (!isTvDevice || openedSimilarId == null) return@LaunchedEffect
        val found = withTimeoutOrNull(2_000L) {
            snapshotFlow { similarItems.isNotEmpty() }.first { it }
            withFrameNanos { }
            // Raf, sayfa sonu boşluğundan bir önceki öğedir
            detailListState.scrollToItem((detailListState.layoutInfo.totalItemsCount - 2).coerceAtLeast(0))
            while (!similarFocusRequester.requestFocusSafely()) withFrameNanos { }
            true
        }
        if (found == null) {
            detailListState.scrollToItem(0)
            withFrameNanos { }
            playButtonFocusRequester.requestFocusSafely()
        }
        initialFocusApplied = true
        clickedSimilarId = null
        openedSimilarId = null
    }

    val similarShelf: @Composable (Dp, Dp) -> Unit = { edge, posterWidth ->
        DetailSimilarShelf(
            items = similarItems,
            idOf = { it.seriesId },
            edge = edge,
            posterWidth = posterWidth,
            focusId = openedSimilarId,
            focusRequester = similarFocusRequester
        ) { item ->
            MediaPosterCard(
                imageUrl = item.cover,
                title = item.name,
                subtitle = "",
                rating = item.rating ?: item.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                isFavorite = favoriteSeriesIds.contains(item.seriesId.toString()),
                onFocusChange = { if (it) userMovedFocus = true },
                onClick = {
                    if (isTv) clickedSimilarId = item.seriesId
                    viewModel.loadSeriesDetail(item)
                }
            )
        }
    }

    val info = seriesInfoResponse?.info
    val seriesTitle = info?.name?.takeIf { it.isNotBlank() } ?: series.name
    // Sunucu bilmediği alanı boş metin gönderebilir; boş metin listedeki afişi gizlemesin
    val coverUrl = info?.cover?.takeIf { it.isNotBlank() } ?: series.cover
    val backdropUrl = series.backdropPath?.firstOrNull { !it.isNullOrBlank() }
        ?: info?.backdropPath?.firstOrNull { !it.isNullOrBlank() }
        ?: coverUrl
    val mediaTitle = remember(seriesTitle) { splitMediaTitle(seriesTitle) }
    // Yatay görsel yoksa dikey kapak kırpılmaz; film detayındaki gibi yanında bilgiyle gösterilir
    val hasBackdrop = backdropUrl != null && backdropUrl != info?.cover && backdropUrl != series.cover
    val qualityBadges = remember(series.name, info?.name) {
        extractQualityBadges(series.name + " " + (info?.name ?: ""))
    }
    val ratingShort = remember(info?.rating, series.rating, series.rating5Based) {
        val raw = info?.rating?.takeIf { it.isNotBlank() } ?: series.rating?.takeIf { it.isNotBlank() } ?: series.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) }
        val num = raw?.trim()?.substringBefore("/")?.replace(',', '.')?.toFloatOrNull()
        if (num != null && num > 0f) {
            if (num == num.toInt().toFloat()) "${num.toInt()}" else String.format(java.util.Locale.US, "%.1f", num)
        } else null
    }
    val genreText = info?.genre?.takeIf { it.isNotBlank() } ?: series.genre?.takeIf { it.isNotBlank() }
    val releaseDate = info?.releaseDate?.takeIf { it.isNotBlank() } ?: series.releaseDate?.takeIf { it.isNotBlank() }
    val releaseYear = remember(releaseDate) {
        releaseDate?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) } ?: releaseDate
    }
    val directorText = info?.director?.takeIf { it.isNotBlank() } ?: series.director?.takeIf { it.isNotBlank() }
    val castText = info?.cast?.takeIf { it.isNotBlank() } ?: series.cast?.takeIf { it.isNotBlank() }
    val trailerUrl = series.youtubeTrailer
    val plot = info?.plot?.takeIf { it.isNotBlank() } ?: series.plot?.takeIf { it.isNotBlank() }

    val factRows = remember(directorText, castText, genreText, releaseDate) {
        buildList {
            directorText?.let { add("Yönetmen" to it) }
            castText?.let { add("Oyuncular" to it) }
            genreText?.let { add("Tür" to it) }
            releaseDate?.let { add("Yayın tarihi" to it) }
        }
    }

    if (isMobilePortrait) {
        // MOBİL DİZİ DETAYI (Tam genişlik sinema görseli + başparmak aksiyonları + minimal sezon sekmeleri + ince çizgili bölüm satırları)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(JawColors.Background)
        ) {
            val mobileListState = rememberLazyListState()
            val scrolledPastHero by remember { derivedStateOf { mobileListState.firstVisibleItemIndex > 0 } }
            LazyColumn(
                state = mobileListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 48.dp)
            ) {
                // 1. TAM GENİŞLİK SİNEMA GÖRSELİ + BAŞLIK & META
                item(key = "series_hero_mobile") {
                    val metaItems = buildList {
                        (releaseYear ?: mediaTitle.year)?.let { add(it) }
                        if (seasonKeys.isNotEmpty()) {
                            add("${seasonKeys.size} sezon")
                        }
                        if (totalEpisodeCount > 0) {
                            add("$totalEpisodeCount bölüm")
                        }
                    }
                    if (hasBackdrop) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(308.dp)
                        ) {
                            AsyncShimmerImage(
                                model = backdropUrl,
                                contentDescription = seriesTitle,
                                contentScale = ContentScale.Crop,
                                placeholderIcon = Icons.Default.VideoLibrary,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.0f to Color.Black.copy(alpha = 0.28f),
                                                0.32f to Color.Transparent,
                                                0.64f to JawColors.Background.copy(alpha = 0.72f),
                                                0.90f to JawColors.Background.copy(alpha = 0.96f),
                                                1.0f to JawColors.Background
                                            )
                                        )
                                    )
                            )

                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = mediaTitle.name,
                                    color = JawColors.TextPrimary,
                                    fontSize = JawText.ScreenTitle,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.4).sp,
                                    lineHeight = 29.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )

                                DetailDotMetadataRow(
                                    items = metaItems,
                                    rating = ratingShort,
                                    qualityBadges = qualityBadges
                                )

                                if (!genreText.isNullOrBlank()) {
                                    Text(
                                        text = genreText,
                                        color = JawColors.TextMuted,
                                        fontSize = JawText.Secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        DetailPosterHero(
                            posterUrl = coverUrl,
                            title = mediaTitle.name,
                            placeholderIcon = Icons.Default.VideoLibrary
                        ) {
                            DetailDotMetadataRow(
                                items = metaItems.take(1),
                                rating = ratingShort,
                                qualityBadges = qualityBadges
                            )
                            listOfNotNull(metaItems.drop(1).joinToString(" · ").ifBlank { null }, genreText).forEach { line ->
                                Text(
                                    text = line,
                                    color = JawColors.TextSecondary,
                                    fontSize = JawText.Secondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // 2. BİRİNCİL CTA + İKİNCİL SATIR
                item(key = "series_actions_mobile") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (primaryEp != null) {
                            val ctaLabel = if (hasPrimaryProg) {
                                "Devam et · S${primaryEp.season} B${primaryEp.episodeNum}"
                            } else {
                                "İzle · S${primaryEp.season} B${primaryEp.episodeNum}"
                            }
                            Surface(
                                shape = JawShapes.Medium,
                                color = JawColors.Accent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(JawSizes.ButtonHeightTv)
                                    .dpadFocusable(
                                        isAccentFilled = true,
                                        shape = JawShapes.Medium,
                                        onClick = { viewModel.playSeriesEpisode(primaryEp, series.name, resume = hasPrimaryProg) }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = JawColors.OnAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = ctaLabel,
                                        color = JawColors.OnAccent,
                                        fontSize = JawText.BodyProminent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MobileSecondaryActionButton(
                                label = if (isFavorite) "Favoride" else "Favori",
                                icon = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                isHighlighted = isFavorite,
                                highlightColor = JawColors.Gold,
                                onClick = { viewModel.toggleFavoriteSeries(series.seriesId.toString()) },
                                modifier = Modifier.weight(1f)
                            )
                            if (!trailerUrl.isNullOrBlank()) {
                                MobileSecondaryActionButton(
                                    label = "Fragman",
                                    icon = Icons.Default.PlayCircleOutline,
                                    onClick = { openTrailer(context, trailerUrl) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // 3. ÖZET (Kutusuz, 21.sp satır yüksekliği)
                if (!plot.isNullOrBlank()) {
                    item(key = "series_plot_mobile") {
                        Text(
                            text = plot,
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Body,
                            lineHeight = 21.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 14.dp)
                        )
                    }
                }

                // 4. MİNİMAL YATAY SEZON SEKMELERİ
                if (seasonKeys.isNotEmpty()) {
                    item(key = "seasons_tabs_mobile") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(seasonKeys, key = { "mob_season_$it" }) { seasonNum ->
                                    val isSelected = seasonNum == selectedSeason
                                    val seasonEpCount = episodesMap[seasonNum]?.size ?: 0
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = JawSizes.MinTouch)
                                            .clip(JawShapes.Small)
                                            .dpadFocusable(
                                                shape = JawShapes.Small,
                                                focusedBorderColor = JawColors.FocusBorder,
                                                onClick = { selectedSeason = seasonNum }
                                            )
                                            .padding(horizontal = 4.dp, vertical = 10.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = seasonLabel(seasonNum),
                                                color = if (isSelected) JawColors.TextPrimary else JawColors.TextMuted,
                                                fontSize = JawText.BodyProminent,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                            )
                                            if (seasonEpCount > 0) {
                                                Text(
                                                    text = "$seasonEpCount",
                                                    color = if (isSelected) JawColors.Accent else JawColors.TextMuted.copy(alpha = 0.7f),
                                                    fontSize = JawText.Caption,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .width(if (isSelected) 36.dp else 0.dp)
                                                .height(2.5.dp)
                                                .clip(JawShapes.Pill)
                                                .background(if (isSelected) JawColors.Accent else Color.Transparent)
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(
                                color = JawColors.Hairline,
                                thickness = 0.5.dp
                            )
                        }
                    }
                }

                // G-080: Sezonu izlendi yap (mobil)
                if (seriesInfoResponse != null && episodesForSeason.isNotEmpty()) {
                    item(key = "season_watched_mobile") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            JawButton(
                                text = if (seasonAllWatched) "Sezonu izlenmedi yap" else "Sezonu izlendi yap",
                                variant = JawButtonVariant.TEXT,
                                onClick = onToggleSeasonWatched
                            )
                        }
                    }
                }

                // 5. BÖLÜM LİSTESİ / YÜKLEME / HATA DURUMLARI
                if (seriesInfoResponse == null && detailError != null) {
                    item(key = "episodes_error_mobile") {
                        SeriesDetailStatusBlock(
                            title = "Dizi bilgileri yüklenemedi",
                            subtitle = "Bağlantını kontrol edip tekrar dene.",
                            isError = true,
                            onRetry = { viewModel.loadSeriesDetail(series) },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
                        )
                    }
                } else if (seriesInfoResponse == null && isDetailLoading) {
                    item(key = "episodes_loading_mobile") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.5.dp)
                        }
                    }
                } else if (seriesInfoResponse == null) {
                    item(key = "episodes_unavailable_mobile") {
                        SeriesDetailStatusBlock(
                            title = "Bölüm listesi alınamadı",
                            subtitle = null,
                            isError = false,
                            onRetry = { viewModel.loadSeriesDetail(series) },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
                        )
                    }
                } else if (episodesForSeason.isEmpty()) {
                    item(key = "episodes_empty_mobile") {
                        Text(
                            text = "Bu sezon için bölüm bulunamadı.",
                            color = JawColors.TextMuted,
                            fontSize = JawText.Secondary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
                        )
                    }
                } else {
                    itemsIndexed(episodesForSeason, key = { idx, it -> "mob_ep_${it.id}_${it.episodeNum}_$idx" }) { idx, episode ->
                        val epProgress = watchProgressMap[episode.id]
                        val canResumeEpisode = epProgress != null && !epProgress.isWatched && epProgress.positionMs > 10_000L
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (idx > 0) {
                                HorizontalDivider(
                                    color = JawColors.Hairline,
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                            MobileEpisodeRow(
                                episode = episode,
                                fallbackCover = coverUrl,
                                watchProgress = epProgress,
                                isResumeTarget = resumeEpisode?.id == episode.id,
                                onClick = { viewModel.playSeriesEpisode(episode, series.name, resume = canResumeEpisode) },
                                onLongClick = { watchMenuEpisode = episode }
                            )
                        }
                    }

                }

                // 6. İNCE ÇİZGİLİ DİZİ BİLGİLERİ (Kutusuz)
                if (factRows.isNotEmpty()) {
                    item(key = "series_facts_mobile") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(top = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Dizi bilgileri",
                                color = JawColors.TextPrimary,
                                fontSize = JawText.SectionTitle,
                                fontWeight = FontWeight.Bold
                            )
                            DetailHairlineMetaList(rows = factRows)
                        }
                    }
                }

                if (similarItems.isNotEmpty()) {
                    item(key = "series_similar_mobile") {
                        Box(modifier = Modifier.padding(top = 20.dp)) { similarShelf(JawSizes.ScreenEdge, 116.dp) }
                    }
                }
            }

            DetailScrolledBar(visible = scrolledPastHero, title = mediaTitle.name, modifier = Modifier.align(Alignment.TopStart))

            // YÜZEN YARI SAYDAM YUVARLAK GERİ DÜĞMESİ
            DetailMobileBackButton(
                onClick = goBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 14.dp, top = 10.dp)
            )
        }
    } else {
        // TV / GENİŞ EKRAN SİNEMA DÜZENİ (dingin editoryal kompozisyon)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .jawBackdrop()
        ) {
            // 1. TAM GENİŞLİK SİNEMATİK ARKA PLAN
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(480.dp)
                    .align(Alignment.TopCenter)
            ) {
                if (hasBackdrop) {
                    AsyncShimmerImage(
                        model = backdropUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        placeholderIcon = Icons.Default.VideoLibrary,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    PosterAmbience(model = coverUrl, modifier = Modifier.fillMaxSize())
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    0.38f to JawColors.Background.copy(alpha = 0.28f),
                                    0.74f to JawColors.Background.copy(alpha = 0.88f),
                                    1.0f to JawColors.Background
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.0f to JawColors.Background.copy(alpha = 0.72f),
                                    0.48f to JawColors.Background.copy(alpha = 0.14f),
                                    1.0f to JawColors.Background.copy(alpha = 0.22f)
                                )
                            )
                        )
                )
            }

            // 2. AKICI LAZYCOLUMN
            LazyColumn(
                state = detailListState,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(horizontal = if (isCompactWide) 24.dp else 52.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                item(key = "series_back") {
                    // Açılışta sistem odağı kendiliğinden buraya verebilir; kullanıcı taşımış sayılmaz
                    JawBackButton(onClick = goBack)
                }

                // HERO BÖLÜMÜ
                item(key = "series_hero") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (isCompactWide) 20.dp else 32.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box(
                            modifier = Modifier
                                .width(if (isCompactWide) 156.dp else 214.dp)
                                .aspectRatio(2f / 3f)
                                .clip(JawShapes.Large)
                                .background(JawColors.SurfaceElevated)
                        ) {
                            AsyncShimmerImage(
                                model = coverUrl,
                                contentDescription = seriesTitle,
                                contentScale = ContentScale.Crop,
                                placeholderIcon = Icons.Default.VideoLibrary,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = mediaTitle.name,
                                color = JawColors.TextPrimary,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp,
                                lineHeight = 36.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            val metaList = buildList {
                                (releaseYear ?: mediaTitle.year)?.let { add(it) }
                                if (seasonKeys.isNotEmpty()) {
                                    add(
                                        if (totalEpisodeCount > 0) "${seasonKeys.size} sezon · $totalEpisodeCount bölüm"
                                        else "${seasonKeys.size} sezon"
                                    )
                                }
                                genreText?.let { add(it) }
                            }
                            DetailDotMetadataRow(
                                items = metaList,
                                rating = ratingShort,
                                qualityBadges = qualityBadges
                            )

                            // Aksiyon Butonları (tek odak + tek tıklama)
                            val actionShape = JawShapes.Medium
                            // Sığmayan düğme ekranın dışına taşmaz, alt satıra iner
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (primaryEp != null) {
                                    Surface(
                                        shape = actionShape,
                                        color = JawColors.Accent,
                                        modifier = Modifier
                                            .height(JawSizes.ButtonHeightTv)
                                            .focusRequester(playButtonFocusRequester)
                                            .dpadFocusable(
                                                isAccentFilled = true,
                                                shape = actionShape,
                                                onClick = { viewModel.playSeriesEpisode(primaryEp, series.name, resume = hasPrimaryProg) }
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 22.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = JawColors.OnAccent, modifier = Modifier.size(21.dp))
                                            Text(
                                                text = if (hasPrimaryProg) {
                                                    "Devam et (S${primaryEp.season}:B${primaryEp.episodeNum})"
                                                } else {
                                                    "İzle (S${primaryEp.season}:B${primaryEp.episodeNum})"
                                                },
                                                color = JawColors.OnAccent,
                                                fontSize = JawText.Body,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                if (!trailerUrl.isNullOrBlank()) {
                                    var isFocused by remember { mutableStateOf(false) }
                                    Surface(
                                        shape = actionShape,
                                        color = if (isFocused) JawColors.SurfaceVariant else JawColors.SurfaceElevated.copy(alpha = 0.78f),
                                        modifier = Modifier
                                            .height(JawSizes.ButtonHeightTv)
                                            .dpadFocusable(
                                                focusedBorderColor = JawColors.FocusBorder,
                                                shape = actionShape,
                                                onClick = { openTrailer(context, trailerUrl) },
                                                onFocusStateChange = {
                                                    isFocused = it
                                                    if (it) userMovedFocus = true
                                                }
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 18.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(Icons.Default.PlayCircleOutline, contentDescription = null, tint = JawColors.TextPrimary, modifier = Modifier.size(18.dp))
                                            Text("Fragman", color = JawColors.TextPrimary, fontSize = JawText.Secondary, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }

                                var isFocused by remember { mutableStateOf(false) }
                                Surface(
                                    shape = CircleShape,
                                    color = when {
                                        isFavorite -> JawColors.Gold.copy(alpha = 0.18f)
                                        isFocused -> JawColors.SurfaceVariant
                                        else -> JawColors.SurfaceElevated.copy(alpha = 0.78f)
                                    },
                                    modifier = Modifier
                                        .size(JawSizes.ButtonHeightTv)
                                        .dpadFocusable(
                                            focusedBorderColor = JawColors.FocusBorder,
                                            shape = CircleShape,
                                            onClick = { viewModel.toggleFavoriteSeries(series.seriesId.toString()) },
                                            onFocusStateChange = {
                                                isFocused = it
                                                if (it) userMovedFocus = true
                                            }
                                        )
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                            contentDescription = if (isFavorite) "Favorilerden çıkar" else "Favorilere ekle",
                                            tint = if (isFavorite) JawColors.Gold else JawColors.TextPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            if (plot != null) {
                                Text(
                                    text = plot,
                                    color = JawColors.TextSecondary,
                                    fontSize = JawText.Body,
                                    lineHeight = 22.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Yumuşak tonal bilgi paneli
                if (factRows.isNotEmpty() || plot != null) {
                    item(key = "series_facts_panel") {
                        DetailInfoPanel(
                            modifier = Modifier.fillMaxWidth(),
                            spacing = 10.dp
                        ) {
                            DetailHeading(title = "Dizi bilgileri")
                            // Üstteki özet kısaltılır ve açılamaz; tamamı burada okunur
                            if (plot != null) DetailFullPlot(plot)
                            factRows.forEach { (label, value) ->
                                DetailFactRow(label = label, value = value)
                            }
                        }
                    }
                }

                // SEZONLAR BÖLÜMÜ (Çerçevesiz tonal sekmeler)
                if (seasonKeys.isNotEmpty()) {
                    item(key = "seasons_section") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            DetailHeading(title = "Sezonlar")
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRestorer()
                            ) {
                                items(seasonKeys, key = { "season_$it" }) { seasonNum ->
                                    val isSelected = seasonNum == selectedSeason
                                    val seasonEpCount = episodesMap[seasonNum]?.size ?: 0
                                    var isFocused by remember { mutableStateOf(false) }

                                    Surface(
                                        shape = JawShapes.Medium,
                                        color = when {
                                            isFocused -> JawColors.SurfaceVariant
                                            isSelected -> JawColors.Accent.copy(alpha = 0.18f)
                                            else -> JawColors.SurfaceElevated.copy(alpha = 0.65f)
                                        },
                                        modifier = Modifier
                                            .height(42.dp)
                                            .dpadFocusable(
                                                focusedBorderColor = JawColors.FocusBorder,
                                                shape = JawShapes.Medium,
                                                onClick = { selectedSeason = seasonNum },
                                                onFocusStateChange = {
                                                    isFocused = it
                                                    if (it) userMovedFocus = true
                                                }
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 18.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = seasonLabel(seasonNum),
                                                color = if (isSelected || isFocused) JawColors.TextPrimary else JawColors.TextSecondary,
                                                fontSize = JawText.Secondary,
                                                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium
                                            )
                                            if (seasonEpCount > 0) {
                                                Text(
                                                    text = "$seasonEpCount",
                                                    color = if (isSelected) JawColors.Accent else JawColors.TextMuted,
                                                    fontSize = JawText.Caption,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // BÖLÜMLER BAŞLIĞI
                item(key = "episodes_heading") {
                    val resumeInSeason = resumeEpisode?.takeIf { it.season.toString() == selectedSeason }
                    val sub = if (resumeInSeason != null) {
                        "${seasonLabel(selectedSeason)} · Kaldığın bölüm: Bölüm ${resumeInSeason.episodeNum}"
                    } else {
                        seasonLabel(selectedSeason)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            DetailHeading(
                                title = "Bölümler (${episodesForSeason.size})",
                                subtitle = sub
                            )
                        }
                        // G-080: Sezonu izlendi yap
                        if (seriesInfoResponse != null && episodesForSeason.isNotEmpty()) {
                            JawButton(
                                text = if (seasonAllWatched) "Sezonu izlenmedi yap" else "Sezonu izlendi yap",
                                variant = JawButtonVariant.TEXT,
                                onClick = onToggleSeasonWatched
                            )
                        }
                    }
                }

                if (seriesInfoResponse == null && detailError != null) {
                    item(key = "episodes_error") {
                        SeriesDetailStatusBlock(
                            title = "Dizi bilgileri yüklenemedi",
                            subtitle = "Bağlantını kontrol edip tekrar dene.",
                            isError = true,
                            onRetry = { viewModel.loadSeriesDetail(series) }
                        )
                    }
                } else if (seriesInfoResponse == null && isDetailLoading) {
                    item(key = "episodes_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.5.dp)
                        }
                    }
                } else if (seriesInfoResponse == null) {
                    item(key = "episodes_unavailable") {
                        SeriesDetailStatusBlock(
                            title = "Bölüm listesi alınamadı",
                            subtitle = null,
                            isError = false,
                            onRetry = { viewModel.loadSeriesDetail(series) }
                        )
                    }
                } else if (episodesForSeason.isEmpty()) {
                    item(key = "episodes_empty") {
                        Text(
                            text = "Bu sezon için bölüm bulunamadı.",
                            color = JawColors.TextMuted,
                            fontSize = JawText.Secondary,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                } else {
                    itemsIndexed(episodesForSeason, key = { idx, it -> "ep_${it.id}_${it.episodeNum}_$idx" }) { _, episode ->
                        val epProgress = watchProgressMap[episode.id]
                        val canResumeEpisode = epProgress != null && !epProgress.isWatched && epProgress.positionMs > 10_000L
                        Box(
                            modifier = if (episode.id == returnEpisodeId) {
                                Modifier.focusRequester(returnEpisodeFocusRequester)
                            } else Modifier
                        ) {
                            TvEpisodeRowCard(
                                episode = episode,
                                fallbackCover = coverUrl,
                                watchProgress = epProgress,
                                isResumeTarget = resumeEpisode?.id == episode.id,
                                onClick = {
                                    viewModel.returnToEpisode = series.seriesId to episode.id
                                    viewModel.playSeriesEpisode(episode, series.name, resume = canResumeEpisode)
                                },
                                onLongClick = { watchMenuEpisode = episode }
                            )
                        }
                    }

                }

                if (similarItems.isNotEmpty()) {
                    item(key = "series_similar") { similarShelf(0.dp, if (isTv) 132.dp else 140.dp) }
                }

                item(key = "series_bottom_space") {
                    Spacer(modifier = Modifier.height(28.dp))
                }
            }
        }
    }
}

@Composable
private fun SeriesDetailStatusBlock(
    title: String,
    subtitle: String?,
    isError: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isTvDevice = com.tivimax.player.util.LocalIsTvDevice.current
    val retryFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!isTvDevice) return@LaunchedEffect
        repeat(6) {
            delay(60)
            if (retryFocusRequester.requestFocusSafely()) return@LaunchedEffect
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(JawShapes.Large)
            .background(JawColors.SurfaceElevated.copy(alpha = 0.6f))
            .padding(horizontal = 24.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isError) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = JawColors.Danger,
                modifier = Modifier.size(32.dp)
            )
        }
        Text(
            text = title,
            color = JawColors.TextPrimary,
            fontSize = JawText.SectionTitle,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = JawColors.TextSecondary,
                fontSize = JawText.Secondary,
                textAlign = TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        JawButton(
            text = "Tekrar dene",
            variant = JawButtonVariant.PRIMARY,
            icon = Icons.Default.Refresh,
            modifier = Modifier.focusRequester(retryFocusRequester),
            onClick = onRetry
        )
    }
}

/**
 * Mobil için çerçevesiz / ince çizgili bölüm satırı:
 * - Kompakt 16:9 görsel + hafif yarı saydam oynat rozeti + altta ince ilerleme çizgisi
 * - B1 · Bölüm Adı, süre, durum ve kısa özet
 */
@Composable
private fun MobileEpisodeRow(
    episode: SeriesEpisode,
    fallbackCover: String?,
    watchProgress: WatchProgress?,
    isResumeTarget: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val thumbUrl = episode.info?.movieImage?.takeIf { it.isNotBlank() } ?: fallbackCover
    val isWatched = watchProgress?.isWatched == true
    val hasProgress = watchProgress != null && watchProgress.durationMs > 0L && watchProgress.positionMs > 10_000L && !isWatched
    val progressFraction = if (hasProgress) {
        (watchProgress!!.positionMs.toFloat() / watchProgress.durationMs.toFloat()).coerceIn(0f, 1f)
    } else if (isWatched) {
        1f
    } else 0f

    val epCode = "B${episode.episodeNum}"
    val rawTitle = episode.title.trim()
    val fullCode = "S${episode.season.toString().padStart(2, '0')}B${episode.episodeNum.toString().padStart(2, '0')}"
    val cleanTitle = episodeNameOnly(rawTitle, episode.episodeNum).takeIf {
        it.isNotBlank() && !it.equals(epCode, ignoreCase = true) && !it.equals(fullCode, ignoreCase = true)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = JawShapes.Small,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 16:9 küçük önizleme görseli + yarı saydam oynat simgesi + alt ilerleme çizgisi
        Box(
            modifier = Modifier
                .width(126.dp)
                .aspectRatio(16f / 9f)
                .clip(JawShapes.Small)
                .background(JawColors.SurfaceElevated)
        ) {
            AsyncShimmerImage(
                model = thumbUrl,
                contentDescription = episode.title,
                contentScale = ContentScale.Crop,
                placeholderIcon = Icons.Default.PlayArrow,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
            if (progressFraction > 0.01f) {
                JawProgressBar(
                    progress = { progressFraction },
                    color = if (isWatched) JawColors.Success else JawColors.Accent,
                    trackColor = Color.Black.copy(alpha = 0.5f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(2.5.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (cleanTitle != null) "$epCode · $cleanTitle" else "Bölüm ${episode.episodeNum}",
                color = JawColors.TextPrimary,
                fontSize = JawText.Body,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val duration = formatVodDuration(episode.info?.duration, null, null)
            val statusText = when {
                hasProgress -> {
                    val mins = watchProgress!!.positionMs / 60000L
                    val secs = (watchProgress.positionMs % 60000L) / 1000L
                    "Devam et · ${String.format("%02d:%02d", mins, secs)}"
                }
                isWatched -> "İzlendi"
                isResumeTarget -> "Sıradaki"
                else -> null
            }
            val statusColor = when {
                isWatched -> JawColors.Success
                hasProgress || isResumeTarget -> JawColors.Accent
                else -> JawColors.TextMuted
            }

            if (duration != null || statusText != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (duration != null) {
                        Text(
                            text = duration,
                            color = JawColors.TextMuted,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (duration != null && statusText != null) {
                        Text(text = "·", color = JawColors.TextMuted, fontSize = JawText.Caption)
                    }
                    if (statusText != null) {
                        Text(
                            text = statusText,
                            color = statusColor,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            episode.info?.plot?.takeIf { it.isNotBlank() }?.let { epPlot ->
                Text(
                    text = epPlot,
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * TV / Geniş Ekran için dingin tonal bölüm satırı:
 * - Odaklanmadığında çerçevesiz yumuşak tonal yüzey; odaklandığında parlak FocusBorder ve sağda oynat ikonu
 */
@Composable
private fun TvEpisodeRowCard(
    episode: SeriesEpisode,
    fallbackCover: String?,
    watchProgress: WatchProgress?,
    isResumeTarget: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val cardShape = JawShapes.Large
    val thumbUrl = episode.info?.movieImage?.takeIf { it.isNotBlank() } ?: fallbackCover
    val isWatched = watchProgress?.isWatched == true
    val hasProgress = watchProgress != null && watchProgress.durationMs > 0L && watchProgress.positionMs > 10_000L && !isWatched
    val progressFraction = if (hasProgress) {
        (watchProgress!!.positionMs.toFloat() / watchProgress.durationMs.toFloat()).coerceIn(0f, 1f)
    } else if (isWatched) {
        1f
    } else 0f

    var isFocused by remember { mutableStateOf(false) }

    Surface(
        shape = cardShape,
        color = when {
            isFocused -> JawColors.SurfaceVariant
            isResumeTarget -> JawColors.Accent.copy(alpha = 0.09f)
            else -> JawColors.SurfaceElevated.copy(alpha = 0.52f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = cardShape,
                onClick = onClick,
                onFocusStateChange = { isFocused = it },
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(172.dp)
                    .aspectRatio(16f / 9f)
                    .clip(JawShapes.Medium)
                    .background(JawColors.SurfaceAccent)
            ) {
                AsyncShimmerImage(
                    model = thumbUrl,
                    contentDescription = episode.title,
                    contentScale = ContentScale.Crop,
                    placeholderIcon = Icons.Default.PlayArrow,
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "Bölüm ${episode.episodeNum}",
                        color = Color.White,
                        fontSize = JawText.Caption,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (progressFraction > 0.01f) {
                    JawProgressBar(
                        progress = { progressFraction },
                        color = if (isWatched) JawColors.Success else JawColors.Accent,
                        trackColor = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val epCode = "S${episode.season.toString().padStart(2, '0')}B${episode.episodeNum.toString().padStart(2, '0')}"
                val cleanTitle = episodeNameOnly(episode.title.trim(), episode.episodeNum).takeIf { it.isNotBlank() && !it.equals(epCode, ignoreCase = true) }
                Text(
                    text = if (cleanTitle != null) "$epCode · $cleanTitle" else epCode,
                    color = JawColors.TextPrimary,
                    fontSize = JawText.BodyProminent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    formatVodDuration(episode.info?.duration, null, null)?.let { dur ->
                        Text(
                            text = dur,
                            color = JawColors.TextMuted,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (hasProgress) {
                        val mins = watchProgress!!.positionMs / 60000L
                        val secs = (watchProgress.positionMs % 60000L) / 1000L
                        Text(
                            text = "Devam et · ${String.format("%02d:%02d", mins, secs)}",
                            color = JawColors.Accent,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.Bold
                        )
                    } else if (isWatched) {
                        Text(
                            text = "İzlendi",
                            color = JawColors.Success,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else if (isResumeTarget) {
                        Text(
                            text = "Sıradaki",
                            color = JawColors.Accent,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                episode.info?.plot?.takeIf { it.isNotBlank() }?.let { epPlot ->
                    Text(
                        text = epPlot,
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Secondary,
                        lineHeight = 19.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isFocused || isResumeTarget) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(
                            if (isFocused) JawColors.Accent else JawColors.Accent.copy(alpha = 0.20f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Oynat",
                        tint = if (isFocused) JawColors.OnAccent else JawColors.Accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

private fun openTrailer(context: android.content.Context, trailer: String?) {
    if (trailer.isNullOrBlank()) return
    try {
        val url = if (trailer.startsWith("http://") || trailer.startsWith("https://")) {
            trailer
        } else {
            "https://www.youtube.com/watch?v=$trailer"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        context.startActivity(intent)
    } catch (e: Exception) {
        Log.w("Trailer", "Fragman açılamadı (${e.javaClass.simpleName})")
        UserMessages.show("Fragman bu cihazda açılamadı")
    }
}

/** Sezon sırası: "0" (özel bölümler) ve sayı olmayan anahtarlar sona gider. */
internal fun sortSeasonKeys(keys: Collection<String>): List<String> =
    keys.sortedBy { key -> key.toIntOrNull()?.takeIf { it > 0 } ?: Int.MAX_VALUE }

private fun seasonLabel(season: String): String =
    if (season.toIntOrNull() == 0) "Özel bölümler" else "Sezon $season"

/** Kalınan bölüm: son izlenen yarımsa kendisi, bittiyse ondan sonraki ilk izlenmemiş bölüm. */
internal fun resumeEpisodeOf(all: List<SeriesEpisode>, progress: Map<String, WatchProgress>): SeriesEpisode? {
    val last = all.filter { progress[it.id] != null }
        .maxByOrNull { progress[it.id]?.timestamp ?: 0L } ?: return null
    if (progress[last.id]?.isWatched != true) return last
    return all.drop(all.indexOf(last) + 1).firstOrNull { progress[it.id]?.isWatched != true } ?: last
}
