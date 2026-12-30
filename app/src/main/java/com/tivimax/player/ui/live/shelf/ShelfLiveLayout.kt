package com.tivimax.player.ui.live.shelf

import androidx.compose.material.icons.filled.SearchOff
import com.tivimax.player.ui.design.JawEmptyState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.tivimax.player.ui.live.channelSearchResults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tivimax.player.R
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveCategory
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.jawBackdrop
import com.tivimax.player.ui.tv.JawSearchField
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val SEE_ALL_RECENT = "raf:son"
private const val SEE_ALL_FAVORITES = "raf:favori"
private const val SEE_ALL_CHANNELS = "raf:tumu"

/** Son gruplama. Ekrana dönünce kanal listesi aynıysa raflar beklemeden çizilir. */
private var lastGrouping: Pair<List<LiveStream>, Map<String, List<LiveStream>>>? = null

/** Kanalları kategoriye göre arka planda gruplar; yeni liste hazırlanırken eski gruplama ekranda kalır. */
@Composable
private fun rememberChannelsByCategory(channels: List<LiveStream>): Map<String, List<LiveStream>>? {
    val grouped by produceState(initialValue = lastGrouping?.takeIf { it.first === channels }?.second, channels) {
        val cached = lastGrouping
        if (cached != null && cached.first === channels) {
            value = cached.second
            return@produceState
        }
        // Liste boşalınca eski listenin rafları kalmaz
        if (channels.isEmpty()) {
            value = null
            return@produceState
        }
        val computed = withContext(Dispatchers.Default) { channels.groupBy { it.categoryId } }
        lastGrouping = channels to computed
        value = computed
    }
    return grouped
}

/**
 * JAW IPTV Raf Düzeni.
 * Öne çıkan kanal alanı, yatay raflar, hızlı arama ızgarası, yenileme ve düzen değiştirici içerir.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfLiveLayout(
    allLiveStreams: List<LiveStream>,
    visibleCategories: List<LiveCategory>,
    recentChannels: List<LiveStream>,
    /** Kullanıcının "Sırala" ile verdiği sırada. */
    favoriteChannels: List<LiveStream>,
    favoriteIds: Set<String>,
    epgSummaryMap: Map<Int, EpgProgram>,
    currentPlayingId: Int?,
    isLoading: Boolean,
    onChannelClick: (LiveStream) -> Unit,
    onFavoriteToggle: (LiveStream) -> Unit,
    onLoadEpg: (Int) -> Unit,
    onToggleLayout: () -> Unit,
    modifier: Modifier = Modifier,
    /** Ekran başka yerden "tümünü gör" ile açıldıysa ilk gösterilecek grup: "favorites" ya da "recents". */
    initialGroup: String? = null,
    /** Genel aramadan gelindiyse ilk sorgu. */
    initialQuery: String = "",
    onInitialApplied: () -> Unit = {}
) {
    val isTv = LocalIsTvDevice.current
    val initialSeeAllId = when (initialGroup) {
        "favorites" -> SEE_ALL_FAVORITES
        "recents" -> SEE_ALL_RECENT
        else -> null
    }
    var searchQuery by rememberSaveable { mutableStateOf(initialQuery) }

    var nowEpochSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            nowEpochSec = System.currentTimeMillis() / 1000L
        }
    }

    BackHandler(enabled = searchQuery.isNotBlank()) {
        searchQuery = ""
    }

    // İlk gruplama bitene dek null: raflar eksik çizilmez, kayıtlı kaydırma konumu kısa listede sıfırlanmaz
    val streamsByCategory = rememberChannelsByCategory(allLiveStreams)

    val contentCategories = remember(visibleCategories, streamsByCategory) {
        visibleCategories
            .filter {
                it.categoryId != "all" && it.categoryId != "favorites" && it.categoryId != "recents" &&
                    !streamsByCategory?.get(it.categoryId).isNullOrEmpty()
            }
            .distinctBy { it.categoryId }
    }

    // "Tümünü gör" ile açılan rafın kimliği; oynatıcıdan dönünce aynı ekran açık kalır
    var seeAllId by rememberSaveable { mutableStateOf(initialSeeAllId) }
    // Ekranın saklanan hâli geri yüklendiyse yukarıdaki ilk değerler kullanılmaz; yeni istek burada uygulanır
    LaunchedEffect(Unit) {
        if (initialQuery.isNotBlank()) {
            searchQuery = initialQuery
            seeAllId = null
        } else if (initialSeeAllId != null) {
            searchQuery = ""
            seeAllId = initialSeeAllId
        }
        onInitialApplied()
    }
    val seeAll: Pair<String, List<LiveStream>>? = when (val id = seeAllId) {
        null -> null
        SEE_ALL_RECENT -> "Son izlenenler" to recentChannels
        SEE_ALL_FAVORITES -> "Favori kanallar" to favoriteChannels
        SEE_ALL_CHANNELS -> "Tüm kanallar" to allLiveStreams
        else -> contentCategories.firstOrNull { it.categoryId == id }
            ?.let { it.categoryName to streamsByCategory?.get(id).orEmpty() }
    }
    val listState = rememberLazyListState()

    if (seeAll != null) {
        SeeAllCategoryView(
            categoryTitle = seeAll.first,
            channels = seeAll.second,
            epgSummaryMap = epgSummaryMap,
            favoriteIds = favoriteIds,
            currentPlayingId = currentPlayingId,
            onChannelClick = onChannelClick,
            onFavoriteToggle = onFavoriteToggle,
            onLoadEpg = onLoadEpg,
            onBack = { seeAllId = null },
            modifier = modifier,
            nowEpochSec = nowEpochSec
        )
        return
    }

    if (seeAllId != null && streamsByCategory == null && allLiveStreams.isNotEmpty()) {
        Box(modifier = modifier.fillMaxSize().jawBackdrop(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.5.dp)
        }
        return
    }

    val isSearching = searchQuery.isNotBlank()
    val searchResults by channelSearchResults(allLiveStreams, searchQuery)

    val heroChannel = remember(recentChannels, favoriteChannels, allLiveStreams) {
        recentChannels.firstOrNull() ?: favoriteChannels.firstOrNull() ?: allLiveStreams.firstOrNull()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .jawBackdrop()
    ) {
        // Sade üst çubuk (kutu çerçevesi ve dekoratif rozet yok)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(JawColors.Background.copy(alpha = 0.94f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                JawSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = stringResource(R.string.live_shelf_search_hint),
                    modifier = Modifier.weight(1f)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    ShelfTopActionButton(
                        icon = Icons.AutoMirrored.Filled.ViewList,
                        contentDescription = "Liste düzenine geç",
                        tint = JawColors.Accent,
                        onClick = onToggleLayout
                    )
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = JawColors.Hairline
            )
        }

        // Arama Sonuçları veya Raflar
        if (isSearching) {
            val results = searchResults
            if (results == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.5.dp)
                }
            } else if (results.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    JawEmptyState(
                        icon = Icons.Default.SearchOff,
                        title = "\"$searchQuery\" için sonuç yok",
                        message = "Başka bir kelime dene."
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 90.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (isTv) Modifier else Modifier.imePadding())
                ) {
                    gridItemsIndexed(
                        items = results,
                        key = { index, ch -> "shelf_search_${ch.streamId}_${ch.categoryId}_$index" }
                    ) { _, channel ->
                        val isFav = favoriteIds.contains(channel.streamId.toString())
                        val isPlaying = currentPlayingId == channel.streamId

                        ShelfChannelCard(
                            channel = channel,
                            epg = epgSummaryMap[channel.streamId],
                            isFavorite = isFav,
                            isPlaying = isPlaying,
                            onChannelClick = { onChannelClick(channel) },
                            onFavoriteToggle = { onFavoriteToggle(channel) },
                            onLoadEpg = { onLoadEpg(channel.streamId) },
                            modifier = Modifier.fillMaxWidth(),
                            nowEpochSec = nowEpochSec
                        )
                    }

                }
            }
        } else if (isLoading && allLiveStreams.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = JawColors.Accent,
                        modifier = Modifier.size(36.dp),
                        strokeWidth = 3.dp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Kanallar hazırlanıyor...",
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Secondary
                    )
                }
            }
        } else if (allLiveStreams.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = null,
                        tint = JawColors.TextMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.live_shelf_empty),
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Body
                    )
                }
            }
        } else if (streamsByCategory == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.5.dp)
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 4.dp, bottom = 90.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (heroChannel != null) {
                    item(key = "hero_section") {
                        HeroCard(
                            channel = heroChannel,
                            epg = epgSummaryMap[heroChannel.streamId],
                            isFavorite = favoriteIds.contains(heroChannel.streamId.toString()),
                            onPlay = onChannelClick,
                            onFavoriteToggle = onFavoriteToggle,
                            onLoadEpg = { onLoadEpg(heroChannel.streamId) },
                            nowEpochSec = nowEpochSec
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                if (recentChannels.isNotEmpty()) {
                    item(key = "shelf_recent") {
                        ShelfRow(
                            title = stringResource(R.string.live_shelf_continue),
                            channels = recentChannels,
                            epgSummaryMap = epgSummaryMap,
                            favoriteIds = favoriteIds,
                            currentPlayingId = currentPlayingId,
                            onChannelClick = onChannelClick,
                            onFavoriteToggle = onFavoriteToggle,
                            onLoadEpg = onLoadEpg,
                            onSeeAllClick = {
                                seeAllId = SEE_ALL_RECENT
                            },
                            nowEpochSec = nowEpochSec
                        )
                    }
                }

                if (favoriteChannels.isNotEmpty()) {
                    item(key = "shelf_favorites") {
                        ShelfRow(
                            title = stringResource(R.string.live_shelf_favorites),
                            channels = favoriteChannels,
                            epgSummaryMap = epgSummaryMap,
                            favoriteIds = favoriteIds,
                            currentPlayingId = currentPlayingId,
                            onChannelClick = onChannelClick,
                            onFavoriteToggle = onFavoriteToggle,
                            onLoadEpg = onLoadEpg,
                            onSeeAllClick = {
                                seeAllId = SEE_ALL_FAVORITES
                            },
                            nowEpochSec = nowEpochSec
                        )
                    }
                }

                if (allLiveStreams.isNotEmpty()) {
                    item(key = "shelf_all_channels") {
                        ShelfRow(
                            title = stringResource(R.string.live_shelf_all_channels),
                            channels = allLiveStreams,
                            epgSummaryMap = epgSummaryMap,
                            favoriteIds = favoriteIds,
                            currentPlayingId = currentPlayingId,
                            onChannelClick = onChannelClick,
                            onFavoriteToggle = onFavoriteToggle,
                            onLoadEpg = onLoadEpg,
                            onSeeAllClick = {
                                seeAllId = SEE_ALL_CHANNELS
                            },
                            nowEpochSec = nowEpochSec
                        )
                    }
                }

                itemsIndexed(
                    items = contentCategories,
                    key = { index, cat -> "shelf_cat_${cat.categoryId}_$index" }
                ) { _, cat ->
                    val catChannels = streamsByCategory[cat.categoryId] ?: emptyList()
                    if (catChannels.isNotEmpty()) {
                        ShelfRow(
                            title = cat.categoryName,
                            channels = catChannels,
                            epgSummaryMap = epgSummaryMap,
                            favoriteIds = favoriteIds,
                            currentPlayingId = currentPlayingId,
                            onChannelClick = onChannelClick,
                            onFavoriteToggle = onFavoriteToggle,
                            onLoadEpg = onLoadEpg,
                            onSeeAllClick = {
                                seeAllId = cat.categoryId
                            },
                            nowEpochSec = nowEpochSec
                        )
                    }
                }

            }
        }
    }
}

@Composable
private fun ShelfTopActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(JawShapes.Pill)
            .background(if (isFocused) JawColors.SurfaceVariant else Color.Transparent)
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = JawShapes.Pill,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isFocused) JawColors.Accent else tint,
            modifier = Modifier.size(20.dp)
        )
    }
}
