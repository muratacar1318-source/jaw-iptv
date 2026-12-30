package com.tivimax.player.ui.player

import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.MainActivity
import android.app.RemoteAction
import com.tivimax.player.ui.components.tvKeyboardOptions
import com.tivimax.player.ui.components.tvOpenKeyboardOnOk
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import android.util.Rational
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import java.util.Locale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import androidx.compose.foundation.BorderStroke
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.player.AspectRatioMode
import com.tivimax.player.player.TiviPlayerManager
import com.tivimax.player.player.TrackInfo
import com.tivimax.player.theme.*
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.JawChoiceChip
import com.tivimax.player.ui.design.jawInvertedFocusRing
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.CategoryManagementDialog
import com.tivimax.player.ui.player.components.NumericKeypadDialog
import com.tivimax.player.ui.player.components.TiviBottomInfoCard
import com.tivimax.player.ui.player.components.TiviNumericZapperBox
import com.tivimax.player.ui.player.components.TiviOverlayGuide
import com.tivimax.player.ui.player.components.TiviRecentChannelsBar
import com.tivimax.player.ui.player.components.PlayerSettingsPanel
import com.tivimax.player.ui.player.components.SettingsTab
import com.tivimax.player.ui.player.components.PlayerPillButton
import com.tivimax.player.ui.player.components.BouncyIconButton
import com.tivimax.player.ui.player.components.LocalPlayerInteraction
import com.tivimax.player.ui.player.components.LivePlayerActionBar
import com.tivimax.player.ui.player.components.LiveMorePanel
import com.tivimax.player.ui.player.components.LiveProgramNow
import com.tivimax.player.ui.player.components.CastPlayingPanel
import com.tivimax.player.ui.player.components.CastRouteButton
import com.tivimax.player.cast.CastController
import com.tivimax.player.cast.CastMediaFormat
import com.tivimax.player.ui.player.components.PlayerSidePanel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import android.view.KeyEvent

import com.tivimax.player.util.DeviceMode
import com.tivimax.player.util.LocalDeviceMode
import com.tivimax.player.util.LocalIsTvDevice
import com.tivimax.player.util.LocalOrientationManager

@androidx.annotation.OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    streamUrl: String = "",
    title: String,
    isLive: Boolean,
    streamId: Int,
    categoryId: String = "",
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val isTvDevice = LocalIsTvDevice.current

    if (isTvDevice && isLive) {
        val activeChan = viewModel.liveStreams.collectAsState().value.firstOrNull { it.streamId == streamId }
        val fallbackChan = LiveStream(streamId = streamId, name = title, categoryId = categoryId)
        com.tivimax.player.ui.tv.TvPlayerOverlay(
            viewModel = viewModel,
            channel = activeChan ?: fallbackChan,
            onCloseFullScreen = onBack
        )
        return
    }
    val context = LocalContext.current
    val activity = context as? Activity
    val playerManager = viewModel.playerManager

    val deviceMode = LocalDeviceMode.current
    val orientationManager = LocalOrientationManager.current

    val isPlaying by playerManager.isPlaying.collectAsState()
    val showsPause by playerManager.showsPause.collectAsState()
    val isBuffering by playerManager.isBuffering.collectAsState()
    val duration by playerManager.duration.collectAsState()
    val errorMessage by playerManager.errorMessage.collectAsState()
    val reconnectStatus by playerManager.reconnectStatus.collectAsState()
    val aspectRatio by playerManager.aspectRatio.collectAsState()
    val audioTracks by playerManager.audioTracks.collectAsState()
    val subtitleTracks by playerManager.subtitleTracks.collectAsState()
    val playerInstanceVersion by playerManager.playerInstanceVersion.collectAsState()

    // Önbellek metni saniyede bir değişir; bütün ekran yeniden kurulmasın diye burada izlenmez, gösteren bileşen okur
    val streamDiagnostics by remember(playerManager) {
        playerManager.streamDiagnostics.map { it.copy(bufferHealthSecs = "") }.distinctUntilChanged()
    }.collectAsState(initial = remember(playerManager) { playerManager.streamDiagnostics.value.copy(bufferHealthSecs = "") })
    val sleepTimerSeconds by playerManager.sleepTimerSeconds.collectAsState()
    val videoQuality by viewModel.videoQuality.collectAsState()
    val videoHeights by playerManager.videoHeights.collectAsState()
    val subtitleDelayMs by viewModel.subtitleDelayMs.collectAsState()
    val playbackSpeed by playerManager.playbackSpeed.collectAsState()

    val isDualViewActive by playerManager.isDualViewActive.collectAsState()
    val isPrimaryAudioActive by playerManager.isPrimaryAudioActive.collectAsState()
    val secondaryChannelTitle by playerManager.secondaryChannelTitle.collectAsState()
    val secondaryIsBuffering by playerManager.secondaryIsBuffering.collectAsState()
    val isScreensSwapped by playerManager.isScreensSwapped.collectAsState()
    var showDualViewPicker by remember { mutableStateOf(false) }

    // TV'de film/dizi arayüzsüz başlar; arayüz Aşağı tuşuyla ya da duraklatınca gelir
    var showControls by remember { mutableStateOf(isLive || !isTvDevice) }
    // Bölüm değişince bu ekranın durumu baştan kurulur; kilit açılmasın diye ViewModel'de tutulur
    val isControlsLocked by viewModel.playerControlsLocked.collectAsState()
    var showChannelDrawer by remember { mutableStateOf(false) }
    var showSettingsPanel by remember { mutableStateOf(false) }
    var settingsInitialTab by remember { mutableStateOf(SettingsTab.AUDIO) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showOverlayGuide by remember { mutableStateOf(false) }
    var showRecentChannelsBar by remember { mutableStateOf(false) }
    var showNumericKeypad by remember { mutableStateOf(false) }
    var showCategoryManagementDialog by remember { mutableStateOf(false) }
    var showBottomInfoCard by remember { mutableStateOf(isLive || !isTvDevice) }
    var showEpisodesDrawer by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }

    val playerFocusRequester = remember { FocusRequester() }
    val firstButtonFocusRequester = remember { FocusRequester() }
    val sliderFocusRequester = remember { FocusRequester() }
    val lockButtonFocusRequester = remember { FocusRequester() }
    var isSliderFocused by remember { mutableStateOf(false) }
    // Odak denetimlerde değil de oynatıcının kendisindeyse yön tuşları denetimlere geçemez; bu durum izlenir
    var isPlayerRootFocused by remember { mutableStateOf(false) }
    var showLockBanner by remember { mutableStateOf(false) }
    var lastOkPressTime by remember { mutableLongStateOf(0L) }

    LaunchedEffect(showLockBanner) {
        if (showLockBanner) {
            delay(3500L)
            showLockBanner = false
        }
    }

    // Odak önce Oynat düğmesine, o yoksa sürgüye verilir (sürgü yalnız kumandada odak alır)
    val focusControls: () -> Boolean = {
        firstButtonFocusRequester.requestFocusSafely() || (isTvDevice && sliderFocusRequester.requestFocusSafely())
    }

    // Bütün denemeler tükenince çıkan hata penceresi: denetimler kapanır, tuşlar pencereye gider.
    // Çift ekranda hata yalnız kendi penceresinde yazar; çalışan ikinci kanalın üstü örtülmez.
    val hasPlaybackError = errorMessage != null && reconnectStatus == null && !isDualViewActive
    LaunchedEffect(hasPlaybackError) {
        if (hasPlaybackError) {
            showControls = false
            showSettingsPanel = false
            showEpisodesDrawer = false
        }
    }

    // Sonraki bölüm kartı ekrandayken OK ve sol/sağ tuşları karta gider
    var nextCardVisible by remember { mutableStateOf(false) }
    var nextCardShownAt by remember { mutableLongStateOf(0L) }

    // TV kumandası için ekrana ilk girişte ana video oynatıcıya odağı ver (düşük donanımlı cihazlar için çoklu deneme)
    LaunchedEffect(Unit) {
        for (attempt in 0 until 4) {
            delay(60)
            if (playerFocusRequester.requestFocusSafely()) break
        }
        // Açılışta denetimler görünüyorsa odak hemen denetimlere geçer
        if (showControls && !showSettingsPanel && !showEpisodesDrawer && !showMoreSheet) {
            repeat(10) {
                delay(50)
                if (focusControls()) return@LaunchedEffect
            }
        }
    }

    // Kilitlenince odaktaki düğme ekrandan kalkar; "OK'a 2 kez bas" çalışsın diye odak oynatıcıya verilir
    LaunchedEffect(isControlsLocked) {
        if (isTvDevice && isControlsLocked) {
            delay(50)
            playerFocusRequester.requestFocusSafely()
        }
    }

    // HUD açıldığında odağı Oynat/Duraklat (veya Canlı ilk aksiyon) düğmesine, kapandığında ana oynatıcıya ver
    LaunchedEffect(showControls, showSettingsPanel, showEpisodesDrawer, showMoreSheet, showSleepTimerDialog, hasPlaybackError) {
        if (showSettingsPanel || showEpisodesDrawer || showMoreSheet || showSleepTimerDialog || hasPlaybackError) {
            return@LaunchedEffect
        }
        if (showControls) {
            repeat(5) {
                delay(50)
                // TV'de film/dizide odak doğrudan Oynat/Duraklat düğmesine gelir: OK 1 kez basınca anında duraklat/devam et!
                if (focusControls()) return@LaunchedEffect
            }
        } else {
            repeat(4) {
                delay(40)
                if (playerFocusRequester.requestFocusSafely()) return@LaunchedEffect
            }
        }
    }

    // Üst Bar için gerçek zamanlı saat (14:35)
    var currentTimeText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            currentTimeText = sdf.format(Date())
            delay(10000L)
        }
    }

    val isZapperActive by viewModel.isZapperActive.collectAsState()
    val zapperNumber by viewModel.zapperNumber.collectAsState()
    val zapperMatchedChannel by viewModel.zapperMatchedChannel.collectAsState()
    val recentLiveChannels by viewModel.recentChannels.collectAsState()

    // Bilgi Balonu ve Dokunmatik Sürükleme Durumu
    var infoBannerText by remember { mutableStateOf<String?>(null) }
    var lastInfoBannerTime by remember { mutableLongStateOf(0L) }
    var dragStartOffset by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }

    // Sarma Göstergesi Durumu (±10sn, birikmeli, 700ms)
    var seekDirection by remember { mutableStateOf<SeekDirection?>(null) }
    var seekAccumulatedSeconds by remember { mutableIntStateOf(0) }
    var lastSeekTriggerTime by remember { mutableLongStateOf(0L) }

    val favoriteLiveIds by viewModel.favoriteLiveIds.collectAsState()
    val isFavorite = favoriteLiveIds.contains(streamId.toString())
    val epgList by viewModel.currentEpgList.collectAsState()
    val allLiveStreams by viewModel.liveStreams.collectAsState()

    // Biten program kartta kalmasın: canlıda saat ilerledikçe şimdiki/sonraki program yeniden seçilir
    var epgNowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(isLive) {
        while (isLive) {
            epgNowSec = System.currentTimeMillis() / 1000L
            delay(30_000L)
        }
    }
    // Listenin son programı da bittiyse rehber en çok 5 dakikada bir yeniden istenir
    val epgReloadKey = if (isLive) LiveProgramNow.reloadKey(epgList.lastOrNull(), epgNowSec) else 0L
    LaunchedEffect(streamId, epgReloadKey) {
        if (epgReloadKey != 0L) viewModel.loadEpgForChannel(streamId)
    }

    val configuration = LocalConfiguration.current
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    // Dikey telefonda üst satırda başlığa yer kalmaz; başlık altındaki ikinci satıra iner
    val isPhonePortrait = isPortrait && !isTvDevice && configuration.smallestScreenWidthDp < 600

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }
    var optimisticSeekPosition by remember { mutableStateOf<Long?>(null) }

    // Fullscreen gesture scrub state
    var gestureScrubActive by remember { mutableStateOf(false) }
    var gestureScrubTargetMs by remember { mutableLongStateOf(0L) }
    var gestureScrubDiffMs by remember { mutableLongStateOf(0L) }
    var gestureDragInitialPos by remember { mutableLongStateOf(0L) }
    var dragDirection by remember { mutableStateOf<String?>(null) } // "horizontal", "vertical_center"

    LaunchedEffect(lastSeekTriggerTime) {
        if (seekDirection != null) {
            delay(700L)
            seekDirection = null
            seekAccumulatedSeconds = 0
        }
    }

    LaunchedEffect(lastInfoBannerTime) {
        if (infoBannerText != null) {
            delay(1200L)
            infoBannerText = null
        }
    }

    LaunchedEffect(optimisticSeekPosition) {
        val target = optimisticSeekPosition ?: return@LaunchedEffect
        kotlinx.coroutines.withTimeoutOrNull(1200L) {
            playerManager.currentPosition.collect { pos ->
                if (kotlin.math.abs(pos - target) <= 1500L) {
                    optimisticSeekPosition = null
                }
            }
        }
        if (optimisticSeekPosition == target) {
            optimisticSeekPosition = null
        }
    }

    var lastInteractionTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val isUserInteracting = isScrubbing || gestureScrubActive || (seekDirection != null) || (optimisticSeekPosition != null) || (infoBannerText != null) || showChannelDrawer || showSettingsPanel || showSleepTimerDialog || showOverlayGuide || showRecentChannelsBar || showNumericKeypad || showCategoryManagementDialog || isZapperActive || showEpisodesDrawer || showMoreSheet || showDualViewPicker || (dragStartOffset != null)

    LaunchedEffect(isUserInteracting) {
        lastInteractionTime = System.currentTimeMillis()
    }

    val registerInteraction: () -> Unit = remember {
        { lastInteractionTime = System.currentTimeMillis() }
    }

    val showInfoBanner: (String) -> Unit = remember {
        { message ->
            infoBannerText = message
            lastInfoBannerTime = System.currentTimeMillis()
            lastInteractionTime = System.currentTimeMillis()
        }
    }

    // Tuş basılı tutulunca her tekrar ayrı istek atmaz: ilk basış hemen sarar, sonrakiler birikir, bırakınca son yere gidilir
    val seekScope = rememberCoroutineScope()
    var pendingSeek by remember(streamId) { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val triggerSeek: (Boolean) -> Unit = { isForward ->
        lastInteractionTime = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val isQuickSuccession = (now - lastSeekTriggerTime) < 700L
        val targetDirection = if (isForward) SeekDirection.FORWARD else SeekDirection.REWIND

        if (seekDirection == targetDirection && isQuickSuccession) {
            seekAccumulatedSeconds += 10
        } else {
            seekDirection = targetDirection
            seekAccumulatedSeconds = 10
        }
        lastSeekTriggerTime = now

        if (isLive) {
            if (isForward) playerManager.forward10Seconds() else playerManager.rewind10Seconds()
        } else {
            val target = VodSeek.target(
                fromMs = optimisticSeekPosition ?: playerManager.currentPosition.value,
                forward = isForward,
                durationMs = playerManager.duration.value
            )
            optimisticSeekPosition = target
            pendingSeek?.cancel()
            if (isQuickSuccession) {
                pendingSeek = seekScope.launch {
                    delay(VodSeek.REPEAT_DELAY_MS)
                    playerManager.seekTo(target)
                }
            } else {
                playerManager.seekTo(target)
            }
        }
    }
    DisposableEffect(streamId) {
        onDispose { pendingSeek?.cancel() }
    }

    // Akıllı HUD ve Tam Ekran Zamanlayıcısı (Canlı TV: 4000ms, VOD: 7000ms)
    // Kullanıcı işlem yaptığı sürece ASLA kapanmaz, her dokunuşta süre sıfırlanır.
    val HUD_AUTO_HIDE_TIMEOUT_MS = if (isLive) 4000L else 7000L

    // Kanal değiştiğinde alt bilgi paneli 4 saniye görünür ve sayaç başlar
    LaunchedEffect(streamId) {
        if (isLive) {
            showBottomInfoCard = true
            registerInteraction()
        }
    }

    // lastInteractionTime anahtar değildir: döngü onu zaten yeniden okur, her tuşta bütün oynatıcı yeniden çizilmez
    val controlsTimeout by viewModel.controlsTimeout.collectAsState()
    LaunchedEffect(showControls, showBottomInfoCard, isPlaying, isUserInteracting, isControlsLocked, controlsTimeout) {
        if ((showControls || showBottomInfoCard) && isPlaying && !isUserInteracting) {
            val timeout = if (isControlsLocked) 4000L else controlsTimeout.scale(if (isLive) 4000L else 7000L)
            while (true) {
                val elapsed = System.currentTimeMillis() - lastInteractionTime
                val remaining = timeout - elapsed
                if (remaining <= 0) {
                    if (!isUserInteracting) {
                        showControls = false
                        showBottomInfoCard = false
                    }
                    break
                }
                delay(remaining.coerceAtLeast(100L))
            }
        }
    }

    // Tam Ekran (Immersive Mode): Merkezi OrientationManager üzerinden yönet
    DisposableEffect(Unit) {
        orientationManager?.setImmersiveMode(true)
        onDispose {
            // Çıkış sonrası tam ekran bayrağı hâlâ açıksa gösterme
            if (!viewModel.isVideoFullscreen.value && viewModel.deviceMode.value != com.tivimax.player.util.DeviceMode.TV) {
                orientationManager?.setImmersiveMode(false)
            }
            orientationManager?.stopOrientationReleaseListener()
        }
    }

    // Yön değişimi (portrait <-> landscape) tamamlandığında immersive modunu yeniden uygula
    LaunchedEffect(configuration.orientation) {
        if (viewModel.currentScreen.value is Screen.Player || viewModel.isVideoFullscreen.value) {
            orientationManager?.setImmersiveMode(true)
        }
    }

    // Oynatıcı kontrolleri otomatik gizlendiğinde (HUD auto-hide) immersive modunu yeniden uygula
    LaunchedEffect(showControls, showBottomInfoCard) {
        if (!showControls && !showBottomInfoCard) {
            if (viewModel.currentScreen.value is Screen.Player || viewModel.isVideoFullscreen.value) {
                orientationManager?.setImmersiveMode(true)
            }
        }
    }

    // Modal BottomSheet / Dialog'lar kapandığında immersive modunu yeniden uygula
    val anyOverlayOpen = showSettingsPanel || showMoreSheet ||
            showSleepTimerDialog || showNumericKeypad || showChannelDrawer ||
            showOverlayGuide || showEpisodesDrawer || showDualViewPicker ||
            showCategoryManagementDialog
    // Panel ya da hata kutusu açıkken üstündeki kaydırma filmi sarmasın. Hareketin ortasında kapanan dinleyici
    // "bitti" haberi vermez; yarım kalan sarma burada temizlenir.
    val isDragBlocked = isControlsLocked || anyOverlayOpen || hasPlaybackError
    LaunchedEffect(isDragBlocked) {
        if (isDragBlocked) {
            gestureScrubActive = false
            dragStartOffset = null
            dragDirection = null
        }
    }
    LaunchedEffect(anyOverlayOpen) {
        if (!anyOverlayOpen) {
            if (viewModel.currentScreen.value is Screen.Player || viewModel.isVideoFullscreen.value) {
                orientationManager?.setImmersiveMode(true)
            }
        }
    }

    val isInPipMode by viewModel.isInPipMode.collectAsState()
    val autoPipEnabled by viewModel.autoPipEnabled.collectAsState()
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    // Altyazı Tercihleri (Boyut & Renk)
    val subtitleSize by viewModel.subtitleSize.collectAsState()
    val subtitleColor by viewModel.subtitleColor.collectAsState()

    val currentSeriesInfo by viewModel.currentSeriesInfo.collectAsState()

    val currentEpisode by viewModel.currentPlayingEpisode.collectAsState()
    // G-061: Geri izleme (arşivden geçmiş program) açıksa rozet ve "Canlıya dön" düğmesi gösterilir
    val catchupSession by viewModel.catchupSession.collectAsState()
    val isCatchup = !isLive && catchupSession?.channel?.streamId == streamId
    val lastPlayedLiveChannel by viewModel.lastPlayedLiveChannel.collectAsState()
    // Dizi bilgisi bölüm açıldıktan sonra da gelebilir ("Devam et" kartı); sonraki/önceki bölüm o zaman yeniden bulunur
    val previousEpisode = remember(currentEpisode, currentSeriesInfo) { viewModel.getPreviousEpisode() }
    val nextEpisode = remember(currentEpisode, currentSeriesInfo) { viewModel.getNextEpisode() }
    // Ayarlardan kapatıldıysa geri sayım kartı çıkmaz, bölüm bitince oynatıcı düğmeleri görünür
    val isAutoNextEnabled by viewModel.autoNextEpisode.collectAsState()
    var autoNextDismissed by remember(currentEpisode, isAutoNextEnabled) { mutableStateOf(!isAutoNextEnabled) }

    // Bölüm bittiğinde (STATE_ENDED veya son 1.5 sn) otomatik sonraki bölüme geçiş
    val isCurrentlyScrubbing by rememberUpdatedState(isScrubbing || gestureScrubActive)
    val latestNextEpisode by rememberUpdatedState(nextEpisode)
    val latestAutoNextDismissed by rememberUpdatedState(autoNextDismissed)
    var autoNextTriggered by remember(streamId, currentEpisode) { mutableStateOf(false) }

    DisposableEffect(streamId, currentEpisode, playerInstanceVersion, isLive) {
        val player = if (!isLive && currentEpisode != null) playerManager.player else null
        val listener = if (player != null) {
            object : androidx.media3.common.Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == androidx.media3.common.Player.STATE_ENDED &&
                        !autoNextTriggered &&
                        !latestAutoNextDismissed &&
                        !isCurrentlyScrubbing &&
                        latestNextEpisode != null
                    ) {
                        autoNextTriggered = true
                        viewModel.playNextEpisode()
                    }
                }
            }
        } else null
        if (player != null && listener != null) {
            player.addListener(listener)
        }
        onDispose {
            if (player != null && listener != null) {
                player.removeListener(listener)
            }
        }
    }

    LaunchedEffect(streamId, currentEpisode, isLive) {
        if (!isLive && currentEpisode != null) {
            while (!autoNextTriggered) {
                delay(1000L)
                if (autoNextTriggered || isCurrentlyScrubbing || !playerManager.isPlaying.value) continue
                if (latestNextEpisode == null || latestAutoNextDismissed) continue
                val pos = playerManager.currentPosition.value
                val dur = playerManager.duration.value
                if (dur > 30_000L && pos >= dur - 1500L) {
                    autoNextTriggered = true
                    viewModel.playNextEpisode()
                    break
                }
            }
        }
    }

    // Kumandanın Duraklat tuşu, uyku zamanlayıcısı ya da uygulamadan çıkış filmi durdurunca arayüz açılır (TV'de film
    // arayüzsüz izlenir, donmuş kare tek başına kalmasın). İçerik bitince de son karede denetimler görünür.
    LaunchedEffect(isPlaying) {
        if (isLive || isPlaying || hasPlaybackError || isInPipMode) return@LaunchedEffect
        val player = playerManager.player ?: return@LaunchedEffect
        val pausedOnTv = isTvDevice && !player.playWhenReady && playerManager.currentPosition.value > 0L
        val finished = player.playbackState == androidx.media3.common.Player.STATE_ENDED &&
            (latestNextEpisode == null || latestAutoNextDismissed)
        if (pausedOnTv || finished) showControls = true
    }

    var resumeNotification by remember { mutableStateOf<String?>(null) }

    // Kaldığı yerden başlama bildirimi
    LaunchedEffect(streamId) {
        if (!isLive) {
            delay(1000)
            val pos = playerManager.currentPosition.value
            if (pos > 10_000L) {
                val mins = pos / 60000
                val secs = (pos % 60000) / 1000
                resumeNotification = "Kaldığın yerden devam ediliyor (${String.format("%02d:%02d", mins, secs)})"
                delay(3500)
                resumeNotification = null
            }
        }
    }

    // Periyodik İlerleme Otomatik Kaydı (15 saniyede bir arka planda kaydeder - UI State bozmaz)
    LaunchedEffect(streamId, isLive) {
        if (!isLive) {
            while (true) {
                delay(15000L)
                val pos = playerManager.currentPosition.value
                val dur = playerManager.duration.value
                if (playerManager.isPlaying.value && pos > 0L) {
                    viewModel.saveWatchProgress(streamId, pos, dur)
                }
            }
        }
    }

    // Ekrandan çıkıldığında veya arkaya atıldığında son konumu kaydet
    DisposableEffect(streamId) {
        onDispose {
            // Başka içeriğe geçildiyse oynatıcıdaki konum artık yeni içeriğindir; eskisini görünüm modeli kaydetti
            val nextPlayer = viewModel.currentScreen.value as? Screen.Player
            val switchedContent = nextPlayer != null && (nextPlayer.streamId != streamId || nextPlayer.isLive != isLive)
            if (!isLive && !switchedContent && playerManager.currentPosition.value > 0L) {
                viewModel.saveWatchProgress(streamId, playerManager.currentPosition.value, playerManager.duration.value)
            }
        }
    }

    // Oynatıcı başlatılmamışsa veya boşsa akışı başlat (ViewModel zaten başlatmışsa mükerrer istek atılmaz)
    LaunchedEffect(streamUrl, streamId) {
        if (playerManager.currentPlayingUrl == null && streamUrl.isNotBlank()) {
            playerManager.play(streamUrl, isLive = isLive)
        }
    }

    // Lifecycle Observer (Arka plana atıldığında PiP veya çoklu pencere açık değilse videoyu duraklat)
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestStreamId by rememberUpdatedState(streamId)
    val latestIsLive by rememberUpdatedState(isLive)
    DisposableEffect(lifecycleOwner, isInPipMode) {
        val observer = LifecycleEventObserver { _, event ->
            val inPip = (activity?.let {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && it.isInPictureInPictureMode
            } ?: false) || isInPipMode
            val inMultiWindow = activity?.let {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && it.isInMultiWindowMode
            } ?: false

            if (event == Lifecycle.Event.ON_STOP) {
                // Arka plana geçerken film/dizinin konumu hemen kaydedilir (sistem uygulamayı kapatırsa kaybolmasın)
                if (!latestIsLive && playerManager.currentPosition.value > 0L) {
                    viewModel.saveWatchProgress(latestStreamId, playerManager.currentPosition.value, playerManager.duration.value)
                }
                // Canlı yayını MainActivity.onStop duraklatır: burada (ondan önce) duraklatılırsa
                // yayının sürdüğü anlaşılmaz ve dönüşte yeniden bağlanılmaz
                if (!inPip && !inMultiWindow && !latestIsLive) {
                    playerManager.pause()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // PiP moduna geçildiğinde tüm panelleri kapat (duraklatılmış video duraklatılmış kalır)
    LaunchedEffect(isInPipMode) {
        if (isInPipMode) {
            showControls = false
            showBottomInfoCard = false
            showSettingsPanel = false
            showMoreSheet = false
            showEpisodesDrawer = false
            showDualViewPicker = false
            showChannelDrawer = false
            showOverlayGuide = false
            showRecentChannelsBar = false
            showNumericKeypad = false
            showSleepTimerDialog = false
            showCategoryManagementDialog = false
            showLockBanner = false
        }
    }

    // Yayın bilgisi ekrandayken önbellek ve kare hızı saniyede bir yenilenir
    val isStreamInfoVisible = showControls || showBottomInfoCard || showMoreSheet || showSettingsPanel
    LaunchedEffect(isStreamInfoVisible) {
        while (isStreamInfoVisible) {
            playerManager.updateDiagnostics()
            delay(1000L)
        }
    }

    // Video READY olup kare hızı/boyutu belli olduğunda ekran yenileme hızını eşle (AFR)
    LaunchedEffect(isPlaying, streamDiagnostics.frameRate, streamDiagnostics.resolution, streamId, playerInstanceVersion) {
        if (activity != null && isPlaying) {
            playerManager.applyAutoFrameRate(activity)
        }
    }

    // Video sürerken ekranın kapanmasını önle (KEEP_SCREEN_ON)
    val keepScreenAwake = rememberKeepScreenOn(playerManager)
    DisposableEffect(activity, keepScreenAwake) {
        val window = activity?.window
        if (keepScreenAwake) window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (keepScreenAwake) window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Çıkışta AFR + belleği temizle
    DisposableEffect(Unit) {
        onDispose {
            playerManager.resetAutoFrameRate(activity)
            // Kilit yalnız oynatıcıdan çıkınca sıfırlanır; bölüm değişiminde sürer
            if (viewModel.currentScreen.value !is Screen.Player) viewModel.playerControlsLocked.value = false
            if (viewModel.currentScreen.value !is Screen.Player && !viewModel.isMiniPlayerActive.value) {
                playerManager.stopAndClear()
            }
        }
    }

    // Android 12+ (API 31+) için Otomatik PiP Kaydı (Sistem Seviyesi Akıcı Animasyon)
    DisposableEffect(isPlaying, showsPause, autoPipEnabled, isLive, playerViewRef) {
        val isTv = activity?.let { act ->
            val uiModeManager = act.getSystemService(android.content.Context.UI_MODE_SERVICE) as? android.app.UiModeManager
            val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
            val hasLeanback = act.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
            val hasNoTouch = !act.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)
            isTvMode || hasLeanback || hasNoTouch
        } ?: false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
            try {
                val hasPip = activity.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
                if (hasPip) {
                    val rational = MainActivity.calculatePipAspectRatio(playerManager.player)
                    val builder = PictureInPictureParams.Builder()
                        .setAspectRatio(rational)

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        builder.setAutoEnterEnabled(!isTv && autoPipEnabled && isPlaying && isLive)
                        playerViewRef?.let { view ->
                            val rect = android.graphics.Rect()
                            view.getGlobalVisibleRect(rect)
                            if (!rect.isEmpty) {
                                builder.setSourceRectHint(rect)
                            }
                        }
                    }

                    val action = MainActivity.createPipPlayPauseAction(activity, showsPause)
                    if (action != null) {
                        builder.setActions(listOf(action))
                    }

                    activity.setPictureInPictureParams(builder.build())
                }
            } catch (e: Throwable) {
                // Ignore unsupported devices / ROMs
            }
        }
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && activity != null) {
                try {
                    val hasPip = activity.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
                    if (hasPip) {
                        val params = PictureInPictureParams.Builder()
                            .setAutoEnterEnabled(false)
                            .build()
                        activity.setPictureInPictureParams(params)
                    }
                } catch (e: Throwable) {
                    // Ignore
                }
            }
        }
    }

    // CHROMECAST (yalnız telefon/tablet): Cast hazırlığı, yansıtma durumu ve TV'ye gönderme
    val isCastAvailable by CastController.isAvailable.collectAsState()
    val isCasting by CastController.isCasting.collectAsState()
    val castDeviceName by CastController.deviceName.collectAsState()
    val isCastRemotePlaying by CastController.isRemotePlaying.collectAsState()

    LaunchedEffect(isTvDevice) {
        if (!isTvDevice) CastController.init(context)
    }

    // Film/bölümde TV'nin son bilinen konumu ve süresi (izleme kaydı ve telefonda devam için)
    var castSent by remember(streamId, isLive) { mutableStateOf(false) }
    var castPositionMs by remember(streamId, isLive) { mutableLongStateOf(0L) }
    var castDurationMs by remember(streamId, isLive) { mutableLongStateOf(0L) }
    val readCastPosition: () -> Unit = {
        if (!isTvDevice && !isLive && castSent) {
            val pos = CastController.positionMs()
            if (pos > 0L) {
                castPositionMs = pos
                val dur = CastController.durationMs()
                if (dur > 0L) castDurationMs = dur
            }
        }
    }
    val saveCastPosition: () -> Unit = {
        val dur = if (castDurationMs > 0L) castDurationMs else playerManager.duration.value
        viewModel.saveWatchProgress(streamId, castPositionMs, dur)
    }

    // Yansıtma açıkken (ve kanal/bölüm değişince) geçerli yayını TV'ye gönder, telefondakini durdur.
    LaunchedEffect(isCasting, streamId, isLive) {
        if (!isCasting || isTvDevice) return@LaunchedEffect
        val chan = if (isLive) allLiveStreams.firstOrNull { it.streamId == streamId } else null
        // Film/bölümde oynatıcının seçtiği adres (yedek biçim olabilir) belli olsun
        if (!isLive) delay(400L)
        val url = if (isLive) {
            viewModel.repository.buildLiveStreamUrl(streamId, useHls = true)
        } else {
            playerManager.currentPlayingUrl ?: streamUrl
        }
        val castable = url.isNotBlank() &&
            (if (isLive) CastMediaFormat.kindForLiveUrl(url) else CastMediaFormat.kindForUrl(url)) != null
        val startMs = if (isLive) 0L else playerManager.currentPosition.value
        val wasPlaying = playerManager.isPlaybackRequested
        // Tek bağlantılı hesapta TV reddedilmesin diye telefonun bağlantısı göndermeden önce kapatılır.
        // Gönderilemeyecek biçimde telefondaki oynatmaya dokunulmaz.
        if (castable) playerManager.suspendForCast()
        val sent = when {
            url.isBlank() -> false
            isLive -> CastController.castLive(
                channelName = chan?.name ?: title,
                logoUrl = chan?.streamIcon,
                url = url
            )
            else -> CastController.castVod(
                title = title,
                posterUrl = null,
                url = url,
                startMs = startMs
            )
        }
        if (sent) {
            castSent = true
            delay(600L)
            // Durdurma sonrası boşa çıkan bağlantılar da kapansın
            playerManager.suspendForCast()
        } else {
            // Gönderilemeyen yayında TV oturumu kapatılır; telefondaki oynatma sürer
            CastController.stopCasting()
            if (castable && wasPlaying) playerManager.play()
        }
    }

    // Yansıtma sürerken telefon başka yoldan yeniden bağlanırsa (medya tuşu, arka plandan dönüş) yeniden kapatılır
    LaunchedEffect(isCasting, castSent, isPlaying, isBuffering) {
        if (!isTvDevice && isCasting && castSent && (isPlaying || isBuffering) && CastController.isCasting.value) {
            playerManager.suspendForCast()
        }
    }

    // Film/bölümde TV konumu izlenir; yansıtma bitince telefon o konumda duraklatılmış bekler
    LaunchedEffect(isCasting, streamId, isLive) {
        if (isTvDevice) return@LaunchedEffect
        if (!isCasting) {
            if (!isLive && castPositionMs > 0L) {
                saveCastPosition()
                playerManager.syncPositionFromCast(castPositionMs, castDurationMs)
            }
            castSent = false
            castPositionMs = 0L
            castDurationMs = 0L
            return@LaunchedEffect
        }
        if (isLive) return@LaunchedEffect
        var lastSavedAt = 0L
        var lastSavedPos = 0L
        while (true) {
            delay(3000L)
            readCastPosition()
            val now = System.currentTimeMillis()
            if (castPositionMs > 0L && castPositionMs != lastSavedPos && now - lastSavedAt >= 15_000L) {
                lastSavedAt = now
                lastSavedPos = castPositionMs
                saveCastPosition()
                // Telefonun konumu da güncel kalsın: arka plana geçiş ve içerik değişimi kaydı onu yazar
                playerManager.syncPositionFromCast(castPositionMs, castDurationMs)
            }
        }
    }

    // Oynatıcıdan tamamen çıkınca TV yansıtması da biter (açıkta yönetilemeyen oturum kalmasın); kanal/bölüm değişiminde sürer
    DisposableEffect(Unit) {
        onDispose {
            val leavingPlayer = viewModel.currentScreen.value !is Screen.Player || activity?.isFinishing == true
            if (leavingPlayer && CastController.isCasting.value) CastController.stopCasting()
        }
    }

    val leavePlayerWhileCasting: () -> Unit = {
        readCastPosition()
        CastController.stopCasting()
        if (!isLive) {
            if (castPositionMs > 0L) {
                saveCastPosition()
            } else {
                val pos = playerManager.currentPosition.value
                if (pos > 0) {
                    viewModel.saveWatchProgress(streamId, pos, playerManager.duration.value)
                }
            }
            // Konum kaydedildi; yansıtma bitişi aynı kaydı ikinci kez yazmasın
            castPositionMs = 0L
            playerManager.release()
        } else {
            val curChan = allLiveStreams.firstOrNull { it.streamId == streamId } ?: lastPlayedLiveChannel
            if (curChan != null) {
                viewModel.activePreviewChannel.value = curChan
            }
        }
        onBack()
    }

    // Geri tuşu: tek kaynak. Android 13+ tahmini geri hareketinde geri, tuş olayı olarak gelmez;
    // bu yüzden kumanda ve dokunmatik için bütün geri davranışı burada, öncelik sırasıyla.
    val handleBack: () -> Unit = {
        registerInteraction()
        if (isCasting && !isTvDevice) {
            leavePlayerWhileCasting()
        } else if (isControlsLocked) {
            // Kilitliyken geri oynatıcıdan çıkarmaz; kilit uyarısı gösterilir
            showLockBanner = true
            showControls = true
        } else if (showOverlayGuide || showRecentChannelsBar || showEpisodesDrawer || showSettingsPanel ||
            showMoreSheet || showChannelDrawer || showDualViewPicker
        ) {
            if (showOverlayGuide) showOverlayGuide = false
            else if (showRecentChannelsBar) showRecentChannelsBar = false
            else if (showEpisodesDrawer) showEpisodesDrawer = false
            else if (showSettingsPanel) {
                showSettingsPanel = false
                // Ses/altyazıdan geri gelince oynatıcı arayüzüne dönülür (bu arada süresi dolup kapanmış olsa bile)
                if (isTvDevice && !hasPlaybackError) showControls = true
            }
            else if (showMoreSheet) showMoreSheet = false
            else if (showChannelDrawer) showChannelDrawer = false
            else if (showDualViewPicker) showDualViewPicker = false
            if (!showControls) {
                try { playerFocusRequester.requestFocus() } catch (_: Exception) {}
            }
        } else if (showNumericKeypad) {
            showNumericKeypad = false
        } else if (showCategoryManagementDialog) {
            showCategoryManagementDialog = false
        } else if (isZapperActive) {
            viewModel.dismissZapper()
        } else if (nextCardVisible && !showControls) {
            autoNextDismissed = true
        } else if (showControls && (isLive || isTvDevice || !isBuffering)) {
            // Denetimler açıkken geri önce denetimleri gizler (telefonda yüklenen film/dizide doğrudan çıkılır)
            showControls = false
            showBottomInfoCard = false
            try { playerFocusRequester.requestFocus() } catch (_: Exception) {}
        } else if (showBottomInfoCard && !showControls) {
            showBottomInfoCard = false
        } else if (isDualViewActive) {
            playerManager.closeDualView()
        } else {
            if (!isLive) {
                val pos = playerManager.currentPosition.value
                if (pos > 0) {
                    viewModel.saveWatchProgress(streamId, pos, playerManager.duration.value)
                }
                playerManager.release()
            } else {
                val curChan = allLiveStreams.firstOrNull { it.streamId == streamId } ?: lastPlayedLiveChannel
                if (curChan != null) {
                    viewModel.activePreviewChannel.value = curChan
                }
            }
            onBack()
        }
    }
    BackHandler(onBack = handleBack)

    CompositionLocalProvider(LocalPlayerInteraction provides registerInteraction) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusRequester(playerFocusRequester)
                .onFocusChanged { isPlayerRootFocused = it.isFocused }
                .focusable()
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) {
                        return@onPreviewKeyEvent false
                    }
                    val keyCode = keyEvent.nativeKeyEvent.keyCode

                    // EKRAN KİLİDİ AKTİFKEN:
                    if (isControlsLocked) {
                        // Ses tuşları kilitliyken de çalışır
                        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
                            keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
                        ) {
                            return@onPreviewKeyEvent false
                        }
                        registerInteraction()
                        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                            val now = System.currentTimeMillis()
                            if (now - lastOkPressTime < 800L) {
                                viewModel.playerControlsLocked.value = false
                                showLockBanner = false
                                showInfoBanner("Ekran kilidi açıldı")
                                return@onPreviewKeyEvent true
                            }
                            lastOkPressTime = now
                        }
                        showLockBanner = true
                        showControls = true
                        return@onPreviewKeyEvent true
                    }

                    // Eski Android TV'lerde sistem ilk Geri'yi odağı düğmeden almak için harcar ve arayüz ancak
                    // ikinci basışta kapanırdı; odak bir düğmedeyken Geri burada karşılanır.
                    if (isTvDevice && keyCode == KeyEvent.KEYCODE_BACK && !isPlayerRootFocused && !showSleepTimerDialog &&
                        (showControls || showSettingsPanel || showEpisodesDrawer || nextCardVisible || hasPlaybackError)
                    ) {
                        if (keyEvent.nativeKeyEvent.repeatCount == 0) handleBack()
                        return@onPreviewKeyEvent true
                    }

                    // AÇIK YAN PANEL, REHBER VEYA ÇEKMECE VARSA tuşlar panele gider (Geri, BackHandler'da paneli kapatır)
                    if (showOverlayGuide || showRecentChannelsBar || showEpisodesDrawer || showSettingsPanel || showMoreSheet || showChannelDrawer || showDualViewPicker) {
                        registerInteraction()
                        return@onPreviewKeyEvent false
                    }

                    val isConfirmKey = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER ||
                        keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                    val isConfirmOrSideKey = isConfirmKey || keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
                        keyCode == KeyEvent.KEYCODE_DPAD_RIGHT

                    // HATA PENCERESİ AÇIKKEN: "Tekrar dene" ve yanındaki düğmeler kullanılabilsin
                    if (hasPlaybackError && (isConfirmOrSideKey || !isLive)) {
                        return@onPreviewKeyEvent false
                    }

                    // SONRAKİ BÖLÜM KARTI: kart tam çıkarken basılan OK yanlışlıkla bölüm değiştirmesin
                    if (nextCardVisible && !showControls && isConfirmOrSideKey) {
                        return@onPreviewKeyEvent isConfirmKey &&
                            System.currentTimeMillis() - nextCardShownAt < NEXT_CARD_OK_GUARD_MS
                    }

                    // HUD AÇIKKEN:
                    if (showControls) {
                        // Kumandadan basılan her tuş 5 saniyelik HUD kapanma süresini sıfırlar
                        registerInteraction()


                        // Donanım medya tuşları HUD açıkken de çalışsın
                        when (keyCode) {
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                                playerManager.togglePlayPause()
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                                playerManager.play()
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                playerManager.pause()
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_MEDIA_STOP -> {
                                playerManager.stop()
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                                triggerSeek(true)
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                                triggerSeek(false)
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_INFO -> {
                                if (isLive) showBottomInfoCard = !showBottomInfoCard else showControls = false
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_MENU -> {
                                showControls = false
                                showSettingsPanel = !showSettingsPanel
                                try { playerFocusRequester.requestFocus() } catch (e: Exception) {}
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_PAGE_UP -> {
                                if (isLive) {
                                    showControls = false
                                    val next = viewModel.zapNextChannel(streamId)
                                    if (next != null) showInfoBanner("Sonraki: ${next.name} ⏭")
                                    showBottomInfoCard = true
                                    try { playerFocusRequester.requestFocus() } catch (e: Exception) {}
                                    return@onPreviewKeyEvent true
                                } else if (currentEpisode != null) {
                                    showControls = false
                                    viewModel.playNextEpisode()
                                    return@onPreviewKeyEvent true
                                }
                            }
                            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_LAST_CHANNEL -> {
                                if (isLive) {
                                    showControls = false
                                    val prev = viewModel.zapRecall()
                                    if (prev != null) showInfoBanner("↩ ${prev.name}")
                                    showBottomInfoCard = true
                                    try { playerFocusRequester.requestFocus() } catch (e: Exception) {}
                                    return@onPreviewKeyEvent true
                                } else if (currentEpisode != null) {
                                    showControls = false
                                    viewModel.playPreviousEpisode()
                                    return@onPreviewKeyEvent true
                                }
                            }
                        }

                        // Canlı TV modundayken kumandadan yukarı/aşağı tuşlarına basıldığında
                        // butonlar arasında takılmak yerine anında sonraki/önceki kanala zaplasın:
                        if (isLive) {
                            when (keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP,
                                KeyEvent.KEYCODE_CHANNEL_UP -> {
                                    showControls = false
                                    val next = viewModel.zapNextChannel(streamId)
                                    if (next != null) showInfoBanner("Sonraki: ${next.name} ⏭")
                                    showBottomInfoCard = true
                                    try { playerFocusRequester.requestFocus() } catch (e: Exception) {}
                                    return@onPreviewKeyEvent true
                                }
                                KeyEvent.KEYCODE_DPAD_DOWN,
                                KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                                    showControls = false
                                    showRecentChannelsBar = true
                                    showBottomInfoCard = true
                                    try { playerFocusRequester.requestFocus() } catch (e: Exception) {}
                                    return@onPreviewKeyEvent true
                                }
                            }
                        }

                        // Denetimler açık ama odak oynatıcının kendisinde kaldıysa (ilk açılış, yavaş cihaz)
                        // yön tuşu ya da OK odağı denetimlere taşır; ayrıca OK'a basmak gerekmez.
                        if (isPlayerRootFocused) {
                            when (keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                    val moved = focusControls()
                                    if (moved) return@onPreviewKeyEvent true
                                }
                            }
                        }

                        // Alt bardaki aksiyon butonları arasında gezinme ve Enter/OK tıklaması
                        return@onPreviewKeyEvent false
                    }

                    // HUD KAPALIYKEN (Normal İzleme Modu):
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP,
                        KeyEvent.KEYCODE_CHANNEL_UP,
                        KeyEvent.KEYCODE_PAGE_UP -> {
                            if (isLive) {
                                val next = viewModel.zapNextChannel(streamId)
                                if (next != null) showInfoBanner("Sonraki: ${next.name} ⏭")
                                showBottomInfoCard = true
                                registerInteraction()
                                return@onPreviewKeyEvent true
                            }
                            if (currentEpisode != null && keyCode != KeyEvent.KEYCODE_DPAD_UP) {
                                if (viewModel.playNextEpisode()) {
                                    registerInteraction()
                                    return@onPreviewKeyEvent true
                                }
                            }
                            if (isTvDevice) {
                                showControls = true
                                registerInteraction()
                                return@onPreviewKeyEvent true
                            }
                            false
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN,
                        KeyEvent.KEYCODE_CHANNEL_DOWN,
                        KeyEvent.KEYCODE_PAGE_DOWN -> {
                            if (isLive) {
                                showRecentChannelsBar = true
                                showBottomInfoCard = true
                                registerInteraction()
                                return@onPreviewKeyEvent true
                            }
                            if (currentEpisode != null && keyCode != KeyEvent.KEYCODE_DPAD_DOWN) {
                                if (viewModel.playPreviousEpisode()) {
                                    registerInteraction()
                                    return@onPreviewKeyEvent true
                                }
                            }
                            if (isTvDevice) {
                                showControls = true
                                registerInteraction()
                                return@onPreviewKeyEvent true
                            }
                            false
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (isLive) {
                                showOverlayGuide = true
                                showControls = false
                                registerInteraction()
                                return@onPreviewKeyEvent true
                            } else {
                                triggerSeek(false)
                                return@onPreviewKeyEvent true
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (isLive) {
                                val prev = viewModel.zapRecall()
                                if (prev != null) {
                                    showInfoBanner("↩ ${prev.name}")
                                } else {
                                    showRecentChannelsBar = true
                                }
                                showBottomInfoCard = true
                                registerInteraction()
                                return@onPreviewKeyEvent true
                            } else {
                                triggerSeek(true)
                                return@onPreviewKeyEvent true
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (isLive) {
                                // Canlı TV'de orta tuşa basıldığında:
                                // Bilgi kartı açıksa kapatır; temiz ekrandayken hızlı kanal listesini açıp kapatır
                                if (showBottomInfoCard) {
                                    showBottomInfoCard = false
                                } else {
                                    showChannelDrawer = !showChannelDrawer
                                }
                                showControls = false
                                registerInteraction()
                                return@onPreviewKeyEvent true
                            } else {
                                // Basılı tutulan OK bir kez sayılır
                                if (keyEvent.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent true
                                if (isTvDevice && playerManager.player?.playWhenReady == false) {
                                    // Arayüz kapalıyken duraklatılmış film/dizi arayüz açılmadan sürer
                                    playerManager.play()
                                } else {
                                    // Sarma sonrası yüklenirken de duraklatır; ilk açılışta (süre henüz bilinmez) yalnız arayüzü açar
                                    if (isTvDevice && (isPlaying ||
                                            (playerManager.isPlaybackRequested && playerManager.duration.value > 0L))
                                    ) {
                                        playerManager.pause()
                                    }
                                    showControls = true
                                }
                                registerInteraction()
                                return@onPreviewKeyEvent true
                            }
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                            if (isTvDevice && !isLive && isPlaying) showControls = true
                            playerManager.togglePlayPause()
                            registerInteraction()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            playerManager.play()
                            registerInteraction()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            if (isTvDevice && !isLive) showControls = true
                            playerManager.pause()
                            registerInteraction()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_MEDIA_STOP -> {
                            playerManager.stop()
                            registerInteraction()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            triggerSeek(true)
                            registerInteraction()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_MEDIA_REWIND -> {
                            triggerSeek(false)
                            registerInteraction()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_MEDIA_NEXT -> {
                            if (isLive) {
                                val next = viewModel.zapNextChannel(streamId)
                                if (next != null) showInfoBanner("Sonraki: ${next.name} ⏭")
                                showBottomInfoCard = true
                                registerInteraction()
                                return@onPreviewKeyEvent true
                            } else if (currentEpisode != null) {
                                if (viewModel.playNextEpisode()) {
                                    registerInteraction()
                                    return@onPreviewKeyEvent true
                                }
                            }
                            false
                        }
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                        KeyEvent.KEYCODE_LAST_CHANNEL -> {
                            if (isLive) {
                                val prev = viewModel.zapRecall()
                                if (prev != null) showInfoBanner("↩ ${prev.name}")
                                showBottomInfoCard = true
                                registerInteraction()
                                return@onPreviewKeyEvent true
                            } else if (currentEpisode != null) {
                                if (viewModel.playPreviousEpisode()) {
                                    registerInteraction()
                                    return@onPreviewKeyEvent true
                                }
                            }
                            false
                        }
                        KeyEvent.KEYCODE_INFO -> {
                            if (isLive) showBottomInfoCard = !showBottomInfoCard else showControls = true
                            registerInteraction()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_MENU -> {
                            if (isLive) {
                                showChannelDrawer = !showChannelDrawer
                            } else {
                                showSettingsPanel = !showSettingsPanel
                            }
                            registerInteraction()
                            return@onPreviewKeyEvent true
                        }
                        else -> false
                    }
                }
                .pointerInput(isControlsLocked, showControls, showBottomInfoCard, showOverlayGuide, showRecentChannelsBar, showChannelDrawer) {
                    detectTapGestures(
                        onTap = {
                            if (isControlsLocked) {
                                showLockBanner = true
                                showControls = true
                                registerInteraction()
                            } else {
                                if (showOverlayGuide) {
                                    showOverlayGuide = false
                                } else if (showRecentChannelsBar) {
                                    showRecentChannelsBar = false
                                } else if (showChannelDrawer) {
                                    showChannelDrawer = false
                                } else if (showControls || showBottomInfoCard) {
                                    // Arayüz açıkken boş alana dokunursa arayüzü tamamen gizle
                                    showControls = false
                                    showBottomInfoCard = false
                                } else {
                                    // Arayüz kapalıyken dokunursa arayüzü aç ve 7-8 saniye sayacını başlat
                                    showControls = true
                                    if (isLive) {
                                        showBottomInfoCard = true
                                    }
                                    registerInteraction()
                                }
                            }
                        },
                    onDoubleTap = { offset ->
                        registerInteraction()
                        if (isControlsLocked) {
                            viewModel.playerControlsLocked.value = false
                            showLockBanner = false
                            showInfoBanner("Ekran kilidi açıldı")
                        } else {
                            if (!isLive) {
                                if (offset.x < size.width * 0.38f) {
                                    // Sol tarafa çift tık: Geri sar
                                    triggerSeek(false)
                                } else if (offset.x > size.width * 0.62f) {
                                    // Sağ tarafa çift tık: İleri sar
                                    triggerSeek(true)
                                } else {
                                    // Ortaya çift tık: En-Boy Oranı değiştir
                                    val newMode = playerManager.cycleAspectRatio()
                                    showInfoBanner(
                                        when (newMode) {
                                            AspectRatioMode.FIT -> "En-Boy: Orijinal"
                                            AspectRatioMode.FILL -> "En-Boy: Doldur"
                                            AspectRatioMode.ZOOM -> "En-Boy: Yakınlaştır"
                                            AspectRatioMode.RATIO_16_9 -> "En-Boy: 16:9"
                                            AspectRatioMode.RATIO_4_3 -> "En-Boy: 4:3"
                                        }
                                    )
                                }
                            } else {
                                // Canlı TV'de en-boy oranı döngüsü
                                val newMode = playerManager.cycleAspectRatio()
                                showInfoBanner(
                                    when (newMode) {
                                        AspectRatioMode.FIT -> "En-Boy: Orijinal"
                                        AspectRatioMode.FILL -> "En-Boy: Doldur"
                                        AspectRatioMode.ZOOM -> "En-Boy: Yakınlaştır"
                                        AspectRatioMode.RATIO_16_9 -> "En-Boy: 16:9"
                                        AspectRatioMode.RATIO_4_3 -> "En-Boy: 4:3"
                                    }
                                )
                            }
                        }
                    }
                )
            }
            .pointerInput(isDragBlocked) {
                if (!isDragBlocked) {
                    var totalDrag = androidx.compose.ui.geometry.Offset.Zero
                    detectDragGestures(
                        onDragStart = { offset ->
                            totalDrag = androidx.compose.ui.geometry.Offset.Zero
                            registerInteraction()
                            dragStartOffset = offset
                            dragDirection = null
                            gestureScrubActive = false
                            gestureDragInitialPos = if (optimisticSeekPosition != null) optimisticSeekPosition!! else playerManager.currentPosition.value
                        },
                        onDragEnd = {
                            registerInteraction()
                            if (gestureScrubActive && !isLive && duration > 0) {
                                val target = gestureScrubTargetMs
                                optimisticSeekPosition = target
                                playerManager.seekTo(target)
                            }
                            gestureScrubActive = false
                            dragStartOffset = null
                            dragDirection = null
                        },
                        onDragCancel = {
                            registerInteraction()
                            gestureScrubActive = false
                            dragStartOffset = null
                            dragDirection = null
                        },
                        onDrag = { change, dragAmount ->
                            registerInteraction()
                            change.consume()
                            val start = dragStartOffset ?: return@detectDragGestures

                            if (dragDirection == null) {
                                // Yavaş kaydırmada tek olayın yolu birkaç pikseldir; yön toplam yoldan anlaşılır
                                totalDrag += dragAmount
                                val dx = kotlin.math.abs(totalDrag.x)
                                val dy = kotlin.math.abs(totalDrag.y)
                                if (dx > 10f || dy > 10f) {
                                    dragDirection = if (dx > dy && !isLive && duration > 0) {
                                        "horizontal"
                                    } else {
                                        "vertical_center"
                                    }
                                }
                            }

                            when (dragDirection) {
                                "horizontal" -> {
                                    if (!isLive && duration > 0 && seekDirection == null) {
                                        gestureScrubActive = true
                                        val totalDragX = change.position.x - start.x
                                        val timeDeltaMs = (totalDragX * 120L).toLong()
                                        val target = (gestureDragInitialPos + timeDeltaMs).coerceIn(0L, duration)
                                        gestureScrubTargetMs = target
                                        gestureScrubDiffMs = target - gestureDragInitialPos
                                    }
                                }
                                "vertical_center" -> {
                                    // Canlı yayında dikey kaydırma kanal değiştirmez; sağdaki yukarı/aşağı düğmeleri kullanılır
                                }
                            }
                        }
                    )
                }
            }
    ) {
        if (!isDualViewActive || isInPipMode) {
            // Media3 ExoPlayer Video Render View (İzole Edilmiş Yüzey - HUD/Zaman recomposition'larından asla etkilenmez)
            VideoPlayerSurface(
                playerManager = playerManager,
                isLive = isLive,
                aspectRatio = aspectRatio,
                subtitleColor = subtitleColor,
                subtitleSize = subtitleSize,
                subtitleDelayMs = subtitleDelayMs,
                isInPipMode = isInPipMode,
                onPlayerViewCreated = { playerViewRef = it },
                onPlayerViewReleased = { playerViewRef = null },
                modifier = Modifier.fillMaxSize()
            )

            // Buffering Indicator
            if (isBuffering) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = JawColors.Accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(56.dp)
                    )
                }
            }
        } else {
            DualViewSplitScreen(
                playerManager = playerManager,
                isPortrait = isPortrait,
                primaryTitle = title,
                secondaryTitle = secondaryChannelTitle,
                isPrimaryAudioActive = isPrimaryAudioActive,
                isScreensSwapped = isScreensSwapped,
                isPrimaryBuffering = isBuffering,
                isSecondaryBuffering = secondaryIsBuffering,
                aspectRatio = aspectRatio,
                onSwap = { playerManager.swapDualViewScreens() },
                onClose = { playerManager.closeDualView() },
                onChangeSecondary = { showDualViewPicker = true }
            )
        }

        // Yeniden Bağlanma Bildirimi (Tam ekranı karartmadan, zarif hap bildirim)
        if (reconnectStatus != null && !isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (isPortrait) 72.dp else 48.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    shape = JawShapes.Pill,
                    color = Color.Black.copy(alpha = 0.8f),
                    border = BorderStroke(1.dp, JawColors.Border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = JawColors.Accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = reconnectStatus!!,
                            color = Color.White,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Hata Bildirimi Overlay (Yalnızca tüm otomatik denemeler tükendiğinde ve PiP dışında)
        if (hasPlaybackError && !isInPipMode) {
            errorMessage?.let { error ->
                PlayerErrorOverlay(
                    error = error,
                    onRetry = { playerManager.retryCurrent() },
                    onRetryFallback = { playerManager.retryNextFallback() },
                    onBack = onBack
                )
            }
        }

        // EKRAN KİLİDİ BİLGİLENDİRME BİLDİRİMİ
        AnimatedVisibility(
            visible = showLockBanner,
            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { -it }),
            exit = fadeOut(tween(250)) + slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .displayCutoutPadding()
                .padding(top = 16.dp, start = 20.dp, end = 20.dp)
        ) {
            Surface(
                shape = JawShapes.Small,
                color = JawColors.OverlayPanel,
                border = BorderStroke(0.75.dp, JawColors.Border)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = JawColors.Accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Ekran kilidi aktif — Kilidi açmak için ekrana çift dokun veya kumandadan OK tuşuna 2 kez bas.",
                        color = JawColors.TextPrimary,
                        fontSize = JawText.Secondary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Tam Ekran Yatay Kaydırma (Minimal Tabular Scrub Göstergesi)
        AnimatedVisibility(
            visible = gestureScrubActive,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.94f),
            exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.94f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = JawShapes.Small,
                color = JawColors.OverlayPanel,
                border = BorderStroke(0.75.dp, JawColors.Border)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = formatDuration(gestureScrubTargetMs),
                            color = Color.White,
                            fontSize = JawText.SectionTitle,
                            fontWeight = FontWeight.Bold,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                        val sign = if (gestureScrubDiffMs >= 0) "+" else "-"
                        val diffAbs = kotlin.math.abs(gestureScrubDiffMs)
                        Text(
                            text = "[$sign${formatDuration(diffAbs)}]",
                            color = JawColors.TextMuted,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.Medium,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                    }
                    if (duration > 0) {
                        Box(
                            modifier = Modifier
                                .width(140.dp)
                                .height(3.dp)
                                .clip(JawShapes.Pill)
                                .background(Color.White.copy(alpha = 0.16f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth((gestureScrubTargetMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .background(JawColors.Accent)
                            )
                        }
                    }
                }
            }
        }

        // Kaldığın Yerden Devam Ediliyor Bildirimi (Sade hapı)
        AnimatedVisibility(
            visible = resumeNotification != null,
            enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { -it },
            exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .displayCutoutPadding()
                .padding(top = 16.dp)
        ) {
            resumeNotification?.let { msg ->
                Surface(
                    shape = JawShapes.Pill,
                    color = JawColors.OverlayPanel,
                    border = BorderStroke(0.75.dp, JawColors.Border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = JawColors.Accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = msg,
                            color = JawColors.TextPrimary,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // CONTROLS OVERLAY (Yayın Üst Çubuğu, Mobil Merkez Dokunma, Tam Genişlik Alt Yayın Paneli)
        AnimatedVisibility(
            visible = showControls && (isLive || !hasPlaybackError) && !isInPipMode && !showSettingsPanel && !showMoreSheet && !showEpisodesDrawer && !showDualViewPicker,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180))
        ) {
            if (isControlsLocked) {
                // Dokunma kilidi aktifken ekrana dokunulduğunda yalnızca köşede sade kilidi aç düğmesi görünür
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .displayCutoutPadding()
                        .padding(16.dp)
                ) {
                    var isUnlockFocused by remember { mutableStateOf(false) }
                    Surface(
                        shape = CircleShape,
                        color = if (isUnlockFocused) JawColors.Accent else JawColors.OverlayPanel,
                        border = BorderStroke(0.75.dp, if (isUnlockFocused) Color.White else JawColors.Border),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(46.dp)
                            .dpadFocusable(
                                shape = CircleShape,
                                drawFocusBorder = false,
                                onClick = { viewModel.playerControlsLocked.value = false },
                                onFocusStateChange = { isUnlockFocused = it }
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Dokunma kilidini aç",
                                tint = if (isUnlockFocused) JawColors.OnAccent else JawColors.Accent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    // Arayüzün boş alanına dokunulduğunda tüm arayüzü gizle
                                    showControls = false
                                    showBottomInfoCard = false
                                }
                            )
                        }
                ) {
                    // TOP BAR: Minimal üst gradyan solması (Color.Black 0.68 -> Transparent), kutusuz düzeni
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.68f),
                                        Color.Black.copy(alpha = 0.28f),
                                        Color.Transparent
                                    )
                                )
                            )
                    ) {
                        val titleBlock: @Composable (Modifier) -> Unit = { titleModifier ->
                            // Orta: Sade kalın başlık + dizi alt başlığı (kutusuz, rozetsiz)
                            Column(
                                modifier = titleModifier,
                                horizontalAlignment = Alignment.Start
                            ) {
                                if (!isLive) {
                                    val activeEpisode = currentEpisode?.first
                                    val qualityText = streamDiagnostics.resolutionBadge.trim()
                                    if (activeEpisode != null) {
                                        val seriesName = currentSeriesInfo?.info?.name ?: title
                                        val epSubtitle = buildString {
                                            append("S${activeEpisode.season} · B${activeEpisode.episodeNum}")
                                            if (activeEpisode.title.isNotBlank()) {
                                                append(" · ${activeEpisode.title}")
                                            }
                                            if (qualityText.isNotBlank()) {
                                                append(" · $qualityText")
                                            }
                                        }
                                        Text(
                                            text = seriesName,
                                            color = Color.White,
                                            fontSize = if (isPortrait) JawText.BodyProminent else JawText.SectionTitle,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = epSubtitle,
                                            color = Color.White.copy(alpha = 0.72f),
                                            fontSize = if (isPortrait) JawText.Caption else JawText.Secondary,
                                            fontWeight = FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    } else {
                                        if (isCatchup) {
                                            Box(
                                                modifier = Modifier
                                                    .padding(bottom = 4.dp)
                                                    .clip(JawShapes.Small)
                                                    .background(JawColors.Accent)
                                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "Geri izleme",
                                                    color = JawColors.OnAccent,
                                                    fontSize = JawText.Caption,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Text(
                                            text = title,
                                            color = Color.White,
                                            fontSize = if (isPortrait) JawText.BodyProminent else JawText.SectionTitle,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (qualityText.isNotBlank()) {
                                            Text(
                                                text = qualityText,
                                                color = Color.White.copy(alpha = 0.65f),
                                                fontSize = JawText.Caption,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        val backToLiveButton: @Composable () -> Unit = {
                            if (isCatchup) {
                                var isBackToLiveFocused by remember { mutableStateOf(false) }
                                Surface(
                                    shape = JawShapes.Pill,
                                    color = if (isBackToLiveFocused) JawColors.Accent else Color.White.copy(alpha = 0.12f),
                                    modifier = Modifier
                                        .height(if (isPortrait) 34.dp else 38.dp)
                                        .dpadFocusable(
                                            shape = JawShapes.Pill,
                                            drawFocusBorder = false,
                                            onClick = { viewModel.returnToLiveFromCatchup() },
                                            onFocusStateChange = { focused ->
                                                isBackToLiveFocused = focused
                                                if (focused) registerInteraction()
                                            }
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(JawColors.Live)
                                        )
                                        Text(
                                            text = "Canlıya dön",
                                            color = if (isBackToLiveFocused) JawColors.OnAccent else Color.White,
                                            fontSize = JawText.Caption,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .displayCutoutPadding()
                                .padding(
                                    start = if (isPortrait) 10.dp else 22.dp,
                                    end = if (isPortrait) 10.dp else 22.dp,
                                    top = if (isPortrait) 18.dp else 14.dp,
                                    bottom = if (isPortrait) 18.dp else 28.dp
                                )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                // Sol: Çerçevesiz sade geri düğmesi
                                TiviTopCircleButton(
                                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Geri",
                                    size = if (isPortrait) 38.dp else 42.dp,
                                    onClick = {
                                        if (!isLive) {
                                            val pos = playerManager.currentPosition.value
                                            if (pos > 0) {
                                                viewModel.saveWatchProgress(streamId, pos, playerManager.duration.value)
                                            }
                                            playerManager.release()
                                        } else {
                                            val curChan = allLiveStreams.firstOrNull { it.streamId == streamId } ?: lastPlayedLiveChannel
                                            if (curChan != null) {
                                                viewModel.activePreviewChannel.value = curChan
                                            }
                                        }
                                        onBack()
                                    }
                                )

                                if (!isPhonePortrait) {
                                    titleBlock(
                                        Modifier
                                            .weight(1f)
                                            .padding(horizontal = if (isPortrait) 10.dp else 14.dp)
                                    )
                                }

                                // Sağ Üst: Canlı saat (HH:mm) + kompakt çerçevesiz yuvarlak yardımcı düğmeler (Uyku, Küçük pencere, Döndür, Kilit, Ayarlar)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(if (isPortrait) 4.dp else 6.dp)
                                ) {
                                    if (!isPhonePortrait) backToLiveButton()

                                    if (currentTimeText.isNotBlank() && !isPhonePortrait) {
                                        Text(
                                            text = currentTimeText,
                                            color = Color.White.copy(alpha = 0.92f),
                                            fontSize = if (isPortrait) JawText.Secondary else JawText.BodyProminent,
                                            fontWeight = FontWeight.SemiBold,
                                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                                            modifier = Modifier.padding(end = if (isPortrait) 4.dp else 8.dp)
                                        )
                                    }

                                    // TV'ye yansıt (yalnız telefon/tablet ve Cast kullanılabilirse)
                                    if (!isTvDevice && isCastAvailable) {
                                        CastRouteButton()
                                    }

                                    if (sleepTimerSeconds != null) {
                                        var isTimerFocused by remember { mutableStateOf(false) }
                                        Surface(
                                            shape = JawShapes.Pill,
                                            color = if (isTimerFocused) JawColors.Accent else Color.White.copy(alpha = 0.12f),
                                            modifier = Modifier
                                                .height(if (isPortrait) 34.dp else 38.dp)
                                                .dpadFocusable(
                                                    shape = JawShapes.Pill,
                                                    drawFocusBorder = false,
                                                    onClick = { showSleepTimerDialog = true },
                                                    onFocusStateChange = { focused ->
                                                        isTimerFocused = focused
                                                        if (focused) registerInteraction()
                                                    }
                                                )
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Bedtime,
                                                    contentDescription = "Uyku zamanlayıcısı",
                                                    tint = if (isTimerFocused) JawColors.OnAccent else JawColors.Accent,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "${(sleepTimerSeconds!! + 59) / 60} dk",
                                                    color = if (isTimerFocused) JawColors.OnAccent else Color.White,
                                                    fontSize = JawText.Caption,
                                                    fontWeight = FontWeight.Bold,
                                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                )
                                            }
                                        }
                                    } else {
                                        TiviTopCircleButton(
                                            icon = Icons.Default.Bedtime,
                                            contentDescription = "Uyku zamanlayıcısı",
                                            size = if (isPortrait) 36.dp else 40.dp,
                                            onClick = { showSleepTimerDialog = true }
                                        )
                                    }

                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null && !isTvDevice) {
                                        TiviTopCircleButton(
                                            icon = Icons.Default.PictureInPictureAlt,
                                            contentDescription = "Küçük pencere",
                                            size = if (isPortrait) 36.dp else 40.dp,
                                            onClick = {
                                                try {
                                                    val rational = MainActivity.calculatePipAspectRatio(playerManager.player)
                                                    val builder = PictureInPictureParams.Builder()
                                                        .setAspectRatio(rational)
                                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                                        playerViewRef?.let { view ->
                                                            val rect = android.graphics.Rect()
                                                            view.getGlobalVisibleRect(rect)
                                                            if (!rect.isEmpty) {
                                                                builder.setSourceRectHint(rect)
                                                            }
                                                        }
                                                    }
                                                    val action = MainActivity.createPipPlayPauseAction(activity, showsPause)
                                                    if (action != null) {
                                                        builder.setActions(listOf(action))
                                                    }
                                                    activity.enterPictureInPictureMode(builder.build())
                                                } catch (_: Throwable) {
                                                    // Desteklemeyen cihazlarda yok say
                                                }
                                            }
                                        )
                                    }

                                    // Telefon modunda tek dokunuşla "Döndür" (yatay <-> dikey)
                                    // Android 16, geniş ekranda (katlanır, tablet) yön isteğini yok sayar; düğme orada gösterilmez
                                    val ignoresOrientation = Build.VERSION.SDK_INT >= 36 && configuration.smallestScreenWidthDp >= 600
                                    if (deviceMode == DeviceMode.PHONE && orientationManager != null && !ignoresOrientation) {
                                        TiviTopCircleButton(
                                            icon = Icons.Default.ScreenRotation,
                                            contentDescription = "Döndür",
                                            size = if (isPortrait) 36.dp else 40.dp,
                                            onClick = {
                                                orientationManager.rotatePhonePlayer(
                                                    viewModel.currentScreen.value,
                                                    deviceMode
                                                )
                                                registerInteraction()
                                            }
                                        )
                                    }

                                    TiviTopCircleButton(
                                        icon = if (isControlsLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                        contentDescription = "Ekran kilidi",
                                        isActive = isControlsLocked,
                                        size = if (isPortrait) 36.dp else 40.dp,
                                        onClick = {
                                            val lockNow = !viewModel.playerControlsLocked.value
                                            viewModel.playerControlsLocked.value = lockNow
                                            if (!lockNow) {
                                                showLockBanner = false
                                                showInfoBanner("Ekran kilidi açıldı")
                                            } else {
                                                showLockBanner = true
                                            }
                                        },
                                        modifier = Modifier.focusRequester(lockButtonFocusRequester)
                                    )

                                    TiviTopCircleButton(
                                        icon = Icons.Default.Settings,
                                        contentDescription = "Ayarlar",
                                        size = if (isPortrait) 36.dp else 40.dp,
                                        onClick = {
                                            settingsInitialTab = SettingsTab.AUDIO
                                            showSettingsPanel = true
                                        }
                                    )
                                }
                            }
                            if (isPhonePortrait && !isLive) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 10.dp, top = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    titleBlock(Modifier.weight(1f))
                                    backToLiveButton()
                                }
                            }
                        }
                    }

                    // MERKEZ DOKUNMATİK KONTROLLER: Yalnızca mobil/tablet (!isTvDevice) ve film/dizi (!isLive) için.
                    // TV'de video ortası %100 açık kalır; tüm ulaşım düğmeleri alt yayın şeridindedir.
                    if (!isTvDevice && !isLive) {
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(if (isPortrait) 24.dp else 36.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.44f),
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .size(if (isPortrait) 48.dp else 54.dp)
                                    .clip(CircleShape)
                                    .clickable { triggerSeek(false) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Replay10,
                                        contentDescription = "10 sn geri",
                                        tint = Color.White,
                                        modifier = Modifier.size(if (isPortrait) 24.dp else 28.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.54f),
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.18f)),
                                modifier = Modifier
                                    .size(if (isPortrait) 60.dp else 68.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        playerManager.togglePlayPause()
                                        registerInteraction()
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (showsPause) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (showsPause) "Duraklat" else "Oynat",
                                        tint = Color.White,
                                        modifier = Modifier.size(if (isPortrait) 32.dp else 38.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.44f),
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .size(if (isPortrait) 48.dp else 54.dp)
                                    .clip(CircleShape)
                                    .clickable { triggerSeek(true) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Forward10,
                                        contentDescription = "10 sn ileri",
                                        tint = Color.White,
                                        modifier = Modifier.size(if (isPortrait) 24.dp else 28.dp)
                                    )
                                }
                            }
                        }
                    }

                    // SAĞ KENAR KANAL DÜĞMELERİ: Yalnızca mobil/tablet canlı yayın. Yukarı = sonraki, aşağı = önceki kanal.
                    if (!isTvDevice && isLive) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .displayCutoutPadding()
                                .padding(end = if (isPortrait) 12.dp else 24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            listOf(true, false).forEach { isUp ->
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.44f),
                                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
                                    modifier = Modifier
                                        .size(if (isPortrait) 48.dp else 54.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            registerInteraction()
                                            if (isUp) {
                                                val next = viewModel.zapNextChannel(streamId)
                                                if (next != null) showInfoBanner("Sonraki: ${next.name} ⏭")
                                            } else {
                                                val prev = viewModel.zapPreviousChannel(streamId)
                                                if (prev != null) showInfoBanner("⏮ ${prev.name}")
                                            }
                                            showBottomInfoCard = true
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isUp) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                            contentDescription = if (isUp) "Sonraki kanal" else "Önceki kanal",
                                            tint = Color.White,
                                            modifier = Modifier.size(if (isPortrait) 28.dp else 32.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // BOTTOM CONTROLS & OSD BAR
                    if (!isControlsLocked) {
                        if (isLive) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .displayCutoutPadding()
                                    .padding(
                                        horizontal = if (isPortrait) 8.dp else 20.dp,
                                        vertical = if (isPortrait) 6.dp else 14.dp
                                    )
                            ) {
                                val currentChannel = allLiveStreams.find { it.streamId == streamId }
                                    ?: LiveStream(streamId = streamId, name = title, categoryId = categoryId)
                                val (currentProgram, nextPrograms) = remember(epgList, epgNowSec) {
                                    LiveProgramNow.split(epgList, epgNowSec)
                                }

                                // BİRLEŞİK ALT BİLGİ PANELİ & AKSİYON DOCK'U
                                TiviBottomInfoCard(
                                    visible = (showControls || showBottomInfoCard) && !showOverlayGuide,
                                    channel = currentChannel,
                                    epg = currentProgram,
                                    isFavorite = isFavorite,
                                    diagnosticsFlow = playerManager.streamDiagnostics,
                                    onToggleFavorite = { viewModel.toggleFavoriteLive(streamId.toString()) },
                                    upcomingEpg = nextPrograms.take(3),
                                    onDismiss = {
                                        showControls = false
                                        showBottomInfoCard = false
                                    },
                                    actions = if (showControls && !showOverlayGuide) {
                                        {
                                            LivePlayerActionBar(
                                                modifier = if (isPortrait) Modifier.fillMaxWidth() else Modifier.wrapContentWidth(),
                                                onOpenGuide = {
                                                    showOverlayGuide = true
                                                    showControls = false
                                                },
                                                isGuideActive = showOverlayGuide,
                                                onToggleRecentChannels = {
                                                    showRecentChannelsBar = !showRecentChannelsBar
                                                },
                                                isRecentActive = showRecentChannelsBar,
                                                hasPreviousChannel = lastPlayedLiveChannel != null && lastPlayedLiveChannel?.streamId != streamId,
                                                previousChannelName = lastPlayedLiveChannel?.name,
                                                onZapRecall = {
                                                    val prev = viewModel.zapRecall()
                                                    if (prev != null) showInfoBanner("Önceki: ${prev.name}")
                                                },
                                                onOpenAudioSubtitles = {
                                                    settingsInitialTab = SettingsTab.AUDIO
                                                    showSettingsPanel = true
                                                },
                                                onOpenMore = {
                                                    showMoreSheet = true
                                                },
                                                firstButtonFocusRequester = firstButtonFocusRequester
                                            )
                                        }
                                    } else null
                                )
                            }
                        } else {
                            // ====================================================================
                            // FİLM / DİZİ: TIVIMATE TAM GENİŞLİK YAYIN ALT ÇUBUĞU (Yüzen kart yok)
                            // ====================================================================
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                            ) {
                                if (duration > 0) {
                                    VodScrubPreviewPopup(
                                        visible = isScrubbing,
                                        scrubPosition = scrubPosition,
                                        duration = duration,
                                        optimisticSeekPosition = optimisticSeekPosition,
                                        playerManager = playerManager
                                    )
                                }

                                if (!isTvDevice) {
                                    // MOBİL: canlı yayındaki gibi sade alt şerit — opak panel yok, etiketsiz küçük ikonlar.
                                    // Oynat/duraklat ve ±10 sn ekranın ortasında olduğundan burada tekrarlanmaz.
                                    val hasSubtitlesActiveMobile = subtitleTracks.any { it.isSelected }
                                    val hasEpisodesMobile = currentEpisode != null && currentSeriesInfo != null && !currentSeriesInfo?.episodes.isNullOrEmpty()
                                    val mobileIconSize = if (isPortrait) 34.dp else 38.dp
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(
                                                        Color.Transparent,
                                                        Color.Black.copy(alpha = 0.45f),
                                                        Color.Black.copy(alpha = 0.70f)
                                                    )
                                                )
                                            )
                                            .pointerInput(Unit) {
                                                detectTapGestures { /* Alt şerit içindeki dokunmaları yut */ }
                                            }
                                            .displayCutoutPadding()
                                            .padding(
                                                start = if (isPortrait) 10.dp else 22.dp,
                                                end = if (isPortrait) 10.dp else 22.dp,
                                                top = if (isPortrait) 14.dp else 22.dp,
                                                bottom = if (isPortrait) 4.dp else 8.dp
                                            ),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        if (duration > 0) {
                                            VodSeekBarSection(
                                                playerManager = playerManager,
                                                duration = duration,
                                                isScrubbing = isScrubbing,
                                                scrubPosition = scrubPosition,
                                                onScrubbingChange = { isScrubbing = it },
                                                onScrubPositionChange = { scrubPosition = it },
                                                optimisticSeekPosition = optimisticSeekPosition,
                                                onOptimisticSeekPositionChange = { optimisticSeekPosition = it },
                                                gestureScrubActive = gestureScrubActive,
                                                gestureScrubTargetMs = gestureScrubTargetMs,
                                                isSliderFocused = isSliderFocused,
                                                onSliderFocusChange = { isSliderFocused = it },
                                                sliderFocusRequester = sliderFocusRequester,
                                                firstButtonFocusRequester = firstButtonFocusRequester,
                                                triggerSeek = triggerSeek,
                                                registerInteraction = registerInteraction
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (previousEpisode != null) {
                                                    TiviTopCircleButton(
                                                        icon = Icons.Default.SkipPrevious,
                                                        contentDescription = "Önceki bölüm",
                                                        size = mobileIconSize,
                                                        onClick = { viewModel.playPreviousEpisode() }
                                                    )
                                                }
                                                if (nextEpisode != null) {
                                                    TiviTopCircleButton(
                                                        icon = Icons.Default.SkipNext,
                                                        contentDescription = "Sonraki bölüm",
                                                        size = mobileIconSize,
                                                        onClick = { viewModel.playNextEpisode() }
                                                    )
                                                }
                                                if (hasEpisodesMobile) {
                                                    TiviTopCircleButton(
                                                        icon = Icons.AutoMirrored.Filled.List,
                                                        contentDescription = "Bölümler",
                                                        isActive = showEpisodesDrawer,
                                                        size = mobileIconSize,
                                                        onClick = { showEpisodesDrawer = true }
                                                    )
                                                }
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TiviTopCircleButton(
                                                    icon = Icons.Default.Subtitles,
                                                    contentDescription = "Ses ve altyazı",
                                                    isActive = hasSubtitlesActiveMobile,
                                                    size = mobileIconSize,
                                                    onClick = {
                                                        settingsInitialTab = SettingsTab.AUDIO
                                                        showSettingsPanel = true
                                                    }
                                                )
                                                TiviTopCircleButton(
                                                    icon = Icons.Default.Speed,
                                                    contentDescription = "Hız",
                                                    isActive = playbackSpeed != 1.0f,
                                                    size = mobileIconSize,
                                                    onClick = {
                                                        settingsInitialTab = SettingsTab.SPEED
                                                        showSettingsPanel = true
                                                    }
                                                )
                                                TiviTopCircleButton(
                                                    icon = Icons.Default.AspectRatio,
                                                    contentDescription = "Görüntü oranı",
                                                    size = mobileIconSize,
                                                    onClick = {
                                                        settingsInitialTab = SettingsTab.ASPECT_RATIO
                                                        showSettingsPanel = true
                                                    }
                                                )
                                            }
                                        }
                                    }
                                } else {
                                // Alt çubuk üstünde yumuşak dikey karartma geçişi
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (isPortrait) 20.dp else 32.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(
                                                    Color.Transparent,
                                                    JawColors.OverlayPanel.copy(alpha = 0.72f)
                                                )
                                            )
                                        )
                                )

                                // Tam genişlik yarı saydam koyu yayın alt paneli + 0.5dp üst ince çizgi
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(JawColors.OverlayPanel)
                                        .pointerInput(Unit) {
                                            detectTapGestures { /* Alt panel içindeki dokunmaları yut */ }
                                        }
                                ) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = JawColors.Hairline
                                    )

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .displayCutoutPadding()
                                            .padding(
                                                horizontal = if (isPortrait) 14.dp else 28.dp,
                                                vertical = if (isPortrait) 10.dp else 14.dp
                                            ),
                                        verticalArrangement = Arrangement.spacedBy(if (isPortrait) 10.dp else 14.dp)
                                    ) {
                                        // 1. TAM GENİŞLİK ZAMAN ÇİZELGESİ (4 Hz recomposition burada izole)
                                        if (duration > 0) {
                                            VodSeekBarSection(
                                                playerManager = playerManager,
                                                duration = duration,
                                                isScrubbing = isScrubbing,
                                                scrubPosition = scrubPosition,
                                                onScrubbingChange = { isScrubbing = it },
                                                onScrubPositionChange = { scrubPosition = it },
                                                optimisticSeekPosition = optimisticSeekPosition,
                                                onOptimisticSeekPositionChange = { optimisticSeekPosition = it },
                                                gestureScrubActive = gestureScrubActive,
                                                gestureScrubTargetMs = gestureScrubTargetMs,
                                                isSliderFocused = isSliderFocused,
                                                onSliderFocusChange = { isSliderFocused = it },
                                                sliderFocusRequester = sliderFocusRequester,
                                                firstButtonFocusRequester = firstButtonFocusRequester,
                                                triggerSeek = triggerSeek,
                                                registerInteraction = registerInteraction
                                            )
                                        }

                                        // 2. TIVIMATE YATAY YUVARLAK İKON + ETİKET ŞERİDİ
                                        val hasSubtitlesActive = subtitleTracks.any { it.isSelected }
                                        val speedLabel = if (playbackSpeed != 1.0f) "${playbackSpeed}x" else "Hız"
                                        val hasEpisodes = currentEpisode != null && currentSeriesInfo != null && !currentSeriesInfo?.episodes.isNullOrEmpty()

                                        Box(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(if (isPortrait) 12.dp else 18.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (previousEpisode != null) {
                                                    TiviVodCircleAction(
                                                        icon = Icons.Default.SkipPrevious,
                                                        label = "Önceki",
                                                        isCompact = isPortrait,
                                                        onClick = { viewModel.playPreviousEpisode() },
                                                        modifier = Modifier.focusProperties {
                                                            if (duration > 0) up = sliderFocusRequester
                                                        }
                                                    )
                                                }

                                                TiviVodCircleAction(
                                                    icon = Icons.Default.Replay10,
                                                    label = "-10 sn",
                                                    isCompact = isPortrait,
                                                    onClick = { triggerSeek(false) },
                                                    modifier = Modifier.focusProperties {
                                                        if (duration > 0) up = sliderFocusRequester
                                                    }
                                                )

                                                TiviVodCircleAction(
                                                    icon = if (showsPause) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                    label = if (showsPause) "Duraklat" else "Oynat",
                                                    isPrimary = true,
                                                    isCompact = isPortrait,
                                                    onClick = {
                                                        playerManager.togglePlayPause()
                                                        registerInteraction()
                                                    },
                                                    modifier = Modifier
                                                        .focusRequester(firstButtonFocusRequester)
                                                        .focusProperties {
                                                            if (duration > 0) up = sliderFocusRequester
                                                        }
                                                )

                                                TiviVodCircleAction(
                                                    icon = Icons.Default.Forward10,
                                                    label = "+10 sn",
                                                    isCompact = isPortrait,
                                                    onClick = { triggerSeek(true) },
                                                    modifier = Modifier.focusProperties {
                                                        if (duration > 0) up = sliderFocusRequester
                                                    }
                                                )

                                                if (nextEpisode != null) {
                                                    TiviVodCircleAction(
                                                        icon = Icons.Default.SkipNext,
                                                        label = "Sonraki",
                                                        isCompact = isPortrait,
                                                        onClick = { viewModel.playNextEpisode() },
                                                        modifier = Modifier.focusProperties {
                                                            if (duration > 0) up = sliderFocusRequester
                                                        }
                                                    )
                                                }

                                                if (hasEpisodes) {
                                                    TiviVodCircleAction(
                                                        icon = Icons.AutoMirrored.Filled.List,
                                                        label = "Bölümler",
                                                        isActive = showEpisodesDrawer,
                                                        isCompact = isPortrait,
                                                        onClick = { showEpisodesDrawer = true },
                                                        modifier = Modifier.focusProperties {
                                                            if (duration > 0) up = sliderFocusRequester
                                                        }
                                                    )
                                                }

                                                TiviVodCircleAction(
                                                    icon = Icons.Default.Audiotrack,
                                                    label = "Ses",
                                                    isCompact = isPortrait,
                                                    onClick = {
                                                        settingsInitialTab = SettingsTab.AUDIO
                                                        showSettingsPanel = true
                                                    },
                                                    modifier = Modifier.focusProperties {
                                                        if (duration > 0) up = sliderFocusRequester
                                                    }
                                                )

                                                TiviVodCircleAction(
                                                    icon = Icons.Default.Subtitles,
                                                    label = "Altyazı",
                                                    isActive = hasSubtitlesActive,
                                                    isCompact = isPortrait,
                                                    onClick = {
                                                        settingsInitialTab = SettingsTab.SUBTITLE
                                                        showSettingsPanel = true
                                                    },
                                                    modifier = Modifier.focusProperties {
                                                        if (duration > 0) up = sliderFocusRequester
                                                    }
                                                )

                                                TiviVodCircleAction(
                                                    icon = Icons.Default.Speed,
                                                    label = speedLabel,
                                                    isActive = playbackSpeed != 1.0f,
                                                    isCompact = isPortrait,
                                                    onClick = {
                                                        settingsInitialTab = SettingsTab.SPEED
                                                        showSettingsPanel = true
                                                    },
                                                    modifier = Modifier.focusProperties {
                                                        if (duration > 0) up = sliderFocusRequester
                                                    }
                                                )

                                                TiviVodCircleAction(
                                                    icon = Icons.Default.AspectRatio,
                                                    label = "Oran",
                                                    isCompact = isPortrait,
                                                    onClick = {
                                                        settingsInitialTab = SettingsTab.ASPECT_RATIO
                                                        showSettingsPanel = true
                                                    },
                                                    modifier = Modifier.focusProperties {
                                                        if (duration > 0) up = sliderFocusRequester
                                                    }
                                                )

                                                TiviVodCircleAction(
                                                    icon = Icons.Default.Tune,
                                                    label = "Ayarlar",
                                                    isCompact = isPortrait,
                                                    onClick = {
                                                        settingsInitialTab = SettingsTab.AUDIO
                                                        showSettingsPanel = true
                                                    },
                                                    modifier = Modifier.focusProperties {
                                                        if (duration > 0) up = sliderFocusRequester
                                                    }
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

        // EN ÜST KATMAN: SARMA GÖSTERGESİ (SeekIndicator - Sol 1/3 ve Sağ 1/3, dokunmaları yutmaz)
        AnimatedVisibility(
            visible = seekDirection != null,
            enter = fadeIn(tween(100)) + scaleIn(initialScale = 0.85f),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val currentDir = seekDirection
                if (currentDir == SeekDirection.REWIND) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(0.33f)
                            .align(Alignment.CenterStart),
                        contentAlignment = Alignment.Center
                    ) {
                        SeekIndicator(
                            direction = SeekDirection.REWIND,
                            seconds = seekAccumulatedSeconds,
                            isPortrait = isPortrait
                        )
                    }
                } else if (currentDir == SeekDirection.FORWARD) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(0.33f)
                            .align(Alignment.CenterEnd),
                        contentAlignment = Alignment.Center
                    ) {
                        SeekIndicator(
                            direction = SeekDirection.FORWARD,
                            seconds = seekAccumulatedSeconds,
                            isPortrait = isPortrait
                        )
                    }
                }
            }
        }

        // TV'DE ARAYÜZ KAPALIYKEN SARMA: ulaşılan dakika ve zaman çubuğu (odak almaz)
        AnimatedVisibility(
            visible = isTvDevice && !isLive && seekDirection != null && !showControls && duration > 0L,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            TvSeekStrip(
                playerManager = playerManager,
                duration = duration,
                optimisticSeekPosition = optimisticSeekPosition
            )
        }

        // EN ÜST KATMAN: BİLGİ BALONU (Hız, En-Boy, Kilit vb. bildirimler - Ekranın üst ortasında, dokunmaları yutmaz)
        AnimatedVisibility(
            visible = infoBannerText != null,
            enter = fadeIn(tween(150)) + slideInVertically(initialOffsetY = { -it / 2 }),
            exit = fadeOut(tween(180)) + slideOutVertically(targetOffsetY = { -it / 2 }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .displayCutoutPadding()
                .padding(top = if (isPortrait) 64.dp else 48.dp)
        ) {
            infoBannerText?.let { text ->
                Surface(
                    shape = JawShapes.Pill,
                    color = JawColors.OverlayPanel,
                    border = androidx.compose.foundation.BorderStroke(1.dp, JawColors.Border),
                    tonalElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val icon = when {
                            text.contains("Hız", ignoreCase = true) -> Icons.Default.Speed
                            text.contains("Baştan", ignoreCase = true) -> Icons.Default.Replay
                            text.contains("En-Boy", ignoreCase = true) -> Icons.Default.AspectRatio
                            text.contains("Kilit", ignoreCase = true) -> Icons.Default.Lock
                            else -> Icons.Default.Info
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = JawColors.Accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = text,
                            color = JawColors.TextPrimary,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // HIZLI KANAL DEĞİŞTİRİCİ ÇEKMECESİ (Canlı TV İzlerken Soldan Açılır, %80 Opak Buzlu Cam)
        AnimatedVisibility(
            visible = showChannelDrawer && isLive,
            enter = slideInHorizontally(initialOffsetX = { -it }),
            exit = slideOutHorizontally(targetOffsetX = { -it }),
            modifier = Modifier
                .fillMaxHeight()
                .width(290.dp)
                .align(Alignment.CenterStart)
        ) {
            val liveList by viewModel.liveStreams.collectAsState()

            Card(
                colors = CardDefaults.cardColors(containerColor = JawColors.OverlayPanel),
                shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, JawColors.Border),
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .displayCutoutPadding()
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Hızlı kanal geçişi",
                            color = JawColors.Accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = JawText.BodyProminent
                        )
                        var drawerCloseFocused by remember { mutableStateOf(false) }
                        Surface(
                            shape = JawShapes.Pill,
                            color = if (drawerCloseFocused) JawColors.Accent else JawColors.OverlayPill,
                            border = BorderStroke(1.dp, if (drawerCloseFocused) Color.White else JawColors.Border),
                            modifier = Modifier
                                .size(36.dp)
                                .dpadFocusable(
                                    shape = JawShapes.Pill,
                                    focusedBorderColor = Color.White,
                                    onClick = { showChannelDrawer = false },
                                    onFocusStateChange = { drawerCloseFocused = it }
                                )
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Kapat",
                                    tint = if (drawerCloseFocused) JawColors.OnAccent else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    val categories by viewModel.visibleLiveCategories.collectAsState()
                    val selectedCategory by viewModel.selectedLiveCategory.collectAsState()

                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(categories, key = { idx, cat -> "cat_${cat.categoryId}_$idx" }) { _, cat ->
                            val isSel = cat.categoryId == selectedCategory
                            var isCatFocused by remember { mutableStateOf(false) }
                            Surface(
                                shape = JawShapes.Small,
                                color = when {
                                    isCatFocused -> JawColors.Accent
                                    isSel -> JawColors.Accent.copy(alpha = 0.20f)
                                    else -> JawColors.Card
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (isCatFocused) Color.White else if (isSel) JawColors.Accent else JawColors.Border
                                ),
                                modifier = Modifier.dpadFocusable(
                                    shape = JawShapes.Small,
                                    focusedBorderColor = Color.White,
                                    onClick = {
                                        // Kalan arama metni seçilen kategorinin yerine arama sonucunu gösterirdi
                                        viewModel.setLiveSearchQuery("")
                                        viewModel.loadLiveStreams(cat.categoryId)
                                    },
                                    onFocusStateChange = { isCatFocused = it }
                                )
                            ) {
                                Text(
                                    text = cat.categoryName,
                                    color = when {
                                        isCatFocused -> JawColors.OnAccent
                                        isSel -> JawColors.Accent
                                        else -> JawColors.TextSecondary
                                    },
                                    fontSize = JawText.Caption,
                                    fontWeight = if (isSel || isCatFocused) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    val drawerListState = rememberLazyListState()

                    // Kategorinin kanalları seçimden sonra gelir; anahtar liste hazır olunca değişir
                    val drawerListKey by viewModel.liveStreamsKey.collectAsState()
                    LaunchedEffect(showChannelDrawer, drawerListKey) {
                        if (showChannelDrawer) {
                            val currentIndex = viewModel.liveStreams.value.indexOfFirst { it.streamId == streamId }
                            drawerListState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
                        }
                    }

                    LazyColumn(
                        state = drawerListState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(
                            items = liveList,
                            key = { idx, ch -> "drawer_${ch.streamId}_$idx" },
                            contentType = { _, _ -> "drawer_channel" }
                        ) { _, channel ->
                            val isCurrent = channel.streamId == streamId
                            var isChannelFocused by remember { mutableStateOf(false) }
                            Surface(
                                shape = JawShapes.Medium,
                                color = when {
                                    isChannelFocused -> JawColors.Accent
                                    isCurrent -> JawColors.Accent.copy(alpha = 0.18f)
                                    else -> Color.Transparent
                                },
                                border = when {
                                    isChannelFocused -> BorderStroke(1.dp, Color.White)
                                    isCurrent -> BorderStroke(1.dp, JawColors.Accent)
                                    else -> null
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .dpadFocusable(
                                        shape = JawShapes.Medium,
                                        focusedBorderColor = Color.White,
                                        onClick = {
                                            showChannelDrawer = false
                                            viewModel.playLiveChannel(channel)
                                        },
                                        onFocusStateChange = { isChannelFocused = it }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isCurrent) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(24.dp)
                                                .clip(RoundedCornerShape(1.5.dp))
                                                .background(if (isChannelFocused) JawColors.OnAccent else JawColors.Accent)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    AsyncShimmerImage(
                                        model = channel.streamIcon,
                                        contentDescription = null,
                                        placeholderName = channel.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(JawColors.Card),
                                        placeholderIcon = Icons.Default.Tv
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = channel.name,
                                        color = when {
                                            isChannelFocused -> JawColors.OnAccent
                                            isCurrent -> JawColors.Accent
                                            else -> Color.White
                                        },
                                        fontSize = JawText.Secondary,
                                        fontWeight = if (isCurrent || isChannelFocused) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isCurrent) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(if (isChannelFocused) JawColors.OnAccent.copy(alpha = 0.2f) else JawColors.Accent)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "Canlı",
                                                color = if (isChannelFocused) JawColors.OnAccent else JawColors.OnAccent,
                                                fontSize = JawText.Caption,
                                                fontWeight = FontWeight.Bold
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

        // OTOMATİK SONRAKİ BÖLÜM GEÇİŞ KARTI (4 Hz recomposition izole, sağ alt yayın kartı)
        if (!isLive && currentEpisode != null && nextEpisode != null && !autoNextDismissed && duration > 60_000L && !isInPipMode) {
            NextEpisodeCountdownOverlay(
                playerManager = playerManager,
                duration = duration,
                nextEpisode = nextEpisode,
                isPortrait = isPortrait,
                takeFocus = isTvDevice && !showControls && !showSettingsPanel && !showEpisodesDrawer &&
                    !showSleepTimerDialog && !hasPlaybackError,
                onVisibleChange = { visible ->
                    nextCardVisible = visible
                    if (visible) {
                        nextCardShownAt = System.currentTimeMillis()
                    } else if (!showControls) {
                        playerFocusRequester.requestFocusSafely()
                    }
                },
                onDismiss = { autoNextDismissed = true },
                onWatchNow = { viewModel.playNextEpisode() },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .displayCutoutPadding()
                    .padding(
                        end = if (isPortrait) 14.dp else 24.dp,
                        bottom = if (showControls) (if (isPortrait) 152.dp else 138.dp) else 24.dp
                    )
            )
        }

        // DAHA FAZLA (⋯) İKİNCİL SEÇENEKLER YAN PANELİ (G-023)
        LiveMorePanel(
            visible = showMoreSheet,
            isPortrait = isPortrait,
            isDualViewActive = isDualViewActive,
            onOpenDualView = {
                showMoreSheet = false
                showDualViewPicker = true
            },
            onOpenNumpad = {
                showMoreSheet = false
                showNumericKeypad = true
            },
            onOpenChannelDrawer = {
                showMoreSheet = false
                showChannelDrawer = true
            },
            sleepTimerSeconds = sleepTimerSeconds,
            onOpenSleepTimer = {
                showMoreSheet = false
                showSleepTimerDialog = true
            },
            diagnostics = playerManager.streamDiagnostics,
            onClose = {
                showMoreSheet = false
                orientationManager?.setImmersiveMode(true)
                try {
                    playerFocusRequester.requestFocus()
                } catch (_: Exception) {}
            }
        )

        // TEK KOMPAKT OYNATICI AYARLARI PANELİ (SES, ALTYAZI, GÖRÜNTÜ, HIZ)
        PlayerSettingsPanel(
            visible = showSettingsPanel,
            initialTab = settingsInitialTab,
            isLive = isLive,
            isPortrait = isPortrait,
            audioTracks = audioTracks,
            onSelectAudioTrack = { track ->
                playerManager.selectTrack(track, androidx.media3.common.C.TRACK_TYPE_AUDIO)
            },
            subtitleTracks = subtitleTracks,
            onSelectSubtitleTrack = { track ->
                playerManager.selectTrack(track, androidx.media3.common.C.TRACK_TYPE_TEXT)
            },
            onDisableSubtitles = {
                playerManager.disableSubtitles()
            },
            subtitleDelayMs = subtitleDelayMs,
            onSubtitleDelayChange = { newDelay ->
                viewModel.setSubtitleDelayMs(newDelay)
            },
            subtitleSize = subtitleSize,
            onSubtitleSizeChange = { newSize ->
                viewModel.setSubtitleSize(newSize)
            },
            subtitleColor = subtitleColor,
            onSubtitleColorChange = { newColor ->
                viewModel.setSubtitleColor(newColor)
            },
            aspectRatio = aspectRatio,
            onAspectRatioChange = { newMode ->
                playerManager.setAspectRatio(newMode)
            },
            videoQuality = videoQuality,
            onVideoQualityChange = { viewModel.setVideoQuality(it) },
            videoHeights = videoHeights,
            playbackSpeed = playbackSpeed,
            onPlaybackSpeedChange = { newSpeed ->
                playerManager.setPlaybackSpeed(newSpeed)
            },
            diagnostics = playerManager.streamDiagnostics,
            onClose = {
                showSettingsPanel = false
                if (isTvDevice && !hasPlaybackError) {
                    registerInteraction()
                    showControls = true
                }
                orientationManager?.setImmersiveMode(true)
                try {
                    playerFocusRequester.requestFocus()
                } catch (_: Exception) {}
            }
        )

        // BÖLÜMLER ÇEKMECESİ (sağ kenar tam yükseklik yarı saydam çekmece, 0.5dp sol çizgi, dış köşe yuvarlaklığı yok)
        if (currentEpisode != null && currentSeriesInfo != null) {
            val episodesMap = currentSeriesInfo?.episodes ?: emptyMap()
            val seasonKeys = remember(episodesMap) {
                episodesMap.keys.sortedBy { it.toIntOrNull() ?: 0 }
            }
            val activeEpisode = currentEpisode?.first
            var activeSeasonKey by remember(activeEpisode, seasonKeys) {
                mutableStateOf(activeEpisode?.season?.toString() ?: seasonKeys.firstOrNull() ?: "1")
            }
            val episodesListState = rememberLazyListState()
            val episodesFirstFocus = remember { FocusRequester() }
            val episodesCloseFocus = remember { FocusRequester() }

            val seasonEpisodes = episodesMap[activeSeasonKey] ?: emptyList()
            val activeEpisodeIndex = remember(seasonEpisodes, activeEpisode) {
                seasonEpisodes.indexOfFirst { it.id == activeEpisode?.id }.coerceAtLeast(0)
            }

            val closeEpisodesDrawer = {
                showEpisodesDrawer = false
                orientationManager?.setImmersiveMode(true)
                if (!showControls) {
                    try { playerFocusRequester.requestFocus() } catch (_: Exception) {}
                }
            }

            if (showEpisodesDrawer) {
                BackHandler(enabled = true) {
                    closeEpisodesDrawer()
                }
            }

            // Açılınca oynayan bölüme kaydır ve odağı ver
            LaunchedEffect(showEpisodesDrawer, activeSeasonKey) {
                if (showEpisodesDrawer) {
                    if (seasonEpisodes.isNotEmpty()) {
                        try {
                            episodesListState.scrollToItem(activeEpisodeIndex)
                        } catch (_: Exception) {}
                    }
                    val targetFocus = if (seasonEpisodes.isNotEmpty()) episodesFirstFocus else episodesCloseFocus
                    repeat(4) {
                        delay(60)
                        val ok = targetFocus.requestFocusSafely()
                        if (ok) return@LaunchedEffect
                    }
                }
            }

            AnimatedVisibility(
                visible = showEpisodesDrawer,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Arka karartma (dokunmada kapatır; D-pad odak tuzağı oluşturmaz)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(JawColors.Scrim)
                            .pointerInput(Unit) {
                                detectTapGestures { closeEpisodesDrawer() }
                            }
                    )

                    // Sağ kenara yaslı tam yükseklik çekmecesi
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(if (isPortrait) 300.dp else 364.dp)
                            .background(JawColors.OverlayPanel)
                            .pointerInput(Unit) {
                                detectTapGestures { /* Çekmece içi dokunmayı yut */ }
                            }
                    ) {
                        // Sol 0.5dp ince ayırıcı çizgi
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(0.5.dp)
                                .background(JawColors.Hairline)
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .displayCutoutPadding()
                        ) {
                            // Başlık satırı
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = currentSeriesInfo?.info?.name ?: title,
                                        color = Color.White,
                                        fontSize = JawText.SectionTitle,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Sezon $activeSeasonKey · ${seasonEpisodes.size} bölüm",
                                        color = JawColors.TextMuted,
                                        fontSize = JawText.Caption,
                                        maxLines = 1
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                TiviTopCircleButton(
                                    icon = Icons.Default.Close,
                                    contentDescription = "Kapat",
                                    size = 36.dp,
                                    onClick = closeEpisodesDrawer,
                                    modifier = Modifier.focusRequester(episodesCloseFocus)
                                )
                            }

                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = JawColors.Hairline
                            )

                            // Sade Sezon Sekmeleri
                            if (seasonKeys.size > 1) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    itemsIndexed(seasonKeys, key = { idx, sKey -> "season_${sKey}_$idx" }) { _, sKey ->
                                        val isSel = sKey == activeSeasonKey
                                        var isSeasonFocused by remember { mutableStateOf(false) }
                                        Box(
                                            modifier = Modifier
                                                .clip(JawShapes.Small)
                                                .background(
                                                    when {
                                                        isSeasonFocused -> JawColors.Accent
                                                        isSel -> JawColors.Accent.copy(alpha = 0.16f)
                                                        else -> Color.Transparent
                                                    }
                                                )
                                                .dpadFocusable(
                                                    shape = JawShapes.Small,
                                                    drawFocusBorder = false,
                                                    onClick = { activeSeasonKey = sKey },
                                                    onFocusStateChange = { isSeasonFocused = it }
                                                )
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Sezon $sKey",
                                                color = when {
                                                    isSeasonFocused -> JawColors.OnAccent
                                                    isSel -> JawColors.Accent
                                                    else -> JawColors.TextSecondary
                                                },
                                                fontSize = JawText.Secondary,
                                                fontWeight = if (isSel || isSeasonFocused) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = JawColors.Hairline
                                )
                            }

                            // İnce 0.5dp çizgiyle ayrılmış Bölüm Satırları
                            LazyColumn(
                                state = episodesListState,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                items(seasonEpisodes.size, key = { "${seasonEpisodes[it].id}_$it" }) { idx ->
                                    val ep = seasonEpisodes[idx]
                                    val isCurrentEp = activeEpisode?.id == ep.id
                                    var isItemFocused by remember { mutableStateOf(false) }

                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(60.dp)
                                                .background(
                                                    when {
                                                        isItemFocused -> JawColors.Accent
                                                        isCurrentEp -> JawColors.Accent.copy(alpha = 0.12f)
                                                        else -> Color.Transparent
                                                    }
                                                )
                                                .then(if (idx == activeEpisodeIndex) Modifier.focusRequester(episodesFirstFocus) else Modifier)
                                                .dpadFocusable(
                                                    shape = RectangleShape,
                                                    drawFocusBorder = false,
                                                    onClick = {
                                                        viewModel.playSeriesEpisode(ep, currentSeriesInfo?.info?.name ?: title)
                                                        showEpisodesDrawer = false
                                                    },
                                                    onFocusStateChange = { isItemFocused = it }
                                                ),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // Mevcut bölüm için sol 3dp JawColors.Accent çubuğu
                                            Box(
                                                modifier = Modifier
                                                    .width(3.dp)
                                                    .fillMaxHeight()
                                                    .background(
                                                        when {
                                                            isCurrentEp && isItemFocused -> JawColors.OnAccent
                                                            isCurrentEp -> JawColors.Accent
                                                            else -> Color.Transparent
                                                        }
                                                    )
                                            )

                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(horizontal = 14.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = String.format(Locale.getDefault(), "%02d", ep.episodeNum),
                                                    color = when {
                                                        isItemFocused -> JawColors.OnAccent
                                                        isCurrentEp -> JawColors.Accent
                                                        else -> JawColors.TextMuted
                                                    },
                                                    fontSize = JawText.Secondary,
                                                    fontWeight = FontWeight.Bold,
                                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                                                    modifier = Modifier.width(28.dp)
                                                )

                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = ep.title.ifBlank { "Bölüm ${ep.episodeNum}" },
                                                        color = when {
                                                            isItemFocused -> JawColors.OnAccent
                                                            isCurrentEp -> Color.White
                                                            else -> JawColors.TextPrimary
                                                        },
                                                        fontSize = JawText.Secondary,
                                                        fontWeight = if (isCurrentEp || isItemFocused) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    ep.info?.duration?.takeIf { it.isNotBlank() }?.let { dur ->
                                                        Text(
                                                            text = dur,
                                                            color = if (isItemFocused) JawColors.OnAccent.copy(alpha = 0.78f) else JawColors.TextMuted,
                                                            fontSize = JawText.Caption,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }

                                                if (isCurrentEp) {
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.PlayArrow,
                                                        contentDescription = "Oynatılıyor",
                                                        tint = if (isItemFocused) JawColors.OnAccent else JawColors.Accent,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }

                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = JawColors.Hairline
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }


        // UYKU ZAMANLAYICISI MODAL DİYALOĞU
        if (showSleepTimerDialog) {
            SleepTimerDialog(
                sleepTimerSeconds = sleepTimerSeconds,
                onSetTimer = { playerManager.setSleepTimer(it) },
                onCancelTimer = { playerManager.cancelSleepTimer() },
                onDismiss = { showSleepTimerDialog = false }
            )
        }

        // ÇİFT EKRAN KANAL SEÇİCİ DİYALOĞU (G-023)
        if (isLive) {
            // Seçici, Canlı ekranında seçili kategoriyle sınırlı kalmasın
            val pickerStreams by viewModel.allLiveStreams.collectAsState()
            DualViewChannelPicker(
                visible = showDualViewPicker,
                isPortrait = isPortrait,
                liveStreams = pickerStreams,
                currentStreamId = streamId,
                onChannelSelected = { channel ->
                    viewModel.startDualView(channel)
                    showDualViewPicker = false
                },
                onDismiss = {
                    showDualViewPicker = false
                    orientationManager?.setImmersiveMode(true)
                    try {
                        playerFocusRequester.requestFocus()
                    } catch (_: Exception) {}
                }
            )
        }

        // TIVIMATE 1: YARI SAYDAM REHBER KATMANI (OVERLAY GUIDE)
        if (isLive) {
            TiviOverlayGuide(
                visible = showOverlayGuide,
                currentStreamId = streamId,
                viewModel = viewModel,
                onChannelSelected = { channel ->
                    if (channel.streamId == streamId) {
                        showOverlayGuide = false
                    } else {
                        viewModel.playLiveChannel(channel)
                    }
                },
                onClose = { showOverlayGuide = false }
            )
        }

        // TIVIMATE 3: ALTTAN AÇILAN SON İZLENEN KANALLAR ŞERİDİ
        if (isLive) {
            TiviRecentChannelsBar(
                visible = showRecentChannelsBar && !showOverlayGuide,
                recentChannels = recentLiveChannels,
                currentStreamId = streamId,
                onChannelSelected = { channel ->
                    showRecentChannelsBar = false
                    viewModel.playLiveChannel(channel)
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .displayCutoutPadding()
                    .padding(bottom = if (showControls || showBottomInfoCard) 130.dp else 16.dp)
            )
        }

        // TIVIMATE 5: NUMARATÖRLE ANINDA KANAL DEĞİŞTİRME (NUMERIC ZAPPER KUTUSU)
        if (isLive) {
            TiviNumericZapperBox(
                visible = isZapperActive,
                zapperNumber = zapperNumber,
                matchedChannel = zapperMatchedChannel,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .displayCutoutPadding()
                    .padding(top = 16.dp, end = 16.dp)
            )
        }

        // TIVIMATE 5: DOKUNMATİK NUMARATÖR DİYALOĞU (123 KEYPAD)
        if (showNumericKeypad && isLive) {
            NumericKeypadDialog(
                onDigitClicked = { d -> viewModel.onNumericKeyPressed(d) },
                onEnterClicked = { viewModel.executeZapperSwitch() },
                onDismiss = { showNumericKeypad = false }
            )
        }

        // TIVIMATE 4: GELİŞMİŞ KATEGORİ YÖNETİMİ DİYALOĞU
        if (showCategoryManagementDialog) {
            CategoryManagementDialog(
                viewModel = viewModel,
                initialTab = if (isLive) 0 else 1,
                onDismiss = { showCategoryManagementDialog = false }
            )
        }

        // CHROMECAST: Yansıtma sürerken telefondaki oynatıcının yerine sade "TV'de oynatılıyor" paneli
        if (isCasting && !isTvDevice) {
            CastPlayingPanel(
                deviceName = castDeviceName,
                title = title,
                isLive = isLive,
                isPlaying = isCastRemotePlaying,
                onTogglePlay = { CastController.togglePlayPause() },
                onNextChannel = { viewModel.zapNextChannel(streamId) },
                onPreviousChannel = { viewModel.zapPreviousChannel(streamId) },
                onStop = {
                    readCastPosition()
                    CastController.stopCasting()
                },
                onBack = leavePlayerWhileCasting
            )
        }
    }
    }
}

/**
 * üst yayın çubuğu ve çekmece kapatma için çerçevesiz yuvarlak yardımcı düğme (tek odak hedefi).
 */
@Composable
private fun TiviTopCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    size: androidx.compose.ui.unit.Dp = 40.dp
) {
    val registerInteraction = LocalPlayerInteraction.current
    var isFocused by remember { mutableStateOf(false) }

    val containerColor = when {
        isFocused -> JawColors.Accent
        isActive -> JawColors.Accent.copy(alpha = 0.22f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val tintColor = when {
        isFocused -> JawColors.OnAccent
        isActive -> JawColors.Accent
        else -> Color.White
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor)
            .dpadFocusable(
                shape = CircleShape,
                drawFocusBorder = false,
                onClick = {
                    registerInteraction()
                    onClick()
                },
                onFocusStateChange = { focused ->
                    isFocused = focused
                    if (focused) registerInteraction()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tintColor,
            modifier = Modifier.size(size * 0.50f)
        )
    }
}

/**
 * alt yayın şeridi yuvarlak ikon + etiket düğmesi (tek odak hedefi, çerçevesiz sakin görünüm).
 */
@Composable
private fun TiviVodCircleAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    isActive: Boolean = false,
    isCompact: Boolean = false
) {
    val registerInteraction = LocalPlayerInteraction.current
    var isFocused by remember { mutableStateOf(false) }

    val circleSize = when {
        isPrimary && isCompact -> 44.dp
        isPrimary -> 48.dp
        isCompact -> 38.dp
        else -> 44.dp
    }
    val circleColor = when {
        isFocused -> JawColors.Accent
        isPrimary -> Color.White.copy(alpha = 0.16f)
        isActive -> JawColors.Accent.copy(alpha = 0.20f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val iconTint = when {
        isFocused -> JawColors.OnAccent
        isActive -> JawColors.Accent
        else -> Color.White
    }
    val labelColor = when {
        isFocused -> Color.White
        isActive -> JawColors.Accent
        else -> JawColors.TextSecondary
    }

    Column(
        modifier = modifier
            .widthIn(min = if (isCompact) 54.dp else 64.dp)
            .clip(JawShapes.Small)
            .dpadFocusable(
                shape = JawShapes.Small,
                drawFocusBorder = false,
                onClick = {
                    registerInteraction()
                    onClick()
                },
                onFocusStateChange = { focused ->
                    isFocused = focused
                    if (focused) registerInteraction()
                }
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(circleSize)
                .clip(CircleShape)
                .background(circleColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(if (isPrimary) circleSize * 0.54f else circleSize * 0.48f)
            )
        }

        Text(
            text = label,
            color = labelColor,
            fontSize = JawText.Caption,
            fontWeight = if (isFocused || isPrimary) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/** TV'de arayüz kapalıyken sarınca altta görünen süre ve zaman çubuğu; konumu kendi içinde izler. */
@Composable
private fun TvSeekStrip(
    playerManager: TiviPlayerManager,
    duration: Long,
    optimisticSeekPosition: Long?
) {
    val currentPosition by playerManager.currentPosition.collectAsState()
    val position = (optimisticSeekPosition ?: currentPosition).coerceIn(0L, duration)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 48.dp, vertical = 32.dp)
            .clip(JawShapes.Medium)
            .background(JawColors.OverlayPanel)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = formatDuration(position),
            color = JawColors.TextPrimary,
            fontSize = JawText.BodyProminent,
            fontWeight = FontWeight.SemiBold,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(4.dp)
                .clip(CircleShape)
                .background(JawColors.Border)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(position.toFloat() / duration.toFloat())
                    .background(JawColors.Accent)
            )
        }
        Text(
            text = formatDuration(duration),
            color = JawColors.TextSecondary,
            fontSize = JawText.BodyProminent,
            fontWeight = FontWeight.Medium,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
        )
    }
}

/**
 * Film/Dizi sarma önizleme hapı — currentPosition okumasını kök PlayerScreen'den izole eder.
 */
@Composable
private fun VodScrubPreviewPopup(
    visible: Boolean,
    scrubPosition: Float,
    duration: Long,
    optimisticSeekPosition: Long?,
    playerManager: TiviPlayerManager
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)) + expandVertically(),
        exit = fadeOut(tween(140)) + shrinkVertically()
    ) {
        val currentPosition by playerManager.currentPosition.collectAsState()
        val scrubMillis = scrubPosition.toLong().coerceIn(0L, duration.coerceAtLeast(1L))
        val basePos = optimisticSeekPosition ?: currentPosition
        val diffSeconds = (scrubMillis - basePos) / 1000L
        val diffText = if (diffSeconds >= 0) "+${formatDuration(diffSeconds * 1000)}" else "-${formatDuration(-diffSeconds * 1000)}"
        val progressFraction = (scrubMillis.toFloat() / duration.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = JawShapes.Small,
                color = JawColors.OverlayPanel,
                border = BorderStroke(0.75.dp, JawColors.Border)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = formatDuration(scrubMillis),
                            color = Color.White,
                            fontSize = JawText.BodyProminent,
                            fontWeight = FontWeight.Bold,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = "[$diffText]",
                            color = JawColors.TextMuted,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.Medium,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(124.dp)
                            .height(3.dp)
                            .clip(JawShapes.Pill)
                            .background(Color.White.copy(alpha = 0.16f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction)
                                .fillMaxHeight()
                                .background(JawColors.Accent)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Film/Dizi tam genişlik yayın zaman çizelgesi — 4 Hz currentPosition/bufferedPosition akışını
 * yalnızca bu küçük alt bileşende toplar; kök PlayerScreen ve VideoPlayerSurface etkilenmez.
 */
@Composable
private fun VodSeekBarSection(
    playerManager: TiviPlayerManager,
    duration: Long,
    isScrubbing: Boolean,
    scrubPosition: Float,
    onScrubbingChange: (Boolean) -> Unit,
    onScrubPositionChange: (Float) -> Unit,
    optimisticSeekPosition: Long?,
    onOptimisticSeekPositionChange: (Long?) -> Unit,
    gestureScrubActive: Boolean,
    gestureScrubTargetMs: Long,
    isSliderFocused: Boolean,
    onSliderFocusChange: (Boolean) -> Unit,
    sliderFocusRequester: FocusRequester,
    firstButtonFocusRequester: FocusRequester,
    triggerSeek: (Boolean) -> Unit,
    registerInteraction: () -> Unit
) {
    val currentPosition by playerManager.currentPosition.collectAsState()
    val bufferedPosition by playerManager.bufferedPosition.collectAsState()

    val effectivePosition = when {
        isScrubbing -> scrubPosition.toLong()
        gestureScrubActive -> gestureScrubTargetMs
        optimisticSeekPosition != null -> optimisticSeekPosition
        else -> currentPosition
    }

    val remainingMs = (duration - effectivePosition).coerceAtLeast(0L)
    val remainingText = "-${formatDuration(remainingMs)}"
    val finishTimeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val finishEpochMinute = (System.currentTimeMillis() + remainingMs) / 60_000L
    val finishClockText = remember(finishEpochMinute) {
        finishTimeFormat.format(Date(finishEpochMinute * 60_000L))
    }

    val currentFraction = (effectivePosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    val bufferFraction = (bufferedPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    val isExpanded = isSliderFocused || isScrubbing

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatDuration(effectivePosition),
                color = Color.White,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.SemiBold,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
            Text(
                text = "$remainingText · Bitiş $finishClockText",
                color = JawColors.TextSecondary,
                fontSize = JawText.Caption,
                fontWeight = FontWeight.Medium,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (LocalIsTvDevice.current) 22.dp else 40.dp)
                .focusRequester(sliderFocusRequester)
                .onFocusChanged {
                    onSliderFocusChange(it.isFocused)
                    if (it.isFocused) registerInteraction()
                }
                .focusProperties {
                    down = firstButtonFocusRequester
                }
                .focusable()
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            try { firstButtonFocusRequester.requestFocus() } catch (_: Exception) {}
                            registerInteraction()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            triggerSeek(false)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            triggerSeek(true)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (keyEvent.nativeKeyEvent.repeatCount == 0) playerManager.togglePlayPause()
                            registerInteraction()
                            true
                        }
                        else -> false
                    }
                }
                .pointerInput(duration) {
                    detectTapGestures { offset ->
                        if (size.width > 0 && duration > 0) {
                            val tapFraction = (offset.x / size.width).coerceIn(0f, 1f)
                            val target = (tapFraction * duration).toLong()
                            onOptimisticSeekPositionChange(target)
                            playerManager.seekTo(target)
                            registerInteraction()
                        }
                    }
                }
                .pointerInput(duration) {
                    var currentDragPos = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (size.width > 0 && duration > 0) {
                                onScrubbingChange(true)
                                val startFraction = (offset.x / size.width).coerceIn(0f, 1f)
                                currentDragPos = startFraction * duration
                                onScrubPositionChange(currentDragPos)
                                registerInteraction()
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            if (size.width > 0 && duration > 0) {
                                val dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                                currentDragPos = dragFraction * duration
                                onScrubPositionChange(currentDragPos)
                                registerInteraction()
                            }
                        },
                        onDragEnd = {
                            val target = currentDragPos.toLong().coerceIn(0L, duration)
                            onOptimisticSeekPositionChange(target)
                            playerManager.seekTo(target)
                            onScrubbingChange(false)
                            registerInteraction()
                        },
                        onDragCancel = {
                            onScrubbingChange(false)
                        }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // 4dp (odakta 6dp) tam genişlik zaman çubuğu
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isExpanded) 6.dp else 4.dp)
                    .clip(JawShapes.Pill)
                    .background(Color.White.copy(alpha = 0.16f))
            ) {
                if (bufferFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(bufferFraction)
                            .fillMaxHeight()
                            .background(Color.White.copy(alpha = 0.24f))
                    )
                }
                if (currentFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(currentFraction)
                            .fillMaxHeight()
                            .background(JawColors.Accent)
                    )
                }
            }

            // İnce konum tutamacı (odakta büyür)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(currentFraction.coerceAtLeast(0.001f))
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isExpanded) 14.dp else 10.dp)
                            .align(Alignment.CenterEnd)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(
                                width = if (isExpanded) 2.dp else 1.5.dp,
                                color = JawColors.Accent,
                                shape = CircleShape
                            )
                    )
                }
            }
        }
    }
}

/** Kart çıktıktan sonra bu süre içinde basılan OK yok sayılır. */
private const val NEXT_CARD_OK_GUARD_MS = 700L

/**
 * Otomatik sonraki bölüm geri sayım kartı — 4 Hz currentPosition akışını kendi içinde izole eder.
 */
@Composable
private fun NextEpisodeCountdownOverlay(
    playerManager: TiviPlayerManager,
    duration: Long,
    nextEpisode: com.tivimax.player.data.model.SeriesEpisode,
    isPortrait: Boolean,
    takeFocus: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onWatchNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentPosition by playerManager.currentPosition.collectAsState()
    val timeRemainingMs = if (duration > 0) duration - currentPosition else Long.MAX_VALUE
    val showNextEpisodePrompt = timeRemainingMs in 1000L..25_000L
    val watchNowFocusRequester = remember { FocusRequester() }
    val currentOnVisibleChange by rememberUpdatedState(onVisibleChange)
    DisposableEffect(showNextEpisodePrompt) {
        if (showNextEpisodePrompt) currentOnVisibleChange(true)
        onDispose { if (showNextEpisodePrompt) currentOnVisibleChange(false) }
    }
    LaunchedEffect(showNextEpisodePrompt, takeFocus) {
        if (!showNextEpisodePrompt || !takeFocus) return@LaunchedEffect
        repeat(5) {
            delay(80)
            if (watchNowFocusRequester.requestFocusSafely()) return@LaunchedEffect
        }
    }
    val countdownProgress = ((25_000L - timeRemainingMs).toFloat() / 25_000f).coerceIn(0f, 1f)

    AnimatedVisibility(
        visible = showNextEpisodePrompt,
        enter = fadeIn(tween(200)) + slideInVertically(initialOffsetY = { it / 2 }),
        exit = fadeOut(tween(200)) + slideOutVertically(targetOffsetY = { it / 2 }),
        modifier = modifier
    ) {
        Surface(
            color = JawColors.OverlayPanel,
            shape = JawShapes.Medium,
            border = BorderStroke(0.75.dp, JawColors.Border),
            modifier = Modifier.widthIn(min = 248.dp, max = if (isPortrait) 280.dp else 312.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(
                    text = "Sonraki bölüm · ${(timeRemainingMs / 1000L)} sn",
                    color = JawColors.TextSecondary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = JawText.Caption,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )

                val nextTitle = buildString {
                    append("S${nextEpisode.season} · B${nextEpisode.episodeNum}")
                    if (nextEpisode.title.isNotBlank()) {
                        append(" · ${nextEpisode.title}")
                    }
                }
                Text(
                    text = nextTitle,
                    color = Color.White,
                    fontSize = JawText.Body,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // İnce geri sayım ilerleme çubuğu
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(JawShapes.Pill)
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(countdownProgress)
                            .fillMaxHeight()
                            .background(JawColors.Accent)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var cancelFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .height(JawSizes.ButtonHeight)
                            .clip(JawShapes.Small)
                            .background(if (cancelFocused) JawColors.Accent else Color.White.copy(alpha = 0.08f))
                            .dpadFocusable(
                                shape = JawShapes.Small,
                                drawFocusBorder = false,
                                onClick = onDismiss,
                                onFocusStateChange = { cancelFocused = it }
                            )
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "İptal",
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.Medium,
                            color = if (cancelFocused) JawColors.OnAccent else JawColors.TextSecondary
                        )
                    }

                    var watchNowFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .height(JawSizes.ButtonHeight)
                            .clip(JawShapes.Small)
                            .background(JawColors.Accent)
                            .then(
                                if (watchNowFocused) Modifier.jawInvertedFocusRing(JawShapes.Small)
                                else Modifier
                            )
                            .focusRequester(watchNowFocusRequester)
                            .dpadFocusable(
                                shape = JawShapes.Small,
                                drawFocusBorder = false,
                                onClick = onWatchNow,
                                onFocusStateChange = { watchNowFocused = it }
                            )
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Şimdi izle",
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.Bold,
                            color = JawColors.OnAccent
                        )
                    }
                }
            }
        }
    }
}
