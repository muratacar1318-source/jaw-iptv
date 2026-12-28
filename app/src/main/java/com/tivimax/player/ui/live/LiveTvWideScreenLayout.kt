package com.tivimax.player.ui.live

import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.ui.design.JawEmptyState
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.CategoryItem
import com.tivimax.player.ui.components.QualityBadge
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.extractQualityBadges
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawButton
import com.tivimax.player.ui.design.JawButtonVariant
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.jawPanel
import com.tivimax.player.ui.live.groups.AddToGroupDialog
import com.tivimax.player.ui.live.groups.ChannelReorderPane
import com.tivimax.player.ui.live.groups.LiveGroupManagerDialog
import com.tivimax.player.ui.live.groups.LiveGroups
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import com.tivimax.player.ui.player.components.LiveProgramNow
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class, ExperimentalFoundationApi::class)
@Composable
fun LiveTvWideScreenLayout(
    viewModel: MainViewModel,
    categories: List<LiveCategory>,
    allCategories: List<LiveCategory>,
    selectedCategory: String,
    displayedChannels: List<LiveStream>,
    activePreviewChannel: LiveStream?,
    epgSummaryMap: Map<Int, EpgProgram>,
    currentEpgList: List<EpgProgram>,
    favoriteIds: Set<String>,
    recentChannels: List<LiveStream>,
    isLoading: Boolean,
    isParentalUnlocked: Boolean,
    onOpenCategoryManager: () -> Unit,
    onOpenParentalDialog: () -> Unit,
    onSelectProgramDetail: (LiveStream, EpgProgram) -> Unit
) {
    val liveSearchQuery by viewModel.liveSearchQuery.collectAsState()
    val currentScreen by viewModel.currentScreen.collectAsState()
    val isPlayerScreen = currentScreen is Screen.Player
    val playerInstanceVersion by viewModel.playerManager.playerInstanceVersion.collectAsState()
    val isPreviewBuffering by viewModel.playerManager.isBuffering.collectAsState()
    val previewError by viewModel.playerManager.errorMessage.collectAsState()
    val previewReconnect by viewModel.playerManager.reconnectStatus.collectAsState()
    var previewPlayerView by remember { mutableStateOf<PlayerView?>(null) }

    LaunchedEffect(previewPlayerView, playerInstanceVersion, activePreviewChannel?.streamId, isPlayerScreen) {
        val view = previewPlayerView ?: return@LaunchedEffect
        if (!isPlayerScreen && activePreviewChannel != null) {
            viewModel.playerManager.attachView(view, isPrimary = false, tag = "LiveTvWideScreen-preview")
        }
    }

    val isTv = LocalIsTvDevice.current
    // Satır anahtarı yalnız kanal kimliğidir; yinelenen kimlik listeyi çökertir
    val uniqueChannels = remember(displayedChannels) { UniqueChannels.of(displayedChannels) }
    // Kategorilerde aramayı ViewModel yapar; favoriler ve son izlenenler ayrı kaynaktan geldiği için burada süzülür
    val finalChannels = remember(uniqueChannels, liveSearchQuery, selectedCategory) {
        if (liveSearchQuery.isBlank() || (selectedCategory != "favorites" && selectedCategory != "recents")) {
            uniqueChannels
        } else {
            uniqueChannels.filter { TurkishStringNormalizer.matches(it.name, liveSearchQuery) }
        }
    }
    val filteredCategories = categories
    // Kategori seçmek aramayı bitirir; arama dolu kalırsa liste arama sonucunda takılırdı
    val selectCategory: (String) -> Unit = { id ->
        viewModel.setLiveSearchQuery("")
        if (id == "favorites" || id == "recents") {
            viewModel.selectedLiveCategory.value = id
        } else {
            viewModel.loadLiveStreams(id)
        }
    }

    val channelListState = rememberLazyListState()
    // Liste değişince eskisi gibi sıra konumu korunur. Yoksa sabit anahtar yüzünden liste, eski ilk kanalı
    // izleyip arama, sıralama ya da kategori değişiminde ortadan açılırdı.
    DisposableEffect(finalChannels) {
        channelListState.requestScrollToItem(
            channelListState.firstVisibleItemIndex,
            channelListState.firstVisibleItemScrollOffset
        )
        onDispose { }
    }
    // Arama ya da sıralama değişince baştan başlanır; dönüşte ve döndürmede ikisi de aynı kaldığı için konum korunur
    val currentSort by viewModel.liveSortOption.collectAsState()
    val orderKey = "${currentSort.name}|$liveSearchQuery"
    var shownOrder by rememberSaveable { mutableStateOf(orderKey) }
    LaunchedEffect(orderKey) {
        if (shownOrder == orderKey) return@LaunchedEffect
        shownOrder = orderKey
        channelListState.requestScrollToItem(0)
    }
    val categoryFocusRequester = remember { FocusRequester() }

    // G-081: Gruplarım ve "Sırala" kipi
    val liveChannelGroups by viewModel.liveChannelGroups.collectAsState()
    val liveGroupCategories by viewModel.liveGroupCategories.collectAsState()
    var isReorderMode by remember { mutableStateOf(false) }
    var groupDialogChannel by remember { mutableStateOf<LiveStream?>(null) }
    var showGroupManager by remember { mutableStateOf(false) }
    LaunchedEffect(selectedCategory) { isReorderMode = false }

    // Biten programlar yenilensin diye dakikada bir ilerleyen saat
    var nowEpochSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            nowEpochSec = System.currentTimeMillis() / 1000L
        }
    }

    // Canlı TV açıldığında aktif kategoriye otomatik odaklan
    LaunchedEffect(Unit) {
        delay(150)
        categoryFocusRequester.requestFocusSafely()
    }

    // Favoriler ve son izlenenler ayrı kaynaktan gelir; ötekilerde yeni kategorinin listesi okunana dek beklenir
    val listKey by viewModel.liveStreamsKey.collectAsState()
    val isListReady = selectedCategory == "favorites" || selectedCategory == "recents" || listKey?.first == selectedCategory

    // Kategori değişince liste baştan (önizlenen kanal oradaysa ondan) açılır. Tam ekrandan dönüldüğünde veya
    // önizleme kanalı değiştiğinde kanal görünmüyorsa liste ona kayar.
    var shownCategory by rememberSaveable { mutableStateOf(selectedCategory) }
    LaunchedEffect(activePreviewChannel?.streamId, selectedCategory, isListReady) {
        if (!isListReady) return@LaunchedEffect
        val targetId = activePreviewChannel?.streamId
        val idx = if (targetId == null) -1 else finalChannels.indexOfFirst { it.streamId == targetId }
        if (shownCategory != selectedCategory) {
            shownCategory = selectedCategory
            channelListState.scrollToItem((idx - 2).coerceAtLeast(0))
            return@LaunchedEffect
        }
        // Kanal zaten görünüyorsa dokunulan satır yerinden oynatılmaz
        if (idx < 0 || channelListState.layoutInfo.visibleItemsInfo.any { it.index == idx }) return@LaunchedEffect
        runCatching { channelListState.animateScrollToItem((idx - 2).coerceAtLeast(0)) }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ====================================================================
        // 1. SÜTUN (SOL - 232.dp - KATEGORİLER, STREAMVAULT PANEL)
        // ====================================================================
        Box(
            modifier = Modifier
                .width(232.dp)
                .fillMaxHeight()
                .jawPanel(JawShapes.Large)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                // Üst Başlık ve Düzen/Kategori Butonları (Tek odak hedefli)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(JawShapes.Small)
                                .background(JawColors.Accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LiveTv,
                                contentDescription = null,
                                tint = JawColors.Accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = "Canlı TV",
                            color = JawColors.TextPrimary,
                            fontSize = JawText.BodyProminent,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WideHeaderIconAction(
                            icon = Icons.Default.ViewCarousel,
                            contentDescription = "Raf düzenine geç",
                            tint = JawColors.Accent,
                            onClick = { viewModel.setLiveLayoutMode(UserPreferences.LIVE_LAYOUT_SHELF) }
                        )
                        WideHeaderIconAction(
                            icon = Icons.Default.Tune,
                            contentDescription = "Kategorileri düzenle",
                            tint = JawColors.Accent,
                            onClick = onOpenCategoryManager
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Sabit Hızlı Kategoriler: Son İzlenenler, Favoriler, Tüm Kanallar
                val isFavSelected = selectedCategory == "favorites"
                val isRecentSelected = selectedCategory == "recents"
                val isAllSelected = selectedCategory == "all"
                val totalChannelsCount = remember(allCategories, displayedChannels) {
                    allCategories.firstOrNull { it.categoryId == "all" }?.itemCount ?: displayedChannels.size
                }

                WideQuickCategoryRow(
                    title = "Son izlenenler",
                    icon = Icons.Default.History,
                    count = recentChannels.size,
                    isSelected = isRecentSelected,
                    accentTint = JawColors.Accent,
                    focusRequester = if (isRecentSelected) categoryFocusRequester else null,
                    onClick = { selectCategory("recents") }
                )

                Spacer(modifier = Modifier.height(3.dp))

                WideQuickCategoryRow(
                    title = "Favoriler",
                    icon = Icons.Default.Star,
                    count = favoriteIds.size,
                    isSelected = isFavSelected,
                    accentTint = JawColors.Gold,
                    focusRequester = if (isFavSelected) categoryFocusRequester else null,
                    onClick = { selectCategory("favorites") }
                )

                Spacer(modifier = Modifier.height(3.dp))

                WideQuickCategoryRow(
                    title = "Tüm kanallar",
                    icon = Icons.Default.AllInclusive,
                    count = totalChannelsCount,
                    isSelected = isAllSelected,
                    accentTint = JawColors.Accent,
                    focusRequester = if (isAllSelected) categoryFocusRequester else null,
                    onClick = { selectCategory("all") }
                )

                HorizontalDivider(
                    color = JawColors.Border,
                    thickness = 0.5.dp,
                    modifier = Modifier.padding(vertical = 6.dp)
                )

                // Kategori Listesi
                val distinctCategories = remember(filteredCategories) {
                    filteredCategories
                        .filter { it.categoryId != "all" }
                        .distinctBy { it.categoryId }
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // G-081: Gruplarım — sabitlenmiş ve sunucu kategorilerinden önce
                    item(key = "wide_groups_header") {
                        WideQuickCategoryRow(
                            title = "Gruplarım",
                            icon = Icons.Default.FolderSpecial,
                            count = liveChannelGroups.size,
                            isSelected = false,
                            accentTint = JawColors.Accent,
                            focusRequester = null,
                            onClick = { showGroupManager = true }
                        )
                    }
                    itemsIndexed(
                        items = liveGroupCategories,
                        key = { _, group -> "wide_grp_${group.categoryId}" }
                    ) { _, group ->
                        WideQuickCategoryRow(
                            title = group.categoryName,
                            icon = Icons.Default.Folder,
                            count = group.itemCount,
                            isSelected = group.categoryId == selectedCategory,
                            accentTint = JawColors.Accent,
                            focusRequester = if (group.categoryId == selectedCategory) categoryFocusRequester else null,
                            onClick = { selectCategory(group.categoryId) }
                        )
                    }
                    item(key = "wide_groups_divider") {
                        HorizontalDivider(
                            color = JawColors.Hairline,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                    itemsIndexed(
                        items = distinctCategories,
                        key = { index, category -> "wide_cat_${category.categoryId}_$index" }
                    ) { _, category ->
                        val isSelected = category.categoryId == selectedCategory
                        CategoryItem(
                            name = category.categoryName,
                            count = category.itemCount,
                            isSelected = isSelected,
                            onClick = { selectCategory(category.categoryId) }
                        )
                    }
                }

                // Alt Ebeveyn Kilidi Butonu (Tek odak hedefli)
                Spacer(modifier = Modifier.height(6.dp))
                // G-075: Çocuk profilinde +18 kilit düğmesi hiç görünmez.
                if (!viewModel.isKidsProfile.collectAsState().value) {
                var isLockFocused by remember { mutableStateOf(false) }
                Surface(
                    shape = JawShapes.Small,
                    color = when {
                        isLockFocused -> JawColors.SurfaceVariant
                        isParentalUnlocked -> JawColors.Danger.copy(alpha = 0.18f)
                        else -> JawColors.SurfaceElevated
                    },
                    border = if (isLockFocused) null else BorderStroke(
                        1.dp,
                        if (isParentalUnlocked) JawColors.Danger else JawColors.Border
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .dpadFocusable(
                            focusedBorderColor = JawColors.FocusBorder,
                            shape = JawShapes.Small,
                            onClick = {
                                if (isParentalUnlocked) viewModel.lockParental()
                                else onOpenParentalDialog()
                            },
                            onFocusStateChange = { isLockFocused = it }
                        )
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
            }
        }

        // ====================================================================
        // 2. SÜTUN (ORTA - 300.dp - STREAMVAULT KANAL LİSTESİ)
        // ====================================================================
        Box(
            modifier = Modifier
                .width(300.dp)
                .fillMaxHeight()
                .jawPanel(JawShapes.Large)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                // Kanal Listesi Üst Çubuğu (Kategori Başlığı ve Aktif Arama)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val activeCategoryName = remember(selectedCategory, categories, liveGroupCategories) {
                        when (selectedCategory) {
                            "favorites" -> "Favoriler"
                            "recents" -> "Son izlenenler"
                            "all" -> "Tüm kanallar"
                            else -> categories.firstOrNull { it.categoryId == selectedCategory }?.categoryName
                                ?: liveGroupCategories.firstOrNull { it.categoryId == selectedCategory }?.categoryName
                                ?: "Kanallar"
                        }
                    }

                    if (liveSearchQuery.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                shape = JawShapes.Small,
                                color = JawColors.Accent.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, JawColors.Accent.copy(alpha = 0.5f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = null,
                                        tint = JawColors.Accent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "\"$liveSearchQuery\" (${finalChannels.size})",
                                        color = JawColors.TextPrimary,
                                        fontSize = JawText.Secondary,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            WideHeaderIconAction(
                                icon = Icons.Default.Close,
                                contentDescription = "Filtreyi temizle",
                                tint = JawColors.TextSecondary,
                                onClick = { viewModel.setLiveSearchQuery("") }
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeCategoryName,
                                color = JawColors.TextPrimary,
                                fontSize = JawText.BodyProminent,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${finalChannels.size} kanal",
                                color = JawColors.TextMuted,
                                fontSize = JawText.Caption
                            )
                        }
                        // G-081: Favoriler ve özel gruplarda "Sırala"
                        if (!isReorderMode && LiveGroups.isReorderable(selectedCategory) && finalChannels.size > 1) {
                            WideHeaderIconAction(
                                icon = Icons.Default.SwapVert,
                                contentDescription = "Sırala",
                                tint = JawColors.Accent,
                                onClick = { isReorderMode = true }
                            )
                        }
                        }
                    }
                }

                HorizontalDivider(
                    color = JawColors.Border,
                    thickness = 0.5.dp,
                    modifier = Modifier.padding(vertical = 6.dp)
                )

                if (isReorderMode) {
                    ChannelReorderPane(
                        title = activeCategoryNameFor(selectedCategory, liveGroupCategories),
                        categoryId = selectedCategory,
                        channels = finalChannels,
                        onSave = { cat, ids -> viewModel.saveLiveChannelOrder(cat, ids) },
                        onDone = { isReorderMode = false },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = JawColors.Accent,
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.dp
                        )
                    }
                } else if (finalChannels.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (liveSearchQuery.isNotBlank()) {
                            JawEmptyState(
                                icon = Icons.Default.SearchOff,
                                title = "\"$liveSearchQuery\" için sonuç yok",
                                message = "Başka bir kelime dene."
                            )
                        } else if (selectedCategory == "favorites") {
                            JawEmptyState(
                                icon = Icons.Default.StarBorder,
                                title = "Henüz favorin yok",
                                message = if (isTv) "Bir kanalda ya da filmde ☆ simgesini seç." else "Bir kanalda ya da filmde ☆'a dokun."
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
                    }
                } else {
                    LazyColumn(
                        state = channelListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        itemsIndexed(
                            items = finalChannels,
                            key = { _, channel -> "ch_${channel.streamId}" },
                            contentType = { _, _ -> "channel" }
                        ) { _, channel ->
                            val isCurrentPreview = activePreviewChannel?.streamId == channel.streamId
                            val isFavorite = favoriteIds.contains(channel.streamId.toString())
                            val epg = epgSummaryMap[channel.streamId]
                            val currentProgram = epg?.getDecodedTitle() ?: channel.currentProgram
                            val progress = epg?.getProgressFraction() ?: (if (channel.programProgress > 0f) channel.programProgress else null)
                            val badges = remember(channel.name) { extractQualityBadges(channel.name) }

                            val onChannelAction = {
                                if (isCurrentPreview) {
                                    viewModel.expandMiniPlayerToFullscreen()
                                } else {
                                    viewModel.previewChannel(channel)
                                }
                            }

                            LaunchedEffect(channel.streamId, LiveProgramNow.reloadKey(epg, nowEpochSec)) {
                                delay(150) // Hızlı kaydırırken geçilen satırlar için istek atılmasın
                                viewModel.loadEpgSummary(channel.streamId)
                            }

                            var isRowFocused by remember { mutableStateOf(false) }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(58.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    shape = JawShapes.Medium,
                                    color = when {
                                        isRowFocused -> JawColors.SurfaceVariant
                                        isCurrentPreview -> JawColors.Accent.copy(alpha = 0.16f)
                                        else -> JawColors.SurfaceElevated
                                    },
                                    border = if (isRowFocused) null else BorderStroke(
                                        width = if (isCurrentPreview) 1.5.dp else 1.dp,
                                        color = if (isCurrentPreview) JawColors.Accent.copy(alpha = 0.7f) else JawColors.Border
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .dpadFocusable(
                                            focusedBorderColor = JawColors.FocusBorder,
                                            shape = JawShapes.Medium,
                                            onClick = onChannelAction,
                                            onFocusStateChange = { isRowFocused = it },
                                            onLongClick = { groupDialogChannel = channel }
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        // kare logo kutusu
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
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

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                val numPrefix = if (channel.num > 0) "${channel.num} " else ""
                                                Text(
                                                    text = "$numPrefix${channel.name}",
                                                    color = if (isCurrentPreview) JawColors.Accent else JawColors.TextPrimary,
                                                    fontSize = JawText.Secondary,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .weight(1f, fill = false)
                                                        .then(
                                                            if (isCurrentPreview) {
                                                                Modifier.basicMarquee(iterations = Int.MAX_VALUE, velocity = 35.dp)
                                                            } else {
                                                                Modifier
                                                            }
                                                        )
                                                )

                                                if (badges.isNotEmpty()) {
                                                    QualityBadge(badges.first())
                                                }

                                                if (isTv && isFavorite) {
                                                    Icon(
                                                        imageVector = Icons.Default.Star,
                                                        contentDescription = null,
                                                        tint = JawColors.Gold,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                            }

                                            if (!currentProgram.isNullOrBlank()) {
                                                Spacer(modifier = Modifier.height(1.dp))
                                                Text(
                                                    text = currentProgram,
                                                    color = if (isCurrentPreview) JawColors.TextPrimary.copy(alpha = 0.85f) else JawColors.TextSecondary,
                                                    fontSize = JawText.Caption,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )

                                                if (progress != null && progress > 0f) {
                                                    Spacer(modifier = Modifier.height(3.dp))
                                                    JawProgressBar(
                                                        progress = { progress },
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(2.dp)
                                                            .clip(JawShapes.Pill),
                                                        color = JawColors.Accent,
                                                        trackColor = JawColors.SurfaceAccent
                                                    )
                                                }
                                            } else {
                                                Spacer(modifier = Modifier.height(1.dp))
                                                Text(
                                                    text = "Program bilgisi yok",
                                                    color = JawColors.TextMuted,
                                                    fontSize = JawText.Caption,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }

                                // Dokunmatik tabletlerde iç içe çakışma olmadan ayrı kardeş favori butonu
                                if (!isTv) {
                                    Surface(
                                        shape = JawShapes.Small,
                                        color = JawColors.SurfaceElevated,
                                        border = BorderStroke(1.dp, JawColors.Border),
                                        modifier = Modifier
                                            .size(44.dp)
                                            .dpadFocusable(
                                                focusedBorderColor = JawColors.FocusBorder,
                                                shape = JawShapes.Small,
                                                onClick = { viewModel.toggleFavoriteLive(channel.streamId.toString()) }
                                            )
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                                contentDescription = "Favori",
                                                tint = if (isFavorite) JawColors.Gold else JawColors.TextMuted,
                                                modifier = Modifier.size(18.dp)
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

        // ====================================================================
        // 3. SÜTUN (SAĞ - KALAN GENİŞLİK - STREAMVAULT KANAL ÖNİZLEME PANELİ)
        // ====================================================================
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .jawPanel(JawShapes.Large)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Kanal önizleme",
                color = JawColors.Accent,
                fontSize = JawText.Body,
                fontWeight = FontWeight.SemiBold
            )

            // --- ÜST KISIM: 16:9 CANLI ÖNİZLEME PENCERESİ (TEK ODAK HEDEFİ) ---
            var isPreviewFocused by remember { mutableStateOf(false) }
            Card(
                shape = JawShapes.Medium,
                colors = CardDefaults.cardColors(containerColor = Color.Black),
                border = if (isPreviewFocused) null else BorderStroke(
                    width = 1.dp,
                    color = if (activePreviewChannel != null) JawColors.Accent.copy(alpha = 0.55f) else JawColors.Border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .then(
                        if (activePreviewChannel != null) {
                            Modifier.dpadFocusable(
                                focusedBorderColor = JawColors.FocusBorder,
                                shape = JawShapes.Medium,
                                onClick = { viewModel.expandMiniPlayerToFullscreen() },
                                onFocusStateChange = { isPreviewFocused = it }
                            )
                        } else {
                            Modifier
                        }
                    )
            ) {
                if (activePreviewChannel != null) {
                    Box(modifier = Modifier.fillMaxSize()) {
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
                                        isFocusable = false
                                        isFocusableInTouchMode = false
                                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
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
                                    viewModel.playerManager.detachView(playerView, tag = "LiveTvWideScreen-preview")
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        val hasPreviewIssue = previewReconnect != null || previewError != null
                        if (hasPreviewIssue) {
                            // Dar sütunda kutu yaklaşık 110dp yüksektir: üst rozetin altına iki satır ve düğme sığmalı
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .padding(start = 10.dp, end = 10.dp, top = 28.dp, bottom = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                            ) {
                                Text(
                                    text = previewReconnect ?: previewError.orEmpty(),
                                    color = JawColors.TextPrimary,
                                    fontSize = JawText.Caption,
                                    lineHeight = JawText.Body,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (previewReconnect != null) {
                                    CircularProgressIndicator(
                                        color = JawColors.Accent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else {
                                    JawButton(
                                        text = "Tekrar dene",
                                        onClick = { viewModel.retryLiveChannel(activePreviewChannel) },
                                        variant = JawButtonVariant.SECONDARY
                                    )
                                }
                            }
                        } else if (isPreviewBuffering) {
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
                                            .size(46.dp)
                                            .clip(JawShapes.Small)
                                            .background(JawColors.SurfaceElevated.copy(alpha = 0.85f))
                                            .padding(6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AsyncShimmerImage(
                                            model = activePreviewChannel.streamIcon,
                                            contentDescription = activePreviewChannel.name,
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

                        // Üst Bilgi Rozeti
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            Text(
                                text = activePreviewChannel.name,
                                color = Color.White,
                                fontSize = JawText.Secondary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Sağ Alt: Görsel "Tam ekran" ipucu rozeti (iç içe tıklama yok, tüm kart tek hedef)
                        // Hata katmanında gizlenir; dar kutuda "Tekrar dene" düğmesinin üstüne binerdi
                        if (!hasPreviewIssue) Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .clip(JawShapes.Small)
                                .background(JawColors.OverlayPill)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = null,
                                tint = JawColors.Accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Tam ekran",
                                color = JawColors.Accent,
                                fontSize = JawText.Caption,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(JawColors.SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tv,
                                contentDescription = null,
                                tint = JawColors.TextMuted,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "Canlı önizleme",
                                color = JawColors.TextPrimary,
                                fontSize = JawText.Secondary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "İzlemek için listeden bir kanal seç",
                                color = JawColors.TextSecondary,
                                fontSize = JawText.Caption
                            )
                        }
                    }
                }
            }

            // --- ALT KISIM: SEÇİLİ KANAL PROGRAM AKIŞI ---
            Surface(
                shape = JawShapes.Medium,
                color = JawColors.SurfaceElevated,
                border = BorderStroke(1.dp, JawColors.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (activePreviewChannel != null) {
                    val channel = activePreviewChannel
                    val epg = epgSummaryMap[channel.streamId]
                    val programTitle = epg?.getDecodedTitle() ?: channel.currentProgram ?: "Canlı yayın"
                    val programTime = epg?.getFormattedTime() ?: "Canlı yayın"
                    val progress = epg?.getProgressFraction()
                    val description = epg?.getDecodedDescription()

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = programTitle,
                                color = JawColors.TextPrimary,
                                fontSize = JawText.Body,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = programTime,
                                color = JawColors.Accent,
                                fontSize = JawText.Caption,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (progress != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            JawProgressBar(
                                progress = progress,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (!description.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = description,
                                color = JawColors.TextSecondary,
                                fontSize = JawText.Secondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        HorizontalDivider(
                            color = JawColors.Border,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )

                        Text(
                            text = "Bugün sırada",
                            color = JawColors.Gold,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        val upcomingPrograms = remember(currentEpgList, nowEpochSec) {
                            LiveProgramNow.split(currentEpgList, nowEpochSec).second.take(6)
                        }

                        if (upcomingPrograms.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                upcomingPrograms.forEach { prog ->
                                    val timeOnly = prog.getFormattedTime().split("-").firstOrNull()?.trim() ?: "Sırada"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(JawShapes.Small)
                                            .dpadFocusable(
                                                shape = JawShapes.Small,
                                                focusedBorderColor = JawColors.FocusBorder,
                                                onClick = { onSelectProgramDetail(channel, prog) }
                                            )
                                            .padding(horizontal = 4.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(JawShapes.Small)
                                                .background(JawColors.SurfaceAccent)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = timeOnly,
                                                color = JawColors.Accent,
                                                fontSize = JawText.Caption,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Text(
                                            text = prog.getDecodedTitle(),
                                            color = JawColors.TextPrimary,
                                            fontSize = JawText.Secondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Sıradaki program bilgisi yok",
                                color = JawColors.TextMuted,
                                fontSize = JawText.Caption,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Yayın akışını görmek için bir kanal seç",
                            color = JawColors.TextMuted,
                            fontSize = JawText.Secondary
                        )
                    }
                }
            }
        }
    }

    // G-081: Gruba ekle / Gruptan çıkar
    groupDialogChannel?.let { target ->
        AddToGroupDialog(
            channel = target,
            groups = liveChannelGroups,
            onToggleGroup = { groupId -> viewModel.toggleChannelInLiveGroup(groupId, target.streamId) },
            onCreateGroup = { name -> viewModel.createLiveGroup(name, target.streamId) },
            onDismiss = { groupDialogChannel = null }
        )
    }

    // G-081: Gruplarım yönetimi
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

/** G-081: "Sırala" başlığı için kategori adı (Favoriler ya da grup adı). */
private fun activeCategoryNameFor(categoryId: String, groupCategories: List<LiveCategory>): String =
    if (categoryId == "favorites") "Favoriler"
    else groupCategories.firstOrNull { it.categoryId == categoryId }?.categoryName ?: "Grup"

@Composable
private fun WideHeaderIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        shape = JawShapes.Small,
        color = if (isFocused) JawColors.SurfaceVariant else JawColors.SurfaceElevated,
        border = if (isFocused) null else BorderStroke(1.dp, JawColors.Border),
        modifier = Modifier
            .size(44.dp)
            .dpadFocusable(
                shape = JawShapes.Small,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun WideQuickCategoryRow(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    count: Int,
    isSelected: Boolean,
    accentTint: Color,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        shape = JawShapes.Small,
        color = when {
            isFocused -> JawColors.SurfaceVariant
            isSelected -> accentTint.copy(alpha = 0.18f)
            else -> Color.Transparent
        },
        border = if (isSelected && !isFocused) BorderStroke(1.dp, accentTint.copy(alpha = 0.45f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .dpadFocusable(
                focusedBorderColor = JawColors.FocusBorder,
                shape = JawShapes.Small,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected || accentTint == JawColors.Gold) accentTint else JawColors.TextSecondary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = title,
                color = if (isSelected) accentTint else JawColors.TextPrimary,
                fontSize = JawText.Secondary,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (count > 0) {
                Box(
                    modifier = Modifier
                        .clip(JawShapes.Small)
                        .background(if (isSelected) accentTint.copy(alpha = 0.24f) else JawColors.SurfaceAccent)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "$count",
                        color = if (isSelected) accentTint else JawColors.TextSecondary,
                        fontSize = JawText.Caption,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
