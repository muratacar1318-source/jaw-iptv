package com.tivimax.player.ui.vod

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.data.preferences.WatchProgress
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.MediaPosterCard
import com.tivimax.player.ui.components.PosterAmbience
import com.tivimax.player.ui.components.QualityBadge
import com.tivimax.player.ui.components.UncroppedPoster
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
import com.tivimax.player.util.LocalIsTvDevice
import com.tivimax.player.util.UserMessages
import com.tivimax.player.util.splitMediaTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun VodDetailScreen(
    movie: VodStream,
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    // Benzerlerden açılan sayfadan geri dönünce bilgi alanında kapanan sayfanın bilgisi kalırdı
    val goBack: () -> Unit = {
        onBack()
        (viewModel.currentScreen.value as? Screen.VodDetail)?.let { viewModel.loadVodDetail(it.vodStream) }
    }
    BackHandler { goBack() }

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isTv = LocalIsTvDevice.current
    val isWideScreen = isWideLayout()
    val isMobilePortrait = !isTv && !isWideScreen
    // Küçük tablette boşluk ve afiş küçülür ki başlık, düğmeler ve özet sığsın
    val isCompactWide = !isTv && configuration.screenWidthDp < 840

    val vodDetail by viewModel.currentVodDetail.collectAsState()
    val isDetailFailed by viewModel.currentVodDetailFailed.collectAsState()
    val favoriteVodIds by viewModel.favoriteVodIds.collectAsState()
    val isFavorite = favoriteVodIds.contains(movie.streamId.toString())

    var watchProgress by remember(movie.streamId) { mutableStateOf<WatchProgress?>(null) }
    val playButtonFocusRequester = remember { FocusRequester() }

    // G-080: İzlendi işareti değişince (ya da ilerleme kaydedilince) anında tazelenir
    val progressMap by viewModel.watchProgressMap.collectAsState()
    val mapEntry = progressMap[movie.streamId.toString()]
    LaunchedEffect(movie.streamId, mapEntry) {
        watchProgress = viewModel.preferences.getWatchProgress(movie.streamId)
    }

    // Akıllı ön ısıtma. Adres bazı listelerde veritabanından okunur; ekranı bekletmesin diye arka planda hazırlanır
    LaunchedEffect(movie.streamId) {
        if (movie.streamId !in listOf(101, 102, 103, 201)) {
            val firstUrl = withContext(Dispatchers.IO) {
                viewModel.repository.buildVodStreamUrls(movie.streamId, movie.containerExtension).firstOrNull()
            }
            if (!firstUrl.isNullOrBlank()) {
                viewModel.vodPrewarmer.schedulePrewarm(firstUrl, movie.streamId)
            }
        }
    }
    DisposableEffect(movie.streamId) {
        onDispose {
            viewModel.vodPrewarmer.cancelAll("ekrandan çıkıldı")
        }
    }

    val info = vodDetail?.info
    val movieTitle = info?.name?.takeIf { it.isNotBlank() } ?: movie.name
    val mediaTitle = remember(movieTitle) { splitMediaTitle(movieTitle) }
    // Sunucu bilmediği alanı boş metin gönderebilir; boş metin listedeki afişi gizlemesin
    val posterUrl = listOf(info?.coverBig, info?.movieImage, movie.streamIcon).firstOrNull { !it.isNullOrBlank() }

    val qualityBadges = remember(movie.name, info?.name) {
        extractQualityBadges(movie.name + " " + (info?.name ?: ""))
    }
    val durationText = remember(info?.duration, info?.durationMinutes, info?.durationSecs) {
        formatVodDuration(info?.duration, info?.durationMinutes, info?.durationSecs)
    }
    val releaseDate = info?.releaseDate?.takeIf { it.isNotBlank() }
    val releaseYear = remember(releaseDate) {
        releaseDate?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) } ?: releaseDate
    }
    val genreText = info?.genre?.takeIf { it.isNotBlank() }
    val directorText = info?.director?.takeIf { it.isNotBlank() }
    val countryText = info?.country?.takeIf { it.isNotBlank() }
    val castList = remember(info?.cast, info?.actors) {
        val raw = info?.cast?.takeIf { it.isNotBlank() } ?: info?.actors
        raw?.split(',', ';')?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
    }
    val ratingShort = remember(info?.rating, movie.rating, movie.rating5Based) {
        val raw = info?.rating?.takeIf { it.isNotBlank() } ?: movie.rating?.takeIf { it.isNotBlank() } ?: movie.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) }
        val num = raw?.trim()?.substringBefore("/")?.replace(',', '.')?.toFloatOrNull()
        if (num != null && num > 0f) {
            if (num == num.toInt().toFloat()) "${num.toInt()}" else String.format(java.util.Locale.US, "%.1f", num)
        } else null
    }
    val trailerUrl = info?.youtubeTrailer
    val plot = info?.plot?.takeIf { it.isNotBlank() } ?: info?.description?.takeIf { it.isNotBlank() }
    val hasResume = watchProgress != null && !watchProgress!!.isWatched && watchProgress!!.positionMs > 10_000L
    val isWatched = watchProgress?.isWatched == true
    val onToggleWatched: () -> Unit = {
        val knownDuration = watchProgress?.durationMs?.takeIf { it > 0L }
            ?: info?.durationSecs?.takeIf { it > 0L }?.times(1000L)
            ?: 0L
        viewModel.setWatched(movie.streamId, watched = !isWatched, durationMs = knownDuration)
    }
    val resumeFraction = remember(watchProgress, hasResume) {
        val wp = watchProgress
        if (hasResume && wp != null && wp.durationMs > 0L) {
            (wp.positionMs.toFloat() / wp.durationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f
    }

    // 1-Tık Kumanda Garantisi: TV / geniş ekranda kullanıcı odağı başka öğeye taşımadıysa Oynat / Devam et butonuna güvenli odak
    var userMovedFocus by remember(movie.streamId) { mutableStateOf(false) }
    var initialFocusApplied by remember(movie.streamId) { mutableStateOf(false) }
    val similarItems by remember(movie.streamId) { viewModel.recommendations.similarMoviesFlow(movie) }
        .collectAsState(initial = viewModel.recommendations.readySimilarMovies(movie))
    // Basılan benzer ayrı saklanır: sayfa kapanmadan bir kare daha çizilirse dönüş odağı erkenden harcanmasın
    var clickedSimilarId by rememberSaveable(movie.streamId) { mutableStateOf<Int?>(null) }
    var openedSimilarId by remember(movie.streamId) { mutableStateOf(clickedSimilarId) }
    val similarFocusRequester = remember { FocusRequester() }
    val detailListState = rememberLazyListState()
    LaunchedEffect(movie.streamId, hasResume, isMobilePortrait) {
        if (isMobilePortrait || userMovedFocus || initialFocusApplied || openedSimilarId != null) return@LaunchedEffect
        // Sayfa önceki ziyaretin sonundan açılabilir; ekranda olmayan Oynat düğmesi odak alamaz
        if (isTv) detailListState.scrollToItem(0)
        repeat(3) {
            withFrameNanos { }
            delay(80)
            if (userMovedFocus) return@LaunchedEffect
            if (playButtonFocusRequester.requestFocusSafely()) {
                initialFocusApplied = true
                return@LaunchedEffect
            }
        }
    }

    // Benzerlerden açılan sayfadan dönülünce kumanda aynı afişte kalır; raf yoksa Oynat düğmesine gidilir
    LaunchedEffect(openedSimilarId) {
        if (!isTv || openedSimilarId == null) return@LaunchedEffect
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
            idOf = { it.streamId },
            edge = edge,
            posterWidth = posterWidth,
            focusId = openedSimilarId,
            focusRequester = similarFocusRequester
        ) { item ->
            MediaPosterCard(
                imageUrl = item.streamIcon,
                title = item.name,
                subtitle = "",
                rating = item.rating ?: item.rating5Based?.let { String.format(java.util.Locale.US, "%.1f", it * 2) },
                isFavorite = favoriteVodIds.contains(item.streamId.toString()),
                onFocusChange = { if (it) userMovedFocus = true },
                onClick = {
                    if (isTv) clickedSimilarId = item.streamId
                    viewModel.loadVodDetail(item)
                }
            )
        }
    }

    val factRows = remember(directorText, releaseDate, durationText, genreText, countryText, castList) {
        buildList {
            directorText?.let { add("Yönetmen" to it) }
            if (castList.isNotEmpty()) add("Oyuncular" to castList.take(10).joinToString(", "))
            genreText?.let { add("Tür" to it) }
            releaseDate?.let { add("Yayın tarihi" to it) }
            durationText?.let { add("Süre" to it) }
            countryText?.let { add("Ülke" to it) }
        }
    }

    if (isMobilePortrait) {
        // MOBİL SİNEMA DETAYI (tam genişlik üst görsel + temiz başparmak aksiyonları + çerçevesiz tipografi)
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
                contentPadding = PaddingValues(bottom = 44.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // 1. TAM GENİŞLİK SİNEMA GÖRSELİ + BAŞLIK & NOKTALI META
                item(key = "vod_hero_mobile") {
                    DetailPosterHero(
                        posterUrl = posterUrl,
                        title = mediaTitle.name,
                        placeholderIcon = Icons.Default.Movie
                    ) {
                        DetailDotMetadataRow(
                            items = listOfNotNull(releaseYear ?: mediaTitle.year),
                            rating = ratingShort,
                            qualityBadges = qualityBadges
                        )
                        listOfNotNull(durationText, genreText).forEach { line ->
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

                // 2. BİRİNCİL TAM GENİŞLİK CTA + İKİNCİL AKSİYON SATIRI
                item(key = "vod_actions_mobile") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (hasResume && resumeFraction > 0.01f) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                JawProgressBar(
                                    progress = { resumeFraction },
                                    color = JawColors.Accent,
                                    trackColor = JawColors.SurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(JawShapes.Pill)
                                )
                                Text(
                                    text = "Kaldığın yer: ${formatDuration(watchProgress!!.positionMs)}",
                                    color = JawColors.TextMuted,
                                    fontSize = JawText.Caption,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        // Tam genişlik 48.dp birincil buton ("İzle" / "Devam et")
                        Surface(
                            shape = JawShapes.Medium,
                            color = JawColors.Accent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(JawSizes.ButtonHeightTv)
                                .dpadFocusable(
                                    isAccentFilled = true,
                                    shape = JawShapes.Medium,
                                    onClick = { viewModel.playVod(movie, resume = hasResume) }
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
                                    text = if (hasResume) "Devam et" else "İzle",
                                    color = JawColors.OnAccent,
                                    fontSize = JawText.BodyProminent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // İkincil düğmeler ikişerli: üç dört düğme tek satırda sıkışıp yazıları kesilmesin
                        if (hasResume || !trailerUrl.isNullOrBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (hasResume) {
                                    MobileSecondaryActionButton(
                                        label = "Baştan izle",
                                        icon = Icons.Default.Replay,
                                        onClick = { viewModel.playVod(movie, resume = false) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MobileSecondaryActionButton(
                                label = if (isFavorite) "Favoride" else "Favori",
                                icon = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                isHighlighted = isFavorite,
                                highlightColor = JawColors.Gold,
                                onClick = { viewModel.toggleFavoriteVod(movie.streamId.toString()) },
                                modifier = Modifier.weight(1f)
                            )
                            // G-080: Elle izlendi işareti
                            MobileSecondaryActionButton(
                                label = if (isWatched) "İzlendi" else "İzlendi yap",
                                icon = if (isWatched) Icons.Default.CheckCircle else Icons.Default.CheckCircleOutline,
                                isHighlighted = isWatched,
                                highlightColor = JawColors.Success,
                                onClick = onToggleWatched,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 3. ÖZET METNİ (Kutusuz, rahat okunan 21.sp satır yüksekliği)
                if (!plot.isNullOrBlank()) {
                    item(key = "vod_plot_mobile") {
                        Text(
                            text = plot,
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Body,
                            lineHeight = 21.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        )
                    }
                } else if (isDetailFailed) {
                    item(key = "vod_info_error_mobile") {
                        VodInfoErrorBlock(
                            onRetry = { viewModel.loadVodDetail(movie) },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }

                // 4. İNCE ÇİZGİLİ META SATIRLARI (Kutusuz — Yönetmen, Oyuncular, Tür...)
                // Tür ve süre üstte, adın altında zaten yazıyor
                val mobileFacts = factRows.filter { it.first != "Tür" && it.first != "Süre" }
                if (mobileFacts.isNotEmpty()) {
                    item(key = "vod_facts_mobile") {
                        DetailHairlineMetaList(
                            rows = mobileFacts,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        )
                    }
                }

                if (similarItems.isNotEmpty()) {
                    item(key = "vod_similar_mobile") { similarShelf(JawSizes.ScreenEdge, 116.dp) }
                }
            }

            DetailScrolledBar(visible = scrolledPastHero, title = mediaTitle.name, modifier = Modifier.align(Alignment.TopStart))

            // YÜZEN YARI SAYDAM YUVARLAK GERİ DÜĞMESİ (Sol üst, statusBarsPadding)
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
                // Listelerde filmin yalnız dikey kapağı var: büyütülmez, renkleri zemin olur
                PosterAmbience(model = posterUrl, modifier = Modifier.fillMaxSize())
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

            // 2. KAYDIRILABİLİR EDİTORYAL İÇERİK
            LazyColumn(
                state = detailListState,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(horizontal = if (isCompactWide) 24.dp else 52.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(26.dp)
            ) {
                item(key = "vod_back") {
                    // Açılışta sistem odağı kendiliğinden buraya verebilir; kullanıcı taşımış sayılmaz
                    JawBackButton(onClick = goBack)
                }

                item(key = "vod_hero_wide") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (isCompactWide) 20.dp else 34.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        // SOL: Çerçevesiz temiz 2:3 afiş
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .width(if (isCompactWide) 160.dp else 220.dp)
                                    .aspectRatio(2f / 3f)
                                    .clip(JawShapes.Large)
                                    .background(JawColors.SurfaceElevated)
                            ) {
                                AsyncShimmerImage(
                                    model = posterUrl,
                                    contentDescription = movieTitle,
                                    contentScale = ContentScale.Crop,
                                    placeholderIcon = Icons.Default.Movie,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        // SAĞ: Sol hizalı editoryal başlık, noktalı meta, tek tık aksiyon satırı ve özet
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = mediaTitle.name,
                                color = JawColors.TextPrimary,
                                fontSize = 32.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp,
                                lineHeight = 38.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            DetailDotMetadataRow(
                                items = listOfNotNull(releaseYear ?: mediaTitle.year, durationText, genreText),
                                rating = ratingShort,
                                qualityBadges = qualityBadges
                            )

                            if (hasResume) {
                                DetailResumeStrip(
                                    positionMs = watchProgress?.positionMs ?: 0L,
                                    durationMs = watchProgress?.durationMs ?: 0L,
                                    fraction = resumeFraction
                                )
                            }

                            VodActionRow(
                                hasResume = hasResume,
                                isFavorite = isFavorite,
                                trailerUrl = trailerUrl,
                                playButtonFocusRequester = playButtonFocusRequester,
                                onPlayResume = { viewModel.playVod(movie, resume = true) },
                                onPlayStart = { viewModel.playVod(movie, resume = false) },
                                onToggleFavorite = { viewModel.toggleFavoriteVod(movie.streamId.toString()) },
                                onOpenTrailer = { openTrailer(context, trailerUrl) },
                                isWatched = isWatched,
                                onToggleWatched = onToggleWatched,
                                onOtherActionFocused = { userMovedFocus = true }
                            )

                            if (!plot.isNullOrBlank()) {
                                Text(
                                    text = plot,
                                    color = JawColors.TextSecondary,
                                    fontSize = JawText.Body,
                                    lineHeight = 22.sp,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else if (isDetailFailed) {
                                VodInfoErrorBlock(
                                    onRetry = {
                                        // Düğme yeniden denerken kaybolur; kumanda odağı boşta kalmasın
                                        playButtonFocusRequester.requestFocusSafely()
                                        viewModel.loadVodDetail(movie)
                                    }
                                )
                            }
                        }
                    }
                }

                if (factRows.isNotEmpty() || !plot.isNullOrBlank()) {
                    item(key = "vod_facts_wide") {
                        DetailInfoPanel(
                            modifier = Modifier.fillMaxWidth(),
                            spacing = 12.dp
                        ) {
                            DetailHeading(title = "Film bilgileri")
                            Spacer(modifier = Modifier.height(2.dp))
                            // Üstteki özet kısaltılır ve açılamaz; tamamı burada okunur
                            if (!plot.isNullOrBlank()) DetailFullPlot(plot)
                            factRows.forEach { (label, value) ->
                                DetailFactRow(label = label, value = value)
                            }
                        }
                    }
                }

                if (similarItems.isNotEmpty()) {
                    item(key = "vod_similar_wide") { similarShelf(0.dp, if (isTv) 132.dp else 140.dp) }
                }

                item(key = "vod_bottom_space") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

/** Film ve dizi detayının altındaki "Benzerleri" rafı. [focusId]: benzerden geri dönünce kumandanın duracağı afiş. */
@Composable
internal fun <T> DetailSimilarShelf(
    items: List<T>,
    idOf: (T) -> Int,
    edge: Dp,
    posterWidth: Dp,
    focusId: Int?,
    focusRequester: FocusRequester,
    card: @Composable (T) -> Unit
) {
    // Dönüşte afiş ekran dışında kalmışsa odak verilemezdi; bulunamazsa ilk afiş alınır
    val focusIndex = remember(items, focusId) {
        if (focusId == null) -1 else items.indexOfFirst { idOf(it) == focusId }.coerceAtLeast(0)
    }
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = focusIndex.coerceAtLeast(0))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(modifier = Modifier.padding(horizontal = edge)) { DetailHeading(title = "Benzerleri") }
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = edge),
            modifier = Modifier.fillMaxWidth().focusRestorer()
        ) {
            items(items, key = { "benzer_${idOf(it)}" }) { item ->
                Box(
                    modifier = Modifier
                        .width(posterWidth)
                        .then(
                            if (focusIndex >= 0 && idOf(item) == idOf(items[focusIndex])) Modifier.focusRequester(focusRequester)
                            else Modifier
                        )
                ) {
                    card(item)
                }
            }
        }
    }
}

/** Film bilgisi indirilemeyince özetin yerinde durur; film yine oynatılabilir, odak kendiliğinden buraya gelmez. */
@Composable
private fun VodInfoErrorBlock(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Film bilgileri yüklenemedi",
            color = JawColors.TextSecondary,
            fontSize = JawText.Body
        )
        JawButton(
            text = "Tekrar dene",
            variant = JawButtonVariant.SECONDARY,
            onClick = onRetry
        )
    }
}

/**
 * Telefon detayının üst bölümü (yatay görsel yoksa): kapak kesilmeden solda, ad ve bilgiler yanında.
 * Zemin kapağın kendi renklerinden gelir ve aşağıda sayfa zeminine erir.
 */
@Composable
internal fun DetailPosterHero(
    posterUrl: String?,
    title: String,
    placeholderIcon: ImageVector,
    modifier: Modifier = Modifier,
    details: @Composable ColumnScope.() -> Unit
) {
    Box(modifier = modifier.fillMaxWidth()) {
        PosterAmbience(model = posterUrl, modifier = Modifier.matchParentSize())
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(0.45f to Color.Transparent, 1.0f to JawColors.Background)
                )
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = JawSizes.ScreenEdge, end = JawSizes.ScreenEdge, top = 68.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UncroppedPoster(
                model = posterUrl,
                contentDescription = null,
                placeholderIcon = placeholderIcon,
                modifier = Modifier.width(136.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    color = JawColors.TextPrimary,
                    fontSize = JawText.ScreenTitle,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    lineHeight = 27.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
                details()
            }
        }
    }
}

/**
 * İçerik üst görselin ötesine kaydırılınca beliren üst çubuk: saat, pil simgeleri ve yüzen geri
 * düğmesi kayan yazıların üstüne binmez, hangi içerikte olunduğu görünür kalır.
 */
@Composable
internal fun DetailScrolledBar(visible: Boolean, title: String, modifier: Modifier = Modifier) {
    if (!visible) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(JawColors.Background)
            .statusBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(JawSizes.IconButton + 20.dp)
                .padding(start = JawSizes.IconButton + 28.dp, end = JawSizes.ScreenEdge),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = title,
                color = JawColors.TextPrimary,
                fontSize = JawText.SectionTitle,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        HorizontalDivider(color = JawColors.Hairline, thickness = 1.dp)
    }
}

@Composable
internal fun DetailMobileBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = JawColors.OverlayPill,
        modifier = modifier
            .size(JawSizes.IconButton)
            .dpadFocusable(
                shape = CircleShape,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Geri",
                tint = Color.White,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
internal fun MobileSecondaryActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    highlightColor: Color = JawColors.Accent
) {
    val bgColor = if (isHighlighted) highlightColor.copy(alpha = 0.16f) else JawColors.SurfaceVariant.copy(alpha = 0.78f)
    val contentColor = if (isHighlighted) highlightColor else JawColors.TextPrimary

    Surface(
        shape = JawShapes.Medium,
        color = bgColor,
        modifier = modifier
            .height(JawSizes.ButtonHeight)
            .dpadFocusable(
                shape = JawShapes.Medium,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = contentColor,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun DetailDotMetadataRow(
    items: List<String>,
    rating: String? = null,
    qualityBadges: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    if (items.isEmpty() && rating == null && qualityBadges.isEmpty()) return
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEachIndexed { idx, value ->
            Text(
                text = value,
                color = JawColors.TextSecondary,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // Uzayabilen tek öğe olan tür hep sonda; puanı ve kalite rozetini itmesin
                modifier = if (idx == items.lastIndex) Modifier.weight(1f, fill = false) else Modifier
            )
            if (idx < items.lastIndex || rating != null) {
                Text(
                    text = "·",
                    color = JawColors.TextMuted,
                    fontSize = JawText.Body,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        if (rating != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = JawColors.Gold,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = rating,
                    color = JawColors.Gold,
                    fontSize = JawText.Secondary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        qualityBadges.take(2).forEach { badge ->
            QualityBadge(tag = badge)
        }
    }
}

@Composable
internal fun DetailHairlineMetaList(
    rows: List<Pair<String, String>>,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        rows.forEachIndexed { idx, (label, value) ->
            if (idx > 0) {
                HorizontalDivider(
                    color = JawColors.Hairline,
                    thickness = 0.5.dp
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = label,
                    color = JawColors.TextMuted,
                    fontSize = JawText.Secondary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.width(96.dp)
                )
                Text(
                    text = value,
                    color = JawColors.TextPrimary,
                    fontSize = JawText.Secondary,
                    lineHeight = 19.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun JawBackButton(
    onClick: () -> Unit,
    label: String = "Kütüphaneye dön",
    modifier: Modifier = Modifier,
    onFocusStateChange: ((Boolean) -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) JawColors.TextPrimary else JawColors.OverlayPill
    val contentColor = if (isFocused) JawColors.Background else JawColors.TextPrimary

    Surface(
        shape = JawShapes.Pill,
        color = bgColor,
        modifier = modifier
            .height(42.dp)
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = JawShapes.Pill,
                onClick = onClick,
                onFocusStateChange = {
                    isFocused = it
                    onFocusStateChange?.invoke(it)
                }
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = contentColor,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** Yarım kalan film: ince ilerleme çizgisi, kalınan dakika ve kalan süre (TV / geniş ekran). */
@Composable
private fun DetailResumeStrip(positionMs: Long, durationMs: Long, fraction: Float) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (durationMs > 0L) {
            JawProgressBar(
                progress = { fraction },
                color = JawColors.Accent,
                trackColor = JawColors.TextPrimary.copy(alpha = 0.2f),
                modifier = Modifier
                    .width(180.dp)
                    .height(4.dp)
            )
        }
        val remainingMin = ((durationMs - positionMs) / 60_000L).coerceAtLeast(1L)
        Text(
            text = if (durationMs > positionMs) {
                val remaining = if (remainingMin >= 60) "${remainingMin / 60} sa ${remainingMin % 60} dk" else "$remainingMin dk"
                "Kaldığın yer ${formatDuration(positionMs)} · $remaining kaldı"
            } else {
                "Kaldığın yer ${formatDuration(positionMs)}"
            },
            color = JawColors.TextSecondary,
            fontSize = JawText.Secondary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VodActionRow(
    hasResume: Boolean,
    isFavorite: Boolean,
    trailerUrl: String?,
    playButtonFocusRequester: FocusRequester,
    onPlayResume: () -> Unit,
    onPlayStart: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenTrailer: () -> Unit,
    isWatched: Boolean = false,
    onToggleWatched: (() -> Unit)? = null,
    onOtherActionFocused: () -> Unit = {}
) {
    val actionShape = JawShapes.Medium
    // Sığmayan düğme ekranın dışına taşmaz, alt satıra iner. Birinci düğme hep aynı yerde kurulur;
    // izleme kaydı sonradan gelince odak kaybolmaz
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val primaryLabel = if (hasResume) "Devam et" else "İzle"
        val primaryAction = if (hasResume) onPlayResume else onPlayStart
        Surface(
            shape = actionShape,
            color = JawColors.Accent,
            modifier = Modifier
                .height(JawSizes.ButtonHeightTv)
                .focusRequester(playButtonFocusRequester)
                .dpadFocusable(
                    isAccentFilled = true,
                    shape = actionShape,
                    onClick = primaryAction
                )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = JawColors.OnAccent, modifier = Modifier.size(21.dp))
                Text(
                    text = primaryLabel,
                    color = JawColors.OnAccent,
                    fontSize = JawText.Body,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (hasResume) {
            var isFocused by remember { mutableStateOf(false) }
            Surface(
                shape = actionShape,
                color = if (isFocused) JawColors.SurfaceVariant else JawColors.SurfaceElevated.copy(alpha = 0.78f),
                modifier = Modifier
                    .height(JawSizes.ButtonHeightTv)
                    .dpadFocusable(
                        focusedBorderColor = JawColors.FocusBorder,
                        shape = actionShape,
                        onClick = onPlayStart,
                        onFocusStateChange = {
                            isFocused = it
                            if (it) onOtherActionFocused()
                        }
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Replay, contentDescription = null, tint = JawColors.TextPrimary, modifier = Modifier.size(18.dp))
                    Text("Baştan izle", color = JawColors.TextPrimary, fontSize = JawText.Secondary, fontWeight = FontWeight.SemiBold)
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
                        onClick = onOpenTrailer,
                        onFocusStateChange = {
                            isFocused = it
                            if (it) onOtherActionFocused()
                        }
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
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
                    onClick = onToggleFavorite,
                    onFocusStateChange = {
                        isFocused = it
                        if (it) onOtherActionFocused()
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

        // G-080: Elle izlendi işareti (TV / geniş ekran)
        if (onToggleWatched != null) {
            JawButton(
                text = if (isWatched) "İzlenmedi yap" else "İzlendi yap",
                icon = if (isWatched) Icons.Default.RemoveCircleOutline else Icons.Default.CheckCircleOutline,
                variant = JawButtonVariant.SECONDARY,
                onClick = onToggleWatched,
                modifier = Modifier.onFocusChanged { if (it.isFocused) onOtherActionFocused() }
            )
        }
    }
}

/**
 * Yumuşak tonal bilgi paneli (Yönetmen, Tür, Oyuncular).
 * TV'de odaklanınca net vurgu çerçevesi alır; odaklanmadığında çerçevesiz dingin yüzeydir.
 */
@Composable
internal fun DetailInfoPanel(
    modifier: Modifier = Modifier,
    spacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val isTv = LocalIsTvDevice.current
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .clip(JawShapes.Large)
            .then(
                if (isTv) {
                    Modifier
                        .onFocusChanged { isFocused = it.isFocused }
                        .focusable()
                } else {
                    Modifier
                }
            )
            .background(
                if (isFocused) JawColors.SurfaceVariant.copy(alpha = 0.85f)
                else JawColors.SurfaceElevated.copy(alpha = 0.56f)
            )
            .then(
                if (isFocused) {
                    Modifier.border(2.dp, JawColors.FocusBorder, JawShapes.Large)
                } else {
                    Modifier
                }
            )
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content
    )
}

/** TV'de detay sayfasının bilgi panelinde özetin tamamı. */
@Composable
internal fun DetailFullPlot(plot: String) {
    Text(
        text = plot,
        color = JawColors.TextPrimary,
        fontSize = JawText.Body,
        lineHeight = 22.sp
    )
}

@Composable
internal fun DetailFactRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = JawColors.TextMuted,
            fontSize = JawText.Secondary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(112.dp)
        )
        Text(
            text = value,
            color = JawColors.TextPrimary,
            fontSize = JawText.Secondary,
            lineHeight = 19.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun DetailHeading(
    title: String,
    subtitle: String? = null
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(if (subtitle == null) 20.dp else 32.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(JawColors.Accent)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = JawColors.TextPrimary,
                fontSize = JawText.SectionTitle,
                fontWeight = FontWeight.SemiBold
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Caption
                )
            }
        }
    }
}

@Composable
internal fun DetailMetaStrip(values: List<String>) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        values.forEachIndexed { idx, value ->
            Text(
                text = value,
                color = JawColors.TextSecondary,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (idx < values.lastIndex) {
                Text(
                    text = "·",
                    color = JawColors.TextMuted,
                    fontSize = JawText.Body,
                    fontWeight = FontWeight.Bold
                )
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

private fun formatDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}

internal fun formatVodDuration(durationStr: String?, minutesStr: String?, durationSecs: Long?): String? {
    if (durationSecs != null && durationSecs > 0) {
        val h = durationSecs / 3600
        val m = (durationSecs % 3600) / 60
        return if (h > 0) "$h sa $m dk" else "$m dk"
    }
    if (!minutesStr.isNullOrBlank()) {
        val mins = minutesStr.toIntOrNull()
        if (mins != null && mins > 0) {
            val h = mins / 60
            val m = mins % 60
            return if (h > 0) "$h sa $m dk" else "$m dk"
        }
    }
    if (!durationStr.isNullOrBlank()) {
        val parts = durationStr.split(":")
        if (parts.size >= 2) {
            val h = parts[0].toIntOrNull() ?: 0
            val m = parts[1].toIntOrNull() ?: 0
            if (h > 0) return "$h sa $m dk"
            if (m > 0) return "$m dk"
        }
        // Sunucu süreyi bilmeyince "00:00:00" ya da "0" gönderir; bu süre gösterilmez
        return durationStr.takeIf { s -> s.any { it in '1'..'9' } }
    }
    return null
}
