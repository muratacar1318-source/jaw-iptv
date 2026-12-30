package com.tivimax.player.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.data.preferences.CategoryKind
import com.tivimax.player.ui.components.CategoryManagementDialog
import com.tivimax.player.ui.components.CategoryRenameDialog
import com.tivimax.player.ui.components.ParentalUnlockDialog
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawEmptyState
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.live.groups.AddToGroupDialog
import com.tivimax.player.ui.live.groups.ChannelReorderPane
import com.tivimax.player.ui.live.groups.LiveGroupManagerDialog
import com.tivimax.player.ui.live.groups.LiveGroups
import com.tivimax.player.ui.tv.guide.GuideBlock
import com.tivimax.player.ui.tv.guide.GuideTimeline
import com.tivimax.player.ui.tv.guide.TvGroupsPanel
import com.tivimax.player.ui.tv.guide.TvGroupUi
import com.tivimax.player.ui.tv.guide.TvGuideData
import com.tivimax.player.ui.tv.guide.TvGuideGrid
import com.tivimax.player.ui.tv.guide.TvGuideHeader
import com.tivimax.player.ui.tv.guide.TvGuideIntent
import com.tivimax.player.ui.tv.guide.TvGuideLayer
import com.tivimax.player.ui.tv.guide.TvGuideState
import com.tivimax.player.ui.tv.guide.TvKey
import com.tivimax.player.ui.tv.guide.TvKeyDispatcher
import com.tivimax.player.ui.tv.guide.TvMenuItemUi
import com.tivimax.player.ui.tv.guide.TvNumberEntry
import com.tivimax.player.ui.tv.guide.TvRailCollapsedWidth
import com.tivimax.player.ui.tv.guide.TvSideMenu
import com.tivimax.player.util.UserMessages
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val HOUR_SEC = 3600L

/** Yan menü satırı ve seçilince yapılacak iş. */
internal data class TvMenuAction(val item: TvMenuItemUi, val run: () -> Unit)

internal data class TvMenu(val title: String, val subtitle: String, val actions: List<TvMenuAction>)

/**
 * TV'nin açılış ekranı: üstte küçük yayın ve program bilgisi, altında kanallar ve zaman çizelgesi.
 * OK kanalı tam ekran açar; uzun OK ya da Menü seçenekleri, ◀/Geri grupları, sonra ana menüyü açar.
 */
@Composable
fun TvGuideScreen(
    viewModel: MainViewModel,
    isRailFocused: Boolean,
    focusRequester: FocusRequester,
    onOpenRail: () -> Unit,
    onOpenSettings: () -> Unit,
    onFullScreenChange: (Boolean) -> Unit
) {
    val videoHost = remember { TvVideoHostState() }
    val currentScreen by viewModel.currentScreen.collectAsState()
    Box(modifier = Modifier.fillMaxSize().onGloballyPositioned { videoHost.coordinates = it }) {
        // Görüntü en altta durur; rehber ve tam ekran katmanları onun yerini açık bırakır
        if (currentScreen !is Screen.Player) TvHostedVideo(viewModel, videoHost)
        TvGuideContent(viewModel, isRailFocused, focusRequester, onOpenRail, onOpenSettings, onFullScreenChange, videoHost)
    }
}

@OptIn(FlowPreview::class)
@Composable
private fun TvGuideContent(
    viewModel: MainViewModel,
    isRailFocused: Boolean,
    focusRequester: FocusRequester,
    onOpenRail: () -> Unit,
    onOpenSettings: () -> Unit,
    onFullScreenChange: (Boolean) -> Unit,
    videoHost: TvVideoHostState
) {
    // Tam ekranda izlenen kanallar, rehbere dönünce son izlenenlerde görünsün
    val channels = rememberTvChannels(viewModel, refreshKey = videoHost.isFullScreen)
    val groupList = rememberTvGroups(viewModel)
    val selectedCategory by viewModel.selectedLiveCategory.collectAsState()
    val isDownloading by viewModel.liveLoading.collectAsState()
    val listKey by viewModel.liveStreamsKey.collectAsState()
    val loadFailed by viewModel.liveLoadFailed.collectAsState()
    // Kayıtlı kanallar okunana dek "kanal yok" yazılmasın; favoriler ve son izlenenler kendi listelerinden gelir
    val isLoading = isDownloading || (listKey == null && channels.isEmpty() && !loadFailed &&
        selectedCategory != "favorites" && selectedCategory != "recents")
    val favoriteIds by viewModel.favoriteLiveIds.collectAsState()
    val playing by viewModel.activePreviewChannel.collectAsState()
    val currentScreen by viewModel.currentScreen.collectAsState()
    val zapperNumber by viewModel.zapperNumber.collectAsState()
    val isZapperActive by viewModel.isZapperActive.collectAsState()
    val zapperMatch by viewModel.zapperMatchedChannel.collectAsState()
    val fullScreenRequested by viewModel.tvFullScreenRequested.collectAsState()
    val pinnedCategories by viewModel.pinnedCategories.collectAsState()
    val ownGroups by viewModel.liveChannelGroups.collectAsState()
    val ownGroupCategories by viewModel.liveGroupCategories.collectAsState()

    val programSource = remember(viewModel) { TvProgramSource(viewModel) }
    val state = remember { TvGuideState() }
    val listState = rememberLazyListState()
    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    var isFullScreen by videoHost::isFullScreen
    var isCursorPending by remember { mutableStateOf(true) }
    var cursorChannelId by remember { mutableStateOf<Int?>(null) }
    var menu by remember { mutableStateOf<TvMenu?>(null) }
    var reorderTitle by remember { mutableStateOf<String?>(null) }
    // Açık olmayan grup sıralanacaksa önce o grubun kanalları beklenir
    var pendingReorder by remember { mutableStateOf<TvGroupUi?>(null) }
    var groupDialogChannel by remember { mutableStateOf<LiveStream?>(null) }
    var renamingGroup by remember { mutableStateOf<TvGroupUi?>(null) }
    var showOwnGroups by remember { mutableStateOf(false) }
    var showGroupManagement by remember { mutableStateOf(false) }
    var showParentalUnlock by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            nowSec = System.currentTimeMillis() / 1000L
            delay(15_000L)
        }
    }

    LaunchedEffect(isFullScreen) {
        onFullScreenChange(isFullScreen)
        // Kendiliğinden açılan önizleme kaydedilmez; kullanıcı onu tam ekrana alınca kaydedilir
        if (isFullScreen) viewModel.activePreviewChannel.value?.let { viewModel.recordRecentChannel(it) }
    }
    DisposableEffect(Unit) {
        onDispose {
            onFullScreenChange(false)
            if (viewModel.currentScreen.value !is Screen.Player) viewModel.detachMiniPlayer()
        }
    }

    // Arama, hatırlatma ya da numarayla açılan kanal doğrudan tam ekran gelir
    LaunchedEffect(fullScreenRequested) {
        if (fullScreenRequested) {
            isFullScreen = true
            viewModel.tvFullScreenRequested.value = false
        }
    }

    LaunchedEffect(Unit) {
        val previous = viewModel.activePreviewChannel.value
        if (previous != null && !viewModel.playerManager.isPlaying.value) viewModel.previewChannel(previous, recordRecent = false)
    }
    // Açılışta yayın, binlerce kanalın okunmasını beklemeden son izlenen kanalla başlar. Bu liste kategoriler
    // okunup +18 ve gizli kategoriler süzülmeden dolmaz. Geçmiş yoksa aşağıdaki yol ilk kanalı açar.
    LaunchedEffect(Unit) {
        // "Son kanalla açıl" kanalı kendisi açar; aynı yayına iki kez bağlanılmasın
        if (viewModel.preferences.autoStartLastChannelFlow.first()) return@LaunchedEffect
        viewModel.recentChannels.map { it.isNotEmpty() }.distinctUntilChanged().collect { hasRecents ->
            if (!hasRecents) return@collect
            val hidden = viewModel.preferences.lockedCategoriesFlow.first()
            viewModel.showProfileSelect.first { !it }
            if (viewModel.activePreviewChannel.value != null || viewModel.selectedLiveCategory.value != "all") return@collect
            val last = viewModel.recentChannels.value.firstOrNull {
                it.categoryId !in hidden && it.categoryId !in viewModel.blockedLiveCategoryIds.value
            } ?: return@collect
            viewModel.previewChannel(last, recordRecent = false)
        }
    }
    LaunchedEffect(channels.isNotEmpty()) {
        if (viewModel.activePreviewChannel.value == null && channels.isNotEmpty()) {
            val last = viewModel.recentChannels.value.firstOrNull { recent -> channels.any { it.streamId == recent.streamId } }
            // Kullanıcının seçimi değildir; kayıtlı son kanalı ezmesin
            viewModel.previewChannel(last ?: channels.first(), recordRecent = false)
        }
    }

    // Grup değişince imleç oynayan kanala (yoksa ilk satıra) ve şimdiki zamana döner
    LaunchedEffect(selectedCategory) { isCursorPending = true }
    LaunchedEffect(channels, isCursorPending, isFullScreen, playing?.streamId) {
        if (channels.isEmpty()) return@LaunchedEffect
        if (isCursorPending) {
            state.resetTo(channels.indexOfFirst { it.streamId == playing?.streamId }, nowSec)
        } else if (state.cursor.row > channels.lastIndex) {
            state.cursor = state.cursor.copy(row = channels.lastIndex)
        }
    }
    // Liste arka planda güncellenince araya kanal girse de imleç aynı kanalda kalır
    LaunchedEffect(channels) {
        if (isCursorPending || channels.isEmpty()) return@LaunchedEffect
        val row = channels.indexOfFirst { it.streamId == cursorChannelId }
        if (row >= 0 && row != state.cursor.row) state.cursor = state.cursor.copy(row = row)
        cursorChannelId = channels.getOrNull(state.cursor.row)?.streamId
    }
    // +18 kilidi, sabitleme ya da güncelleme satırları kaydırınca grup imleci de aynı grupta kalır
    var focusedGroupId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.groupIndex, state.layer) { focusedGroupId = groupList.groups.getOrNull(state.groupIndex)?.id }
    LaunchedEffect(groupList.groups) {
        val index = groupList.groups.indexOfFirst { it.id.isNotEmpty() && it.id == focusedGroupId }
        state.groupIndex = if (index >= 0) index else state.groupIndex.coerceIn(0, groupList.groups.lastIndex.coerceAtLeast(0))
    }
    LaunchedEffect(state.cursor.row, isCursorPending) {
        cursorChannelId = channels.getOrNull(state.cursor.row)?.streamId
    }
    // İmleç şimdiki zamandaysa saat ilerledikçe pencere de ilerler
    LaunchedEffect(nowSec / 60L) {
        val home = GuideTimeline.floorSlot(nowSec)
        if (state.cursor.windowStartSec in (home - GuideTimeline.SLOT_SEC) until home) {
            state.cursor = GuideTimeline.home(nowSec, state.cursor.row)
        }
    }

    // Görünen satırların programları toplu ve gecikmeli yüklenir; bilgisi biten kanal 5 dakikada bir yenilenir
    LaunchedEffect(listState, channels, nowSec / 300L) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { channels.getOrNull(it.index)?.streamId } }
            .distinctUntilChanged()
            .debounce(150L)
            .collect { ids -> if (ids.isNotEmpty()) viewModel.loadEpgSummariesBatch(ids) }
    }
    LaunchedEffect(listState, channels, state.cursor.windowStartSec) {
        val fromMs = (state.cursor.windowStartSec - 2 * HOUR_SEC) * 1000L
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { channels.getOrNull(it.index) } }
            .distinctUntilChanged()
            .debounce(80L)
            .collect { visible ->
                val ids = visible.filter { it.tvArchive == 1 }.map { it.streamId }
                if (ids.isNotEmpty()) viewModel.loadPastPrograms(ids, fromMs)
            }
    }

    LaunchedEffect(pendingReorder, selectedCategory, listKey, channels) {
        val group = pendingReorder ?: return@LaunchedEffect
        if (selectedCategory != group.id || (group.id != LiveGroups.FAVORITES && listKey?.first != group.id)) return@LaunchedEffect
        pendingReorder = null
        if (channels.size > 1) reorderTitle = group.name
    }
    DisposableEffect(reorderTitle != null) {
        viewModel.isArrangingChannels.value = reorderTitle != null
        onDispose { viewModel.isArrangingChannels.value = false }
    }

    fun blocksOf(channel: LiveStream): List<GuideBlock> = GuideTimeline.blocks(
        programSource.programs(channel, nowSec),
        fromSec = state.cursor.windowStartSec - 6 * HOUR_SEC,
        toSec = state.cursor.windowStartSec + GuideTimeline.WINDOW_SEC + 6 * HOUR_SEC
    )

    fun play(channel: LiveStream) {
        menu = null
        state.showGrid()
        if (playing?.streamId != channel.streamId) viewModel.playLiveChannel(channel)
        // Durdur tuşu ya da uyku zamanlayıcısı kapattıysa aynı kanal yeniden başlar; oynayan yayına dokunmaz
        else viewModel.playerManager.play()
        isFullScreen = true
    }

    fun openMenu(title: String, subtitle: String, actions: List<TvMenuAction>) {
        menu = TvMenu(title, subtitle, actions)
        state.openMenu()
    }

    fun closeMenu() {
        state.closeMenu()
        menu = null
    }

    fun action(key: String, label: String, icon: ImageVector, run: () -> Unit) =
        TvMenuAction(TvMenuItemUi(key, label, icon)) {
            closeMenu()
            run()
        }

    fun groupActions(group: TvGroupUi): List<TvMenuAction> = buildList {
        val isServerCategory = group.isChannelGroup() && group.id !in setOf("all", "favorites", "recents") &&
            !LiveGroups.isGroupCategory(group.id)
        if (LiveGroups.isReorderable(group.id) && group.count > 1) {
            add(action("reorder", "Kanalları sırala", Icons.Default.SwapVert) {
                selectTvGroup(viewModel, group.id)
                pendingReorder = group
            })
        }
        if (group.id == "recents") {
            add(action("clear", "Geçmişi temizle", Icons.Default.DeleteSweep) { viewModel.clearRecentChannels() })
        }
        if (isServerCategory) {
            add(action("pin", if (group.id in pinnedCategories) "Sabitlemeyi kaldır" else "Grubu üste sabitle", Icons.Default.PushPin) { viewModel.toggleCategoryPinned(group.id) })
            add(action("rename", "Grubun adını değiştir", Icons.Default.Edit) { renamingGroup = group })
            add(action("hide", "Grubu gizle", Icons.Default.VisibilityOff) {
                viewModel.toggleCategoryHidden(group.id, true)
                if (selectedCategory == group.id) selectTvGroup(viewModel, "all")
                UserMessages.show("Grup gizlendi. Grupları yönet ekranından geri açabilirsin.")
            })
        }
        add(action("manage", "Grupları yönet", Icons.Default.Folder) { showGroupManagement = true })
        add(action("own", "Kendi gruplarım", Icons.Default.FolderSpecial) { showOwnGroups = true })
        add(action("settings", "Ayarlar", Icons.Default.Settings) { onOpenSettings() })
    }

    fun openChannelMenu(channel: LiveStream) {
        val block = GuideTimeline.blockAt(blocksOf(channel), state.cursor.anchorSec)
        val program = block?.program
        val original = program?.let { programSource.original(channel, it) }
        val isFavorite = channel.streamId.toString() in favoriteIds
        val group = groupList.groups.getOrNull(groupList.selectedIndex)
        openMenu(channel.name, program?.title.orEmpty(), buildList {
            add(action("play", "Kanalı izle", Icons.Default.PlayArrow) { play(channel) })
            if (program != null && original != null) {
                if (program.hasArchive) {
                    add(action("archive", "Programı arşivden izle", Icons.Default.History) { viewModel.playCatchup(channel, original) })
                } else if (program.startSec > nowSec) {
                    val label = if (program.hasReminder) "Hatırlatmayı kaldır" else "Programı hatırlat"
                    val icon = if (program.hasReminder) Icons.Default.NotificationsOff else Icons.Default.NotificationsActive
                    add(action("remind", label, icon) { viewModel.toggleProgramReminder(channel, original) })
                }
            }
            add(action("favorite", if (isFavorite) "Favorilerden çıkar" else "Favorilere ekle",
                if (isFavorite) Icons.Default.StarBorder else Icons.Default.Star) {
                viewModel.toggleFavoriteLive(channel.streamId.toString())
            })
            add(action("group", "Gruba ekle", Icons.Default.CreateNewFolder) { groupDialogChannel = channel })
            if (selectedCategory == "recents") {
                add(action("forget", "Son izlenenlerden çıkar", Icons.Default.PlaylistRemove) {
                    viewModel.removeRecentChannel(channel.streamId)
                })
            }
            if (group != null) addAll(groupActions(group))
        })
    }

    fun selectProgram(channel: LiveStream, block: GuideBlock?) {
        val program = block?.program
        val original = program?.let { programSource.original(channel, it) }
        when {
            program == null || original == null || block.contains(nowSec) -> play(channel)
            program.hasArchive -> viewModel.playCatchup(channel, original)
            program.endSec <= nowSec -> UserMessages.show("Bu program için arşiv yok")
            else -> openChannelMenu(channel)
        }
    }

    fun selectGroup(index: Int) {
        val group = groupList.groups.getOrNull(index) ?: return
        pendingReorder = null
        when {
            group.isParentalLock() -> if (viewModel.isParentalUnlocked.value) viewModel.lockParental() else showParentalUnlock = true
            group.isPlaylist() -> {
                // Yeni listenin grupları başka sırada; imleç eski sırada kalmasın diye rehbere geçilir
                viewModel.switchPlaylist(group.playlistId())
                isCursorPending = true
                state.showGrid()
            }
            else -> {
                selectTvGroup(viewModel, group.id)
                state.showGrid()
            }
        }
    }

    fun handle(intent: TvGuideIntent) {
        when (intent) {
            TvGuideIntent.OpenRail -> onOpenRail()
            TvGuideIntent.ReturnToPlaying -> if (playing != null) {
                state.showGrid()
                isFullScreen = true
            }
            is TvGuideIntent.GroupFocused -> Unit // Gezinmek grubu açmaz; kanallar OK ya da Sağ ile gelir
            is TvGuideIntent.GroupSelected -> selectGroup(intent.index)
            // Sağ tuşu liste değiştirmez, +18 kilidine dokunmaz; bu satırlarda yalnız rehbere döner
            is TvGuideIntent.GroupEntered ->
                if (groupList.groups.getOrNull(intent.index)?.isChannelGroup() == true) selectGroup(intent.index) else state.showGrid()
            is TvGuideIntent.GroupMenu -> groupList.groups.getOrNull(intent.index)?.takeIf { it.isChannelGroup() }?.let {
                openMenu(it.name, "Grup seçenekleri", groupActions(it))
            }
            is TvGuideIntent.ProgramSelected -> channels.getOrNull(intent.row)?.let { selectProgram(it, intent.block) }
            is TvGuideIntent.ChannelMenu -> channels.getOrNull(intent.row)?.let { openChannelMenu(it) }
            is TvGuideIntent.MenuSelected -> menu?.actions?.getOrNull(intent.index)?.run?.invoke()
        }
    }

    fun press(key: TvKey, isLong: Boolean) {
        if (viewModel.isZapperActive.value) {
            if (key == TvKey.OK) return viewModel.executeZapperSwitch()
            if (key == TvKey.BACK) return viewModel.dismissZapper()
        }
        if (key == TvKey.LAST_CHANNEL) {
            viewModel.recentChannels.value.firstOrNull { it.streamId != playing?.streamId }?.let { viewModel.previewChannel(it) }
            return
        }
        // Açılış yayını kanal listesinden önce başlar: satırlar gelmeden basılan OK onu tam ekran yapar
        if (key == TvKey.OK && !isLong && state.layer == TvGuideLayer.GRID && channels.isEmpty() && isLoading) {
            return handle(TvGuideIntent.ReturnToPlaying)
        }
        // Yeni liste daha gelmemiş olabilir; imleç o gelince oynayan kanala ve şimdiki zamana oturur
        if (state.layer == TvGuideLayer.GRID && channels.isNotEmpty()) isCursorPending = false
        val now = nowSec
        val data = object : TvGuideData {
            override val nowSec = now
            override val rowCount = channels.size
            override val groupCount = groupList.groups.size
            override val menuCount = menu?.actions?.size ?: 0
            override val selectedGroupIndex = groupList.selectedIndex
            override val visibleRows = (listState.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1)
            override fun blocks(row: Int) = channels.getOrNull(row)?.let { blocksOf(it) }.orEmpty()
            override fun oldestSec(row: Int) = channels.getOrNull(row)?.oldestGuideSec(now) ?: now
        }
        state.onKey(key, isLong, data)?.let { handle(it) }
        if (state.layer != TvGuideLayer.MENU) menu = null
    }

    val currentPress by rememberUpdatedState<(TvKey, Boolean) -> Unit> { key, isLong -> press(key, isLong) }
    val dispatcher = remember {
        TvKeyDispatcher(
            hasLongPress = { state.hasLongPress(it) },
            currentLayer = { state.layer },
            onPress = { key, isLong -> currentPress(key, isLong) }
        )
    }

    SideEffect { videoHost.isGuideCovered = reorderTitle != null }

    // Tam ekran erken çıkışından önce durur: dönüşte binlerce kanal yeniden dönüştürülmez
    val channelItems = remember(channels, favoriteIds) { channels.map { it.toChannelUi(favoriteIds) } }
    val reminder by viewModel.inAppReminder.collectAsState()
    val isNewContentVisible by viewModel.isNewContentVisible.collectAsState()
    // Üstte odağı alan bir kart var mı (hatırlatma ya da yeni içerikler)
    val isCardOpen = reminder != null || isNewContentVisible

    val activeChannel = playing
    if (isFullScreen && activeChannel != null) {
        TvPlayerOverlay(
            viewModel = viewModel,
            channel = activeChannel,
            videoHost = videoHost,
            guideChannels = channels,
            guideChannelItems = channelItems,
            onCloseFullScreen = {
                isFullScreen = false
                isCursorPending = true
                state.showGrid()
            },
            onOpenSettings = onOpenSettings
        )
        return
    }

    val title = reorderTitle
    if (title != null) {
        ChannelReorderPane(
            title = title,
            categoryId = selectedCategory,
            channels = channels,
            onSave = { cat, ids -> viewModel.saveLiveChannelOrder(cat, ids) },
            onDone = { reorderTitle = null },
            isCovered = isCardOpen,
            modifier = Modifier
                .fillMaxSize()
                .padding(start = TvRailCollapsedWidth)
                .padding(horizontal = 24.dp, vertical = 20.dp)
        )
        return
    }

    // Ekran görününce ve üstteki pencere kapanınca kumanda rehbere döner
    // Üstteki kart odağı alır; kapanınca da geri istenir (ana menüde gezilmiyorsa)
    var isFirstFocus by remember { mutableStateOf(true) }
    LaunchedEffect(isCardOpen) {
        val isReturn = !isFirstFocus
        isFirstFocus = false
        if (isReturn && (isCardOpen || isRailFocused)) return@LaunchedEffect
        repeat(5) {
            delay(50L)
            if (focusRequester.requestFocusSafely()) return@LaunchedEffect
        }
    }
    // Android 13 ve sonrasında Geri, tuş olayı yerine buradan gelir
    BackHandler(enabled = !isRailFocused) { currentPress(TvKey.BACK, false) }

    val row = channels.getOrNull(state.cursor.row)
    val epgPrograms by viewModel.epgProgramsMap.collectAsState()
    val epgSummaries by viewModel.epgSummaryMap.collectAsState()
    val pastPrograms by viewModel.pastProgramsMap.collectAsState()
    // Program bilgisi ekran açıldıktan sonra gelirse üstteki başlık da yenilenir
    val focusedBlock = row?.let {
        remember(
            it, state.cursor, nowSec / 60L,
            epgPrograms[it.streamId], epgSummaries[it.streamId], pastPrograms[it.streamId]
        ) { GuideTimeline.blockAt(blocksOf(it), state.cursor.anchorSec) }
    }
    val reminders by viewModel.programReminders.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .tvVideoCutoutBackground(JawColors.Background, videoHost, JawShapes.Medium)
            .tvKeyInput(viewModel, focusRequester, dispatcher)
            // Ana menünün payını rehber kendisi bırakır; tam ekrana geçerken ekran iki kez boyutlanmaz
            .padding(start = TvRailCollapsedWidth)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            // Ana menü üstüne açılınca gruplar yerinde kalır; rehber ve görüntü kaymaz
            if (state.layer == TvGuideLayer.GROUPS) {
                TvGroupsPanel(
                    groups = groupList.groups,
                    playlistName = groupList.playlistName,
                    playlistStartIndex = groupList.playlistStartIndex,
                    focusedIndex = if (isRailFocused) -1 else state.groupIndex,
                    selectedIndex = groupList.selectedIndex,
                    onTap = { index ->
                        state.groupIndex = index
                        selectGroup(index)
                    },
                    onLongTap = { index -> handle(TvGuideIntent.GroupMenu(index)) }
                )
            }
            Column(modifier = Modifier.weight(1f).padding(top = 20.dp)) {
                TvGuideHeader(
                    program = if (row != null) focusedBlock.toProgramUi(nowSec) else null,
                    channelName = row?.name.orEmpty(),
                    preview = {
                        Box(modifier = Modifier.fillMaxSize().tvVideoSlot(videoHost) { videoHost.guideSlot = it })
                        if (currentScreen !is Screen.Player) TvPreviewStatus(viewModel, hasChannel = playing != null)
                    },
                    isPreviewTransparent = currentScreen !is Screen.Player,
                    onPreviewTap = { handle(TvGuideIntent.ReturnToPlaying) },
                    modifier = Modifier.height(176.dp).padding(start = 14.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (channels.isEmpty()) {
                    TvGuideEmpty(isLoading = isLoading, selectedCategory = selectedCategory)
                } else {
                    val slotStart = state.cursor.windowStartSec
                    TvGuideGrid(
                        channels = channelItems,
                        playingChannelId = playing?.streamId,
                        cursor = state.cursor,
                        isFocused = state.layer == TvGuideLayer.GRID && !isRailFocused,
                        nowSec = nowSec,
                        dateText = remember(nowSec / 60L) { dateTimeText(nowSec) },
                        slotLabels = remember(slotStart) { List(4) { hourText(slotStart + it * GuideTimeline.SLOT_SEC) } },
                        blocksFor = { index, channelUi ->
                            val id = channelUi.id
                            remember(
                                channels, id, epgPrograms[id], epgSummaries[id], pastPrograms[id], reminders,
                                slotStart, nowSec / 60L
                            ) {
                                channels.getOrNull(index)?.let { blocksOf(it) }.orEmpty()
                            }
                        },
                        listState = listState,
                        onTapProgram = { tappedRow, block ->
                            isCursorPending = false
                            state.showGrid()
                            state.cursor = state.cursor.copy(
                                row = tappedRow,
                                anchorSec = if (block.contains(nowSec)) nowSec else maxOf(block.startSec, slotStart)
                            )
                            handle(TvGuideIntent.ProgramSelected(tappedRow, block))
                        },
                        onLongTapChannel = { tappedRow ->
                            isCursorPending = false
                            state.showGrid()
                            state.cursor = GuideTimeline.home(nowSec, tappedRow)
                            handle(TvGuideIntent.ChannelMenu(tappedRow))
                        }
                    )
                }
            }
        }

        menu?.let { open ->
            TvSideMenu(
                title = open.title,
                subtitle = open.subtitle,
                items = open.actions.map { it.item },
                focusedIndex = state.menuIndex,
                onSelect = { handle(TvGuideIntent.MenuSelected(it)) },
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }

        if (isZapperActive && zapperNumber.isNotBlank()) {
            TvNumberEntry(
                number = zapperNumber,
                channel = zapperMatch?.toChannelUi(favoriteIds),
                modifier = Modifier.align(Alignment.TopEnd).padding(24.dp)
            )
        }
    }

    groupDialogChannel?.let { target ->
        AddToGroupDialog(
            channel = target,
            groups = ownGroups,
            onToggleGroup = { groupId -> viewModel.toggleChannelInLiveGroup(groupId, target.streamId) },
            onCreateGroup = { name -> viewModel.createLiveGroup(name, target.streamId) },
            onDismiss = { groupDialogChannel = null }
        )
    }
    if (showOwnGroups) {
        LiveGroupManagerDialog(
            groups = ownGroups,
            visibleCounts = remember(ownGroupCategories) {
                ownGroupCategories.associate { (LiveGroups.groupIdOf(it.categoryId) ?: "") to it.itemCount }
            },
            onCreate = { name -> viewModel.createLiveGroup(name) },
            onRename = { id, name -> viewModel.renameLiveGroup(id, name) },
            onDelete = { id -> viewModel.deleteLiveGroup(id) },
            onMove = { id, delta -> viewModel.moveLiveGroup(id, delta) },
            onDismiss = { showOwnGroups = false }
        )
    }
    renamingGroup?.let { group ->
        // Menüdeki ad değiştirilmiş olabilir; listedeki ad süzülmemiş kategorilerde durur
        val listName = remember(group.id) {
            viewModel.liveCategories.value.firstOrNull { it.categoryId == group.id }?.categoryName ?: group.name
        }
        CategoryRenameDialog(viewModel, CategoryKind.LIVE, group.id, group.name, listName) { renamingGroup = null }
    }
    if (showGroupManagement) CategoryManagementDialog(viewModel = viewModel, onDismiss = { showGroupManagement = false })
    if (showParentalUnlock) ParentalUnlockDialog(viewModel = viewModel, onDismiss = { showParentalUnlock = false })
}

@Composable
private fun TvGuideEmpty(isLoading: Boolean, selectedCategory: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            isLoading -> CircularProgressIndicator(color = JawColors.Accent, strokeWidth = 2.5.dp)
            selectedCategory == "favorites" -> JawEmptyState(
                icon = Icons.Default.StarBorder,
                title = "Henüz favori kanalın yok",
                message = "Bir kanalda OK tuşunu basılı tut, sonra Favorilere ekle'yi seç."
            )
            selectedCategory == "recents" -> JawEmptyState(
                icon = Icons.Default.History,
                title = "Henüz kanal izlemedin",
                message = "İzlediğin kanallar burada, en son izlediğin başta durur."
            )
            else -> JawEmptyState(icon = Icons.Default.FolderOpen, title = "Bu grupta kanal yok")
        }
    }
}
