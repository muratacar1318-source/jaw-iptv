package com.tivimax.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.SystemBarStyle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.tivimax.player.ui.components.UserMessageHost
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import com.tivimax.player.ui.design.JawMotionScale
import com.tivimax.player.data.preferences.KeySoundMode
import com.tivimax.player.ui.design.LocalKeySoundMode
import com.tivimax.player.ui.design.LocalLightMode
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import com.tivimax.player.theme.TiviMaxTheme
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.util.DeviceMode
import com.tivimax.player.util.LocalDeviceMode
import com.tivimax.player.util.LocalIsTvDevice
import com.tivimax.player.util.LocalOrientationManager
import com.tivimax.player.util.OrientationManager
import com.tivimax.player.util.detectRecommendedDeviceMode
import com.tivimax.player.util.isTvDevice

class MainActivity : FragmentActivity() {

    private lateinit var viewModel: MainViewModel
    private lateinit var orientationManager: OrientationManager
    private var wasPlayingBeforeStop = false
    private val consumedDownKeys = mutableSetOf<Int>()

    // G-064: Bildirim izni isteği (sonuç kullanılmaz; reddedilirse yalnız uygulama içi kart gösterilir)
    private val notificationPermissionLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }

    /** G-064: Hatırlatıcı bildirimine dokunularak açıldıysa kanalı oynatır (aynı niyet iki kez işlenmez). */
    private fun handleReminderIntent(intent: Intent?) {
        if (intent?.action != com.tivimax.player.data.reminder.ReminderScheduler.ACTION_OPEN) return
        val streamId = intent.getIntExtra(com.tivimax.player.data.reminder.ReminderScheduler.EXTRA_STREAM_ID, 0)
        val playlistId = intent.getStringExtra(com.tivimax.player.data.reminder.ReminderScheduler.EXTRA_PLAYLIST_ID).orEmpty()
        intent.action = null
        if (::viewModel.isInitialized) viewModel.openReminderChannel(streamId, playlistId)
    }

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_PIP_PLAY_PAUSE && ::viewModel.isInitialized) {
                viewModel.playerManager.togglePlayPause()
                updatePipActions()
            }
        }
    }

    fun updatePipActions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode && ::viewModel.isInitialized) {
            try {
                val action = createPipPlayPauseAction(this, viewModel.playerManager.showsPause.value)
                val rational = calculatePipAspectRatio(viewModel.playerManager.player)
                val builder = PictureInPictureParams.Builder()
                    .setAspectRatio(rational)
                if (action != null) {
                    builder.setActions(listOf(action))
                }
                setPictureInPictureParams(builder.build())
            } catch (_: Throwable) {}
        }
    }

    private fun updateAutoPipParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !::viewModel.isInitialized) return
        try {
            val hasPip = packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
            if (!hasPip) return
            val isOnPlayer = viewModel.currentScreen.value is Screen.Player
            val isPlaying = viewModel.playerManager.isPlaying.value
            val autoPip = viewModel.autoPipEnabled.value
            val shouldAutoEnter = !isTvModeActive() && autoPip && isOnPlayer && isPlaying
            val builder = PictureInPictureParams.Builder()
                .setAutoEnterEnabled(shouldAutoEnter)
            if (isOnPlayer) {
                builder.setAspectRatio(calculatePipAspectRatio(viewModel.playerManager.player))
                createPipPlayPauseAction(this, viewModel.playerManager.showsPause.value)?.let { action ->
                    builder.setActions(listOf(action))
                }
            }
            setPictureInPictureParams(builder.build())
        } catch (_: Throwable) {}
    }

    private fun isTvModeActive(): Boolean {
        if (::viewModel.isInitialized) {
            return viewModel.deviceMode.value == DeviceMode.TV
        }
        val cached = OrientationManager.getFastCachedDeviceMode(this)
        return cached == DeviceMode.TV || isTvDevice()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Soğuk başlatmada (Cold start) sıfır gecikmeyle doğru yönü Activity'ye uygula (Flicker önleme)
        val fastMode = OrientationManager.getFastCachedDeviceMode(this)
        if (fastMode != null) {
            OrientationManager.applyInitialOrientation(this, fastMode)
        } else {
            val detected = detectRecommendedDeviceMode()
            if (detected == DeviceMode.TV) {
                OrientationManager.applyInitialOrientation(this, DeviceMode.TV)
            }
        }

        orientationManager = OrientationManager(this)
        // Uygulama hep koyu: telefon açık temadayken ekran dönünce saat ve pil simgeleri siyaha dönmesin
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]
        // Son uygulamalardan dönüşte sistem ilk niyeti yeniden verir; eski bildirim ya da bağlantı tekrar çalışmasın
        val fromHistory = ((intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (savedInstanceState == null && !fromHistory) {
            handleReminderIntent(intent) // G-064
            // G-080: TV ana ekranındaki "Sıradaki" satırından açılış (yeniden oluşturmada tekrar oynatılmaz)
            viewModel.openWatchDeepLink(intent?.data)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val filter = IntentFilter(ACTION_PIP_PLAY_PAUSE)
            androidx.core.content.ContextCompat.registerReceiver(
                this,
                pipActionReceiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }

        // Animasyon süresi buradan yönetilir; pencereler de aynı ayarı devralır (hafif kip)
        val motionScale = JawMotionScale(this)
        setContent(parent = window.decorView.createLifecycleAwareWindowRecomposer(motionScale, lifecycle)) {
            val lightMode by viewModel.lightMode.collectAsState()
            LaunchedEffect(lightMode) { motionScale.setLightMode(lightMode) }
            val keySound by viewModel.keySound.collectAsState()
            val appTheme by viewModel.appTheme.collectAsState()
            val deviceMode by viewModel.deviceMode.collectAsState()
            val currentScreen by viewModel.currentScreen.collectAsState()
            val inPip by viewModel.isInPipMode.collectAsState()
            val isVideoFullscreen by viewModel.isVideoFullscreen.collectAsState()
            val isPlaying by viewModel.playerManager.isPlaying.collectAsState()
            val autoPipEnabled by viewModel.autoPipEnabled.collectAsState()

            // G-064: İlk hatırlatıcı eklenirken bildirim izni (Android 13+); sonuç beklenmez, reddedilirse yalnız uygulama içi kart
            LaunchedEffect(Unit) {
                viewModel.notificationPermissionRequests.collect {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        try {
                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } catch (_: Exception) { /* sessiz: izin penceresi açılamadı, uygulama içi kart yeterli */ }
                    }
                }
            }

            LaunchedEffect(currentScreen, isPlaying, autoPipEnabled, deviceMode, inPip) {
                if (inPip) {
                    updatePipActions()
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    updateAutoPipParams()
                }
            }

            // Merkezi Yön ve Tam Ekran Yönetimi
            LaunchedEffect(deviceMode, currentScreen, inPip, isVideoFullscreen) {
                orientationManager.applyOrientation(deviceMode, currentScreen, inPip, isVideoFullscreen)
            }

            val isTv = deviceMode == DeviceMode.TV
            // TV'de tuş sesi kapalıysa sistemin kendi tıklama sesi de çıkmasın
            val rootView = LocalView.current
            SideEffect { rootView.isSoundEffectsEnabled = !isTv || keySound != KeySoundMode.OFF }

            CompositionLocalProvider(
                LocalDeviceMode provides deviceMode,
                LocalIsTvDevice provides isTv,
                LocalLightMode provides lightMode,
                LocalKeySoundMode provides keySound,
                LocalOrientationManager provides orientationManager
            ) {
                TiviMaxTheme(themeName = appTheme) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        AppNavigation(viewModel = viewModel)
                        if (!inPip) UserMessageHost()
                        if (!inPip) com.tivimax.player.ui.main.NewContentHost(viewModel)
                        if (!inPip) com.tivimax.player.ui.whatsnew.WhatsNewHost(viewModel)
                        // G-064: Program hatırlatıcı kartı (uygulama ön plandayken)
                        if (!inPip) com.tivimax.player.ui.components.ProgramReminderHost(viewModel)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleReminderIntent(intent) // G-064
        // G-080: Uygulama açıkken "Sıradaki" satırından gelen derin bağlantı
        if (::viewModel.isInitialized) viewModel.openWatchDeepLink(intent.data)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (::viewModel.isInitialized) viewModel.lastUserActionMs = android.os.SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        // G-064: Küçük pencerede kart gösterilmez; hatırlatıcı sistem bildirimiyle gelir
        com.tivimax.player.data.reminder.ReminderEvents.isForeground =
            !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode)
        if (::viewModel.isInitialized) viewModel.onAppEntered()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.tivimax.player.data.reminder.ReminderEvents.isForeground =
            !isInPictureInPictureMode && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        if (::viewModel.isInitialized) {
            viewModel.isInPipMode.value = isInPictureInPictureMode
            if (isInPictureInPictureMode) {
                // Küçük pencereye (PiP) geçildi: yalnızca önceden oynuyorsa devam ettir (duraklatılmış videoyu zorla başlatma)
                if (wasPlayingBeforeStop) {
                    viewModel.playerManager.play()
                }
                wasPlayingBeforeStop = false
                // Çift ekran açıksa tek bağlantı kuralı için ikincil ekranı kapat
                if (viewModel.playerManager.isDualViewActive.value) {
                    viewModel.playerManager.closeDualView()
                }
                updatePipActions()
            } else {
                // G-031: Küçük pencere X ile kapatıldıysa (aktivite artık görünür değil) oynatmayı durdur
                if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                    // Kullanıcı küçük pencereyi X ile kapattı. IPTV sağlayıcısında tek bağlantı kuralı
                    // olduğundan soketi tamamen kapatıp bağlantıyı serbest bırakıyoruz.
                    viewModel.playerManager.stopAndClear()
                    wasPlayingBeforeStop = false
                    // Yayın silindi; uygulama yeniden açılınca boş oynatıcı değil önceki ekran gelsin
                    if (viewModel.currentScreen.value is Screen.Player && !viewModel.navigateBack()) {
                        viewModel.navigateTo(Screen.Home, false)
                    }
                }
                if (::orientationManager.isInitialized) {
                    orientationManager.applyOrientation(
                        viewModel.deviceMode.value,
                        viewModel.currentScreen.value,
                        false,
                        viewModel.isVideoFullscreen.value
                    )
                }
                updateAutoPipParams()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) {
            consumedDownKeys.clear()
        }
        val inPip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) isInPictureInPictureMode else false
        val inMultiWindow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) isInMultiWindowMode else false
        if (!inPip && !inMultiWindow && hasFocus && ::viewModel.isInitialized && ::orientationManager.isInitialized) {
            val isPlayer = viewModel.currentScreen.value is Screen.Player
            val isFullscreen = isPlayer || viewModel.isVideoFullscreen.value
            val isTv = viewModel.deviceMode.value == DeviceMode.TV
            if (isFullscreen || isTv) {
                orientationManager.setImmersiveMode(true)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val inPip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) isInPictureInPictureMode else false
        val inMultiWindow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) isInMultiWindowMode else false
        if (!inPip && !inMultiWindow && ::viewModel.isInitialized && ::orientationManager.isInitialized) {
            val isPlayer = viewModel.currentScreen.value is Screen.Player
            val isFullscreen = isPlayer || viewModel.isVideoFullscreen.value
            val isTv = viewModel.deviceMode.value == DeviceMode.TV
            if (isFullscreen || isTv) {
                orientationManager.setImmersiveMode(true)
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isTvModeActive()) {
            // TV kumandasında Ana Ekran (Home) tuşuna basıldığında arkaplanda oynatmayı anında durdur
            if (::viewModel.isInitialized) {
                if (viewModel.playerManager.isPlaybackRequested) {
                    wasPlayingBeforeStop = true
                }
                viewModel.playerManager.pause()
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isInPictureInPictureMode && ::viewModel.isInitialized) {
            try {
                val hasPip = packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
                val isPlaying = viewModel.playerManager.isPlaying.value
                val isPlayerScreen = viewModel.currentScreen.value is Screen.Player
                val autoPip = viewModel.autoPipEnabled.value
                if (hasPip && autoPip && isPlayerScreen && isPlaying) {
                    val rational = calculatePipAspectRatio(viewModel.playerManager.player)
                    val builder = PictureInPictureParams.Builder()
                        .setAspectRatio(rational)
                    val action = createPipPlayPauseAction(this, viewModel.playerManager.showsPause.value)
                    if (action != null) {
                        builder.setActions(listOf(action))
                    }
                    enterPictureInPictureMode(builder.build())
                }
            } catch (_: Throwable) {
                // Ignore unsupported devices / ROMs
            }
        }
    }

    override fun onPause() {
        super.onPause()
        consumedDownKeys.clear()
        if (::viewModel.isInitialized) {
            // TV modunda ekran her zaman tektir; odak kaybında anında duraklatılır.
            // Mobil/tablette ise küçük pencereye (PiP) geçiş anında ve çoklu pencerede (floating window / split screen)
            // video donmasını/kesilmesini engellemek için duraklatma onStop'a bırakılır.
            if (isTvModeActive()) {
                if (viewModel.playerManager.isPlaybackRequested) {
                    wasPlayingBeforeStop = true
                }
                viewModel.playerManager.pause()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        com.tivimax.player.data.reminder.ReminderEvents.isForeground = false // G-064
        if (::viewModel.isInitialized) {
            val inPip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) isInPictureInPictureMode else false
            if (!inPip) viewModel.lockParental() // G-052: Arka plana giderken +18 kilidi tekrar kapanır
            // Pencere artık görünmüyor (bölünmüş ekranda gizlenmek dahil); küçük pencerede değilse oynatıcıyı duraklat
            if (isTvModeActive() || !inPip) {
                if (viewModel.playerManager.isPlaybackRequested) {
                    wasPlayingBeforeStop = true
                }
                viewModel.playerManager.pause()
                // Canlı yayında sağlayıcı bağlantısı da kapatılır; dönüşte yeniden bağlanılır.
                viewModel.playerManager.suspendLiveForBackground()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::viewModel.isInitialized && ::orientationManager.isInitialized) {
            orientationManager.applyOrientation(
                viewModel.deviceMode.value,
                viewModel.currentScreen.value,
                viewModel.isInPipMode.value,
                viewModel.isVideoFullscreen.value
            )
        }
        if (::viewModel.isInitialized && wasPlayingBeforeStop) {
            wasPlayingBeforeStop = false
            val isPlayerScreen = viewModel.currentScreen.value is Screen.Player
            val isHomeScreen = viewModel.currentScreen.value is Screen.Home
            if ((isPlayerScreen || isHomeScreen) && viewModel.playerManager.resumeLiveAfterBackground()) {
                // Arka planda kapatılan canlı bağlantı yeniden kuruldu.
            } else if (isPlayerScreen || isHomeScreen) {
                if (viewModel.playerManager.isLiveStream) {
                    try {
                        viewModel.playerManager.player?.seekToDefaultPosition()
                    } catch (_: Throwable) {}
                }
                viewModel.playerManager.play()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                unregisterReceiver(pipActionReceiver)
            } catch (_: Exception) {}
        }
        if (::orientationManager.isInitialized) {
            orientationManager.dispose()
        }
        if (isFinishing && ::viewModel.isInitialized) {
            viewModel.playerManager.release()
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (!::viewModel.isInitialized) return super.dispatchKeyEvent(event)

        if (event.action == android.view.KeyEvent.ACTION_UP) {
            if (consumedDownKeys.remove(event.keyCode)) {
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        val playerScreen = viewModel.currentScreen.value as? Screen.Player
        val isPlayerScreen = playerScreen != null
        val isLivePlayerScreen = playerScreen?.isLive == true

        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_0,
                android.view.KeyEvent.KEYCODE_1,
                android.view.KeyEvent.KEYCODE_2,
                android.view.KeyEvent.KEYCODE_3,
                android.view.KeyEvent.KEYCODE_4,
                android.view.KeyEvent.KEYCODE_5,
                android.view.KeyEvent.KEYCODE_6,
                android.view.KeyEvent.KEYCODE_7,
                android.view.KeyEvent.KEYCODE_8,
                android.view.KeyEvent.KEYCODE_9,
                android.view.KeyEvent.KEYCODE_NUMPAD_0,
                android.view.KeyEvent.KEYCODE_NUMPAD_1,
                android.view.KeyEvent.KEYCODE_NUMPAD_2,
                android.view.KeyEvent.KEYCODE_NUMPAD_3,
                android.view.KeyEvent.KEYCODE_NUMPAD_4,
                android.view.KeyEvent.KEYCODE_NUMPAD_5,
                android.view.KeyEvent.KEYCODE_NUMPAD_6,
                android.view.KeyEvent.KEYCODE_NUMPAD_7,
                android.view.KeyEvent.KEYCODE_NUMPAD_8,
                android.view.KeyEvent.KEYCODE_NUMPAD_9 -> {
                    // Yalnızca tam ekran canlı yayın oynatıcısında yakala; film/dizi ve arama alanlarına bırak
                    if (isLivePlayerScreen) {
                        val digit = if (event.keyCode in android.view.KeyEvent.KEYCODE_NUMPAD_0..android.view.KeyEvent.KEYCODE_NUMPAD_9) {
                            event.keyCode - android.view.KeyEvent.KEYCODE_NUMPAD_0
                        } else {
                            event.keyCode - android.view.KeyEvent.KEYCODE_0
                        }
                        // Basılı tutulan tuş tekrar sayılmaz (tuş yine tüketilir)
                        if (event.repeatCount == 0) viewModel.onNumericKeyPressed(digit)
                        consumedDownKeys.add(event.keyCode)
                        return true
                    }
                }
                android.view.KeyEvent.KEYCODE_ENTER,
                android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (isLivePlayerScreen && viewModel.isZapperActive.value) {
                        viewModel.executeZapperSwitch()
                        consumedDownKeys.add(event.keyCode)
                        return true
                    }
                    if (isLivePlayerScreen && event.repeatCount == 0) {
                        event.startTracking()
                    }
                }
                android.view.KeyEvent.KEYCODE_CHANNEL_UP,
                android.view.KeyEvent.KEYCODE_PAGE_UP -> {
                    if (isLivePlayerScreen) {
                        viewModel.zapNextChannel(playerScreen.streamId)
                        consumedDownKeys.add(event.keyCode)
                        return true
                    }
                }
                android.view.KeyEvent.KEYCODE_CHANNEL_DOWN,
                android.view.KeyEvent.KEYCODE_PAGE_DOWN -> {
                    if (isLivePlayerScreen) {
                        viewModel.zapPreviousChannel(playerScreen.streamId)
                        consumedDownKeys.add(event.keyCode)
                        return true
                    }
                }
                android.view.KeyEvent.KEYCODE_LAST_CHANNEL,
                android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    if (isLivePlayerScreen) {
                        viewModel.zapRecall()
                        consumedDownKeys.add(event.keyCode)
                        return true
                    }
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (isPlayerScreen) {
                        if (event.repeatCount == 0) viewModel.playerManager.togglePlayPause()
                        consumedDownKeys.add(event.keyCode)
                        return true
                    }
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    if (isPlayerScreen) {
                        if (event.repeatCount == 0) viewModel.playerManager.play()
                        consumedDownKeys.add(event.keyCode)
                        return true
                    }
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    if (isPlayerScreen) {
                        if (event.repeatCount == 0) viewModel.playerManager.pause()
                        consumedDownKeys.add(event.keyCode)
                        return true
                    }
                }
                android.view.KeyEvent.KEYCODE_MEDIA_STOP -> {
                    if (isPlayerScreen) {
                        // Filmde duraklatılır: tamamen durunca görüntü donuyor, oynatma düğmeleri açılmıyordu
                        if (isLivePlayerScreen) viewModel.playerManager.stop() else viewModel.playerManager.pause()
                        consumedDownKeys.add(event.keyCode)
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
            keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) {
            val isLivePlayer = ::viewModel.isInitialized &&
                (viewModel.currentScreen.value as? Screen.Player)?.isLive == true
            if (isLivePlayer && event.repeatCount == 0) {
                event.startTracking()
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
            keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) {
            val isLivePlayer = ::viewModel.isInitialized &&
                (viewModel.currentScreen.value as? Screen.Player)?.isLive == true
            if (isLivePlayer) {
                viewModel.zapRecall()
                consumedDownKeys.add(keyCode)
                return true
            }
        }
        return super.onKeyLongPress(keyCode, event)
    }

    companion object {
        const val ACTION_PIP_PLAY_PAUSE = "com.tivimax.player.PIP_PLAY_PAUSE"

        fun calculatePipAspectRatio(player: androidx.media3.common.Player?): Rational {
            val size = player?.videoSize
            if (size != null && size.width > 0 && size.height > 0) {
                val par = if (size.pixelWidthHeightRatio > 0f && size.pixelWidthHeightRatio.isFinite()) {
                    size.pixelWidthHeightRatio
                } else {
                    1f
                }
                val w = kotlin.math.round(size.width * par).toInt().coerceAtLeast(1)
                val h = size.height
                val ratio = w.toFloat() / h.toFloat()
                if (ratio in 0.42f..2.38f) {
                    return Rational(w, h)
                }
            }
            return Rational(16, 9)
        }

        fun createPipPlayPauseAction(context: Context, isPlaying: Boolean): RemoteAction? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
            val iconRes = if (isPlaying) {
                android.R.drawable.ic_media_pause
            } else {
                android.R.drawable.ic_media_play
            }
            val title = if (isPlaying) "Duraklat" else "Oynat"
            val intent = Intent(ACTION_PIP_PLAY_PAUSE).setPackage(context.packageName)
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(context, 101, intent, flags)
            return RemoteAction(
                Icon.createWithResource(context, iconRes),
                title,
                title,
                pendingIntent
            )
        }
    }
}
