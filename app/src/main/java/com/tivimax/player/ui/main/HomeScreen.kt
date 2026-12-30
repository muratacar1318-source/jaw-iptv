package com.tivimax.player.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.data.config.AppConfig
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.data.preferences.WatchProgress
import com.tivimax.player.theme.*
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.catalog.TvContentEndPadding
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.BackgroundSyncBanner
import com.tivimax.player.ui.components.QuickPlaylistSwitchDialog
import com.tivimax.player.ui.components.JawTopNavBar
import com.tivimax.player.ui.components.ProfileTopBarBadge
import com.tivimax.player.data.profile.Profile
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.design.JawProgressBar
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.isWideLayout
import com.tivimax.player.ui.design.jawBackdrop
import com.tivimax.player.ui.favorites.FavoritesScreen
import com.tivimax.player.ui.live.LiveTvScreen
import com.tivimax.player.ui.series.SeriesScreen
import com.tivimax.player.ui.settings.SettingsScreen
import com.tivimax.player.ui.tv.TvGuideScreen
import com.tivimax.player.ui.tv.guide.TvRailCollapsedWidth
import com.tivimax.player.ui.tv.guide.TvRailItemUi
import com.tivimax.player.ui.tv.guide.TvSideRail
import com.tivimax.player.ui.vod.VodScreen
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class HomeTab(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    DASHBOARD("Ana Sayfa", Icons.Default.Home),
    LIVE_TV("Canlı TV", Icons.Default.LiveTv),
    MOVIES("Filmler", Icons.Default.Movie),
    SERIES("Diziler", Icons.Default.VideoLibrary),
    FAVORITES("Favoriler", Icons.Default.Star),
    SETTINGS("Ayarlar", Icons.Default.Settings)
}

private const val TV_RAIL_SEARCH = "SEARCH"
private const val TV_RAIL_PROFILE = "PROFILE"
private const val TV_RAIL_SYNC = "SYNC"

/** TV ana menüsünün bölümleri; sekmeler [HomeTab] adıyla anılır. */
private fun tvRailItems(): List<TvRailItemUi> = listOf(
    TvRailItemUi(TV_RAIL_SEARCH, "Ara", Icons.Default.Search),
    TvRailItemUi(HomeTab.LIVE_TV.name, "TV", Icons.Default.Tv),
    TvRailItemUi(HomeTab.MOVIES.name, "Filmler", Icons.Default.Movie),
    TvRailItemUi(HomeTab.SERIES.name, "Diziler", Icons.Default.VideoLibrary),
    TvRailItemUi(HomeTab.FAVORITES.name, "Listem", Icons.Default.Bookmark),
    TvRailItemUi(HomeTab.DASHBOARD.name, "Ana sayfa", Icons.Default.Home)
)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(viewModel: MainViewModel) {
    val isTvDevice = LocalIsTvDevice.current

    val selectedTab by viewModel.selectedHomeTab.collectAsState()
    val context = LocalContext.current
    var showSyncConfirmationDialog by remember { mutableStateOf(false) }
    var showQuickSwitchDialog by remember { mutableStateOf(false) }

    val playlists by viewModel.playlists.collectAsState()
    val activePlaylist by viewModel.activePlaylist.collectAsState()
    val isSwitchingPlaylist by viewModel.isSwitchingPlaylist.collectAsState()

    // Android TV: sol ana menünün odak durumu ve Canlı TV tam ekran oynatıcı durumu
    val tvRailFocusRequester = remember { FocusRequester() }
    var tvRailHasFocus by remember { mutableStateOf(false) }
    var tvLiveFullScreen by remember { mutableStateOf(false) }

    val tvContentFocusRequester = remember { FocusRequester() }
    val tvFocusManager = LocalFocusManager.current
    val tvFocusScope = rememberCoroutineScope()

    var tvContentHasFocus by remember { mutableStateOf(false) }

    // Aynı anda tek geçiş denemesi sürer; tuş basılı tutulunca üst üste binen denemeler odağı sonradan geri çekmez
    val tvFocusJob = remember { mutableStateOf<Job?>(null) }

    // Ana menü yalnız kullanıcı isteyince (Sol, Geri) odak alır; ekran değişirken kendiliğinden açılmaz
    var isTvRailUnlocked by remember { mutableStateOf(false) }
    val openTvRail: () -> Unit = {
        tvFocusJob.value?.cancel()
        isTvRailUnlocked = true
        if (!tvRailFocusRequester.requestFocusSafely()) isTvRailUnlocked = false
    }

    // Menü odağı gerçekten bırakınca kilitlenir; satırlar arası geçişteki anlık kayıp kilitlemez
    LaunchedEffect(tvRailHasFocus) {
        if (!tvRailHasFocus) isTvRailUnlocked = false
    }

    // İçerik yüklenirken odağı tutan görünmez öğe: kumanda boşta kalmaz, menü hemen kapanır
    val tvFocusKeeper = remember { FocusRequester() }
    var isTvKeeperArmed by remember { mutableStateOf(false) }
    var isTvKeeperFocused by remember { mutableStateOf(false) }

    // İçeriğe geçiş: yeni bölüm çizilip odağı alana kadar her karede denenir.
    val moveFocusToTvContent: () -> Unit = {
        tvFocusJob.value?.cancel()
        tvFocusJob.value = tvFocusScope.launch {
            // Önce bölümün kendi başlangıç yeri (sol üst ya da son kalınan yer) denenir. Yöne göre en yakın
            // öğeye atlama imleci ekranın ortasına ya da altına düşürdüğü için yalnız son çare olarak kalır.
            repeat(2) { withFrameNanos { } } // Eski bölüm ekrandan kalksın
            repeat(8) {
                if (tvContentHasFocus && !isTvKeeperFocused) return@launch
                tvContentFocusRequester.requestFocusSafely()
                withFrameNanos { }
            }
            if (tvContentHasFocus && !isTvKeeperFocused) return@launch
            isTvKeeperArmed = true
            if (!tvFocusKeeper.requestFocusSafely()) isTvKeeperArmed = false
            repeat(150) {
                delay(100)
                // Kullanıcı bu arada menüyü açtıysa ya da içerik odağı aldıysa karışılmaz
                if (tvRailHasFocus || (tvContentHasFocus && !isTvKeeperFocused)) return@launch
                tvContentFocusRequester.requestFocusSafely()
            }
        }
    }

    // Basılan düğme ekrandan kalkınca (Klasik liste, Tümü, Raflara dön) kumanda odaksız kalmasın.
    // Ekran kendi odağını verdiyse (açılan afişe dönüş gibi) araya girilmez.
    // Hatırlatma kartı açıkken odak kartta kalır; kart kapanınca içeriğe döner.
    // Yeni içerikler kartı için de aynısı geçerlidir.
    val reminder by viewModel.inAppReminder.collectAsState()
    val isNewContentVisible by viewModel.isNewContentVisible.collectAsState()
    val isCardOpen = reminder != null || isNewContentVisible
    LaunchedEffect(selectedTab, tvContentHasFocus, tvRailHasFocus, isSwitchingPlaylist, isCardOpen) {
        if (!isTvDevice || selectedTab == HomeTab.LIVE_TV || isSwitchingPlaylist || isCardOpen) return@LaunchedEffect
        if (tvContentHasFocus || tvRailHasFocus) return@LaunchedEffect
        delay(500)
        moveFocusToTvContent()
    }

    // Liste değişirken açılan bekleme katmanı odağı alır; kapanınca kumanda içeriğe döner
    var wasSwitchingPlaylist by remember { mutableStateOf(false) }
    LaunchedEffect(isSwitchingPlaylist) {
        if (isTvDevice && wasSwitchingPlaylist && !isSwitchingPlaylist) moveFocusToTvContent()
        wasSwitchingPlaylist = isSwitchingPlaylist
    }

    val profileList by viewModel.profiles.collectAsState()
    val currentProfile by viewModel.activeProfile.collectAsState()
    val profileForBar = if (profileList.size >= 2) currentProfile else null
    val playlistSyncState by viewModel.playlistSyncState.collectAsState()
    val backgroundSyncStatus by viewModel.backgroundSyncStatus.collectAsState()
    val updateInfo by viewModel.autoUpdateManager.updateInfo.collectAsState()
    val downloadProgress by viewModel.autoUpdateManager.downloadProgress.collectAsState()

    // Geri: TV'de önce ana menüye, oradan TV rehberine; telefonda Ana Sayfa'ya döner. Başlangıç sekmesinde işleyici
    // kapalıdır; sistem uygulamayı kapatır (Android'in ana ekrana dönüş animasyonu ile). "Tekrar bas" onayı yok.
    val startTab = if (isTvDevice) HomeTab.LIVE_TV else HomeTab.DASHBOARD
    BackHandler(enabled = (isTvDevice && !tvRailHasFocus) || selectedTab != startTab) {
        if (isTvDevice && !tvRailHasFocus) {
            openTvRail()
        } else {
            viewModel.setSelectedHomeTab(startTab)
        }
    }

    val userInfo by viewModel.userInfo.collectAsState()
    val isWideScreen = isWideLayout()

    val expDateFormatted = remember(userInfo?.expDate) {
        val exp = userInfo?.expDate
        if (!exp.isNullOrEmpty() && exp != "null") {
            val timestamp = exp.toLongOrNull()
            if (timestamp != null && timestamp > 0) {
                val sdf = java.text.SimpleDateFormat("dd.MM.yy", java.util.Locale.getDefault())
                sdf.format(java.util.Date(timestamp * 1000L))
            } else {
                exp.take(8)
            }
        } else {
            "Süresiz"
        }
    }

    // Bilinmeyen değer null kalır, sayaç gizlenir; M3U listede hesap bilgisi yoktur
    val isM3uList = activePlaylist?.isM3u == true
    val activeCons = userInfo?.activeCons?.trim()?.ifBlank { null }?.takeIf { !isM3uList }
    val maxCons = userInfo?.maxConnections?.trim()?.ifBlank { null }?.takeIf { !isM3uList }

    if (isTvDevice) {
        // ANDROID TV: solda simge şeridi, odak gelince içeriğin üstüne açılan ana menü.
        // Yayın tam ekran oynarken ana menü tamamen gizlenir.
        val isTvFullscreenLive = selectedTab == HomeTab.LIVE_TV && tvLiveFullScreen
        val tvCatalogLayout by viewModel.tvCatalogLayout.collectAsState()
        // Grup sütunu ana menüye bitişik durur (TV rehberindeki gibi); boşlukları düzen kendisi bırakır
        val isTvGroupCatalog = (selectedTab == HomeTab.MOVIES || selectedTab == HomeTab.SERIES) &&
            tvCatalogLayout == UserPreferences.TV_CATALOG_GROUPS
        Box(
            modifier = Modifier
                .fillMaxSize()
                .jawBackdrop()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { tvContentHasFocus = it.hasFocus }
                    .onKeyEvent { event ->
                        // İçeriğin sol kenarında Sol tuşu menüyü açar. Tuş basılı tutulurken kenarda durulur.
                        if (selectedTab == HomeTab.LIVE_TV || event.key != Key.DirectionLeft || event.type != KeyEventType.KeyDown) {
                            return@onKeyEvent false
                        }
                        if (!tvFocusManager.moveFocus(FocusDirection.Left) && event.nativeKeyEvent.repeatCount == 0) openTvRail()
                        true
                    }
                    // TV rehberi bu payı kendisi bırakır (tam ekrana geçerken içerik yeniden boyutlanmasın)
                    .then(if (selectedTab != HomeTab.LIVE_TV) Modifier.padding(start = TvRailCollapsedWidth) else Modifier)
            ) {
                if (selectedTab == HomeTab.LIVE_TV) {
                    TvGuideScreen(
                        viewModel = viewModel,
                        isRailFocused = tvRailHasFocus,
                        focusRequester = tvContentFocusRequester,
                        onOpenRail = openTvRail,
                        onOpenSettings = {
                            viewModel.setSelectedHomeTab(HomeTab.SETTINGS)
                            moveFocusToTvContent()
                        },
                        onFullScreenChange = {
                            tvLiveFullScreen = it
                            if (it) { // Ana menü kalkınca odak kaybı bildirilmez
                                tvRailHasFocus = false
                                isTvRailUnlocked = false
                            }
                            viewModel.setVideoFullscreen(it)
                        }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                when {
                                    // Vitrin görseli ekran kenarına dayanır; boşlukları ana sayfa kendisi bırakır
                                    selectedTab == HomeTab.DASHBOARD -> Modifier
                                    isTvGroupCatalog -> Modifier.padding(end = TvContentEndPadding)
                                    else -> Modifier.padding(start = 12.dp, end = TvContentEndPadding, top = 12.dp)
                                }
                            )
                            .focusRequester(tvContentFocusRequester)
                            .focusRestorer()
                            .focusGroup()
                    ) {
                        HomeContentBody(selectedTab = selectedTab, viewModel = viewModel)
                    }
                }
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .focusRequester(tvFocusKeeper)
                        .onFocusChanged {
                            isTvKeeperFocused = it.isFocused
                            if (!it.isFocused) isTvKeeperArmed = false
                        }
                        .focusProperties { canFocus = isTvKeeperArmed }
                        .focusable()
                )
            }
            if (!isTvFullscreenLive) {
                TvSideRail(
                    items = remember { tvRailItems() },
                    footerItems = remember(profileForBar?.name, playlistSyncState.isSyncing, playlistSyncState.overallPercentage) {
                        buildList {
                            profileForBar?.let { add(TvRailItemUi(TV_RAIL_PROFILE, "Profil", Icons.Default.AccountCircle, it.name)) }
                            add(
                                TvRailItemUi(
                                    key = TV_RAIL_SYNC,
                                    label = "Listeyi güncelle",
                                    icon = Icons.Default.Refresh,
                                    value = if (playlistSyncState.isSyncing) "%${playlistSyncState.overallPercentage}" else ""
                                )
                            )
                            add(TvRailItemUi(HomeTab.SETTINGS.name, "Ayarlar", Icons.Default.Settings))
                        }
                    },
                    selectedKey = selectedTab.name,
                    selectedFocusRequester = tvRailFocusRequester,
                    onSelect = { key ->
                        when (key) {
                            TV_RAIL_SEARCH -> viewModel.navigateTo(Screen.Search)
                            TV_RAIL_PROFILE -> viewModel.openProfileSelect()
                            TV_RAIL_SYNC -> showSyncConfirmationDialog = true
                            else -> {
                                viewModel.setSelectedHomeTab(HomeTab.valueOf(key))
                                moveFocusToTvContent()
                            }
                        }
                    },
                    canTakeFocus = { isTvRailUnlocked },
                    onFocusChanged = { tvRailHasFocus = it },
                    modifier = Modifier.onPreviewKeyEvent { event ->
                        val isDown = event.type == KeyEventType.KeyDown
                        // Kullanıcı menüde gezmeye devam ederse süren içeriğe geçiş bırakılır
                        if (isDown && (event.key == Key.DirectionUp || event.key == Key.DirectionDown)) tvFocusJob.value?.cancel()
                        if (event.key != Key.DirectionRight) return@onPreviewKeyEvent false
                        if (isDown && event.nativeKeyEvent.repeatCount == 0) moveFocusToTvContent()
                        true
                    }
                )
                BackgroundSyncBanner(
                    status = backgroundSyncStatus,
                    percentage = playlistSyncState.overallPercentage,
                    isTv = true,
                    errorMessage = playlistSyncState.errorMessage,
                    onRetry = { viewModel.resumePlaylistUpdate() },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                )
            }
        }
    } else if (isWideScreen) {
        // TABLET / YATAY MOD: yüzen üst gezinme çubuğu ile tam genişlikli deneyim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .jawBackdrop()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .displayCutoutPadding()
            ) {
                JawTopNavBar(
                    selectedTab = selectedTab,
                    onTabSelected = { tab ->
                        if (tab == HomeTab.LIVE_TV && selectedTab == HomeTab.LIVE_TV) {
                            viewModel.triggerLiveScrollToTop()
                        } else {
                            viewModel.setSelectedHomeTab(tab)
                        }
                    },
                    onSearchClick = { viewModel.navigateTo(Screen.Search) },
                    onPlaylistsClick = {
                        if (playlists.size <= 1) {
                            viewModel.openPlaylistsSettings()
                        } else {
                            showQuickSwitchDialog = true
                        }
                    },
                    onSyncClick = { showSyncConfirmationDialog = true },
                    activePlaylistName = activePlaylist?.name ?: "Ana liste",
                    activeCons = activeCons,
                    maxCons = maxCons,
                    isSyncing = playlistSyncState.isSyncing,
                    syncPercentage = playlistSyncState.overallPercentage,
                    activeProfile = profileForBar,
                    onProfileClick = { viewModel.openProfileSelect() },
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    HomeContentBody(selectedTab = selectedTab, viewModel = viewModel)
                    BackgroundSyncBanner(
                        status = backgroundSyncStatus,
                        percentage = playlistSyncState.overallPercentage,
                        isTv = false,
                        errorMessage = playlistSyncState.errorMessage,
                        onRetry = { viewModel.resumePlaylistUpdate() },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(14.dp)
                    )
                }
            }
        }
    } else Scaffold(
        topBar = {
            // Ayarlar kendi başlığını çizer; iki başlık üst üste gelmez
            if (selectedTab != HomeTab.SETTINGS) {
                HomeTopBar(
                    appName = AppConfig.APP_NAME,
                    selectedTab = selectedTab,
                    onPlaylistClick = {
                        if (playlists.size <= 1) {
                            viewModel.openPlaylistsSettings()
                        } else {
                            showQuickSwitchDialog = true
                        }
                    },
                    isSyncing = playlistSyncState.isSyncing,
                    syncPercentage = playlistSyncState.overallPercentage,
                    onLogoClick = { viewModel.setSelectedHomeTab(HomeTab.DASHBOARD) },
                    onFavoritesClick = {
                        if (selectedTab == HomeTab.FAVORITES) {
                            viewModel.setSelectedHomeTab(HomeTab.DASHBOARD)
                        } else {
                            viewModel.setSelectedHomeTab(HomeTab.FAVORITES)
                        }
                    },
                    onSyncClick = { viewModel.openPlaylistsSettings() },
                    onSearchClick = { viewModel.navigateTo(Screen.Search) },
                    activeProfile = profileForBar,
                    onProfileClick = { viewModel.openProfileSelect() }
                )
            }
        },
        bottomBar = {
            JawBottomNavigationBar(
                activeTab = selectedTab,
                onTabSelected = { tab ->
                    if (tab == HomeTab.LIVE_TV && selectedTab == HomeTab.LIVE_TV) {
                        viewModel.triggerLiveScrollToTop()
                    } else if (tab == HomeTab.SETTINGS && selectedTab == HomeTab.SETTINGS) {
                        viewModel.openSettingsRoot()
                    } else {
                        viewModel.setSelectedHomeTab(tab)
                    }
                }
            )
        },
        snackbarHost = {
            BackgroundSyncBanner(
                status = backgroundSyncStatus,
                percentage = playlistSyncState.overallPercentage,
                isTv = false,
                errorMessage = playlistSyncState.errorMessage,
                        onRetry = { viewModel.resumePlaylistUpdate() },
                modifier = Modifier.padding(bottom = 8.dp)
            )
        },
        containerColor = Color.Transparent,
        modifier = Modifier.jawBackdrop()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            HomeContentBody(selectedTab = selectedTab, viewModel = viewModel)
        }
    }


    // ==========================================
    // OTOMATİK GÜNCELLEME DİYALOĞU (MADDE 9)
    // ==========================================
    updateInfo?.let { info ->
        val updateFocusRequester = remember { FocusRequester() }

        // Kurulum iptal edilirse ilerleme 100'de kalır; pencere düğmesiz kalmasın
        val updateDownloaded = downloadProgress == 100
        val updateButtonsVisible = downloadProgress == null || updateDownloaded

        // Pencere kullanıcı kumandayı kullanırken açılabilir; o sırada basılan OK indirmeyi başlatmasın
        val buttonsShownAtMs = remember(info.tagName, updateButtonsVisible) { android.os.SystemClock.elapsedRealtime() }

        // Düğmeler geri gelince TV odağı yeniden verilir
        LaunchedEffect(info.tagName, updateButtonsVisible) {
            if (!updateButtonsVisible) return@LaunchedEffect
            repeat(3) {
                withFrameNanos { }
                delay(70)
                if (updateFocusRequester.requestFocusSafely()) return@LaunchedEffect
            }
        }

        AlertDialog(
            onDismissRequest = {
                // İndirme başladıysa kapatmak erteleme sayılmaz
                if (downloadProgress == null) viewModel.snoozeUpdate(info, hours = 24) else viewModel.dismissUpdate()
            },
            containerColor = JawColors.Surface,
            shape = JawShapes.Large,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.RocketLaunch,
                        contentDescription = null,
                        tint = JawColors.Accent,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Yeni güncelleme mevcut (${info.tagName})",
                        color = JawColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "JAW IPTV'nin en son sürümü yayınlandı. Şimdi güncelleyebilir veya daha sonra güncellemek üzere erteleyebilirsin:",
                        color = JawColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Surface(
                        shape = JawShapes.Small,
                        color = JawColors.Card,
                        border = BorderStroke(1.dp, JawColors.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                    ) {
                        val notesScroll = rememberScrollState()
                        val notesScope = rememberCoroutineScope()
                        var notesFocused by remember { mutableStateOf(false) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    // Kumandayla uzun notun devamına inilebilsin; sonda tuş düğmelere geçer
                                    if (isTvDevice && notesScroll.maxValue > 0) {
                                        Modifier
                                            .background(if (notesFocused) JawColors.SurfaceVariant else Color.Transparent)
                                            .onFocusChanged { notesFocused = it.isFocused }
                                            .onPreviewKeyEvent { event ->
                                                val step = when (event.nativeKeyEvent.keyCode) {
                                                    android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 1
                                                    android.view.KeyEvent.KEYCODE_DPAD_UP -> -1
                                                    else -> return@onPreviewKeyEvent false
                                                }
                                                val canScroll = if (step > 0) notesScroll.canScrollForward else notesScroll.canScrollBackward
                                                if (canScroll && event.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) {
                                                    notesScope.launch { notesScroll.animateScrollTo(notesScroll.value + step * 160) }
                                                }
                                                canScroll
                                            }
                                            .focusable()
                                    } else Modifier
                                )
                                .verticalScroll(notesScroll)
                                .padding(12.dp)
                        ) {
                            Text(
                                text = info.releaseNotes.ifBlank { "Performans iyileştirmeleri ve hata düzeltmeleri." },
                                color = JawColors.TextPrimary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }

                    if (downloadProgress != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (updateDownloaded) "İndirildi. Kurulum tamamlanmadıysa tekrar dene." else "Güncelleme indiriliyor…",
                                    color = JawColors.Accent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "%$downloadProgress",
                                    color = JawColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            JawProgressBar(
                                progress = { ((downloadProgress ?: 0) / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(JawShapes.Small),
                                color = JawColors.Accent,
                                trackColor = JawColors.Border
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (updateButtonsVisible) {
                    Surface(
                        shape = JawShapes.Medium,
                        color = JawColors.Accent,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .focusRequester(updateFocusRequester)
                            .dpadFocusable(
                                shape = JawShapes.Medium,
                                isAccentFilled = true,
                                onClick = {
                                    if (android.os.SystemClock.elapsedRealtime() - buttonsShownAtMs >= 600L) {
                                        viewModel.downloadAndInstallUpdate(info)
                                    }
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                tint = JawColors.OnAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (updateDownloaded) "Tekrar dene" else "Şimdi indir ve kur",
                                color = JawColors.OnAccent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            },
            dismissButton = {
                if (updateButtonsVisible) {
                    Surface(
                        shape = JawShapes.Medium,
                        color = JawColors.SurfaceVariant,
                        border = BorderStroke(1.dp, JawColors.Border),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .dpadFocusable(
                                shape = JawShapes.Medium,
                                focusedBorderColor = JawColors.FocusBorder,
                                onClick = {
                                    if (updateDownloaded) viewModel.dismissUpdate() else viewModel.snoozeUpdate(info, hours = 24)
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (updateDownloaded) Icons.Default.Close else Icons.Default.Schedule,
                                contentDescription = null,
                                tint = JawColors.TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (updateDownloaded) "Kapat" else "Daha sonra",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = JawColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        )
    }

    // İÇERİK SENKRONİZASYON ONAY DİYALOĞU
    if (showSyncConfirmationDialog) {
        val syncConfirmFocusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            repeat(3) {
                withFrameNanos { }
                delay(70)
                if (syncConfirmFocusRequester.requestFocusSafely()) return@LaunchedEffect
            }
        }
        AlertDialog(
            onDismissRequest = { showSyncConfirmationDialog = false },
            containerColor = JawColors.Surface,
            shape = JawShapes.Large,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = null, tint = JawColors.Accent)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = if (playlistSyncState.isSyncing) "Liste güncelleniyor" else "Listeyi güncelle", color = JawColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    text = if (playlistSyncState.isSyncing) {
                        "%${playlistSyncState.overallPercentage} tamamlandı. Arka planda sürer, bu sırada gezinebilirsin."
                    } else {
                        "Kanallar, filmler, diziler ve program rehberi yenilenir. Favorilerin değişmez."
                    },
                    color = JawColors.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Surface(
                    shape = JawShapes.Medium,
                    color = JawColors.Accent,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .focusRequester(syncConfirmFocusRequester)
                        .dpadFocusable(
                            shape = JawShapes.Medium,
                            isAccentFilled = true,
                            onClick = {
                                showSyncConfirmationDialog = false
                                // Süren güncelleme baştan başlatılmaz
                                if (!playlistSyncState.isSyncing) viewModel.refreshPlaylistContent()
                            }
                        )
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = if (playlistSyncState.isSyncing) "Devam et" else "Güncelle", color = JawColors.OnAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                Surface(
                    shape = JawShapes.Medium,
                    color = JawColors.SurfaceVariant,
                    border = BorderStroke(1.dp, JawColors.Border),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .dpadFocusable(
                            shape = JawShapes.Medium,
                            focusedBorderColor = JawColors.FocusBorder,
                            onClick = {
                                showSyncConfirmationDialog = false
                                if (playlistSyncState.isSyncing) viewModel.stopPlaylistUpdateByUser()
                            }
                        )
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = if (playlistSyncState.isSyncing) "Durdur" else "İptal", color = JawColors.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        )
    }

    if (showQuickSwitchDialog) {
        QuickPlaylistSwitchDialog(
            playlists = playlists,
            activePlaylistId = activePlaylist?.id,
            onSelectPlaylist = { pl ->
                if (pl.id != activePlaylist?.id) {
                    viewModel.switchPlaylist(pl.id)
                }
            },
            onManagePlaylists = {
                viewModel.openPlaylistsSettings()
            },
            onSyncClick = { showSyncConfirmationDialog = true },
            onDismiss = { showQuickSwitchDialog = false }
        )
    }

    if (isSwitchingPlaylist) {
        val switchingFocusRequester = remember { FocusRequester() }
        BackHandler(enabled = true) { }
        LaunchedEffect(Unit) {
            switchingFocusRequester.requestFocusSafely()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.85f))
                .focusRequester(switchingFocusRequester)
                .onPreviewKeyEvent { true }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CircularProgressIndicator(
                    color = JawColors.Accent,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = "Liste değiştiriliyor…",
                    color = JawColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun HomeTopBar(
    appName: String,
    selectedTab: HomeTab,
    onPlaylistClick: () -> Unit = {},
    isSyncing: Boolean = false,
    syncPercentage: Int = 0,
    onLogoClick: () -> Unit = {},
    onFavoritesClick: () -> Unit = {},
    onSyncClick: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    activeProfile: Profile? = null,
    onProfileClick: () -> Unit = {}
) {
    val headerTitle = if (selectedTab == HomeTab.DASHBOARD) appName else selectedTab.title
    val isFavoritesActive = selectedTab == HomeTab.FAVORITES

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(JawColors.Background.copy(alpha = 0.94f))
    ) {
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Sol: Minimal JAW yıldız amblemi + sade ekran/marka başlığı
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .clip(JawShapes.Small)
                    .dpadFocusable(
                        shape = JawShapes.Small,
                        focusedBorderColor = JawColors.FocusBorder,
                        onClick = onLogoClick
                    )
                    .padding(vertical = 4.dp)
            ) {
                Text(
                    text = headerTitle,
                    fontSize = JawText.ScreenTitle,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = JawColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Sağ: Sadece aktifse senkronizasyon göstergesi + çerçevesiz Arama, Favoriler ve Liste Değiştir ikonları
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (isSyncing) {
                    Surface(
                        shape = JawShapes.Pill,
                        color = JawColors.Accent.copy(alpha = 0.14f),
                        modifier = Modifier
                            .height(32.dp)
                            .dpadFocusable(
                                shape = JawShapes.Pill,
                                focusedBorderColor = JawColors.FocusBorder,
                                onClick = onSyncClick
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = JawColors.Accent,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "%$syncPercentage",
                                color = JawColors.Accent,
                                fontSize = JawText.Caption,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                HomeTopActionIcon(
                    icon = Icons.Default.Search,
                    contentDescription = "Ara",
                    tint = JawColors.TextPrimary,
                    onClick = onSearchClick
                )

                HomeTopActionIcon(
                    icon = if (isFavoritesActive) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "Favoriler",
                    tint = if (isFavoritesActive) JawColors.Gold else JawColors.TextPrimary,
                    onClick = onFavoritesClick
                )

                HomeTopActionIcon(
                    icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                    contentDescription = "Liste değiştir",
                    tint = JawColors.TextPrimary,
                    onClick = onPlaylistClick
                )

                // G-076: 2+ profil varsa aktif profil rozeti
                if (activeProfile != null) {
                    ProfileTopBarBadge(profile = activeProfile, onClick = onProfileClick)
                }
            }
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = JawColors.Hairline
        )
    }
}

@Composable
private fun HomeTopActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(JawSizes.IconButton)
            .clip(JawShapes.Pill)
            .background(if (isFocused) JawColors.SurfaceVariant else Color.Transparent)
            .dpadFocusable(
                shape = JawShapes.Pill,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick,
                onFocusStateChange = { isFocused = it }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
fun JawBottomNavigationBar(
    activeTab: HomeTab,
    onTabSelected: (HomeTab) -> Unit
) {
    val bottomTabs = listOf(
        HomeTab.DASHBOARD to "Ana Sayfa",
        HomeTab.LIVE_TV to "Canlı",
        HomeTab.MOVIES to "Filmler",
        HomeTab.SERIES to "Diziler",
        HomeTab.SETTINGS to "Ayarlar"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(JawColors.Surface)
    ) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = JawColors.Hairline
        )
        Row(
            modifier = Modifier
                .navigationBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            bottomTabs.forEach { (tab, label) ->
                val isSelected = activeTab == tab
                val interactionSource = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 60.dp)
                        // Dokunma alanı bütün sekme, dalga yalnız simgenin hapında
                        .selectable(
                            selected = isSelected,
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onTabSelected(tab) }
                        )
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(56.dp)
                            .height(28.dp)
                            .clip(JawShapes.Pill)
                            .background(
                                if (isSelected) JawColors.Accent.copy(alpha = 0.16f)
                                else Color.Transparent
                            )
                            .indication(interactionSource, LocalIndication.current),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = if (isSelected) JawColors.Accent else JawColors.TextMuted,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = label,
                        fontSize = JawText.Caption,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) JawColors.TextPrimary else JawColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeNavigationRail(
    selectedTab: HomeTab,
    onTabSelected: (HomeTab) -> Unit,
    activeCons: String,
    maxCons: String
) {
    val tabs = listOf(
        HomeTab.DASHBOARD,
        HomeTab.LIVE_TV,
        HomeTab.MOVIES,
        HomeTab.SERIES,
        HomeTab.FAVORITES
    )

    Surface(
        modifier = Modifier
            .width(76.dp)
            .fillMaxHeight(),
        color = JawColors.Background,
        border = BorderStroke(0.5.dp, JawColors.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEach { tab ->
                    val isSelected = selectedTab == tab
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(JawShapes.Medium)
                            .background(
                                if (isSelected) {
                                    Brush.verticalGradient(
                                        listOf(
                                            JawColors.Accent.copy(alpha = 0.20f),
                                            JawColors.Accent.copy(alpha = 0.05f)
                                        )
                                    )
                                } else {
                                    Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                                }
                            )
                            .dpadFocusable(
                                shape = JawShapes.Medium,
                                focusedBorderColor = JawColors.FocusBorder,
                                onClick = { onTabSelected(tab) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(3.dp)
                                    .height(28.dp)
                                    .background(
                                        color = JawColors.Accent,
                                        shape = RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)
                                    )
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title,
                                tint = if (isSelected) JawColors.Accent else JawColors.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tab.title,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) JawColors.TextPrimary else JawColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Text(
                text = "$activeCons/$maxCons",
                color = JawColors.Success,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun HomeContentBody(
    selectedTab: HomeTab,
    viewModel: MainViewModel
) {
    // Başka sekmeye geçip dönünce kanal listesi kaldığı yerden sürer
    val liveStateHolder = rememberSaveableStateHolder()
    Box(modifier = Modifier.fillMaxSize()) {
        if (selectedTab == HomeTab.LIVE_TV) {
            // Canlı TV önizleme videosu içerir: saydamlık geçişi uygulanmaz
            liveStateHolder.SaveableStateProvider("canli") {
                LiveTvScreen(viewModel = viewModel)
            }
        } else {
            com.tivimax.player.ui.design.JawEnterTransition(key = selectedTab) {
                when (selectedTab) {
                    HomeTab.DASHBOARD -> DashboardScreen(viewModel = viewModel)
                    HomeTab.MOVIES -> VodScreen(viewModel = viewModel)
                    HomeTab.SERIES -> SeriesScreen(viewModel = viewModel)
                    HomeTab.FAVORITES -> {
                        val newEpisodes by viewModel.seriesFollow.newEpisodeSeries.collectAsState()
                        FavoritesScreen(viewModel, remember(newEpisodes) { newEpisodes.mapTo(HashSet()) { it.series.seriesId } })
                    }
                    HomeTab.SETTINGS -> SettingsScreen(viewModel = viewModel)
                    HomeTab.LIVE_TV -> Unit
                }
            }
        }
    }
}

@Composable
fun ResumeAndRecentDashboard(viewModel: MainViewModel) {
    val watchProgressMap by viewModel.watchProgressMap.collectAsState()
    val recentChannels by viewModel.recentChannels.collectAsState()
    val vodMovies by viewModel.vodStreams.collectAsState()

    val activeProgressList = remember(watchProgressMap) {
        watchProgressMap.values
            .filter { it.positionMs > 10_000L && !it.isWatched }
            .sortedByDescending { it.timestamp }
            .take(10)
    }

    if (activeProgressList.isEmpty() && recentChannels.isEmpty()) {
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(JawColors.SurfaceVariant.copy(alpha = 0.4f))
            .padding(vertical = 6.dp)
    ) {
        // 1. ŞERİT: KALDIĞIN YERDEN DEVAM ET
        if (activeProgressList.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = JawColors.Accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Kaldığın yerden devam et",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = JawColors.TextPrimary
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(activeProgressList.distinctBy { it.streamId }, key = { "progress_${it.streamId}" }) { progress ->
                    val movie = remember(vodMovies, progress.streamId) {
                        vodMovies.firstOrNull { it.streamId == progress.streamId }
                    }

                    ResumeWatchingCard(
                        progress = progress,
                        movie = movie,
                        onClick = {
                            if (movie != null) {
                                viewModel.playVod(movie, resume = true)
                            }
                        }
                    )
                }
            }
        }

        // 2. ŞERİT: SON İZLENEN CANLI KANALLAR
        if (recentChannels.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(JawColors.Live)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Son izlenen canlı kanallar",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = JawColors.TextPrimary
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(recentChannels.distinctBy { it.streamId }, key = { "recent_${it.streamId}" }) { channel ->
                    RecentChannelCard(
                        channel = channel,
                        onClick = { viewModel.playLiveChannel(channel) }
                    )
                }
            }
        }
    }
}

@Composable
fun ResumeWatchingCard(
    progress: WatchProgress,
    movie: VodStream?,
    onClick: () -> Unit
) {
    val progressFraction = remember(progress) {
        if (progress.durationMs > 0) {
            (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f
    }

    Surface(
        shape = JawShapes.Medium,
        color = JawColors.Card,
        border = BorderStroke(1.dp, JawColors.Border),
        modifier = Modifier
            .width(170.dp)
            .height(64.dp)
            .dpadFocusable(
                shape = JawShapes.Medium,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(JawShapes.Small)
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    if (movie?.streamIcon != null) {
                        AsyncShimmerImage(
                            model = movie.streamIcon,
                            contentDescription = movie.name,
                            contentScale = ContentScale.Crop,
                            placeholderIcon = Icons.Default.Movie,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            tint = JawColors.Accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Play overlay
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = movie?.name ?: "İçerik #${progress.streamId}",
                        color = JawColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val mins = progress.positionMs / 60000
                    Text(
                        text = "$mins. dakikada kaldı",
                        color = JawColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            // İlerleme Çubuğu (Progress Bar)
            JawProgressBar(
                progress = { progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = JawColors.Accent,
                trackColor = JawColors.Border
            )
        }
    }
}

@Composable
fun RecentChannelCard(
    channel: LiveStream,
    onClick: () -> Unit
) {
    Surface(
        shape = JawShapes.Medium,
        color = JawColors.Card,
        border = BorderStroke(1.dp, JawColors.Border),
        modifier = Modifier
            .width(140.dp)
            .height(48.dp)
            .dpadFocusable(
                shape = JawShapes.Medium,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(JawShapes.Small)
                    .background(Color.Black),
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

            Spacer(modifier = Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    color = JawColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(JawColors.Live)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Canlı",
                        color = JawColors.Live,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
