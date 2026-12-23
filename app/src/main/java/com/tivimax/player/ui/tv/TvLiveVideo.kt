package com.tivimax.player.ui.tv

import android.app.Activity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tivimax.player.R
import com.tivimax.player.player.AspectRatioMode
import com.tivimax.player.player.DelayedSubtitleController
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.player.forcedAspectBox
import com.tivimax.player.ui.player.rememberKeepScreenOn

private const val VIEW_TAG = "TvPlayerOverlay"

/** TV'de yayın sürerken ekranı açık tutar ve yayın başlayınca ekran yenileme hızını yayına uydurur. */
@Composable
internal fun TvScreenEffects(viewModel: MainViewModel, channelId: Int) {
    val playerManager = viewModel.playerManager
    val activity = LocalContext.current as? Activity
    val isPlaying by playerManager.isPlaying.collectAsState()
    val diagnostics by playerManager.streamDiagnostics.collectAsState()
    val playerInstanceVersion by playerManager.playerInstanceVersion.collectAsState()

    val keepScreenAwake = rememberKeepScreenOn(playerManager)

    DisposableEffect(activity, keepScreenAwake) {
        val window = activity?.window
        if (keepScreenAwake) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (keepScreenAwake) window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    DisposableEffect(activity) {
        onDispose { playerManager.resetAutoFrameRate(activity) }
    }
    LaunchedEffect(isPlaying, diagnostics.frameRate, diagnostics.resolution, channelId, playerInstanceVersion) {
        if (activity != null && isPlaying) playerManager.applyAutoFrameRate(activity)
    }
}

/**
 * Canlı yayının video yüzeyi. Kanal listesi açılınca aynı yüzey küçülür ([isCompact]);
 * yeni görüntüleyici kurulmadığı için yayın kesilmez.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun TvLiveVideo(viewModel: MainViewModel, isCompact: Boolean, modifier: Modifier = Modifier) {
    val playerManager = viewModel.playerManager
    val aspectRatio by playerManager.aspectRatio.collectAsState()
    val playerInstanceVersion by playerManager.playerInstanceVersion.collectAsState()
    val useTextureView by playerManager.useTextureView.collectAsState()
    val subtitleDelayMs by viewModel.subtitleDelayMs.collectAsState()
    val subtitleColor by viewModel.subtitleColor.collectAsState()
    val subtitleSize by viewModel.subtitleSize.collectAsState()
    val keepScreenAwake = rememberKeepScreenOn(playerManager)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val subtitles = remember { DelayedSubtitleController(context, scope) }
    var playerView by remember { mutableStateOf<PlayerView?>(null) }

    DisposableEffect(subtitles) { onDispose { subtitles.detach() } }

    LaunchedEffect(playerView, playerInstanceVersion) {
        val view = playerView ?: return@LaunchedEffect
        val player = playerManager.player ?: playerManager.initializePlayer(isLive = true)
        playerManager.attachView(view, isPrimary = true, tag = "$VIEW_TAG-bind")
        try {
            subtitles.attach(view, player)
            subtitles.updateDelay(subtitleDelayMs)
            subtitles.updateStyle(subtitleColor, subtitleSize)
        } catch (_: Throwable) {}
    }
    LaunchedEffect(playerView, subtitleDelayMs) {
        if (playerView != null) try { subtitles.updateDelay(subtitleDelayMs) } catch (_: Throwable) {}
    }
    LaunchedEffect(playerView, subtitleColor, subtitleSize) {
        if (playerView != null) try { subtitles.updateStyle(subtitleColor, subtitleSize) } catch (_: Throwable) {}
    }

    key(useTextureView) {
        AndroidView(
            factory = { ctx ->
                val layoutRes = if (useTextureView) R.layout.player_texture_view else R.layout.player_surface_view
                val view = LayoutInflater.from(ctx).inflate(layoutRes, null, false) as PlayerView
                view.apply {
                    useController = false
                    keepScreenOn = keepScreenAwake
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
                    val player = playerManager.player ?: playerManager.initializePlayer(isLive = true)
                    playerManager.attachView(this, isPrimary = true, tag = VIEW_TAG)
                    try {
                        subtitles.attach(this, player)
                        subtitles.updateDelay(subtitleDelayMs)
                        subtitles.updateStyle(subtitleColor, subtitleSize)
                    } catch (_: Throwable) {}
                }
                playerView = view
                view
            },
            update = { view ->
                if (view.keepScreenOn != keepScreenAwake) view.keepScreenOn = keepScreenAwake
                // G-042: En-boy oranı (telefon oynatıcısıyla aynı eşleme); küçük görüntüde oran korunur
                val (resizeMode, scaleX, scaleY) = when (if (isCompact) AspectRatioMode.FIT else aspectRatio) {
                    AspectRatioMode.FIT -> Triple(AspectRatioFrameLayout.RESIZE_MODE_FIT, 1.0f, 1.0f)
                    AspectRatioMode.FILL -> Triple(AspectRatioFrameLayout.RESIZE_MODE_FILL, 1.0f, 1.0f)
                    AspectRatioMode.ZOOM -> Triple(AspectRatioFrameLayout.RESIZE_MODE_ZOOM, 1.18f, 1.18f)
                    AspectRatioMode.RATIO_16_9 -> Triple(AspectRatioFrameLayout.RESIZE_MODE_FILL, 1.0f, 1.0f)
                    AspectRatioMode.RATIO_4_3 -> Triple(AspectRatioFrameLayout.RESIZE_MODE_FILL, 1.0f, 1.0f)
                }
                if (view.resizeMode != resizeMode) view.resizeMode = resizeMode
                if (view.scaleX != scaleX || view.scaleY != scaleY) {
                    view.scaleX = scaleX
                    view.scaleY = scaleY
                }
            },
            onRelease = { view ->
                if (playerView === view) playerView = null
                subtitles.detach()
                playerManager.detachView(view, tag = VIEW_TAG)
            },
            modifier = if (isCompact) modifier.fillMaxSize() else modifier.fillMaxSize().forcedAspectBox(aspectRatio)
        )
    }
}
