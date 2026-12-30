package com.tivimax.player.ui.live

import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawEmptyState
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tivimax.player.R
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.model.LiveCategory
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.SortOption
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.ui.AdultFilter
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.ActionChipButton
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.CategoryManagementDialog
import com.tivimax.player.ui.components.GlobalSearchOptionsCard
import com.tivimax.player.ui.components.QualityBadge
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.extractQualityBadges
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.isWideLayout
import com.tivimax.player.ui.design.jawBackdrop
import com.tivimax.player.ui.live.modern.LiveTvModernPortraitLayout
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import com.tivimax.player.ui.live.shelf.ShelfLiveLayout
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LiveTvScreen(viewModel: MainViewModel) {
    val categories by viewModel.visibleLiveCategories.collectAsState()
    val allCategories by viewModel.liveCategories.collectAsState()
    val isParentalUnlocked by viewModel.isParentalUnlocked.collectAsState()
    val liveLayoutMode by viewModel.liveLayoutMode.collectAsState()
    val allLiveStreams by viewModel.allLiveStreams.collectAsState()

    val channels by viewModel.liveStreams.collectAsState()
    val selectedCategory by viewModel.selectedLiveCategory.collectAsState()
    val isDownloading by viewModel.liveLoading.collectAsState()
    val listKey by viewModel.liveStreamsKey.collectAsState()
    val loadFailed by viewModel.liveLoadFailed.collectAsState()
    // Kayıtlı kanallar okunana dek "kanal yok" yazılmasın; favoriler ve son izlenenler kendi listelerinden gelir
    val isListPending = listKey == null && channels.isEmpty() && !loadFailed
    val isLoading = isDownloading || (isListPending && selectedCategory != "favorites" && selectedCategory != "recents")
    val favoriteIds by viewModel.favoriteLiveIds.collectAsState()
    val favoriteStreams by viewModel.favoriteLiveStreams.collectAsState()
    val recentChannels by viewModel.recentChannels.collectAsState()
    val currentSort by viewModel.liveSortOption.collectAsState()

    val isMiniPlayerActive by viewModel.isMiniPlayerActive.collectAsState()
    val activePreviewChannel by viewModel.activePreviewChannel.collectAsState()
    val epgSummaryMap by viewModel.epgSummaryMap.collectAsState()
    val currentEpgList by viewModel.currentEpgList.collectAsState()

    // Arama metninin tek yeri ViewModel'dir; oynatıcıdan dönünce liste ve kutu aynı kalır
    val searchQuery by viewModel.liveSearchQuery.collectAsState()

    var showCategoryManagerDialog by remember { mutableStateOf(false) }
    var showParentalPinDialog by remember { mutableStateOf(false) }
    var selectedProgramDetail by remember { mutableStateOf<Pair<LiveStream, EpgProgram>?>(null) }

    // Ana sayfadan ya da aramadan gelen "tümünü gör" yalnız ekran raf düzeninde açıldıysa uygulanır
    val openedInShelf = remember { liveLayoutMode == UserPreferences.LIVE_LAYOUT_SHELF }

    // Raf düzenine geçildiğinde canlı önizleme sesini ve bağlantısını anında durdur
    LaunchedEffect(liveLayoutMode) {
        if (liveLayoutMode == UserPreferences.LIVE_LAYOUT_SHELF) {
            viewModel.detachMiniPlayer()
        }
    }

    // Önizleme kanalı geçmişin başına taşır; "Son izlenenler" açıkken sıra yerinde kalsın ki tam ekran için
    // yapılan ikinci dokunuş başka kanala denk gelmesin. Kopya yalnız listeye kanal girip çıkınca yenilenir.
    val blockedIds by viewModel.blockedLiveCategoryIds.collectAsState()
    val recentIds = remember(recentChannels) { recentChannels.map { it.streamId }.toSet() }
    val recentsSnapshot = remember(selectedCategory, recentIds, blockedIds) {
        AdultFilter.filterBlocked(recentChannels, blockedIds) { it.categoryId }
    }
    val displayedChannels = remember(channels, selectedCategory, favoriteStreams, recentsSnapshot) {
        when (selectedCategory) {
            "favorites" -> favoriteStreams
            "recents" -> recentsSnapshot
            else -> channels
        }
    }

    val configuration = LocalConfiguration.current
    val isWideScreen = isWideLayout()

    val isTvDevice = LocalIsTvDevice.current
    // Kategori ve kanal sütunları 584dp yer tutar; daha dar ekranda önizlemeye yer kalmaz
    val useThreeColumns = isTvDevice || (isWideScreen && configuration.screenWidthDp >= 840)
    val hasActiveCategory = selectedCategory != "all" && selectedCategory.isNotEmpty()
    val hasSearch = searchQuery.isNotBlank()

    BackHandler(
        enabled = !isTvDevice && isWideScreen && (hasSearch || hasActiveCategory)
    ) {
        if (hasSearch) {
            viewModel.setLiveSearchQuery("")
        } else if (hasActiveCategory) {
            viewModel.loadLiveStreams("all")
        }
    }

    // Geniş ekranda ilk açılışta ilk kanalı otomatik önizlemeye al. Tam ekrandan dönünce kanal seçili kalır
    // ama oynatıcı temizlenmiştir (adres boş); o zaman aynı kanal yeniden bağlanır, yoksa önizleme siyah kalır.
    LaunchedEffect(useThreeColumns, channels, liveLayoutMode) {
        if (liveLayoutMode != UserPreferences.LIVE_LAYOUT_SHELF && useThreeColumns) {
            val preview = viewModel.activePreviewChannel.value
            val target = when {
                preview == null -> channels.firstOrNull()?.takeIf { viewModel.playerManager.player?.isPlaying != true }
                viewModel.playerManager.currentPlayingUrl == null -> preview
                else -> null
            }
            if (target != null) viewModel.previewChannel(target, recordRecent = false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (viewModel.currentScreen.value !is Screen.Player) {
                viewModel.closeMiniPlayer()
                viewModel.playerManager.stopAndClear()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .jawBackdrop()
    ) {
        if (liveLayoutMode == UserPreferences.LIVE_LAYOUT_SHELF) {
            ShelfLiveLayout(
                initialGroup = selectedCategory.takeIf { openedInShelf && (it == "favorites" || it == "recents") },
                initialQuery = if (openedInShelf) searchQuery else "",
                // Uygulanan istek silinir; yoksa ekrana her dönüşte aynı liste yeniden açılırdı
                onInitialApplied = {
                    if (viewModel.liveSearchQuery.value.isNotEmpty()) viewModel.setLiveSearchQuery("")
                    val group = viewModel.selectedLiveCategory.value
                    if (group == "favorites" || group == "recents") viewModel.selectedLiveCategory.value = "all"
                },
                allLiveStreams = allLiveStreams,
                visibleCategories = categories,
                recentChannels = recentChannels,
                favoriteChannels = favoriteStreams,
                favoriteIds = favoriteIds,
                epgSummaryMap = epgSummaryMap,
                currentPlayingId = activePreviewChannel?.streamId,
                isLoading = isDownloading || isListPending,
                onChannelClick = { channel ->
                    viewModel.playLiveChannel(channel)
                },
                onFavoriteToggle = { channel ->
                    viewModel.toggleFavoriteLive(channel.streamId.toString())
                },
                onLoadEpg = { streamId ->
                    viewModel.loadEpgSummary(streamId)
                },
                onToggleLayout = {
                    viewModel.setLiveLayoutMode(UserPreferences.LIVE_LAYOUT_CLASSIC)
                }
            )
        } else if (useThreeColumns) {
            LiveTvWideScreenLayout(
                viewModel = viewModel,
                categories = categories,
                allCategories = allCategories,
                selectedCategory = selectedCategory,
                displayedChannels = displayedChannels,
                activePreviewChannel = activePreviewChannel,
                epgSummaryMap = epgSummaryMap,
                currentEpgList = currentEpgList,
                favoriteIds = favoriteIds,
                recentChannels = recentChannels,
                isLoading = isLoading,
                isParentalUnlocked = isParentalUnlocked,
                onOpenCategoryManager = { showCategoryManagerDialog = true },
                onOpenParentalDialog = {
                    showParentalPinDialog = true
                },
                onSelectProgramDetail = { stream, prog -> selectedProgramDetail = Pair(stream, prog) }
            )
        } else {
            LiveTvModernPortraitLayout(
                viewModel = viewModel,
                categories = categories,
                allCategories = allCategories,
                selectedCategory = selectedCategory,
                displayedChannels = displayedChannels,
                activePreviewChannel = activePreviewChannel,
                isMiniPlayerActive = isMiniPlayerActive,
                epgSummaryMap = epgSummaryMap,
                favoriteIds = favoriteIds,
                recentChannels = recentChannels,
                currentSort = currentSort,
                isLoading = isLoading,
                searchQuery = searchQuery,
                isParentalUnlocked = isParentalUnlocked,
                onSearchQueryChange = {
                    viewModel.setLiveSearchQuery(it)
                },
                onOpenCategoryManager = { showCategoryManagerDialog = true },
                onOpenParentalDialog = {
                    showParentalPinDialog = true
                },
                onSelectProgramDetail = { stream, prog -> selectedProgramDetail = Pair(stream, prog) }
            )
        }

        // --- KATEGORİ YÖNETİMİ DİYALOGU ---
        if (showCategoryManagerDialog) {
            CategoryManagementDialog(
                viewModel = viewModel,
                initialTab = 0,
                onDismiss = { showCategoryManagerDialog = false }
            )
        }

        // --- EBEVEYN KİLİDİ PIN DİYALOGU ---
        if (showParentalPinDialog) {
            com.tivimax.player.ui.components.ParentalUnlockDialog(
                viewModel = viewModel,
                onDismiss = { showParentalPinDialog = false }
            )
        }

        // --- PROGRAM DETAY ALT SAYFASI ---
        if (selectedProgramDetail != null) {
            val (channel, program) = selectedProgramDetail!!
            ModalBottomSheet(
                onDismissRequest = { selectedProgramDetail = null },
                containerColor = JawColors.Surface,
                dragHandle = { BottomSheetDefaults.DragHandle(color = JawColors.Border) }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 32.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(JawShapes.Small)
                                .background(JawColors.SurfaceAccent)
                                .padding(4.dp),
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
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = channel.name,
                                color = JawColors.Accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = JawText.Body
                            )
                            Text(
                                text = program.getFormattedTime(),
                                color = JawColors.TextSecondary,
                                fontSize = JawText.Caption
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = program.getDecodedTitle(),
                        color = JawColors.TextPrimary,
                        fontSize = JawText.SectionTitle,
                        fontWeight = FontWeight.Bold
                    )

                    val progress = program.getProgressFraction()
                    if (progress != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        JawProgressBar(
                            progress = { progress },
                            color = JawColors.Accent,
                            trackColor = JawColors.SurfaceAccent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(JawShapes.Pill)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    val decodedProgramDesc = program.getDecodedDescription()
                    Text(
                        text = if (!decodedProgramDesc.isNullOrBlank()) {
                            decodedProgramDesc
                        } else {
                            "Bu program için detaylı özet bilgisi bulunmuyor."
                        },
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Secondary
                    )

                    // G-061: Bitmiş program → arşivi varsa "Geri izle", yoksa bilgi
                    val nowMs = System.currentTimeMillis()
                    val isPastProgram = program.stopTimestamp > 0L && program.stopTimestamp * 1000L <= nowMs
                    val canCatchup = isPastProgram && viewModel.isCatchupAvailable(channel, program, nowMs)
                    if (isPastProgram && !canCatchup) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Bu program için arşiv yok",
                            color = JawColors.TextMuted,
                            fontSize = JawText.Caption
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    if (canCatchup) {
                        Button(
                            onClick = {
                                selectedProgramDetail = null
                                viewModel.playCatchup(channel, program)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = JawColors.Accent,
                                contentColor = JawColors.OnAccent
                            ),
                            shape = JawShapes.Medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Default.History, contentDescription = null, tint = JawColors.OnAccent)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Geri izle",
                                color = JawColors.OnAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = JawText.Body
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    Button(
                        onClick = {
                            selectedProgramDetail = null
                            viewModel.playLiveChannel(channel)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = JawColors.Accent,
                            contentColor = JawColors.OnAccent
                        ),
                        shape = JawShapes.Medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = JawColors.OnAccent)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Bu kanalı tam ekran izle",
                            color = JawColors.OnAccent,
                            fontWeight = FontWeight.Bold,
                            fontSize = JawText.Body
                        )
                    }

                    // G-064: Gelecekteki program → "Hatırlat" / "Hatırlatmayı kaldır"
                    if (program.startTimestamp > 0L && program.startTimestamp * 1000L > nowMs) {
                        val programReminders by viewModel.programReminders.collectAsState()
                        val hasReminder = programReminders.any {
                            it.streamId == channel.streamId && it.startMs == program.startTimestamp * 1000L
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        com.tivimax.player.ui.design.JawButton(
                            text = if (hasReminder) "Hatırlatmayı kaldır" else "Hatırlat",
                            icon = if (hasReminder) Icons.Default.NotificationsOff else Icons.Default.NotificationsActive,
                            variant = com.tivimax.player.ui.design.JawButtonVariant.SECONDARY,
                            onClick = { viewModel.toggleProgramReminder(channel, program) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // G-061: Arşivi olan kanalda geçmiş programlar listesi (dokun → geri izleme)
                    if (channel.tvArchive == 1) {
                        val archivePrograms by produceState(initialValue = emptyList<EpgProgram>(), channel.streamId) {
                            value = viewModel.archiveProgramsFor(channel)
                        }
                        if (archivePrograms.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = "Geri izleme",
                                color = JawColors.TextPrimary,
                                fontSize = JawText.Body,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                archivePrograms.forEach { past ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(JawShapes.Small)
                                            .clickable {
                                                selectedProgramDetail = null
                                                viewModel.playCatchup(channel, past)
                                            }
                                            .padding(horizontal = 4.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.History,
                                            contentDescription = null,
                                            tint = JawColors.TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = past.getDecodedTitle(),
                                                color = JawColors.TextPrimary,
                                                fontSize = JawText.Secondary,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = past.getFormattedTime(),
                                                color = JawColors.TextMuted,
                                                fontSize = JawText.Caption
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ====================================================================
// KLASİK DİKEY TELEFON DÜZENİ
// ====================================================================
@OptIn(UnstableApi::class)
@Composable
fun LiveTvPortraitLayout(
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
    onSelectProgramDetail: (LiveStream, EpgProgram) -> Unit
) {
    val currentScreen by viewModel.currentScreen.collectAsState()
    val isPlayerScreen = currentScreen is Screen.Player
    val playerInstanceVersion by viewModel.playerManager.playerInstanceVersion.collectAsState()
    val isPreviewBuffering by viewModel.playerManager.isBuffering.collectAsState()
    var previewPlayerView by remember { mutableStateOf<PlayerView?>(null) }

    LaunchedEffect(previewPlayerView, playerInstanceVersion, activePreviewChannel?.streamId, isPlayerScreen) {
        val view = previewPlayerView ?: return@LaunchedEffect
        if (!isPlayerScreen && activePreviewChannel != null) {
            viewModel.playerManager.attachView(view, isPrimary = false, tag = "LiveTvScreen-preview")
        }
    }

    var isSortMenuOpen by remember { mutableStateOf(false) }
    var isEpgTimelineMode by remember { mutableStateOf(false) }
    var isSidebarExpanded by remember { mutableStateOf(true) }
    val sidebarWidth by animateDpAsState(
        targetValue = if (isSidebarExpanded) 128.dp else 46.dp,
        animationSpec = tween(220),
        label = "SidebarWidth"
    )

    var visibleLimit by remember(displayedChannels) { mutableIntStateOf(40) }
    val pagedChannels = remember(displayedChannels, visibleLimit) {
        displayedChannels.take(visibleLimit)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .jawBackdrop()
    ) {
        // DİKEY CANLI MİNİ ÖNİZLEME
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
                                viewModel.playerManager.detachView(playerView, tag = "LiveTvScreen-preview")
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
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            // SOL PANEL: DİKEY KATEGORİ LİSTESİ
            Surface(
                modifier = Modifier
                    .width(sidebarWidth)
                    .fillMaxHeight(),
                color = JawColors.Surface
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (isSidebarExpanded) Arrangement.SpaceBetween else Arrangement.Center
                    ) {
                        if (isSidebarExpanded) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Kategoriler",
                                    color = JawColors.TextMuted,
                                    fontSize = JawText.Caption,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                IconButton(
                                    onClick = { viewModel.setLiveLayoutMode(UserPreferences.LIVE_LAYOUT_SHELF) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ViewCarousel,
                                        contentDescription = "Raf düzenine geç",
                                        tint = JawColors.Accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = onOpenCategoryManager,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Tune,
                                        contentDescription = "Yönetim",
                                        tint = JawColors.Accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { isSidebarExpanded = !isSidebarExpanded },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = if (isSidebarExpanded) Icons.AutoMirrored.Filled.MenuOpen else Icons.Default.Menu,
                                contentDescription = "Aç veya kapat",
                                tint = JawColors.Accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = JawColors.Border, thickness = 0.5.dp)

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 90.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        item {
                            val isFavSelected = selectedCategory == "favorites"
                            Surface(
                                onClick = { viewModel.selectedLiveCategory.value = "favorites" },
                                shape = JawShapes.Small,
                                color = if (isFavSelected) JawColors.Gold.copy(alpha = 0.18f) else Color.Transparent,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isFavSelected) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(18.dp)
                                                .clip(JawShapes.Pill)
                                                .background(JawColors.Gold)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = if (isFavSelected) JawColors.Gold else JawColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    if (isSidebarExpanded) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Favoriler",
                                            color = if (isFavSelected) JawColors.Gold else JawColors.TextPrimary,
                                            fontSize = JawText.Secondary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        itemsIndexed(
                            items = categories,
                            key = { index, category -> "portrait_cat_${category.categoryId}_$index" }
                        ) { _, category ->
                            val isSelected = category.categoryId == selectedCategory
                            val categoryIcon = getCategoryIcon(category.categoryName)

                            Surface(
                                onClick = { viewModel.loadLiveStreams(category.categoryId) },
                                shape = JawShapes.Small,
                                color = if (isSelected) JawColors.Accent.copy(alpha = 0.16f) else Color.Transparent,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(18.dp)
                                                .clip(JawShapes.Pill)
                                                .background(JawColors.Accent)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Icon(
                                        imageVector = categoryIcon,
                                        contentDescription = null,
                                        tint = if (isSelected) JawColors.Accent else JawColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    if (isSidebarExpanded) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        val countSuffix = if (category.itemCount > 0) " (${category.itemCount})" else ""
                                        Text(
                                            text = "${category.categoryName}$countSuffix",
                                            color = if (isSelected) JawColors.Accent else JawColors.TextPrimary,
                                            fontSize = JawText.Secondary,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            // G-075: Çocuk profilinde +18 kilit düğmesi hiç görünmez.
                            if (!viewModel.isKidsProfile.collectAsState().value) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                onClick = {
                                    if (isParentalUnlocked) viewModel.lockParental()
                                    else onOpenParentalDialog()
                                },
                                shape = JawShapes.Small,
                                color = if (isParentalUnlocked) JawColors.Danger.copy(alpha = 0.18f) else JawColors.SurfaceElevated,
                                border = BorderStroke(1.dp, if (isParentalUnlocked) JawColors.Danger else JawColors.Border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isParentalUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = if (isParentalUnlocked) JawColors.Danger else JawColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    if (isSidebarExpanded) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isParentalUnlocked) "+18 açık (kilitle)" else "+18 korumalı",
                                            color = if (isParentalUnlocked) JawColors.Danger else JawColors.TextSecondary,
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

            VerticalDivider(color = JawColors.Border, thickness = 1.dp)

            // SAĞ PANEL: ARAMA VE KANAL LİSTESİ
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (searchQuery.isNotBlank()) {
                        Surface(
                            shape = JawShapes.Small,
                            color = JawColors.Accent.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, JawColors.Accent.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = JawColors.Accent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "\"$searchQuery\" (${displayedChannels.size} kanal)",
                                    color = JawColors.TextPrimary,
                                    fontSize = JawText.Caption,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onSearchQueryChange("") }
                                        .padding(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Filtreyi temizle",
                                        tint = JawColors.TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            ActionChipButton(
                                text = when (currentSort) {
                                    SortOption.DEFAULT -> "Varsayılan"
                                    SortOption.NAME_ASC -> "A - Z"
                                    SortOption.NAME_DESC -> "Z - A"
                                    SortOption.ADDED_DESC -> "Eklenme"
                                    SortOption.RATING_DESC -> "Kanal no"
                                },
                                icon = Icons.AutoMirrored.Filled.Sort,
                                onClick = { isSortMenuOpen = true }
                            )

                            DropdownMenu(
                                expanded = isSortMenuOpen,
                                onDismissRequest = { isSortMenuOpen = false },
                                modifier = Modifier.background(JawColors.SurfaceElevated)
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Varsayılan sıra",
                                            color = if (currentSort == SortOption.DEFAULT) JawColors.Accent else JawColors.TextPrimary,
                                            fontSize = JawText.Secondary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.Reorder, contentDescription = null, tint = JawColors.Accent, modifier = Modifier.size(16.dp))
                                    },
                                    onClick = {
                                        viewModel.setLiveSort(SortOption.DEFAULT)
                                        isSortMenuOpen = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "A - Z (isme göre)",
                                            color = if (currentSort == SortOption.NAME_ASC) JawColors.Accent else JawColors.TextPrimary,
                                            fontSize = JawText.Secondary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.SortByAlpha, contentDescription = null, tint = JawColors.TextSecondary, modifier = Modifier.size(16.dp))
                                    },
                                    onClick = {
                                        viewModel.setLiveSort(SortOption.NAME_ASC)
                                        isSortMenuOpen = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Z - A (isme göre ters)",
                                            color = if (currentSort == SortOption.NAME_DESC) JawColors.Accent else JawColors.TextPrimary,
                                            fontSize = JawText.Secondary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.SortByAlpha, contentDescription = null, tint = JawColors.TextSecondary, modifier = Modifier.size(16.dp))
                                    },
                                    onClick = {
                                        viewModel.setLiveSort(SortOption.NAME_DESC)
                                        isSortMenuOpen = false
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        ActionChipButton(
                            text = if (isEpgTimelineMode) "Rehber" else "Liste",
                            icon = if (isEpgTimelineMode) Icons.Default.CalendarViewWeek else Icons.AutoMirrored.Filled.ViewList,
                            isSelected = isEpgTimelineMode,
                            onClick = { isEpgTimelineMode = !isEpgTimelineMode }
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        ActionChipButton(
                            text = "Raf",
                            icon = Icons.Default.ViewCarousel,
                            isSelected = false,
                            onClick = { viewModel.setLiveLayoutMode(UserPreferences.LIVE_LAYOUT_SHELF) }
                        )
                    }
                }

                // Son İzlenenler
                if (recentChannels.isNotEmpty() && searchQuery.isEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        itemsIndexed(
                            items = recentChannels,
                            key = { index, channel -> "recent_${channel.streamId}_${channel.categoryId}_$index" }
                        ) { _, channel ->
                            Surface(
                                onClick = { viewModel.previewChannel(channel) },
                                shape = JawShapes.Small,
                                color = JawColors.SurfaceElevated,
                                border = BorderStroke(1.dp, JawColors.Border)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncShimmerImage(
                                        model = channel.streamIcon,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(JawColors.SurfaceAccent),
                                        placeholderIcon = Icons.Default.Tv
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = channel.name,
                                        color = JawColors.TextPrimary,
                                        fontSize = JawText.Caption,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    if (isLoading) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = JawColors.Accent)
                        }
                    } else if (displayedChannels.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(16.dp)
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
                                        message = if (LocalIsTvDevice.current) "Bir kanalda ya da filmde ☆ simgesini seç." else "Bir kanalda ya da filmde ☆'a dokun."
                                    )
                                } else {
                                    JawEmptyState(
                                        icon = Icons.Default.FolderOpen,
                                        title = "Bu kategoride içerik yok"
                                    )
                                }
                                if (searchQuery.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(14.dp))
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
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 90.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(
                                items = pagedChannels,
                                key = { index, channel -> "ch_${channel.streamId}_${channel.categoryId}_$index" },
                                contentType = { _, _ -> "live_channel" }
                            ) { _, channel ->
                                val isFavorite = favoriteIds.contains(channel.streamId.toString())
                                val isCurrentPlaying = activePreviewChannel?.streamId == channel.streamId && isMiniPlayerActive

                                if (isEpgTimelineMode) {
                                    EpgTimelineRow(
                                        channel = channel,
                                        epg = epgSummaryMap[channel.streamId],
                                        isFavorite = isFavorite,
                                        isPlaying = isCurrentPlaying,
                                        onLoadEpg = { viewModel.loadEpgSummary(channel.streamId) },
                                        onChannelClick = { viewModel.previewChannel(channel) },
                                        onProgramClick = { onSelectProgramDetail(channel, it) },
                                        onFavoriteToggle = { viewModel.toggleFavoriteLive(channel.streamId.toString()) }
                                    )
                                } else {
                                    EpgChannelCard(
                                        channel = channel,
                                        epg = epgSummaryMap[channel.streamId],
                                        isFavorite = isFavorite,
                                        isPlaying = isCurrentPlaying,
                                        onLoadEpg = { viewModel.loadEpgSummary(channel.streamId) },
                                        onChannelClick = { viewModel.previewChannel(channel) },
                                        onPlayFullscreen = { viewModel.playLiveChannel(channel) },
                                        onFavoriteToggle = { viewModel.toggleFavoriteLive(channel.streamId.toString()) }
                                    )
                                }
                            }

                            if (visibleLimit < displayedChannels.size) {
                                item(key = "more_$visibleLimit") {
                                    LaunchedEffect(visibleLimit) { visibleLimit += 30 }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = JawColors.Accent,
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.dp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EpgChannelCard(
    channel: LiveStream,
    epg: EpgProgram? = null,
    isFavorite: Boolean,
    isPlaying: Boolean,
    onLoadEpg: () -> Unit = {},
    onChannelClick: () -> Unit,
    onPlayFullscreen: () -> Unit,
    onFavoriteToggle: () -> Unit
) {
    LaunchedEffect(channel.streamId) {
        delay(250L)
        onLoadEpg()
    }

    val programTitle = epg?.getDecodedTitle() ?: channel.currentProgram ?: "Canlı yayın"
    val programTime = epg?.getFormattedTime() ?: (if (channel.programStart != null) "${channel.programStart} - ${channel.programEnd}" else "Canlı yayın")
    val progress = epg?.getProgressFraction() ?: (if (channel.programProgress > 0f) channel.programProgress else null)
    val badges = remember(channel.name) { extractQualityBadges(channel.name) }

    Surface(
        color = if (isPlaying) JawColors.Accent.copy(alpha = 0.14f) else JawColors.SurfaceElevated,
        shape = JawShapes.Medium,
        border = BorderStroke(
            width = if (isPlaying) 1.5.dp else 1.dp,
            color = if (isPlaying) JawColors.Accent else JawColors.Border
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(JawShapes.Small)
                        .dpadFocusable(
                            focusedBorderColor = JawColors.FocusBorder,
                            shape = JawShapes.Small,
                            onClick = onChannelClick
                        )
                        .padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(JawShapes.Small)
                            .background(JawColors.SurfaceAccent)
                            .padding(4.dp),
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

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = channel.name,
                                color = if (isPlaying) JawColors.Accent else JawColors.TextPrimary,
                                fontSize = JawText.Body,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (badges.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                badges.take(2).forEach { QualityBadge(it) }
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Text(
                            text = programTitle,
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = programTime,
                            color = JawColors.TextMuted,
                            fontSize = JawText.Caption,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(onClick = onPlayFullscreen) {
                    Icon(
                        imageVector = Icons.Default.PlayCircle,
                        contentDescription = "Tam ekran oynat",
                        tint = JawColors.Accent,
                        modifier = Modifier.size(26.dp)
                    )
                }

                IconButton(onClick = onFavoriteToggle) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Favori",
                        tint = if (isFavorite) JawColors.Gold else JawColors.TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (progress != null) {
                Spacer(modifier = Modifier.height(6.dp))

                JawProgressBar(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(JawShapes.Pill),
                    color = JawColors.Accent,
                    trackColor = JawColors.SurfaceAccent
                )
            }
        }
    }
}

@Composable
fun EpgTimelineRow(
    channel: LiveStream,
    epg: EpgProgram?,
    isFavorite: Boolean,
    isPlaying: Boolean,
    onLoadEpg: () -> Unit,
    onChannelClick: () -> Unit,
    onProgramClick: (EpgProgram) -> Unit,
    onFavoriteToggle: () -> Unit
) {
    LaunchedEffect(channel.streamId) {
        delay(250L)
        if (epg == null) onLoadEpg()
    }

    Surface(
        color = if (isPlaying) JawColors.Accent.copy(alpha = 0.14f) else JawColors.SurfaceElevated,
        border = BorderStroke(1.dp, if (isPlaying) JawColors.Accent else JawColors.Border),
        shape = JawShapes.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
    ) {
        Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .width(138.dp)
                    .fillMaxHeight()
                    .background(JawColors.Surface.copy(alpha = 0.7f))
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(JawShapes.Small)
                        .dpadFocusable(
                            focusedBorderColor = JawColors.FocusBorder,
                            shape = JawShapes.Small,
                            onClick = onChannelClick
                        )
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(JawShapes.Small)
                            .background(JawColors.SurfaceAccent)
                            .padding(3.dp),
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

                    Spacer(modifier = Modifier.width(6.dp))

                    Text(
                        text = channel.name,
                        color = if (isPlaying) JawColors.Accent else JawColors.TextPrimary,
                        fontSize = JawText.Caption,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = onFavoriteToggle, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Favori",
                        tint = if (isFavorite) JawColors.Gold else JawColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            VerticalDivider(color = JawColors.Border, thickness = 1.dp)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(JawShapes.Small)
                    .dpadFocusable(
                        focusedBorderColor = JawColors.FocusBorder,
                        shape = JawShapes.Small,
                        onClick = {
                            if (epg != null) onProgramClick(epg) else onChannelClick()
                        }
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                if (epg != null) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(JawShapes.Small)
                                        .background(JawColors.Live)
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = "Canlı",
                                        color = Color.White,
                                        fontSize = JawText.Caption,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = epg.getDecodedTitle(),
                                    color = JawColors.TextPrimary,
                                    fontSize = JawText.Secondary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = epg.getFormattedTime(),
                                color = JawColors.TextSecondary,
                                fontSize = JawText.Caption,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        val progFraction = epg.getProgressFraction()
                        if (progFraction != null) {
                            JawProgressBar(
                                progress = { progFraction },
                                color = JawColors.Accent,
                                trackColor = JawColors.SurfaceAccent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(JawShapes.Pill)
                            )
                        }

                        val desc = epg.getDecodedDescription()
                        Text(
                            text = if (desc.isNotBlank()) desc else "Detaylar için dokun...",
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Program rehberi yükleniyor...",
                            color = JawColors.TextMuted,
                            fontSize = JawText.Caption
                        )
                    }
                }
            }
        }
    }
}

fun getCategoryIcon(name: String): androidx.compose.ui.graphics.vector.ImageVector {
    val lower = TurkishStringNormalizer.normalize(name)
    return when {
        lower.contains("all") || lower.contains("tum") -> Icons.Default.AllInclusive
        lower.contains("favori") -> Icons.Default.Star
        lower.contains("spor") || lower.contains("sport") -> Icons.Default.SportsSoccer
        lower.contains("sinema") || lower.contains("film") || lower.contains("movie") -> Icons.Default.Movie
        lower.contains("belgesel") || lower.contains("doc") -> Icons.Default.Public
        lower.contains("haber") || lower.contains("news") -> Icons.Default.Newspaper
        lower.contains("cocuk") || lower.contains("kid") || lower.contains("anim") -> Icons.Default.ChildCare
        lower.contains("muzik") || lower.contains("music") -> Icons.Default.MusicNote
        lower.contains("ulusal") || lower.contains("genel") -> Icons.Default.Tv
        else -> Icons.Default.LiveTv
    }
}
