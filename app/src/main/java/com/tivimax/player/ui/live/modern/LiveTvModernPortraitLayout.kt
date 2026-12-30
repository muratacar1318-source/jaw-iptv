package com.tivimax.player.ui.live.modern

import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.WifiOff
import com.tivimax.player.ui.design.JawEmptyState
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.SwapVert
import com.tivimax.player.ui.design.JawButton
import com.tivimax.player.ui.design.JawButtonVariant
import com.tivimax.player.ui.live.UniqueChannels
import com.tivimax.player.ui.live.groups.AddToGroupDialog
import com.tivimax.player.ui.live.groups.ChannelReorderPane
import com.tivimax.player.ui.live.groups.LiveGroupManagerDialog
import com.tivimax.player.ui.live.groups.LiveGroups
import androidx.activity.compose.BackHandler
import com.tivimax.player.R
import com.tivimax.player.util.LocalIsTvDevice
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveCategory
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.SortOption
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.GlobalSearchOptionsCard
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.jawBackdrop
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Modern ve Akıcı Canlı TV Dikey Telefon Düzeni.
 *
 * Özellikler:
 * 1. Sol dikey kategori sütunu kaldırılmıştır; tam ekran kanal listesine ayrılmıştır.
 * 2. Üstte modern arama, görünüm modu, sıralama ve yenileme çubuğu.
 * 3. Yapışkan (sticky) yatay kategori çipleri ("Tümü", "Favoriler", kategoriler ve "Tümü ▾" açılır listesi).
 * 4. "Tümü" seçiliyken üst raflar ("Devam Et", "Favoriler").
 * 5. 3 farklı görünüm modu (Kompakt Liste ~74dp, 3 Sütunlu Izgara, Detaylı Liste).
 * 6. Doğrudan karta dokunarak oynatma (gereksiz play butonu yok).
 * 7. Canlı TV sekmesine tekrar dokunulduğunda en üste kaydırma desteği.
 * 8. Alt navigasyon barı arkasında kalmaması için 96dp bottom padding.
 */
@OptIn(UnstableApi::class)
@Composable
fun LiveTvModernPortraitLayout(
    viewModel: MainViewModel,
    categories: List<LiveCategory>,
    allCategories: List<LiveCategory>,
    selectedCategory: String,
    displayedChannels: List<LiveStream>,
    activePreviewChannel: LiveStream?,
    isMiniPlayerActive: Boolean,
    epgSummaryMap: Map<Int, EpgProgram>,
    favoriteIds: Set<String>,
    recentChannels: List<LiveStream>,
    currentSort: SortOption,
    isLoading: Boolean,
    searchQuery: String,
    isParentalUnlocked: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onOpenCategoryManager: () -> Unit,
    onOpenParentalDialog: () -> Unit,
    onSelectProgramDetail: (LiveStream, EpgProgram) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentViewMode by viewModel.liveViewMode.collectAsState()
    val epgProgramsMap by viewModel.epgProgramsMap.collectAsState()
    val favoriteStreams by viewModel.favoriteLiveStreams.collectAsState()
    val currentScreen by viewModel.currentScreen.collectAsState()
    val isPlayerScreen = currentScreen is Screen.Player
    val playerInstanceVersion by viewModel.playerManager.playerInstanceVersion.collectAsState()
    val isPreviewBuffering by viewModel.playerManager.isBuffering.collectAsState()
    var previewPlayerView by remember { mutableStateOf<PlayerView?>(null) }

    LaunchedEffect(previewPlayerView, playerInstanceVersion, activePreviewChannel?.streamId, isPlayerScreen) {
        val view = previewPlayerView ?: return@LaunchedEffect
        if (!isPlayerScreen && activePreviewChannel != null) {
            viewModel.playerManager.attachView(view, isPrimary = false, tag = "LiveTvModernPortrait-preview")
        }
    }

    var nowEpochSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            nowEpochSec = System.currentTimeMillis() / 1000L
        }
    }

    var showSortSheet by remember { mutableStateOf(false) }
    var showCategorySheet by remember { mutableStateOf(false) }

    // G-081: Gruplarım ve "Sırala" kipi
    val liveChannelGroups by viewModel.liveChannelGroups.collectAsState()
    val liveGroupCategories by viewModel.liveGroupCategories.collectAsState()
    var isReorderMode by remember { mutableStateOf(false) }
    var groupDialogChannel by remember { mutableStateOf<LiveStream?>(null) }
    var showGroupManager by remember { mutableStateOf(false) }
    LaunchedEffect(selectedCategory) { isReorderMode = false }

    val isTvDevice = LocalIsTvDevice.current
    val hasActiveCategory = selectedCategory != "all" && selectedCategory.isNotEmpty()
    val hasSearch = searchQuery.isNotBlank()

    BackHandler(
        enabled = !isTvDevice && (showSortSheet || showCategorySheet || hasSearch || hasActiveCategory)
    ) {
        when {
            showSortSheet -> showSortSheet = false
            showCategorySheet -> showCategorySheet = false
            hasSearch -> onSearchQueryChange("")
            hasActiveCategory -> viewModel.loadLiveStreams("all")
        }
    }

    // Kategori seçmek aramayı bitirir; arama dolu kalırsa liste arama sonucunda takılırdı
    val selectCategory: (String) -> Unit = { id ->
        onSearchQueryChange("")
        if (id == "favorites" || id == "recents") {
            viewModel.selectedLiveCategory.value = id
        } else {
            viewModel.loadLiveStreams(id)
        }
    }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    // Canlı TV sekmesine tekrar dokunulduğunda en üste yumuşak kaydır.
    // Ekranda olmayan görünümün kaydırması ilk çizimine dek bekler; ötekini tutmasın diye ayrı başlatılır
    LaunchedEffect(Unit) {
        viewModel.scrollToTopLiveEvent.collectLatest {
            coroutineScope {
                launch { listState.animateScrollToItem(0) }
                launch { gridState.animateScrollToItem(0) }
            }
        }
    }

    // Kategori değişince en tepeye çık; oynatıcıdan ya da başka sekmeden dönünce konum korunur
    var shownCategory by rememberSaveable { mutableStateOf(selectedCategory) }
    LaunchedEffect(selectedCategory) {
        if (shownCategory == selectedCategory) return@LaunchedEffect
        shownCategory = selectedCategory
        launch { listState.scrollToItem(0) }
        launch { gridState.scrollToItem(0) }
    }

    // Arama ya da sıralama değişince baştan başlanır; dönüşte ve döndürmede ikisi de aynı kaldığı için konum korunur
    val orderKey = "${currentSort.name}|$searchQuery"
    var shownOrder by rememberSaveable { mutableStateOf(orderKey) }
    LaunchedEffect(orderKey) {
        if (shownOrder == orderKey) return@LaunchedEffect
        shownOrder = orderKey
        listState.requestScrollToItem(0)
        gridState.requestScrollToItem(0)
    }

    // Kategorilerde aramayı ViewModel arka planda yapar; burada yalnız kısa listeler süzülür
    val uniqueChannels = remember(displayedChannels) {
        // Kart anahtarı yalnız kanal kimliğidir; yinelenen kimlik listeyi çökertir
        UniqueChannels.of(displayedChannels)
    }
    val filteredChannels = remember(uniqueChannels, searchQuery, selectedCategory) {
        if (searchQuery.isBlank() || (selectedCategory != "favorites" && selectedCategory != "recents")) {
            uniqueChannels
        } else {
            uniqueChannels.filter { TurkishStringNormalizer.matches(it.name, searchQuery) }
        }
    }

    // Liste değişince eskisi gibi sıra konumu korunur. Yoksa sabit anahtar yüzünden liste, eski ilk kanalı
    // izleyip arama, sıralama ya da kategori değişiminde ortadan açılırdı.
    DisposableEffect(filteredChannels) {
        listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        gridState.requestScrollToItem(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
        onDispose { }
    }

    // Toplam kanal sayısı ("Tümü" çipindeki rozet seçili kategoriye göre küçülmemeli)
    val totalChannelsCount = remember(allCategories, displayedChannels) {
        allCategories.firstOrNull { it.categoryId == "all" }?.itemCount ?: displayedChannels.size
    }

    // Favori kanallar listesi (Üst raf için)
    val favoriteChannels = favoriteStreams

    Column(
        modifier = modifier
            .fillMaxSize()
            .jawBackdrop()
    ) {
        // 1. DİKEY CANLI MİNİ ÖNİZLEME (Aktifse üstte görünür)
        AnimatedVisibility(
            visible = isMiniPlayerActive && activePreviewChannel != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            activePreviewChannel?.let { channel ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                        .clickable { viewModel.expandMiniPlayerToFullscreen() }
                ) {
                    if (!isPlayerScreen) {
                        AndroidView(
                            factory = { ctx ->
                                val view = LayoutInflater.from(ctx)
                                    .inflate(R.layout.player_texture_view, null, false) as PlayerView
                                view.apply {
                                    useController = false
                                    setKeepContentOnPlayerReset(true)
                                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                }
                                previewPlayerView = view
                                view
                            },
                            update = {},
                            onRelease = { playerView ->
                                if (previewPlayerView === playerView) {
                                    previewPlayerView = null
                                }
                                viewModel.playerManager.detachView(playerView, tag = "LiveTvModernPortrait-preview")
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (isPreviewBuffering) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(JawShapes.Small)
                                        .background(JawColors.SurfaceElevated.copy(alpha = 0.85f))
                                        .padding(6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncShimmerImage(
                                        model = channel.streamIcon,
                                        contentDescription = channel.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                        placeholderIcon = Icons.Default.Tv
                                    )
                                }
                                CircularProgressIndicator(
                                    color = JawColors.Accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(JawShapes.Small)
                                    .background(JawColors.Live)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Canlı",
                                    color = Color.White,
                                    fontSize = JawText.Caption,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = channel.name,
                                color = Color.White,
                                fontSize = JawText.Secondary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { viewModel.expandMiniPlayerToFullscreen() },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fullscreen,
                                    contentDescription = "Tam ekran",
                                    tint = JawColors.Accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = { viewModel.closeMiniPlayer() },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Kapat",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. ÜST BAR (Arama + Görünüm Modu + Sıralama + Yenile + Raf Düzeni Butonu)
        LiveTvTopBar(
            searchQuery = searchQuery,
            onSearchQueryChange = onSearchQueryChange,
            currentViewMode = currentViewMode,
            onViewModeToggle = {
                val nextMode = when (currentViewMode) {
                    UserPreferences.LIVE_VIEW_COMPACT -> UserPreferences.LIVE_VIEW_GRID
                    UserPreferences.LIVE_VIEW_GRID -> UserPreferences.LIVE_VIEW_DETAILED
                    else -> UserPreferences.LIVE_VIEW_COMPACT
                }
                viewModel.setLiveViewMode(nextMode)
            },
            onOpenSortSheet = { showSortSheet = true },
            onToggleShelfLayout = { viewModel.setLiveLayoutMode(UserPreferences.LIVE_LAYOUT_SHELF) },
            // Favoriler, gruplar ve son izlenenler kendi sırasıyla gelir; bu seçim onları değiştirmez
            showSort = !LiveGroups.isReorderable(selectedCategory) && selectedCategory != "recents"
        )

        // 3. YATAY KATEGORİ ÇİP SATIRI ("Tümü", "Favoriler", kategoriler, "Tümü ▾")
        CategoryChipsRow(
            categories = categories,
            selectedCategory = selectedCategory,
            totalChannelsCount = totalChannelsCount,
            recentChannelsCount = recentChannels.size,
            favoriteChannelsCount = favoriteIds.size,
            groupCategories = liveGroupCategories,
            onOpenGroups = { showGroupManager = true },
            onCategorySelected = selectCategory,
            onOpenAllCategories = { showCategorySheet = true }
        )

        // G-081: Favoriler ve özel gruplarda "Sırala" düğmesi
        val showSortButton = LiveGroups.isReorderable(selectedCategory) &&
            searchQuery.isBlank() && filteredChannels.size > 1
        // G-075: +18 kilit düğmesi yalnız listede +18 kategori varken görünür; çocuk profilinde hiç görünmez.
        val showParentalButton by viewModel.hasAdultLiveCategory.collectAsState()
        if (!isReorderMode && (showSortButton || showParentalButton)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showParentalButton) {
                    Box(
                        modifier = Modifier
                            .height(JawSizes.MinTouch)
                            .dpadFocusable(
                                focusedBorderColor = JawColors.FocusBorder,
                                shape = JawShapes.Small,
                                onClick = {
                                    if (isParentalUnlocked) viewModel.lockParental()
                                    else onOpenParentalDialog()
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = JawShapes.Small,
                            color = if (isParentalUnlocked) JawColors.Danger.copy(alpha = 0.18f) else JawColors.SurfaceElevated,
                            border = BorderStroke(1.dp, if (isParentalUnlocked) JawColors.Danger else JawColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isParentalUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = if (isParentalUnlocked) JawColors.Danger else JawColors.TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (isParentalUnlocked) "+18 açık (kilitle)" else "+18 korumalı",
                                    color = if (isParentalUnlocked) JawColors.Danger else JawColors.TextSecondary,
                                    fontSize = JawText.Caption,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                }
                if (showSortButton) {
                    Text(
                        text = "${filteredChannels.size} kanal",
                        color = JawColors.TextMuted,
                        fontSize = JawText.Caption,
                        modifier = Modifier.weight(1f)
                    )
                    JawButton(
                        text = "Sırala",
                        onClick = { isReorderMode = true },
                        variant = JawButtonVariant.TEXT,
                        icon = Icons.Default.SwapVert
                    )
                }
            }
        }

        // 4. KANAL LİSTESİ VEYA IZGARA ALANI
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                // Klavye listenin altını örtmesin
                .then(if (isTvDevice) Modifier else Modifier.imePadding())
        ) {
            if (isReorderMode) {
                ChannelReorderPane(
                    title = when {
                        selectedCategory == "favorites" -> "Favoriler"
                        else -> liveGroupCategories.firstOrNull { it.categoryId == selectedCategory }?.categoryName ?: "Grup"
                    },
                    categoryId = selectedCategory,
                    channels = filteredChannels,
                    onSave = { cat, ids -> viewModel.saveLiveChannelOrder(cat, ids) },
                    onDone = { isReorderMode = false },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )
            } else if (isLoading && displayedChannels.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = JawColors.Accent)
                }
            } else if (filteredChannels.isEmpty()) {
                // Boş Durum
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        if (searchQuery.isNotEmpty()) {
                            JawEmptyState(
                                icon = Icons.Default.SearchOff,
                                title = "\"$searchQuery\" için sonuç yok",
                                message = "Başka bir kelime dene."
                            )
                        } else if (selectedCategory == "favorites") {
                            JawEmptyState(
                                icon = Icons.Default.StarBorder,
                                title = "Henüz favorin yok",
                                message = if (isTvDevice) "Bir kanalda ya da filmde ☆ simgesini seç." else "Bir kanalda ya da filmde ☆'a dokun."
                            )
                        } else if (LiveGroups.isGroupCategory(selectedCategory)) {
                            JawEmptyState(
                                icon = Icons.Default.Folder,
                                title = "Bu grupta kanal yok",
                                message = "Bir kanala basılı tut ve \"Gruba ekle\"yi seç."
                            )
                        } else if (selectedCategory == "recents") {
                            JawEmptyState(
                                icon = Icons.Default.History,
                                title = "Henüz kanal izlemedin",
                                message = "İzlediğin kanallar burada, en son izlediğin başta durur."
                            )
                        } else if (viewModel.liveLoadFailed.collectAsState().value) {
                            JawEmptyState(
                                icon = Icons.Default.WifiOff,
                                title = "İçerik yüklenemedi",
                                message = "Bağlantını kontrol edip tekrar dene.",
                                actionLabel = "Tekrar dene",
                                onAction = { viewModel.loadLiveStreams(selectedCategory) }
                            )
                        } else {
                            JawEmptyState(
                                icon = Icons.Default.FolderOpen,
                                title = if (selectedCategory == "all") "Bu listede kanal yok" else "Bu kategoride içerik yok"
                            )
                        }

                        if (searchQuery.isNotBlank()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            GlobalSearchOptionsCard(
                                query = searchQuery,
                                currentScope = "live",
                                isAllCategory = selectedCategory == "all",
                                onSearchAllLive = { viewModel.searchAcrossAllLive(searchQuery) },
                                onSearchAllVod = { viewModel.searchAcrossAllVod(searchQuery) },
                                onSearchAllSeries = { viewModel.searchAcrossAllSeries(searchQuery) }
                            )
                        }
                    }
                }
            } else {
                when (currentViewMode) {
                    UserPreferences.LIVE_VIEW_GRID -> {
                        // ====================================================================
                        // 2. MOD: 3 SÜTUNLU IZGARA (GRID)
                        // ====================================================================
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            state = gridState,
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            gridItemsIndexed(
                                items = filteredChannels,
                                key = { _, ch -> "grid_${ch.streamId}" },
                                contentType = { _, _ -> "channel" }
                            ) { _, channel ->
                                val isFavorite = favoriteIds.contains(channel.streamId.toString())
                                val isCurrentPlaying = activePreviewChannel?.streamId == channel.streamId &&
                                        (isMiniPlayerActive || viewModel.playerManager.player?.isPlaying == true)

                                ChannelGridCard(
                                    channel = channel,
                                    isFavorite = isFavorite,
                                    isPlaying = isCurrentPlaying,
                                    onChannelClick = { viewModel.playLiveChannel(channel) },
                                    onFavoriteToggle = { viewModel.toggleFavoriteLive(channel.streamId.toString()) },
                                    onAddToGroup = { groupDialogChannel = channel }
                                )
                            }

                        }
                    }

                    UserPreferences.LIVE_VIEW_DETAILED -> {
                        // ====================================================================
                        // 3. MOD: DETAYLI LİSTE
                        // ====================================================================
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(
                                items = filteredChannels,
                                key = { _, ch -> "detail_${ch.streamId}" },
                                contentType = { _, _ -> "channel" }
                            ) { _, channel ->
                                val isFavorite = favoriteIds.contains(channel.streamId.toString())
                                val isCurrentPlaying = activePreviewChannel?.streamId == channel.streamId &&
                                        (isMiniPlayerActive || viewModel.playerManager.player?.isPlaying == true)
                                val currentEpg = epgSummaryMap[channel.streamId]
                                val channelPrograms = epgProgramsMap[channel.streamId]
                                val nextEpg = remember(channelPrograms, currentEpg, nowEpochSec) {
                                    if (channelPrograms != null && currentEpg != null) {
                                        val idx = channelPrograms.indexOfFirst { it.id == currentEpg.id }
                                        if (idx >= 0 && idx + 1 < channelPrograms.size) {
                                            channelPrograms[idx + 1]
                                        } else {
                                            val threshold = if (currentEpg.stopTimestamp > 0) currentEpg.stopTimestamp else nowEpochSec
                                            channelPrograms.firstOrNull { it.startTimestamp >= threshold }
                                        }
                                    } else {
                                        null
                                    }
                                }

                                ChannelDetailedCard(
                                    channel = channel,
                                    epg = currentEpg,
                                    nextEpg = nextEpg,
                                    isFavorite = isFavorite,
                                    isPlaying = isCurrentPlaying,
                                    onChannelClick = { viewModel.playLiveChannel(channel) },
                                    onFavoriteToggle = { viewModel.toggleFavoriteLive(channel.streamId.toString()) },
                                    onLoadEpg = { viewModel.loadEpgSummary(channel.streamId) },
                                    onAddToGroup = { groupDialogChannel = channel },
                                    nowEpochSec = nowEpochSec
                                )
                            }

                        }
                    }

                    else -> {
                        // ====================================================================
                        // 1. MOD: VARSAYILAN KOMPAKT LİSTE (~74dp kartlar, tek ekranda 8-9 kanal)
                        // ====================================================================
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // ÜST RAFLAR (Sadece "Tümü" seçiliyken ve arama yapılmıyorken gösterilir!)
                            if (selectedCategory == "all" && searchQuery.isBlank()) {
                                item(key = "section_shelves", contentType = "shelves") {
                                    LiveShelvesSection(
                                        recentChannels = recentChannels,
                                        favoriteChannels = favoriteChannels,
                                        epgSummaryMap = epgSummaryMap,
                                        currentPlayingId = activePreviewChannel?.streamId,
                                        onChannelClick = { channel ->
                                            viewModel.playLiveChannel(channel)
                                        },
                                        modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                                    )
                                }
                            }

                            // Kanal Kartları
                            itemsIndexed(
                                items = filteredChannels,
                                key = { _, ch -> "compact_${ch.streamId}" },
                                contentType = { _, _ -> "channel" }
                            ) { _, channel ->
                                val isFavorite = favoriteIds.contains(channel.streamId.toString())
                                val isCurrentPlaying = activePreviewChannel?.streamId == channel.streamId &&
                                        (isMiniPlayerActive || viewModel.playerManager.player?.isPlaying == true)

                                ChannelRowCard(
                                    channel = channel,
                                    epg = epgSummaryMap[channel.streamId],
                                    isFavorite = isFavorite,
                                    isPlaying = isCurrentPlaying,
                                    onChannelClick = { viewModel.playLiveChannel(channel) },
                                    onFavoriteToggle = { viewModel.toggleFavoriteLive(channel.streamId.toString()) },
                                    onLoadEpg = { viewModel.loadEpgSummary(channel.streamId) },
                                    // Program bilgisi yoksa menüde "Program rehberi" satırı görünmez
                                    onShowEpgDetail = epgSummaryMap[channel.streamId]?.let { prog ->
                                        { onSelectProgramDetail(channel, prog) }
                                    },
                                    onAddToGroup = { groupDialogChannel = channel },
                                    nowEpochSec = nowEpochSec
                                )
                            }

                        }
                    }
                }
            }
        }
    }

    // --- SIRALAMA SEÇENEKLERİ BOTTOM SHEET ---
    if (showSortSheet) {
        LiveSortBottomSheet(
            currentSort = currentSort,
            onSortSelected = { sortOption ->
                viewModel.setLiveSort(sortOption)
            },
            onDismiss = { showSortSheet = false }
        )
    }

    // --- TAM KATEGORİ SEÇİCİ BOTTOM SHEET ("Tümü ▾") ---
    if (showCategorySheet) {
        CategorySelectorBottomSheet(
            categories = listOf(
                LiveCategory("recents", "Son izlenenler", itemCount = recentChannels.size),
                LiveCategory("favorites", "Favoriler", itemCount = favoriteIds.size)
            ) + liveGroupCategories + categories,
            selectedCategory = selectedCategory,
            onCategorySelected = selectCategory,
            onDismiss = { showCategorySheet = false }
        )
    }

    // --- G-081: GRUBA EKLE / GRUPTAN ÇIKAR ---
    groupDialogChannel?.let { target ->
        AddToGroupDialog(
            channel = target,
            groups = liveChannelGroups,
            onToggleGroup = { groupId -> viewModel.toggleChannelInLiveGroup(groupId, target.streamId) },
            onCreateGroup = { name -> viewModel.createLiveGroup(name, target.streamId) },
            onDismiss = { groupDialogChannel = null }
        )
    }

    // --- G-081: GRUPLARIM YÖNETİMİ ---
    if (showGroupManager) {
        LiveGroupManagerDialog(
            groups = liveChannelGroups,
            visibleCounts = remember(liveGroupCategories) {
                liveGroupCategories.associate { (LiveGroups.groupIdOf(it.categoryId) ?: "") to it.itemCount }
            },
            onCreate = { name -> viewModel.createLiveGroup(name) },
            onRename = { id, name -> viewModel.renameLiveGroup(id, name) },
            onDelete = { id -> viewModel.deleteLiveGroup(id) },
            onMove = { id, delta -> viewModel.moveLiveGroup(id, delta) },
            onDismiss = { showGroupManager = false }
        )
    }
}
