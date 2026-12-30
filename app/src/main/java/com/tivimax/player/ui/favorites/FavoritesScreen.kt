package com.tivimax.player.ui.favorites

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.MediaPosterCard
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.*
import com.tivimax.player.ui.player.components.LiveProgramNow
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun FavoritesScreen(viewModel: MainViewModel, newEpisodeSeriesIds: Set<Int> = emptySet()) {
    // G-034: Seçili sekme ve konum bellekte saklanır; detaydan dönünce aynı yerden başlar
    val positionStore = viewModel.catalogPositions
    var selectedTab by remember {
        mutableIntStateOf((positionStore.get("fav:sekme")?.firstIndex ?: 0).coerceIn(0, 2))
    }

    val isTvDevice = LocalIsTvDevice.current
    BackHandler(enabled = !isTvDevice && selectedTab != 0) {
        selectedTab = 0
    }

    val favChannels by viewModel.favoriteLiveStreams.collectAsState()
    val favMovies by viewModel.favoriteVodStreams.collectAsState()
    val favSeries by viewModel.favoriteSeriesStreams.collectAsState()
    val watchProgressMap by viewModel.watchProgressMap.collectAsState()
    val epgSummaryMap by viewModel.epgSummaryMap.collectAsState()

    // Biten programlar yenilensin diye dakikada bir ilerleyen saat
    var nowEpochSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            nowEpochSec = System.currentTimeMillis() / 1000L
        }
    }

    val tabs = listOf(
        "Canlı" to favChannels.size,
        "Filmler" to favMovies.size,
        "Diziler" to favSeries.size
    )

    val configuration = LocalConfiguration.current
    val isWideScreen = isWideLayout()
    val gridColumns = if (isWideScreen) (configuration.screenWidthDp / 148).coerceIn(5, 7) else 3
    val gridSpacing = if (isWideScreen) 12.dp else 10.dp

    val positionKey = "fav:$selectedTab"
    val savedPosition = remember(positionKey) { positionStore.get(positionKey) }

    val liveListState = rememberSaveable(
        "fav_live_list",
        saver = LazyListState.Saver
    ) {
        val savedLive = positionStore.get("fav:0")
        LazyListState(savedLive?.firstIndex ?: 0, savedLive?.offset ?: 0)
    }

    val gridState = rememberSaveable(
        positionKey,
        saver = LazyGridState.Saver
    ) {
        LazyGridState(savedPosition?.firstIndex ?: 0, savedPosition?.offset ?: 0)
    }

    DisposableEffect(positionKey) {
        val shownTab = selectedTab // onDispose çalışırken selectedTab yeni sekmedir
        onDispose {
            if (shownTab == 0) {
                positionStore.save(positionKey, liveListState.firstVisibleItemIndex, liveListState.firstVisibleItemScrollOffset)
            } else {
                positionStore.save(positionKey, gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
            }
            positionStore.save("fav:sekme", selectedTab, 0)
        }
    }

    // G-034: TV'de dönüşte son açılan öğeye odak ver
    val restoreFocusKey = remember(positionKey) {
        if (isTvDevice) positionStore.lastOpenedItemKey?.takeIf { it.startsWith("fav_") } else null
    }
    val restoreFocusRequester = remember { FocusRequester() }
    LaunchedEffect(restoreFocusKey) {
        if (restoreFocusKey == null) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        if (!restoreFocusRequester.requestFocusSafely()) {
            withFrameNanos { }
            restoreFocusRequester.requestFocusSafely()
        }
        positionStore.lastOpenedItemKey = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Üst Başlık ve Segmentli Filtre Sekmeleri (Canlı / Filmler / Diziler)
        if (isWideScreen) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Favoriler",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.ScreenTitle,
                    fontWeight = FontWeight.Bold
                )

                FavoritesSegmentedTabs(
                    tabs = tabs,
                    selectedTab = selectedTab,
                    fillWidth = false,
                    onSelectTab = { selectedTab = it }
                )
            }
        } else {
            // Başlık üst çubukta yazıyor
            FavoritesSegmentedTabs(
                tabs = tabs,
                selectedTab = selectedTab,
                fillWidth = true,
                onSelectTab = { selectedTab = it }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        val isEmpty = when (selectedTab) {
            0 -> favChannels.isEmpty()
            1 -> favMovies.isEmpty()
            else -> favSeries.isEmpty()
        }

        if (isEmpty) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                JawEmptyState(
                    icon = Icons.Default.StarBorder,
                    title = "Henüz favorin yok",
                    message = if (isTvDevice) "Kanalda OK tuşunu basılı tut. Filmin ya da dizinin sayfasında yıldızı seç." else "Bir kanalda ya da filmde ☆'a dokun."
                )
            }
        } else if (selectedTab == 0) {
            // CANLI KANALLAR: İnce çizgi ayırıcılı temiz liste satırları
            LazyColumn(
                state = liveListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 2.dp, bottom = 96.dp)
            ) {
                itemsIndexed(favChannels, key = { idx, it -> "fav_live_${it.streamId}_$idx" }) { idx, channel ->
                    val itemKey = "fav_live_${channel.streamId}_$idx"
                    val epg = epgSummaryMap[channel.streamId]
                    LaunchedEffect(channel.streamId, LiveProgramNow.reloadKey(epg, nowEpochSec)) {
                        delay(150) // Hızlı kaydırırken geçilen satırlar için istek atılmasın
                        viewModel.loadEpgSummary(channel.streamId)
                    }
                    FocusRestoreSlot(itemKey, restoreFocusKey, restoreFocusRequester) {
                        FavoriteLiveChannelRow(
                            channel = channel,
                            programTitle = epg?.getDecodedTitle() ?: channel.currentProgram,
                            showDivider = idx < favChannels.lastIndex,
                            onClick = {
                                positionStore.lastOpenedItemKey = itemKey
                                viewModel.playLiveChannel(channel)
                            }
                        )
                    }
                }
            }
        } else {
            // FİLMLER / DİZİLER: Mobilde 3 sütunlu temiz afiş ızgarası
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 2.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                verticalArrangement = Arrangement.spacedBy(gridSpacing)
            ) {
                if (selectedTab == 1) {
                    itemsIndexed(favMovies, key = { idx, it -> "fav_vod_${it.streamId}_$idx" }) { idx, movie ->
                        val rating = movie.rating ?: movie.rating5Based?.let { String.format(Locale.US, "%.1f", it * 2) }
                        val prog = watchProgressMap[movie.streamId.toString()]
                        val progressFraction = if (prog != null && !prog.isWatched && prog.durationMs > 0L) {
                            (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        val itemKey = "fav_vod_${movie.streamId}_$idx"
                        FocusRestoreSlot(itemKey, restoreFocusKey, restoreFocusRequester) {
                            MediaPosterCard(
                                imageUrl = movie.streamIcon,
                                title = movie.name,
                                subtitle = "Film",
                                rating = rating,
                                watchProgress = progressFraction,
                                isFavorite = true,
                                onClick = {
                                    positionStore.lastOpenedItemKey = itemKey
                                    viewModel.loadVodDetail(movie)
                                }
                            )
                        }
                    }
                } else {
                    itemsIndexed(favSeries, key = { idx, it -> "fav_series_${it.seriesId}_$idx" }) { idx, series ->
                        val rating = series.rating ?: series.rating5Based?.let { String.format(Locale.US, "%.1f", it * 2) }
                        val releaseYear = series.releaseDate?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
                        val seriesSubtitle = if (releaseYear != null) "$releaseYear • Dizi" else "Dizi"
                        val itemKey = "fav_series_${series.seriesId}_$idx"
                        FocusRestoreSlot(itemKey, restoreFocusKey, restoreFocusRequester) {
                            MediaPosterCard(
                                imageUrl = series.cover,
                                title = series.name,
                                subtitle = seriesSubtitle,
                                rating = rating,
                                isFavorite = true,
                                badge = if (series.seriesId in newEpisodeSeriesIds) "Yeni bölüm" else null,
                                onClick = {
                                    positionStore.lastOpenedItemKey = itemKey
                                    viewModel.loadSeriesDetail(series)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteLiveChannelRow(
    channel: LiveStream,
    programTitle: String?,
    showDivider: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = JawShapes.Small,
            color = if (isFocused) JawColors.SurfaceElevated else Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .dpadFocusable(
                    shape = JawShapes.Small,
                    focusedBorderColor = JawColors.FocusBorder,
                    onClick = onClick,
                    onFocusStateChange = { isFocused = it }
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 58.dp)
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(JawShapes.Small)
                        .background(JawColors.SurfaceVariant)
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncShimmerImage(
                        model = channel.streamIcon,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        placeholderIcon = Icons.Default.Tv,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (channel.num > 0) {
                            Text(
                                text = "${channel.num}",
                                color = JawColors.TextMuted,
                                fontSize = JawText.Caption,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                        Text(
                            text = channel.name,
                            color = JawColors.TextPrimary,
                            fontSize = JawText.Body,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val program = programTitle?.trim()?.takeIf { it.isNotBlank() }
                    if (program != null) {
                        Text(
                            text = program,
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = JawColors.Gold,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Oynat",
                    tint = if (isFocused) JawColors.Accent else JawColors.TextMuted,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 60.dp, end = 8.dp),
                color = JawColors.Hairline,
                thickness = 0.5.dp
            )
        }
    }
}

@Composable
private fun FavoritesSegmentedTabs(
    tabs: List<Pair<String, Int>>,
    selectedTab: Int,
    fillWidth: Boolean,
    onSelectTab: (Int) -> Unit
) {
    Surface(
        shape = JawShapes.Pill,
        color = JawColors.Surface,
        border = BorderStroke(0.75.dp, JawColors.Border),
        modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier
    ) {
        Row(
            modifier = Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            tabs.forEachIndexed { index, (title, count) ->
                val isSelected = selectedTab == index
                var isFocused by remember { mutableStateOf(false) }
                Surface(
                    shape = JawShapes.Pill,
                    color = when {
                        isSelected -> JawColors.Accent
                        isFocused -> JawColors.SurfaceElevated
                        else -> Color.Transparent
                    },
                    modifier = Modifier
                        .then(if (fillWidth) Modifier.weight(1f) else Modifier)
                        .height(36.dp)
                        .dpadFocusable(
                            shape = JawShapes.Pill,
                            focusedBorderColor = JawColors.FocusBorder,
                            isAccentFilled = isSelected,
                            onClick = { onSelectTab(index) },
                            onFocusStateChange = { isFocused = it }
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = if (fillWidth) 8.dp else 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                    ) {
                        Text(
                            text = title,
                            fontSize = JawText.Secondary,
                            fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) JawColors.OnAccent else JawColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (count > 0) {
                            Text(
                                text = "$count",
                                fontSize = JawText.Caption,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSelected) JawColors.OnAccent.copy(alpha = 0.78f) else JawColors.TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusRestoreSlot(
    itemKey: String,
    restoreFocusKey: String?,
    requester: FocusRequester,
    content: @Composable () -> Unit
) {
    if (restoreFocusKey != null && itemKey == restoreFocusKey) {
        Box(modifier = Modifier.focusRequester(requester)) { content() }
    } else {
        content()
    }
}
