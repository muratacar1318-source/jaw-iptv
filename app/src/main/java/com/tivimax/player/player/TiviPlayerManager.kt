package com.tivimax.player.player

import android.app.Activity
import android.content.Context
import android.os.Build
import android.util.Log
import com.tivimax.player.BuildConfig
import com.tivimax.player.data.m3u.StreamAddress
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import com.tivimax.player.util.PlaybackEventLog
import com.tivimax.player.util.UserMessages
import com.tivimax.player.util.isTvDevice
import androidx.annotation.OptIn
import androidx.core.view.doOnAttach
import androidx.media3.ui.PlayerView
import java.lang.ref.WeakReference
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import com.tivimax.player.data.network.BoundedDns
import com.tivimax.player.data.network.StreamingHttpClient
import com.tivimax.player.data.network.isServerUnreachable
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import android.os.SystemClock
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class AspectRatioMode {
    FIT,        // Orijinal en-boy oranını korur
    FILL,       // Ekranı doldurur (kırpma yapabilir)
    ZOOM,       // Yakınlaştırma
    RATIO_16_9, // 16:9 sabit oran
    RATIO_4_3   // 4:3 klasik oran
}

data class TrackInfo(
    val id: String,
    val name: String,
    val language: String,
    val isSelected: Boolean,
    val formatIndex: Int,
    val groupIndex: Int
)

data class StreamDiagnostics(
    val resolution: String = "",
    val frameRate: String = "",
    val videoCodec: String = "",
    val audioCodec: String = "",
    val bitrate: String = "",
    val bufferHealthSecs: String = "",
    val resolutionBadge: String = "",
    val frameRateBadge: String = "",
    val videoCodecBadge: String = "",
    val audioCodecBadge: String = ""
)

@OptIn(UnstableApi::class)
class TiviPlayerManager(private val context: Context) {

    companion object {
        private const val TAG_TIMING = "VodTiming"
        const val USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20"

        fun extractHttpStatusCode(error: PlaybackException): Int? {
            var cause: Throwable? = error.cause
            while (cause != null) {
                if (cause is HttpDataSource.InvalidResponseCodeException) {
                    return cause.responseCode
                }
                cause = cause.cause
            }
            return null
        }

        fun maskUrl(url: String): String {
            if (url.isBlank()) return url
            var masked = StreamAddress.parse(url).url // yayın başlıkları loga yazılmaz
            // Basic auth in authority: http://user:pass@host:port/
            masked = masked.replace(Regex("""(https?://)[^:/@]+:[^@]+@"""), "$1***:***@")
            // Xtream path format: http://host:port/(live|movie|series)/username/password/...
            masked = masked.replace(Regex("""(https?://[^/]+/(?:live|movie|series)/)[^/]+/[^/]+(/.*)?"""), "$1***/***$2")
            // Query parameters: user, username, pass, password, token
            masked = masked.replace(Regex("""(?i)(username|password|user|pass|token)=([^&]+)"""), "$1=***")
            return masked
        }

        fun getDataTypeName(dataType: Int): String = when (dataType) {
            C.DATA_TYPE_UNKNOWN -> "UNKNOWN"
            C.DATA_TYPE_MEDIA -> "MEDIA"
            C.DATA_TYPE_MEDIA_INITIALIZATION -> "INIT"
            C.DATA_TYPE_DRM -> "DRM"
            C.DATA_TYPE_MANIFEST -> "MANIFEST"
            C.DATA_TYPE_TIME_SYNCHRONIZATION -> "TIME_SYNC"
            C.DATA_TYPE_AD -> "AD"
            else -> "DATA_TYPE_$dataType"
        }
    }

    private var playerLoadControlIsLive: Boolean? = null
    @Volatile
    private var playStartElapsedMs: Long = 0L

    private var rebufferCount: Int = 0
    @Volatile
    private var hasRenderedFirstFrameOrReady: Boolean = false
    private var firstUrlAuthRetried: Boolean = false
    private var seekStartMs: Long = 0L
    private var seekTargetMs: Long = 0L

    var onVodAuthErrorCallback: ((httpCode: Int) -> Unit)? = null
    var onVodPlaybackSuccessCallback: (() -> Unit)? = null

    private fun timingOffsetMs(): Long {
        val start = playStartElapsedMs
        return if (start == 0L) 0L else (SystemClock.elapsedRealtime() - start)
    }

    private val timingAnalyticsListener by lazy {
        object : AnalyticsListener {
            override fun onLoadStarted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData
            ) {
                if (BuildConfig.DEBUG) {
                    val reqHost = loadEventInfo.dataSpec.uri.host ?: loadEventInfo.dataSpec.uri.authority ?: "unknown"
                    val path = loadEventInfo.uri.path ?: loadEventInfo.dataSpec.uri.path ?: ""
                    val ext = path.substringBefore('?').substringAfterLast('.', "")
                    val extStr = if (ext.isNotEmpty()) ".$ext" else ""
                    Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] onLoadStarted: dataType=${getDataTypeName(mediaLoadData.dataType)}, host=$reqHost$extStr")
                }
            }

            override fun onLoadCompleted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData
            ) {
                if (BuildConfig.DEBUG) {
                    val reqHost = loadEventInfo.dataSpec.uri.host ?: loadEventInfo.dataSpec.uri.authority ?: "unknown"
                    val loadedHost = loadEventInfo.uri.host ?: loadEventInfo.uri.authority ?: reqHost
                    val path = loadEventInfo.uri.path ?: loadEventInfo.dataSpec.uri.path ?: ""
                    val ext = path.substringBefore('?').substringAfterLast('.', "")
                    val extStr = if (ext.isNotEmpty()) ".$ext" else ""
                    val redirectInfo = if (loadedHost != reqHost) " [REDIRECT: $reqHost -> $loadedHost]" else ""
                    Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] onLoadCompleted: dataType=${getDataTypeName(mediaLoadData.dataType)}, duration=${loadEventInfo.loadDurationMs}ms, bytes=${loadEventInfo.bytesLoaded}, host=$loadedHost$extStr$redirectInfo")
                }
            }

            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData,
                error: java.io.IOException,
                wasCanceled: Boolean
            ) {
                if (BuildConfig.DEBUG) {
                    val host = loadEventInfo.uri.host ?: "unknown"
                    val path = loadEventInfo.uri.path ?: ""
                    val ext = path.substringBefore('?').substringAfterLast('.', "")
                    val extStr = if (ext.isNotEmpty()) ".$ext" else ""
                    Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] onLoadError: dataType=${getDataTypeName(mediaLoadData.dataType)}, host=$host$extStr, error=${error.message}, canceled=$wasCanceled")
                }
            }

            override fun onPlaybackStateChanged(
                eventTime: AnalyticsListener.EventTime,
                state: Int
            ) {
                if (BuildConfig.DEBUG) {
                    when (state) {
                        Player.STATE_BUFFERING -> {
                            val offset = timingOffsetMs()
                            if (hasRenderedFirstFrameOrReady && offset <= 60_000L) {
                                rebufferCount++
                                Log.d(TAG_TIMING, "[+${offset}ms] rebuffer#$rebufferCount at +${offset}ms")
                            } else {
                                Log.d(TAG_TIMING, "[+${offset}ms] onPlaybackStateChanged: BUFFERING")
                            }
                        }
                        Player.STATE_READY -> Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] onPlaybackStateChanged: READY")
                        Player.STATE_ENDED -> Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] onPlaybackStateChanged: ENDED")
                        Player.STATE_IDLE -> Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] onPlaybackStateChanged: IDLE")
                    }
                }
            }

            override fun onVideoInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: androidx.media3.common.Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
            ) {
                if (BuildConfig.DEBUG && dbgFormatMs < 0) {
                    dbgFormatMs = timingOffsetMs()
                    dbgCodec = format.sampleMimeType ?: ""
                    publishStartupDebug()
                }
            }

            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                if (BuildConfig.DEBUG) {
                    dbgDecoder = "$decoderName (${initializationDurationMs}ms)"
                    publishStartupDebug()
                }
            }

            override fun onRenderedFirstFrame(
                eventTime: AnalyticsListener.EventTime,
                output: Any,
                renderTimeMs: Long
            ) {
                if (BuildConfig.DEBUG) {
                    if (dbgFirstFrameMs < 0) {
                        dbgFirstFrameMs = timingOffsetMs()
                        publishStartupDebug()
                    }
                    val totalMs = timingOffsetMs()
                    Log.d(TAG_TIMING, "[+${totalMs}ms] ★★★ onRenderedFirstFrame: İLK KARE ÇİZİLDİ! (Toplam açılış süresi: ${totalMs}ms, renderTime: ${renderTimeMs}ms) ★★★")
                }
            }

            override fun onPlayerError(
                eventTime: AnalyticsListener.EventTime,
                error: PlaybackException
            ) {
                if (BuildConfig.DEBUG) {
                    val nextFallback = if (fallbackAttempt + 1 < fallbackUrls.size) {
                        "Fallback denenecek: index=${fallbackAttempt + 1}/${fallbackUrls.size}"
                    } else {
                        "Başka fallback kalmadı (${fallbackAttempt + 1}/${fallbackUrls.size})"
                    }
                    Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] onPlayerError: [${error.errorCodeName}] (${error.errorCode}) ${error.message}. $nextFallback")
                }
            }
        }
    }

    private var exoPlayer: ExoPlayer? = null
    val player: ExoPlayer? get() = exoPlayer

    /** Kullanıcı izlemek istiyor mu? Yüklenirken ve yeniden bağlanırken de true döner. */
    val isPlaybackRequested: Boolean
        get() {
            val p = exoPlayer ?: return false
            if (!p.playWhenReady) return false
            return when (p.playbackState) {
                Player.STATE_ENDED -> false
                Player.STATE_IDLE -> pendingRetryJob?.isActive == true || liveSuspendedInBackground
                else -> true
            }
        }

    private var activePlayerView: WeakReference<PlayerView>? = null
    private var isCurrentOwnerPrimary: Boolean = false
    private var pendingSecondaryView: WeakReference<PlayerView>? = null

    /**
     * Video yüzeyini tek sahipli olarak yönetir.
     * Tam ekran oynatıcılar (isPrimary = true), önizleme görünümlerine göre önceliklidir.
     */
    fun attachView(view: PlayerView, isPrimary: Boolean = false, tag: String = "") {
        var oldView = activePlayerView?.get()
        if (oldView == null || (oldView != view && !oldView.isAttachedToWindow)) {
            if (oldView != null && oldView != view) {
                if (BuildConfig.DEBUG) {
                    Log.d("VideoTarget", "[+${timingOffsetMs()}ms] attachView: eski görünüm pencereden ayrılmış (detached), sahiplik sıfırlandı (oldView=$oldView)")
                }
                oldView.player = null
                activePlayerView = null
            }
            isCurrentOwnerPrimary = false
            oldView = null
        }

        // Öncelik kuralı: tam ekran oynatıcı açıkken önizleme görünümleri yüzeyi ALAMAZ
        if (!isPrimary && isCurrentOwnerPrimary && oldView != null && oldView != view) {
            pendingSecondaryView = WeakReference(view)
            if (BuildConfig.DEBUG) {
                Log.d("VideoTarget", "[+${timingOffsetMs()}ms] attachView REDDEDİLDİ: tag='$tag' isPrimary=false ancak aktif sahip zaten tam ekran (oldView=$oldView). Pending olarak kaydedildi.")
            }
            return
        }

        if (pendingSecondaryView?.get() == view || isPrimary) {
            pendingSecondaryView = null
        }

        val currentPlayer = exoPlayer ?: initializePlayer()

        if (BuildConfig.DEBUG) {
            Log.d("VideoTarget", "[+${timingOffsetMs()}ms] attachView: tag='$tag', isPrimary=$isPrimary, oldView=$oldView, newView=$view, player=$currentPlayer")
        }

        if (oldView != null && oldView != view) {
            PlayerView.switchTargetView(currentPlayer, oldView, view)
        } else {
            if (view.player != currentPlayer) {
                view.player = currentPlayer
            }
        }

        activePlayerView = WeakReference(view)
        isCurrentOwnerPrimary = isPrimary
    }

    fun detachView(view: PlayerView, tag: String = "") {
        val currentOwner = activePlayerView?.get()
        if (BuildConfig.DEBUG) {
            Log.d("VideoTarget", "[+${timingOffsetMs()}ms] detachView: tag='$tag', view=$view, currentOwner=$currentOwner, isOwner=${currentOwner == view}")
        }

        // Bir önizleme görünümü detachView ile ayrılırken pending ise, pending'i temizle
        if (pendingSecondaryView?.get() == view) {
            pendingSecondaryView = null
        }

        // SADECE görünüm o anki sahipse view.player = null ve sahibi temizle
        if (currentOwner == view || currentOwner == null) {
            val wasPrimary = isCurrentOwnerPrimary
            if (currentOwner == view) {
                view.player = null
            }
            activePlayerView = null
            isCurrentOwnerPrimary = false

            // Ayrılan görünüm primary sahip ise ve pendingSecondaryView hâlâ geçerliyse yüzeyi hemen ona devret
            if (wasPrimary) {
                val pending = pendingSecondaryView?.get()
                pendingSecondaryView = null
                if (pending != null) {
                    if (pending.isAttachedToWindow) {
                        if (BuildConfig.DEBUG) {
                            Log.d("VideoTarget", "[+${timingOffsetMs()}ms] detachView: pending önizlemeye devredildi (pending=$pending)")
                        }
                        attachView(pending, isPrimary = false, tag = "pending-handover")
                    } else {
                        pending.doOnAttach {
                            if (isCurrentOwnerPrimary && activePlayerView?.get()?.isAttachedToWindow == true) {
                                if (BuildConfig.DEBUG) {
                                    Log.d("VideoTarget", "[+${timingOffsetMs()}ms] detachView: pending pencereye eklendi ancak aktif sahip primary, devredilmedi (pending=$it)")
                                }
                                return@doOnAttach
                            }
                            if (BuildConfig.DEBUG) {
                                Log.d("VideoTarget", "[+${timingOffsetMs()}ms] detachView: pending pencereye eklenince devredildi (pending=$it)")
                            }
                            attachView(it as PlayerView, isPrimary = false, tag = "pending-handover-onAttach")
                        }
                    }
                }
            }
        } else {
            if (BuildConfig.DEBUG) {
                Log.d("VideoTarget", "[+${timingOffsetMs()}ms] detachView YOK SAYILDI: tag='$tag', bu view artık sahip değil (sahip=$currentOwner)")
            }
        }
    }

    private var mediaSession: MediaSession? = null

    // İçerik kuşağı yalnız yeni içerikte artar; yedek adres ve yeniden deneme aynı içeriktir
    private var contentGeneration = 0L
    private var tracksAppliedGeneration = -1L
    private var ruleTurnedSubtitleOff = false
    private var trackResetPending = false
    private val trackChoices = TrackChoiceMemory()
    private var preferredAudioLang: String = "auto"
    private var preferredSubtitleLang: String = "auto"

    private var videoQuality = VideoQuality.AUTO

    /** Kalite sınırını oynayan yayına da hemen uygular; tek kaliteli yayın etkilenmez. */
    fun setVideoQuality(quality: VideoQuality) {
        if (videoQuality == quality) return
        videoQuality = quality
        trackSelector.setParameters(fillVideoQuality(trackSelector.buildUponParameters()))
        (secondaryExoPlayer?.trackSelector as? DefaultTrackSelector)?.let {
            it.setParameters(fillSecondaryVideoQuality(it.buildUponParameters()))
        }
    }

    private fun fillVideoQuality(builder: DefaultTrackSelector.Parameters.Builder): DefaultTrackSelector.Parameters.Builder {
        val limit = videoQuality.maxHeight
        if (limit > 0) builder.setMaxVideoSize(Int.MAX_VALUE, limit) else builder.clearVideoSizeConstraints()
        return builder
    }

    /** İkinci ekran küçük olduğu için 720p'yi hiç aşmaz. */
    private fun fillSecondaryVideoQuality(builder: DefaultTrackSelector.Parameters.Builder): DefaultTrackSelector.Parameters.Builder {
        val limit = videoQuality.maxHeight.takeIf { it > 0 } ?: 720
        builder.setMaxVideoSize(1280, minOf(limit, 720))
        return builder
    }

    private fun fillTrackPreferences(builder: DefaultTrackSelector.Parameters.Builder): DefaultTrackSelector.Parameters.Builder {
        val text = TrackChoicePolicy.text(trackChoices.current, ruleTurnedSubtitleOff, preferredSubtitleLang)
        builder.setPreferredAudioLanguage(TrackChoicePolicy.audioLanguage(trackChoices.current, preferredAudioLang))
        builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, text.disabled)
        builder.setPreferredTextLanguage(text.language)
        return builder
    }

    private fun createTrackSelector(): DefaultTrackSelector {
        return DefaultTrackSelector(context).apply {
            val builder = buildUponParameters()
                .setExceedRendererCapabilitiesIfNecessary(true)
                .setExceedAudioConstraintsIfNecessary(true)
                .setTunnelingEnabled(false)
            fillTrackPreferences(builder)
            fillVideoQuality(builder)
            parameters = builder.build()
        }
    }

    private var trackSelector: DefaultTrackSelector = createTrackSelector()

    var currentPlayingUrl: String? = null
        private set

    private val _playerInstanceVersion = MutableStateFlow(0)
    val playerInstanceVersion: StateFlow<Int> = _playerInstanceVersion.asStateFlow()

    private val _useTextureView = MutableStateFlow(false)
    val useTextureView: StateFlow<Boolean> = _useTextureView.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    /** Oynat/duraklat düğmesine basılırsa duraklar mı? Yüklenirken de doğrudur; simge [togglePlayPause] ile aynı kurala uyar. */
    private val _showsPause = MutableStateFlow(false)
    val showsPause: StateFlow<Boolean> = _showsPause.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _reconnectStatus = MutableStateFlow<String?>(null)
    val reconnectStatus: StateFlow<String?> = _reconnectStatus.asStateFlow()

    private val _aspectRatio = MutableStateFlow(AspectRatioMode.FIT)
    val aspectRatio: StateFlow<AspectRatioMode> = _aspectRatio.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<TrackInfo>>(emptyList())
    val audioTracks: StateFlow<List<TrackInfo>> = _audioTracks.asStateFlow()

    /** Açık yayındaki görüntü yükseklikleri; yayın açılana kadar boştur. */
    private val _videoHeights = MutableStateFlow<List<Int>>(emptyList())
    val videoHeights: StateFlow<List<Int>> = _videoHeights.asStateFlow()

    private val _subtitleTracks = MutableStateFlow<List<TrackInfo>>(emptyList())
    val subtitleTracks: StateFlow<List<TrackInfo>> = _subtitleTracks.asStateFlow()

    // Stream Diagnostics HUD
    private val frameRateMeter = FrameRateMeter()
    private val _streamDiagnostics = MutableStateFlow(StreamDiagnostics())
    val streamDiagnostics: StateFlow<StreamDiagnostics> = _streamDiagnostics.asStateFlow()

    // Uyku Zamanlayıcısı
    private val _sleepTimerSeconds = MutableStateFlow<Int?>(null)
    val sleepTimerSeconds: StateFlow<Int?> = _sleepTimerSeconds.asStateFlow()
    private var sleepTimerJob: Job? = null

    // Ses Senkronizasyon Kayması (Milisaniye) - Uygulanmıyor: arayüzden kaldırıldı
    // Uygulanmıyor: arayüzden kaldırıldı
    private val _audioOffsetMs = MutableStateFlow(0L)
    val audioOffsetMs: StateFlow<Long> = _audioOffsetMs.asStateFlow()

    // Altyazı Gecikmesi (Milisaniye, 0..5000 ms, 100 ms adımlı)
    private val _subtitleDelayMs = MutableStateFlow(0L)
    val subtitleDelayMs: StateFlow<Long> = _subtitleDelayMs.asStateFlow()

    // Oynatma Hızı (0.75x, 1.0x, 1.25x, 1.5x, 2.0x)
    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    // --- ÇOKLU EKRAN (DUAL-VIEW / MULTI-SCREEN) ---
    var secondaryExoPlayer: ExoPlayer? = null
        private set
    private val _isDualViewActive = MutableStateFlow(false)
    val isDualViewActive: StateFlow<Boolean> = _isDualViewActive.asStateFlow()

    private val _isPrimaryAudioActive = MutableStateFlow(true)
    val isPrimaryAudioActive: StateFlow<Boolean> = _isPrimaryAudioActive.asStateFlow()

    private val _secondaryChannelTitle = MutableStateFlow("")
    val secondaryChannelTitle: StateFlow<String> = _secondaryChannelTitle.asStateFlow()

    private val _secondaryIsBuffering = MutableStateFlow(false)
    val secondaryIsBuffering: StateFlow<Boolean> = _secondaryIsBuffering.asStateFlow()

    /** Bütün denemeler tükenince ikinci pencerede kalan mesaj; [retrySecondary] ile yeniden denenir. */
    private val _secondaryErrorMessage = MutableStateFlow<String?>(null)
    val secondaryErrorMessage: StateFlow<String?> = _secondaryErrorMessage.asStateFlow()

    private val _isScreensSwapped = MutableStateFlow(false)
    val isScreensSwapped: StateFlow<Boolean> = _isScreensSwapped.asStateFlow()

    private var secondaryUrl: String = ""
    private var secondaryRetryAttempt = 0
    private var lastSecondaryRetryMs = 0L
    private var secondaryRetryJob: Job? = null

    private var currentUrl: String = ""
    var isLiveStream: Boolean = false
        private set
    private var positionJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var playbackGeneration: Long = 0L

    private val _bufferedPosition = MutableStateFlow(0L)
    val bufferedPosition: StateFlow<Long> = _bufferedPosition.asStateFlow()

    private var _vodBufferSeconds: Int = 180
    val vodBufferSecondsState = MutableStateFlow(180)

    private var _liveBufferSeconds: Int = 2
    val liveBufferSecondsState = MutableStateFlow(2)

    private var _decoderMode: String = "HARDWARE"
    val decoderModeState = MutableStateFlow("HARDWARE")

    private var builtDecoderMode: String? = null
    private var builtLiveBufferSec: Int? = null
    private var builtVodBufferSec: Int? = null

    private var isAfrEnabled: Boolean = true

    fun setAutoFrameRateEnabled(enabled: Boolean) {
        this.isAfrEnabled = enabled
    }

    // Hafif kip: ekran kipi değiştirme ve donmuş görüntü denetimi çalışmaz
    private var isLightMode: Boolean = false

    fun setLightModeEnabled(enabled: Boolean) {
        this.isLightMode = enabled
        if (enabled) cancelFrozenVideoWatchdog()
    }

    fun applyAutoFrameRate(activity: Activity?) {
        if (!isAfrEnabled || isLightMode || activity == null) return
        val window = activity.window ?: return
        val player = exoPlayer ?: return
        val vf = player.videoFormat ?: return
        val fps = vf.frameRate

        if (fps <= 0f) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val display = window.decorView.display ?: return
                val modes = display.supportedModes ?: return
                val current = display.mode ?: return
                val bestModeId = RefreshRatePicker.pick(
                    current = ModeInfo(current.modeId, current.physicalWidth, current.physicalHeight, current.refreshRate),
                    modes = modes.map { ModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) },
                    fps = fps
                )

                if (bestModeId != null) {
                    val params = window.attributes
                    params.preferredDisplayModeId = bestModeId
                    window.attributes = params
                    android.util.Log.i("JawIPTV", "AFR: Ekran yenileme hızı $fps FPS yayına göre eşlendi (kip $bestModeId).")
                }
            } catch (e: Exception) {
                android.util.Log.w("JawIPTV", "AFR modu değiştirme hatası", e)
            }
        }
    }

    fun resetAutoFrameRate(activity: Activity?) {
        if (activity == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val window = activity.window ?: return
                val params = window.attributes
                if (params.preferredDisplayModeId != 0) {
                    params.preferredDisplayModeId = 0
                    window.attributes = params
                    android.util.Log.i("JawIPTV", "AFR: Ekran yenileme hızı varsayılana sıfırlandı.")
                }
            } catch (e: Exception) {
                android.util.Log.w("JawIPTV", "AFR sıfırlama hatası", e)
            }
        }
    }

    fun setLiveBufferSeconds(seconds: Int) {
        val validSecs = seconds.coerceIn(2, 10)
        _liveBufferSeconds = validSecs
        liveBufferSecondsState.value = validSecs
    }

    fun setDecoderMode(mode: String) {
        val cleanMode = if (mode.equals("SOFTWARE", ignoreCase = true)) "SOFTWARE" else "HARDWARE"
        if (_decoderMode != cleanMode) {
            _decoderMode = cleanMode
            decoderModeState.value = cleanMode
        }
    }

    fun setVodBufferSeconds(seconds: Int) {
        val validSecs = seconds.coerceIn(15, 300)
        _vodBufferSeconds = validSecs
        vodBufferSecondsState.value = validSecs
    }

    val streamingHttpClient: StreamingHttpClient by lazy {
        StreamingHttpClient(
            base = baseOkHttpClient,
            dns = BoundedDns.instance
        )
    }

    val baseOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(BoundedDns.instance)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
    val okHttpClient: OkHttpClient get() = streamingHttpClient.client

    // Ana oynatıcıya gelen bayt sayısı: yavaş ama ilerleyen film açılışı takılmış sayılmasın
    private val receivedBytes = AtomicLong()
    private val receivedBytesListener = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            receivedBytes.addAndGet(bytesTransferred.toLong())
        }
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
    }

    /** User-Agent, [applyHeaders] ile kanala göre değişebilsin diye setUserAgent yerine başlık olarak verilir. */
    private fun createHttpFactory(transferListener: TransferListener? = null): OkHttpDataSource.Factory =
        OkHttpDataSource.Factory(streamingHttpClient.client)
            .setDefaultRequestProperties(mapOf("User-Agent" to USER_AGENT))
            .setTransferListener(transferListener)

    private val mainHttpFactory by lazy { createHttpFactory(receivedBytesListener) }

    /** Yayının istediği başlıkları bundan sonraki isteklere uygular; önceki yayının başlıkları kalmaz. */
    private fun OkHttpDataSource.Factory.applyHeaders(address: StreamAddress) {
        setDefaultRequestProperties(mapOf("User-Agent" to USER_AGENT) + address.headers)
    }

    private class VodLoadErrorHandlingPolicy(
        private val minRetryCount: Int = 4
    ) : DefaultLoadErrorHandlingPolicy(minRetryCount) {

        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val code = findResponseCode(loadErrorInfo.exception)
            if (code != null) {
                if (code == 429 || code == 503 || code == 509 || code in 500..599) {
                    return when (loadErrorInfo.errorCount) {
                        1 -> 400L
                        2 -> 800L
                        3 -> 1500L
                        else -> 2500L
                    }
                }
                if (code == 403 || code == 404) {
                    return C.TIME_UNSET
                }
            }
            return super.getRetryDelayMsFor(loadErrorInfo)
        }

        override fun getMinimumLoadableRetryCount(dataType: Int): Int = minRetryCount

        private fun findResponseCode(throwable: Throwable?): Int? {
            var current = throwable
            while (current != null) {
                if (current is HttpDataSource.InvalidResponseCodeException) {
                    return current.responseCode
                }
                current = current.cause
            }
            return null
        }
    }

    /** Canlı açılışta "adres yok" yanıtı aynı adreste birkaç saniye yinelenmez; hata hemen gelir, yedeğe geçilir. */
    private inner class LiveLoadErrorHandlingPolicy : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val code = (loadErrorInfo.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            if (OpeningPolicy.shouldSkipToNextAddress(code, hasRenderedFirstFrameOrReady, hasNextAddress())) return C.TIME_UNSET
            return super.getRetryDelayMsFor(loadErrorInfo)
        }
    }

    private fun createLoadControl(isLive: Boolean): DefaultLoadControl {
        return if (isLive) {
            val liveBufferForPlayback = if (liveBufferSecondsState.value <= 2) 800 else liveBufferSecondsState.value * 1000
            // G-042: Takılmadan sonra en az 2,5 sn tamponla devam et (art arda takılmayı önler)
            val liveBufferForPlaybackAfterRebuffer = maxOf(2_500, if (liveBufferSecondsState.value <= 2) 1200 else liveBufferSecondsState.value * 1000 + 500)
            // Az bellekli TV kutularında varsayılan sınır (~144 MB) fazla geliyor
            val liveTargetBufferBytes = (Runtime.getRuntime().maxMemory() / 5)
                .coerceIn(32L * 1024 * 1024, 80L * 1024 * 1024)
                .toInt()
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 10_000,
                    /* maxBufferMs = */ 30_000,
                    /* bufferForPlaybackMs = */ liveBufferForPlayback,
                    /* bufferForPlaybackAfterRebufferMs = */ liveBufferForPlaybackAfterRebuffer
                )
                .setTargetBufferBytes(liveTargetBufferBytes)
                .setPrioritizeTimeOverSizeThresholds(true)
                .setBackBuffer(10_000, true)
                .build()
        } else {
            val vodMinBufferMs = (_vodBufferSeconds * 1000).coerceAtLeast(15_000)
            val vodMaxBufferMs = (vodMinBufferMs * 2).coerceAtLeast(50_000).coerceAtMost(180_000)
            // G-045: Uzun ön yükleme cihaz belleğini aşmasın — bellek sınırına gelince süre dolmasa da durur
            val vodTargetBufferBytes = (Runtime.getRuntime().maxMemory() / 4)
                .coerceIn(32L * 1024 * 1024, 200L * 1024 * 1024)
                .toInt()
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ vodMinBufferMs,
                    /* maxBufferMs = */ vodMaxBufferMs,
                    /* bufferForPlaybackMs = */ 1_500,
                    /* bufferForPlaybackAfterRebufferMs = */ 2_500
                )
                .setTargetBufferBytes(vodTargetBufferBytes)
                .setPrioritizeTimeOverSizeThresholds(false)
                .setBackBuffer(BufferPolicy.vodBackBufferMs(vodTargetBufferBytes), true)
                .build()
        }
    }

    // Donanım çözücüsü bu içerikte iki kez hata verdi: içerik bitene dek görüntü yazılımla çözülür
    @Volatile
    private var softwareVideoForContent = false
    private var hardwareVideoErrors = 0

    /** Görüntüde yazılım çözücüleri başa alır; donanım çözücüleri yedek kalır, ses sırası değişmez. */
    private fun videoCodecSelector(softwareMode: Boolean) = MediaCodecSelector { mimeType, secure, tunneling ->
        val decoders = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)
        if (MimeTypes.isVideo(mimeType) && (softwareMode || softwareVideoForContent)) {
            DecoderPolicy.softwareFirst(decoders) { it.softwareOnly }
        } else {
            decoders
        }
    }

    private fun noteVideoDecoderError(error: PlaybackException, player: ExoPlayer) {
        if (_decoderMode == "SOFTWARE" || softwareVideoForContent) return
        val failedFormat = (error as? ExoPlaybackException)?.rendererFormat ?: return
        if (!MimeTypes.isVideo(failedFormat.sampleMimeType)) return
        hardwareVideoErrors++
        val height = failedFormat.height.takeIf { it > 0 } ?: player.videoFormat?.height ?: 0
        if (DecoderPolicy.shouldUseSoftware(hardwareVideoErrors, height)) {
            softwareVideoForContent = true
            PlaybackEventLog.add("çözücü", "donanım $hardwareVideoErrors kez hata verdi, görüntü yazılımla çözülecek")
        }
    }

    private var decoderRecoveryAttempt = 0
    private var lastDecoderRecoveryMs = 0L
    private var networkRecoveryAttempt = 0
    private var lastVodNetworkRecoveryPosMs = 0L
    private var liveEndRecoveries = 0
    private var lastLiveEndRecoveryMs = 0L
    private var behindLiveWindowRetries = 0
    private var isReconnecting = false
    // G-037: Planlanmış yeniden deneme işi (yeni kanal başlarken iptal edilir)
    private var pendingRetryJob: Job? = null

    // İlk kare takibi ve 9 sn TextureView yedek geçişi
    private var firstFrameRendered = false
    private var firstFrameFallbackJob: Job? = null

    // STATE_READY iken donmuş görüntü tespiti
    @Volatile
    private var lastVideoFrameElapsedMs: Long = 0L
    private var frozenVideoWatchdogJob: Job? = null
    private val videoFrameMetadataListener = VideoFrameMetadataListener { _, _, _, _ ->
        lastVideoFrameElapsedMs = SystemClock.elapsedRealtime()
    }

    // G-044: Canlı yayın takılma bekçisi — "yükleniyor"da uzun kalırsa aynı kanala yeniden bağlanır
    // G-058: Film/dizide de çalışır (ilk kare görüntülendikten sonra 15 sn); kalınan saniyeden yeniden bağlanır.
    // (Değişken adları canlı için yazıldığı gibi kaldı; canlı + film/dizi ortak kullanır.)
    private var liveStallJob: Job? = null
    private var liveStallRecoveries = 0
    // Donmuş görüntü ayrı sayılır: yeniden bağlanınca READY geldiği için takılma sayacı sıfırlanıyor
    private var frozenVideoRecoveries = 0
    private var lastFrozenVideoRecoveryMs = 0L

    private fun cancelFirstFrameFallbackTimer() {
        firstFrameFallbackJob?.cancel()
        firstFrameFallbackJob = null
    }

    private fun armFirstFrameFallbackTimer(player: ExoPlayer) {
        if (firstFrameRendered || _useTextureView.value) return
        if (firstFrameFallbackJob?.isActive == true) return
        val gen = playbackGeneration
        val urlAtArm = currentPlayingUrl ?: return
        firstFrameFallbackJob = scope.launch {
            while (isActive) {
                delay(9_000L)
                if (playbackGeneration != gen || exoPlayer !== player || currentPlayingUrl != urlAtArm) return@launch
                if (firstFrameRendered || _useTextureView.value || !player.playWhenReady) return@launch
                val state = player.playbackState
                val step = OpeningPolicy.surfaceStep(
                    isReady = state == Player.STATE_READY,
                    isBuffering = state == Player.STATE_BUFFERING,
                    hasVideoFormat = player.videoFormat != null,
                    hasVideoTrack = player.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO }
                )
                // Ağ yavaşken görüntü verisi henüz gelmemiştir; suç yüzeyde değildir, yeniden beklenir
                if (step == OpeningPolicy.SurfaceStep.WAIT_AGAIN) continue
                if (step == OpeningPolicy.SurfaceStep.SWITCH) {
                    Log.w("JawIPTV", "9 sn boyunca ilk kare çizilemedi (state=$state); TextureView yedek yüzeyine geçiliyor.")
                    PlaybackEventLog.add("yüzey", "9 sn ilk kare yok, TextureView'a geçildi")
                    _useTextureView.value = true
                }
                return@launch
            }
        }
    }

    private fun cancelFrozenVideoWatchdog() {
        frozenVideoWatchdogJob?.cancel()
        frozenVideoWatchdogJob = null
    }

    private fun armFrozenVideoWatchdog() {
        cancelFrozenVideoWatchdog()
        if (isLightMode) return
        val playerAtArm = exoPlayer ?: return
        val urlAtArm = currentPlayingUrl ?: return
        val liveAtArm = isLiveStream
        val gen = playbackGeneration
        lastVideoFrameElapsedMs = SystemClock.elapsedRealtime()
        frozenVideoWatchdogJob = scope.launch {
            while (isActive) {
                delay(2_000L)
                if (playbackGeneration != gen || exoPlayer !== playerAtArm || currentPlayingUrl != urlAtArm) return@launch
                if (isReconnecting || pendingRetryJob?.isActive == true) {
                    lastVideoFrameElapsedMs = SystemClock.elapsedRealtime()
                    continue
                }
                if (playerAtArm.playbackState != Player.STATE_READY || !playerAtArm.isPlaying) {
                    return@launch
                }
                // Ses-only radyo kanallarında videoFormat null olur; yanlış alarmı önle
                if (playerAtArm.videoFormat == null || !firstFrameRendered) {
                    lastVideoFrameElapsedMs = SystemClock.elapsedRealtime()
                    continue
                }
                val sinceLastFrameMs = SystemClock.elapsedRealtime() - lastVideoFrameElapsedMs
                if (sinceLastFrameMs < 12_000L) continue

                // Son kurtarmadan sonra 60 sn sorunsuz görüntü geldiyse bu yeni bir donmadır
                if (lastVideoFrameElapsedMs - lastFrozenVideoRecoveryMs > 60_000L) frozenVideoRecoveries = 0
                if (frozenVideoRecoveries >= 3) {
                    playerAtArm.stop()
                    _isBuffering.value = false
                    _isPlaying.value = false
                    _reconnectStatus.value = null
                    _errorMessage.value = if (liveAtArm) {
                        "Görüntü dondu. Biraz sonra tekrar dene ya da başka bir kanal aç."
                    } else {
                        "Görüntü dondu. Biraz sonra tekrar dene."
                    }
                    return@launch
                }

                frozenVideoRecoveries++
                lastFrozenVideoRecoveryMs = SystemClock.elapsedRealtime()
                PlaybackEventLog.add("bekçi", "görüntü dondu (${sinceLastFrameMs} ms), deneme $frozenVideoRecoveries/3, evictAll")
                Log.w("JawIPTV", "STATE_READY iken görüntü ${sinceLastFrameMs}ms dondu, yeniden bağlanılıyor (Deneme $frozenVideoRecoveries/3)")
                _reconnectStatus.value = "Yayın yeniden bağlanıyor... ($frozenVideoRecoveries/3)"
                val pos = playerAtArm.currentPosition
                playerAtArm.stop()
                streamingHttpClient.evictAll()
                if (liveAtArm) {
                    playerAtArm.seekToDefaultPosition()
                } else {
                    playerAtArm.seekTo(pos)
                }
                playerAtArm.prepare()
                playerAtArm.play()
                return@launch
            }
        }
    }

    private fun cancelLiveStallWatchdog() {
        liveStallJob?.cancel()
        liveStallJob = null
    }

    private fun armLiveStallWatchdog() {
        cancelLiveStallWatchdog()
        val liveAtArm = isLiveStream
        // G-062: Son kullanıcı sarmasından bu yana geçen süre (hiç sarma olmadıysa null)
        val msSinceSeek = if (lastSeekTimestamp > 0L) System.currentTimeMillis() - lastSeekTimestamp else null
        val opened = hasRenderedFirstFrameOrReady
        val timeoutMs = StallPolicy.timeoutMs(liveAtArm, opened, msSinceSeek)
        val maxRecoveries = StallPolicy.maxRecoveries(liveAtArm, opened)
        val seekRelated = !liveAtArm && StallPolicy.isSeekRelated(msSinceSeek)
        val urlAtArm = currentPlayingUrl ?: return
        val playerAtArm = exoPlayer ?: return
        val gen = playbackGeneration
        liveStallJob = scope.launch {
            var stalledMs = 0L
            var lastBufferedDurationMs = playerAtArm.totalBufferedDuration
            var lastBytes = receivedBytes.get()
            while (stalledMs < timeoutMs) {
                val stepMs = minOf(1_000L, timeoutMs - stalledMs)
                delay(stepMs)
                if (playbackGeneration != gen || exoPlayer !== playerAtArm || isLiveStream != liveAtArm || currentPlayingUrl != urlAtArm) {
                    return@launch
                }
                // Aktif hata yeniden denemesi sürerken bekçi sayacını ertele
                if (isReconnecting || pendingRetryJob?.isActive == true) {
                    stalledMs = 0L
                    lastBufferedDurationMs = playerAtArm.totalBufferedDuration
                    continue
                }
                if (playerAtArm.playbackState != Player.STATE_BUFFERING || !playerAtArm.playWhenReady) {
                    return@launch
                }
                val curBuffered = playerAtArm.totalBufferedDuration
                val curBytes = receivedBytes.get()
                // Film/dizi açılışında gelen her bayt ilerlemedir: büyük dosyanın başlığı uzun sürebilir
                val isOpeningProgress = !liveAtArm && !opened && curBytes != lastBytes
                lastBytes = curBytes
                if (curBuffered - lastBufferedDurationMs >= 250L || isOpeningProgress) {
                    // Tampon dolmaya devam ediyor — takılma sayacını sıfırla
                    stalledMs = 0L
                    lastBufferedDurationMs = curBuffered
                } else {
                    stalledMs += stepMs
                    lastBufferedDurationMs = curBuffered
                }
            }

            if (playbackGeneration != gen || exoPlayer !== playerAtArm || isLiveStream != liveAtArm || currentPlayingUrl != urlAtArm) {
                return@launch
            }
            if (playerAtArm.playbackState != Player.STATE_BUFFERING || !playerAtArm.playWhenReady) return@launch
            if (isReconnecting || pendingRetryJob?.isActive == true) return@launch

            // Hiç açılmamış kanalda sunucu susuyorsa aynı adresi yinelemek yerine sıradaki denenir
            if (liveAtArm && !opened && hasNextAddress()) {
                liveStallRecoveries++
                fallbackAttempt++
                PlaybackEventLog.add("bekçi", "canlı açılmadı (${timeoutMs} ms), yedek akış $fallbackAttempt/${fallbackUrls.size}")
                Log.w("JawIPTV", "Canlı yayın ${timeoutMs}ms içinde açılmadı, sıradaki adrese geçiliyor")
                _reconnectStatus.value = "Yayın yeniden bağlanıyor..."
                playInternal(fallbackUrls[fallbackAttempt], isLive = true)
                return@launch
            }

            if (liveStallRecoveries >= maxRecoveries) {
                playerAtArm.stop()
                _isBuffering.value = false
                _isPlaying.value = false
                _reconnectStatus.value = null
                _errorMessage.value = if (liveAtArm) {
                    "Kanal şu an yanıt vermiyor. Biraz sonra tekrar dene ya da başka bir kanal aç."
                } else if (!opened) {
                    "Sunucu yanıt vermiyor. Biraz sonra tekrar dene."
                } else {
                    "Bağlantı çok yavaş. Biraz sonra tekrar dene."
                }
                return@launch
            }
            liveStallRecoveries++
            PlaybackEventLog.add("bekçi", "${if (liveAtArm) "canlı" else "film/dizi"} ${timeoutMs} ms takıldı, deneme $liveStallRecoveries/$maxRecoveries, sarmaya bağlı=$seekRelated, evictAll")
            if (liveAtArm) {
                android.util.Log.w("JawIPTV", "Canlı yayın ${timeoutMs}ms takıldı, yeniden bağlanılıyor (Deneme $liveStallRecoveries)")
                _reconnectStatus.value = "Yayın yeniden bağlanıyor... ($liveStallRecoveries/3)"
                playerAtArm.stop()
                streamingHttpClient.evictAll()
                playerAtArm.seekToDefaultPosition()
            } else {
                // G-058: Konum, durdurmadan ÖNCE alınır; kurtarma kalınan saniyeden devam eder
                // (izleme ilerlemesi kaydı ve altyazı gecikmesi etkilenmez).
                val pos = playerAtArm.currentPosition
                android.util.Log.w("JawIPTV", "Film/dizi ${timeoutMs}ms takıldı, yeniden bağlanılıyor (Deneme $liveStallRecoveries)")
                // G-062: Sarma kaynaklı kurtarmanın ilk denemesi sessiz (normal yükleniyor yuvarlağı görünür)
                if (!(seekRelated && liveStallRecoveries == 1)) {
                    _reconnectStatus.value = if (opened) "Bağlantı yenileniyor... ($liveStallRecoveries/3)" else "Bağlantı yenileniyor..."
                }
                playerAtArm.stop()
                streamingHttpClient.evictAll()
                playerAtArm.seekTo(pos)
            }
            playerAtArm.prepare()
            playerAtArm.play()
        }
    }

    // G-038: Açılış ölçümü (sadece geliştirici kurulumunda gösterilir)
    private var dbgFormatMs = -1L
    private var dbgCodec = ""
    private var dbgDecoder = ""
    private var dbgFirstFrameMs = -1L
    private val _startupDebugInfo = MutableStateFlow("")
    val startupDebugInfo: StateFlow<String> = _startupDebugInfo.asStateFlow()

    private fun publishStartupDebug() {
        val parts = mutableListOf<String>()
        if (dbgFormatMs >= 0) parts.add("biçim +${dbgFormatMs}ms ${dbgCodec.substringAfter('/')}")
        if (dbgDecoder.isNotBlank()) parts.add("çözücü $dbgDecoder")
        if (dbgFirstFrameMs >= 0) parts.add("ilk kare +${dbgFirstFrameMs}ms")
        _startupDebugInfo.value = parts.joinToString(" · ")
    }

    private fun hasPlayerConfigChanged(isLive: Boolean): Boolean {
        return (playerLoadControlIsLive != null && playerLoadControlIsLive != isLive) ||
            builtDecoderMode != _decoderMode ||
            (isLive && builtLiveBufferSec != _liveBufferSeconds) ||
            (!isLive && builtVodBufferSec != _vodBufferSeconds)
    }

    fun initializePlayer(isLive: Boolean = isLiveStream): ExoPlayer {
        var preservedView: PlayerView? = null
        if (exoPlayer != null) {
            if (hasPlayerConfigChanged(isLive)) {
                // Mod veya ayar değişti (Canlı <-> VOD, çözücü veya tampon):
                // Önce mevcut PlayerView'i eski player'dan ayır, activePlayerView referansını SİLME!
                if (BuildConfig.DEBUG) {
                    Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] initializePlayer: Mod/ayar değişti (live:$playerLoadControlIsLive->$isLive, dec:$builtDecoderMode->$_decoderMode, liveBuf:$builtLiveBufferSec->$_liveBufferSeconds, vodBuf:$builtVodBufferSec->$_vodBufferSeconds). Oynatıcı yeniden inşa ediliyor.")
                }
                val rawPreserved = activePlayerView?.get()
                rawPreserved?.player = null
                if (rawPreserved != null && rawPreserved.isAttachedToWindow) {
                    preservedView = rawPreserved
                } else if (rawPreserved != null) {
                    activePlayerView = null
                    isCurrentOwnerPrimary = false
                }
                exoPlayer?.clearVideoFrameMetadataListener(videoFrameMetadataListener)
                exoPlayer?.stop()
                exoPlayer?.clearMediaItems()
                exoPlayer?.release()
                exoPlayer = null
            } else {
                return exoPlayer!!
            }
        }

        playerLoadControlIsLive = isLive
        builtDecoderMode = _decoderMode
        builtLiveBufferSec = _liveBufferSeconds
        builtVodBufferSec = _vodBufferSeconds
        // Her yeni ExoPlayer örneği için taze DefaultTrackSelector oluştur (serbest bırakılmış player'dan yeniden kullanma)
        val freshTrackSelector = createTrackSelector()
        trackSelector = freshTrackSelector

        if (BuildConfig.DEBUG) {
            Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] initializePlayer: Yeni player oluşturuldu (createdWithLive=$isLive, decoder=$_decoderMode, LoadControl=${if (isLive) "CANLI(${_liveBufferSeconds}s)" else "VOD(${_vodBufferSeconds}s)"})")
        }

        val renderersFactory = DefaultRenderersFactory(context).apply {
            setEnableDecoderFallback(true)
            setExtensionRendererMode(if (_decoderMode == "SOFTWARE") DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            setMediaCodecSelector(videoCodecSelector(softwareMode = _decoderMode == "SOFTWARE"))
        }

        // G-042: TS yayınlarda IDR olmayan anahtar karelerden de başlayabilsin (kanal açılışı hızlanır)
        val extractorsFactory = androidx.media3.extractor.DefaultExtractorsFactory()
            .setTsExtractorFlags(
                androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS
            )
            .setTsExtractorTimestampSearchBytes(1800 * androidx.media3.extractor.ts.TsExtractor.TS_PACKET_SIZE)
        val mediaSourceFactory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, mainHttpFactory), extractorsFactory)
        mediaSourceFactory.setLoadErrorHandlingPolicy(if (isLive) LiveLoadErrorHandlingPolicy() else VodLoadErrorHandlingPolicy(4))

        val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(freshTrackSelector)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(createLoadControl(isLive))
            .setAudioAttributes(audioAttributes, true)
            // Kulaklık çıkınca ses hoparlörden sürmesin (TV'de ses çıkışı değişimi yayını durdurmasın)
            .setHandleAudioBecomingNoisy(!context.isTvDevice())
            .build()

        // Seçili hız yeni oynatıcıda da geçerli olsun (canlı her zaman 1x)
        if (!isLive) player.setPlaybackSpeed(_playbackSpeed.value)

        player.setVideoFrameMetadataListener(videoFrameMetadataListener)
        player.addAnalyticsListener(timingAnalyticsListener)

        player.addListener(object : Player.Listener {
            override fun onEvents(eventPlayer: Player, events: Player.Events) {
                if (exoPlayer === player) _showsPause.value = pressPauses(player)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (exoPlayer !== player) return
                PlaybackEventLog.add("durum", when (playbackState) {
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_ENDED -> "ENDED"
                    else -> "?"
                })
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        cancelFrozenVideoWatchdog()
                        _isBuffering.value = true
                        _errorMessage.value = null
                        armLiveStallWatchdog() // G-044
                        if (!firstFrameRendered && player.playWhenReady) {
                            armFirstFrameFallbackTimer(player)
                        }
                    }
                    Player.STATE_READY -> {
                        cancelLiveStallWatchdog() // G-044
                        liveStallRecoveries = 0
                        if (isLiveStream) {
                            networkRecoveryAttempt = 0
                            currentPlayingUrl?.let { liveAddressMemory.remember(requestedFirstUrl, it) }
                        }
                        _reconnectStatus.value = null
                        if (isLiveStream) {
                            player.setSeekParameters(SeekParameters.DEFAULT)
                        }
                        hasRenderedFirstFrameOrReady = true
                        _isBuffering.value = false
                        _duration.value = if (isLiveStream) 0L else player.duration.coerceAtLeast(0L)
                        _errorMessage.value = null
                        onVodPlaybackSuccessCallback?.invoke()
                        updateDiagnostics()
                        if (!firstFrameRendered && player.playWhenReady) {
                            armFirstFrameFallbackTimer(player)
                        }
                        if (player.isPlaying) {
                            armFrozenVideoWatchdog()
                        }
                        if (BuildConfig.DEBUG && !isLiveStream && seekStartMs > 0L) {
                            val duration = System.currentTimeMillis() - seekStartMs
                            Log.d(TAG_TIMING, "[VodTiming] Sarma tamamlandı: Hedef=${seekTargetMs}ms, Oynatma başlangıcı=${duration}ms")
                            seekStartMs = 0L
                        }
                    }
                    Player.STATE_ENDED -> {
                        cancelLiveStallWatchdog()
                        cancelFrozenVideoWatchdog()
                        cancelFirstFrameFallbackTimer()
                        if (isLiveStream) {
                            // Uzun süre sorunsuz oynadıktan sonraki kopuş yeni bir kopuştur
                            if (SystemClock.elapsedRealtime() - lastLiveEndRecoveryMs > 60_000L) liveEndRecoveries = 0
                            val retryDelayMs = LiveEndPolicy.retryDelayMs(liveEndRecoveries)
                            if (retryDelayMs == null && hasNextAddress()) {
                                lastLiveEndRecoveryMs = SystemClock.elapsedRealtime()
                                fallbackAttempt++
                                PlaybackEventLog.add("yeniden deneme", "canlı yayın bitti, yedek akış $fallbackAttempt/${fallbackUrls.size}")
                                _reconnectStatus.value = "Yayın yeniden bağlanıyor..."
                                playInternal(fallbackUrls[fallbackAttempt], isLive = true, autoPlay = player.playWhenReady)
                            } else if (retryDelayMs == null) {
                                _isBuffering.value = false
                                _isPlaying.value = false
                                _reconnectStatus.value = null
                                _errorMessage.value = "Yayın sona erdi veya bağlantı kesildi. Biraz sonra tekrar dene."
                            } else {
                                liveEndRecoveries++
                                lastLiveEndRecoveryMs = SystemClock.elapsedRealtime()
                                _isBuffering.value = true
                                _reconnectStatus.value = "Yayın yeniden bağlanıyor..."
                                val gen = playbackGeneration
                                val urlAtEnd = currentPlayingUrl
                                pendingRetryJob?.cancel()
                                pendingRetryJob = scope.launch {
                                    delay(retryDelayMs)
                                    if (playbackGeneration != gen || exoPlayer !== player || currentPlayingUrl != urlAtEnd) return@launch
                                    if (isLiveStream && player.playbackState == Player.STATE_ENDED) {
                                        PlaybackEventLog.add("yeniden deneme", "canlı yayın bitti, yeniden bağlanılıyor ($liveEndRecoveries/${LiveEndPolicy.MAX_RETRIES})")
                                        player.stop()
                                        streamingHttpClient.evictAll()
                                        player.seekToDefaultPosition()
                                        player.prepare()
                                        // Kullanıcı bu arada duraklattıysa yayın kendiliğinden başlamasın
                                        if (player.playWhenReady) player.play()
                                    }
                                }
                            }
                        } else {
                            _isBuffering.value = false
                            _isPlaying.value = false
                        }
                    }
                    Player.STATE_IDLE -> {
                        _isBuffering.value = false
                        cancelLiveStallWatchdog() // G-044
                        cancelFrozenVideoWatchdog()
                        cancelFirstFrameFallbackTimer()
                    }
                }
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                if (exoPlayer !== player) return
                updateDiagnostics()
            }

            override fun onRenderedFirstFrame() {
                if (exoPlayer !== player) return
                PlaybackEventLog.add("ilk kare")
                firstFrameRendered = true
                hasRenderedFirstFrameOrReady = true
                lastVideoFrameElapsedMs = SystemClock.elapsedRealtime()
                cancelFirstFrameFallbackTimer()
                if (isLiveStream) networkRecoveryAttempt = 0
                behindLiveWindowRetries = 0
                isReconnecting = false
                onVodPlaybackSuccessCallback?.invoke()
                updateDiagnostics()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (exoPlayer !== player) return
                _isPlaying.value = isPlaying
                if (isPlaying) {
                    lastVideoFrameElapsedMs = SystemClock.elapsedRealtime()
                    startPositionUpdates()
                    if (player.playbackState == Player.STATE_READY) {
                        armFrozenVideoWatchdog()
                    }
                } else {
                    stopPositionUpdates()
                    cancelFrozenVideoWatchdog()
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (exoPlayer !== player || !playWhenReady) return
                // Yüklenirken duraklatılınca bekçiler durur; sürdürülünce durum değişmediği için burada yeniden kurulur
                if (player.playbackState == Player.STATE_BUFFERING) armLiveStallWatchdog()
                if (!firstFrameRendered &&
                    (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY)
                ) {
                    armFirstFrameFallbackTimer(player)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (exoPlayer !== player) return
                _isBuffering.value = false
                cancelLiveStallWatchdog() // G-044: hata akışı kendi yeniden denemesini yapar
                cancelFrozenVideoWatchdog()
                cancelFirstFrameFallbackTimer()
                android.util.Log.e("JawIPTV", "Player error: ${error.errorCodeName} (${error.errorCode})", error)

                val httpStatusCode = extractHttpStatusCode(error)
                PlaybackEventLog.add("hata", "${error.errorCodeName} http=${httpStatusCode ?: "-"}")

                // SADECE isLive == false iken: İlk URL HTTP 403, 429 veya 509 ile başarısız olursa,
                // sonraki fallback uzantısına geçmeden ÖNCE aynı URL'yi 1.500 ms bekleyip bir kez daha dene.
                if (!isLiveStream && httpStatusCode != null && (httpStatusCode in listOf(403, 429, 509))) {
                    onVodAuthErrorCallback?.invoke(httpStatusCode)
                    if (fallbackAttempt == 0 && !firstUrlAuthRetried && fallbackUrls.isNotEmpty()) {
                        firstUrlAuthRetried = true
                        val currentPos = player.currentPosition
                        val sameUrl = fallbackUrls[0]
                        val gen = playbackGeneration
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] İlk VOD URL'si HTTP $httpStatusCode aldı (tek bağlantı emniyeti). 1500ms beklenip aynı URL tekrar deneniyor...")
                        }
                        PlaybackEventLog.add("yeniden deneme", "aynı akış 1,5 sn sonra (HTTP $httpStatusCode)")
                        pendingRetryJob?.cancel()
                        pendingRetryJob = scope.launch {
                            delay(1500L)
                            if (playbackGeneration != gen || exoPlayer !== player) return@launch
                            // Duraklatma isteği beklemeden SONRA okunur: arka plana geçilmişse film kendiliğinden başlamasın
                            playInternal(sameUrl, isLive = false, startPositionMs = currentPos, autoPlay = player.playWhenReady)
                        }
                        return
                    }
                }

                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && isLiveStream) {
                    if (behindLiveWindowRetries < 3) {
                        behindLiveWindowRetries++
                        PlaybackEventLog.add("yeniden deneme", "canlı pencere gerisinde ($behindLiveWindowRetries/3)")
                        player.seekToDefaultPosition()
                        player.prepare()
                        // Duraklatılmış yayın hata kurtarmasıyla kendiliğinden başlamasın
                        if (player.playWhenReady) player.play()
                        return
                    }
                }

                // Sayaç ilk karede sıfırlanmaz: aynı noktada bozuk yayın sonsuz yeniden bağlanıyordu
                if (SystemClock.elapsedRealtime() - lastDecoderRecoveryMs > 30_000L) decoderRecoveryAttempt = 0

                // Donanım veya yazılım dekoder çökmesinde (ERROR_CODE_DECODING_FAILED / INIT_FAILED) yayını kaldığı saniyeden otomatik kurtar
                if ((error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                     error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED) &&
                    decoderRecoveryAttempt < 3) {
                    decoderRecoveryAttempt++
                    noteVideoDecoderError(error, player)
                    lastDecoderRecoveryMs = SystemClock.elapsedRealtime()
                    PlaybackEventLog.add("yeniden deneme", "dekoder kurtarma $decoderRecoveryAttempt/3")
                    val currentPos = player.currentPosition
                    android.util.Log.w("JawIPTV", "Dekoder hatası algılandı, yayın ${currentPos}ms konumundan otomatik kurtarılıyor (Deneme $decoderRecoveryAttempt)...")
                    player.stop()
                    if (isLiveStream) {
                        streamingHttpClient.evictAll()
                        player.seekToDefaultPosition()
                    } else {
                        player.seekTo(currentPos)
                    }
                    player.prepare()
                    // Duraklatılmış içerik dekoder kurtarmasıyla kendiliğinden başlamasın
                    if (player.playWhenReady) player.play()
                    return
                }

                val failedUrl = currentPlayingUrl
                if (failedUrl != null && failedUrl.startsWith("http", ignoreCase = true) && OpeningPolicy.shouldRetryAsHls(
                        isUnrecognizedFormat = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                        isTypeKnown = resolveMimeType(failedUrl, isLiveStream) != null || OpeningPolicy.hasMediaExtension(StreamAddress.parse(failedUrl).url),
                        alreadyTried = hlsRetryUrl == failedUrl
                    )
                ) {
                    hlsRetryUrl = failedUrl
                    PlaybackEventLog.add("yeniden deneme", "biçim tanınmadı, HLS olarak deneniyor")
                    playInternal(
                        failedUrl,
                        isLive = isLiveStream,
                        startPositionMs = if (isLiveStream) 0L else player.currentPosition,
                        autoPlay = player.playWhenReady
                    )
                    return
                }

                val skipToNextAddress = isLiveStream &&
                    OpeningPolicy.shouldSkipToNextAddress(httpStatusCode, hasRenderedFirstFrameOrReady, hasNextAddress())
                // Bağlanıp yanıt vermeden kapatan sunucu da "bağlantı hatası" verir ama öteki uzantıyı açabilir
                val isUnreachable = generateSequence<Throwable>(error) { it.cause }.take(8).any(::isServerUnreachable)
                val isConnectionFailure = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT

                // Ağ Kopmalarında Exponential Backoff ile Otomatik Yeniden Bağlanma (Max 3 Deneme)
                // Oynamaya başlamış filmde ağ koparsa adres doğrudur: yedeğe geçmeden önce aynı adres denenir
                if (!skipToNextAddress && (isConnectionFailure ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) &&
                    (isLiveStream || (fallbackUrls.isEmpty() && httpStatusCode !in listOf(403, 429, 509)) ||
                        (httpStatusCode == null && hasRenderedFirstFrameOrReady))) {

                    // Film hep aynı yerde kopuyorsa sonsuz denenmesin: sayaç ancak konum 30 sn'den çok değişince sıfırlanır
                    if (!isLiveStream && kotlin.math.abs(player.currentPosition - lastVodNetworkRecoveryPosMs) > 30_000L) {
                        networkRecoveryAttempt = 0
                    }
                    if (networkRecoveryAttempt < 3 && !isReconnecting) {
                        isReconnecting = true
                        networkRecoveryAttempt++
                        val liveAtSchedule = isLiveStream
                        val currentPos = player.currentPosition
                        if (!liveAtSchedule) lastVodNetworkRecoveryPosMs = currentPos
                        val backoffDelay = when (networkRecoveryAttempt) {
                            1 -> 1500L
                            2 -> 3000L
                            else -> 5000L
                        }
                        
                        _reconnectStatus.value = if (liveAtSchedule && httpStatusCode != null && httpStatusCode in listOf(403, 429, 456, 458, 509)) {
                            "Sağlayıcı meşgul, kanal açılıyor... ($networkRecoveryAttempt/3)"
                        } else {
                            "Yayın yeniden bağlanıyor... ($networkRecoveryAttempt/3)"
                        }
                        val urlAtSchedule = currentPlayingUrl
                        val gen = playbackGeneration

                        pendingRetryJob?.cancel()
                        pendingRetryJob = scope.launch {
                            delay(backoffDelay)
                            // G-037: Bu arada başka kanala geçildiyse veya oynatıcı değiştiyse eski denemeyi yapma
                            if (playbackGeneration != gen || exoPlayer !== player || currentPlayingUrl != urlAtSchedule) {
                                isReconnecting = false
                                if (playbackGeneration == gen) {
                                    _reconnectStatus.value = null
                                }
                                return@launch
                            }
                            android.util.Log.w("JawIPTV", "Ağ koptu, yeniden bağlanılıyor (Deneme $networkRecoveryAttempt)...")
                            PlaybackEventLog.add("yeniden deneme", "ağ koptu, deneme $networkRecoveryAttempt")
                            player.stop()
                            streamingHttpClient.evictAll()
                            if (liveAtSchedule) {
                                player.seekToDefaultPosition()
                            } else {
                                // Bekleme sırasında sarıldıysa yeni konum korunur
                                player.seekTo(player.currentPosition)
                            }
                            player.prepare()
                            // Film: kullanıcı bu arada duraklattıysa duraklatılmış kalsın (canlıda da aynı)
                            if (player.playWhenReady) player.play()
                            isReconnecting = false
                        }
                        return
                    }
                }

                _reconnectStatus.value = null

                if (hasNextAddress() && OpeningPolicy.shouldTryOtherAddress(isLiveStream, isUnreachable, httpStatusCode)) {
                    val currentPos = if (isLiveStream) 0L else player.currentPosition
                    fallbackAttempt++
                    val nextUrl = fallbackUrls[fallbackAttempt]
                    PlaybackEventLog.add("yeniden deneme", "yedek akış $fallbackAttempt/${fallbackUrls.size}")
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] Fallback geçişi yapılıyor -> deneme=$fallbackAttempt/${fallbackUrls.size}")
                    }
                    // Yedek adrese kendiliğinden geçiş duraklatma isteğini ezmesin
                    playInternal(nextUrl, isLive = isLiveStream, startPositionMs = currentPos, autoPlay = player.playWhenReady)
                    return
                }

                // G-046: Kullanıcıya teknik kod gösterme; sade Türkçe mesaj
                val errorDesc = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "Bu yayın şu an açılamıyor. Biraz sonra tekrar dene ya da başka bir içerik seç."
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Sunucuya ulaşılamıyor. İnternetini kontrol edip tekrar dene."
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                        "Bu yayının biçimi cihazında desteklenmiyor."
                    else -> "Yayın oynatılamıyor. Biraz sonra tekrar dene."
                }
                _errorMessage.value = errorDesc
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (exoPlayer !== player) return
                extractTracks(tracks)
                updateDiagnostics()
            }
        })

        player.playWhenReady = true
        exoPlayer = player

        // Eğer önceden kayıtlı ve pencereye bağlı bir view varsa yeni player'ı hemen ona bağla (Canlı <-> VOD geçişinde siyah ekran olmasın)
        val activeTarget = preservedView ?: activePlayerView?.get()?.takeIf { it.isAttachedToWindow }
        if (activeTarget != null) {
            if (activeTarget.player != player) {
                activeTarget.player = player
            }
        } else {
            val pendingTarget = pendingSecondaryView?.get()?.takeIf { it.isAttachedToWindow }
            if (pendingTarget != null) {
                pendingSecondaryView = null
                activePlayerView = WeakReference(pendingTarget)
                isCurrentOwnerPrimary = false
                if (pendingTarget.player != player) {
                    pendingTarget.player = player
                }
                if (BuildConfig.DEBUG) {
                    Log.d("VideoTarget", "[+${timingOffsetMs()}ms] initializePlayer: yeni player bekleyen ikincil görünüme bağlandı (pending=$pendingTarget)")
                }
            }
        }

        _playerInstanceVersion.value = _playerInstanceVersion.value + 1
        
        // OS Entegrasyonu: PiP modu ve kilit ekranı oynatma kontrolleri için MediaSession
        val session = mediaSession
        if (session == null) {
            try {
                mediaSession = MediaSession.Builder(context, player)
                    .setId("jaw_${System.identityHashCode(this)}_${SystemClock.elapsedRealtime()}")
                    .build()
            } catch (e: Exception) {
                Log.w("JawIPTV", "MediaSession kurulamadı; oynatma devam ediyor", e)
            }
        } else if (session.player !== player) {
            session.player = player   // yeni ExoPlayer'a bağla (kapatılmış oynatıcıda kalmasın)
        }

        return player
    }

    private var fallbackUrls = mutableListOf<String>()
    private var fallbackAttempt = 0
    private val liveAddressMemory = LiveAddressMemory()
    private var requestedFirstUrl = ""
    // Türü adresinden anlaşılmayıp HLS olarak denenen adres; yeni açılış ve "Tekrar dene" normal türle başlar
    private var hlsRetryUrl: String? = null

    private fun hasNextAddress(): Boolean = fallbackAttempt + 1 < fallbackUrls.size

    private fun resolveMimeType(url: String, isLive: Boolean): String? {
        val lower = StreamAddress.parse(url).url.lowercase(java.util.Locale.US)
        val pathOnly = lower.substringBefore('?')
        return when {
            lower.contains(".m3u8") || lower.contains("output=m3u8") || lower.contains("format=m3u8") ->
                MimeTypes.APPLICATION_M3U8
            lower.contains(".mpd") ->
                MimeTypes.APPLICATION_MPD
            lower.startsWith("rtsp://") ->
                null
            pathOnly.endsWith(".ts") || lower.contains("output=ts") || lower.contains("format=ts") ->
                MimeTypes.VIDEO_MP2T
            isLive && isXtreamNumericLivePath(pathOnly) ->
                MimeTypes.VIDEO_MP2T
            else -> null
        }
    }

    private fun isXtreamNumericLivePath(lowerPath: String): Boolean {
        if (!lowerPath.contains("/live/")) return false
        val lastSegment = lowerPath.substringAfterLast('/')
        return lastSegment.isNotEmpty() && lastSegment.all { it.isDigit() }
    }

    fun playWithFallbacks(requestedUrls: List<String>, isLive: Boolean = false, startPositionMs: Long = 0L, t0Ms: Long = 0L, seriesId: Int? = null) {
        val urls = if (isLive) liveAddressMemory.order(requestedUrls) else requestedUrls
        val firstUrl = urls.firstOrNull() ?: ""
        val activePlayer = exoPlayer
        if (firstUrl.isNotBlank() &&
            firstUrl == currentPlayingUrl &&
            activePlayer != null &&
            activePlayer.playbackState != Player.STATE_IDLE &&
            activePlayer.playbackState != Player.STATE_ENDED &&
            !hasPlayerConfigChanged(isLive)
        ) {
            this.fallbackUrls = urls.toMutableList()
            this.fallbackAttempt = 0
            this.requestedFirstUrl = requestedUrls.firstOrNull() ?: ""
            this.isLiveStream = isLive
            if (!activePlayer.playWhenReady) {
                activePlayer.play()
            }
            if (BuildConfig.DEBUG) {
                Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] playWithFallbacks: Aynı URL zaten oynatılıyor, kesintisiz devam ediliyor.")
            }
            return
        }

        playbackGeneration++
        contentGeneration++
        trackChoices.startContent(isLive, seriesId)
        ruleTurnedSubtitleOff = false
        trackResetPending = true
        playStartElapsedMs = if (t0Ms > 0L) t0Ms else SystemClock.elapsedRealtime()
        rebufferCount = 0
        firstFrameRendered = false
        hasRenderedFirstFrameOrReady = false
        firstUrlAuthRetried = false
        softwareVideoForContent = false
        hardwareVideoErrors = 0
        // G-037: Önceki kanaldan kalan yeniden deneme işlerini iptal et, sayaçları sıfırla
        pendingRetryJob?.cancel()
        pendingRetryJob = null
        cancelLiveStallWatchdog() // G-044
        cancelFrozenVideoWatchdog()
        cancelFirstFrameFallbackTimer()
        liveStallRecoveries = 0
        liveEndRecoveries = 0
        frozenVideoRecoveries = 0
        behindLiveWindowRetries = 0
        networkRecoveryAttempt = 0
        decoderRecoveryAttempt = 0
        isReconnecting = false
        _reconnectStatus.value = null
        _useTextureView.value = false
        _currentPosition.value = 0L
        _duration.value = 0L
        _bufferedPosition.value = 0L
        _isPlaying.value = false
        // G-038: Açılış ölçümü sıfırla
        dbgFormatMs = -1L
        dbgCodec = ""
        dbgDecoder = ""
        dbgFirstFrameMs = -1L
        _startupDebugInfo.value = ""
        if (BuildConfig.DEBUG) {
            val masked = urls.map { maskUrl(it) }
            Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] playWithFallbacks: isLive=$isLive, urlCount=${urls.size}, startPositionMs=$startPositionMs, urls=$masked")
        }
        this.fallbackUrls = urls.toMutableList()
        this.fallbackAttempt = 0
        this.requestedFirstUrl = requestedUrls.firstOrNull() ?: ""
        this.hlsRetryUrl = null
        this.isLiveStream = isLive
        _errorMessage.value = null

        if (firstUrl.isBlank()) {
            // İçerik listeden kalkmış olabilir; siyah ekranda beklenmez, "Tekrar dene" de önceki içeriği açmaz
            currentUrl = ""
            _errorMessage.value = "Bu yayın şu an açılamıyor. Biraz sonra tekrar dene ya da başka bir içerik seç."
            return
        }
        playInternal(firstUrl, isLive, startPositionMs)
    }

    fun play(url: String, isLive: Boolean = false, startPositionMs: Long = 0L) {
        playWithFallbacks(listOf(url), isLive, startPositionMs)
    }

    /** [autoPlay] yalnız kendiliğinden yeniden denemelerde false olabilir: içerik hazırlanır ama duraklatılmış bekler. */
    private fun playInternal(url: String, isLive: Boolean = false, startPositionMs: Long = 0L, autoPlay: Boolean = true) {
        if (url.isBlank()) return
        liveSuspendedInBackground = false

        if (!hasPlayerConfigChanged(isLive) &&
            url == currentPlayingUrl &&
            exoPlayer != null &&
            exoPlayer?.playbackState != Player.STATE_IDLE &&
            exoPlayer?.playbackState != Player.STATE_ENDED
        ) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] playInternal: Aynı URL zaten oynatılıyor, çağrı atlandı.")
            }
            return
        }

        if (BuildConfig.DEBUG) {
            val ext = url.substringBefore('?').substringAfterLast('.', "")
            val extStr = if (ext.isNotEmpty()) ".$ext" else "no_ext"
            Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] playInternal: Fallback[$fallbackAttempt/${fallbackUrls.size}], uzantı=$extStr, url=${maskUrl(url)}")
        }

        val isOtherAddress = url != currentUrl
        this.currentUrl = url
        this.currentPlayingUrl = url
        this.isLiveStream = isLive
        PlaybackEventLog.add("oynatma", (if (isLive) "canlı" else "film/dizi") + " başladı, konum=${startPositionMs / 1000} sn, akış=${fallbackAttempt + 1}/${maxOf(1, fallbackUrls.size)}")
        _errorMessage.value = null
        frameRateMeter.reset()
        _streamDiagnostics.value = StreamDiagnostics()

        try {
            val player = initializePlayer(isLive)
            player.stop()
            player.clearMediaItems()
            // Başka adresin parçaları başkadır: akıllı kural ve elle seçim orada yeniden uygulanır
            if (isOtherAddress) tracksAppliedGeneration = -1L
            // Önceki içerik durduktan sonra: erken yapılırsa hâlâ oynayan yayının sesi/altyazısı değişirdi
            val trackParameters = trackSelector.buildUponParameters()
            if (trackResetPending) {
                trackResetPending = false
                trackParameters.clearOverrides()
            }
            trackSelector.setParameters(fillTrackPreferences(trackParameters))
            if (isLive) {
                streamingHttpClient.evictAll()
            }

            player.setSeekParameters(SeekParameters.DEFAULT)
            if (!isLive && startPositionMs > 0) {
                player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
            }

            val address = StreamAddress.parse(url)
            mainHttpFactory.applyHeaders(address)
            val mediaItemBuilder = MediaItem.Builder().setUri(address.url)
            (resolveMimeType(url, isLive) ?: MimeTypes.APPLICATION_M3U8.takeIf { url == hlsRetryUrl })
                ?.let { mediaItemBuilder.setMimeType(it) }

            val mediaItem = mediaItemBuilder.build()
            player.setMediaItem(mediaItem)
            if (startPositionMs > 0 && !isLive) {
                player.seekTo(startPositionMs)
            }

            // Yeni kurulan oynatıcı "oynat" isteğiyle başlar; duraklatılmış kalacaksa hazırlıktan önce kapatılır
            if (!autoPlay) player.pause()
            player.prepare()
            // Kendiliğinden yeniden deneme, kullanıcının duraklatmasını ezmesin
            if (autoPlay) player.play()
            startPositionUpdates()
        } catch (e: Throwable) {
            android.util.Log.e("JawIPTV", "Player error during start", e)
            _errorMessage.value = "Yayın başlatılamadı. Lütfen tekrar dene."
        }
    }

    fun stopAndClear() {
        playbackGeneration++
        liveSuspendedInBackground = false
        cancelLiveStallWatchdog() // G-044
        cancelFrozenVideoWatchdog()
        cancelFirstFrameFallbackTimer()
        closeDualView()
        stopPositionUpdates()
        pendingRetryJob?.cancel()
        pendingRetryJob = null
        currentPlayingUrl = null
        isReconnecting = false
        firstFrameRendered = false
        hasRenderedFirstFrameOrReady = false
        liveEndRecoveries = 0
        behindLiveWindowRetries = 0
        liveStallRecoveries = 0
        networkRecoveryAttempt = 0
        frozenVideoRecoveries = 0
        decoderRecoveryAttempt = 0
        _useTextureView.value = false
        _reconnectStatus.value = null
        _errorMessage.value = null
        exoPlayer?.let {
            it.stop()
            it.clearMediaItems()
        }
        streamingHttpClient.evictAll()
        _currentPosition.value = 0L
        _duration.value = 0L
        _bufferedPosition.value = 0L
        _isBuffering.value = false
        _isPlaying.value = false
    }

    fun retryCurrent() {
        if (currentUrl.isNotBlank()) {
            val pos = if (isLiveStream) 0L else (exoPlayer?.currentPosition ?: 0L)
            // Hatada yedekler tükenmiş olabilir: ilk (asıl) adresten baştan başla. Hata yoksa çalışan adres kalır.
            val restartFromFirst = _errorMessage.value != null && fallbackUrls.isNotEmpty()
            if (restartFromFirst) {
                fallbackAttempt = 0
                firstUrlAuthRetried = false
                // Canlıda ilk adres yine susarsa sıradakine geçilebilsin; filmde aynı adrese yeniden bağlanma buna bağlıdır
                if (isLiveStream) hasRenderedFirstFrameOrReady = false
            }
            val retryUrl = if (restartFromFirst) fallbackUrls[0] else currentUrl
            playbackGeneration++
            pendingRetryJob?.cancel()
            pendingRetryJob = null
            cancelLiveStallWatchdog()
            cancelFrozenVideoWatchdog()
            cancelFirstFrameFallbackTimer()
            liveEndRecoveries = 0
            behindLiveWindowRetries = 0
            liveStallRecoveries = 0
            networkRecoveryAttempt = 0
            frozenVideoRecoveries = 0
            decoderRecoveryAttempt = 0
            isReconnecting = false
            firstFrameRendered = false
            _useTextureView.value = false
            currentPlayingUrl = null
            hlsRetryUrl = null
            PlaybackEventLog.add("yeniden deneme", "kullanıcı: tekrar dene")
            playInternal(retryUrl, isLive = isLiveStream, startPositionMs = pos)
        }
    }

    fun retryNextFallback() {
        if (fallbackUrls.isNotEmpty()) {
            fallbackAttempt = (fallbackAttempt + 1) % fallbackUrls.size
            val nextUrl = fallbackUrls[fallbackAttempt]
            val currentPos = if (isLiveStream) 0L else (exoPlayer?.currentPosition ?: 0L)
            playbackGeneration++
            pendingRetryJob?.cancel()
            pendingRetryJob = null
            cancelLiveStallWatchdog()
            cancelFrozenVideoWatchdog()
            cancelFirstFrameFallbackTimer()
            liveEndRecoveries = 0
            behindLiveWindowRetries = 0
            liveStallRecoveries = 0
            networkRecoveryAttempt = 0
            frozenVideoRecoveries = 0
            decoderRecoveryAttempt = 0
            isReconnecting = false
            firstFrameRendered = false
            _useTextureView.value = false
            currentPlayingUrl = null
            hlsRetryUrl = null
            PlaybackEventLog.add("yeniden deneme", "kullanıcı: alternatif akış ${fallbackAttempt + 1}/${fallbackUrls.size}")
            _errorMessage.value = null
            if (BuildConfig.DEBUG) {
                Log.d(TAG_TIMING, "[+${timingOffsetMs()}ms] retryNextFallback: fallbackAttempt=$fallbackAttempt/${fallbackUrls.size}")
            }
            playInternal(nextUrl, isLive = isLiveStream, startPositionMs = currentPos)
        }
    }

    fun play() {
        if (_isDualViewActive.value) playSecondary()
        if (liveSuspendedInBackground) {
            resumeLiveAfterBackground()
            return
        }
        val p = exoPlayer ?: return
        // Kapatılmış yayın (medya öğesi yok) diriltilmez
        if (p.mediaItemCount == 0) return
        val state = p.playbackState
        when {
            state == Player.STATE_ENDED && !isLiveStream -> {
                p.seekTo(0L)
                p.play()
            }
            // Durdurulmuş, hatada kalmış ya da sona ermiş canlı yayında play() tek başına bir şey yapmaz
            (state == Player.STATE_IDLE || state == Player.STATE_ENDED) &&
                currentUrl.isNotBlank() && pendingRetryJob?.isActive != true -> retryCurrent()
            else -> p.play()
        }
    }

    private fun playSecondary() {
        val p = secondaryExoPlayer ?: return
        if ((p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) &&
            p.mediaItemCount > 0 && secondaryRetryJob?.isActive != true
        ) {
            secondaryRetryAttempt = 0
            _secondaryErrorMessage.value = null
            // Sona ermiş yayında prepare() tek başına bir şey yapmaz; önce durdurulur
            p.stop()
            p.seekToDefaultPosition()
            p.prepare()
        }
        p.play()
    }

    /** Açılamayan ikinci kanalı yeniden dener; birinci kanala dokunmaz. */
    fun retrySecondary() = playSecondary()

    /** Arka planda canlı yayın bağlantısı kapatıldı mı (dönüşte yeniden bağlanılır). */
    private var liveSuspendedInBackground = false

    /**
     * Uygulama arka plana geçince (TV'de Home, başka uygulama) canlı yayının bağlantısını kapatır:
     * sağlayıcı oturumu boşa tutulmaz, tek bağlantılı abonelikte başka cihazda izlenebilir.
     * Çift ekranda ve film/dizide hiçbir şey yapmaz (film kaldığı yerden duraklatılmış bekler).
     */
    fun suspendLiveForBackground() {
        if (!isLiveStream || currentUrl.isBlank() || exoPlayer == null || _isDualViewActive.value) return
        // Zaten kapatılmış yayın askıya alınmaz; dönüşte kendiliğinden açılmasın
        if (currentPlayingUrl == null) return
        pendingRetryJob?.cancel()
        pendingRetryJob = null
        _reconnectStatus.value = null
        exoPlayer?.stop()
        streamingHttpClient.evictAll()
        liveSuspendedInBackground = true
        PlaybackEventLog.add("arka plan", "canlı bağlantı kapatıldı")
    }

    /** [suspendLiveForBackground] ile kapatılan canlı yayını yeniden bağlar. Kapatılmamışsa false döner. */
    fun resumeLiveAfterBackground(): Boolean {
        if (!liveSuspendedInBackground) return false
        liveSuspendedInBackground = false
        retryCurrent()
        return true
    }

    /** TV'ye yansıtma başlarken telefonun yayın bağlantısını kapatır; [play] kaldığı yerden yeniden bağlar. */
    fun suspendForCast() {
        pendingRetryJob?.cancel()
        pendingRetryJob = null
        secondaryRetryJob?.cancel()
        secondaryRetryJob = null
        _reconnectStatus.value = null
        exoPlayer?.pause()
        exoPlayer?.stop()
        // Hiç oynamamış içerikte konum döngüsü kendiliğinden durmaz; TV'den işlenen konumu ve süreyi ezmesin
        stopPositionUpdates()
        secondaryExoPlayer?.stop()
        streamingHttpClient.evictAll()
        if (isLiveStream && exoPlayer != null && currentUrl.isNotBlank() && currentPlayingUrl != null) {
            liveSuspendedInBackground = true
        }
        PlaybackEventLog.add("yansıtma", "telefon bağlantısı kapatıldı")
    }

    /**
     * Yansıtma sürerken TV'deki film/bölüm konumunu ve süresini telefona işler: bağlantı açmaz, olay günlüğüne
     * yazmaz. [play] ve konum kayıtları bu konumdan sürer. Süre de işlenir: telefonda içerik hiç açılmadan
     * yansıtıldıysa süre bilinmez ve izleme kaydına 0 yazılırdı ("izlendi" işareti düşerdi).
     */
    fun syncPositionFromCast(positionMs: Long, durationMs: Long) {
        if (isLiveStream) return
        val target = positionMs.coerceAtLeast(0L)
        _currentPosition.value = target
        if (durationMs > 0L) _duration.value = durationMs
        exoPlayer?.seekTo(target)
    }

    fun pause() {
        exoPlayer?.pause()
        secondaryExoPlayer?.pause()
    }

    fun stop() {
        // Bekleyen yeniden deneme durdurulan yayını birkaç saniye sonra yeniden açmasın
        pendingRetryJob?.cancel()
        pendingRetryJob = null
        // İptal edilen iş bunu sıfırlayamaz; true kalırsa sonraki kopuşta yeniden bağlanılmaz
        isReconnecting = false
        _reconnectStatus.value = null
        cancelLiveStallWatchdog()
        cancelFrozenVideoWatchdog()
        cancelFirstFrameFallbackTimer()
        secondaryRetryJob?.cancel()
        secondaryRetryJob = null
        exoPlayer?.stop()
        secondaryExoPlayer?.stop()
        streamingHttpClient.evictAll()
    }

    private fun pressPauses(player: Player): Boolean =
        player.isPlaying || PlayToggle.isPauseRequest(player.playWhenReady, player.playbackState)

    fun togglePlayPause() {
        exoPlayer?.let {
            if (pressPauses(it)) {
                pause()
            } else {
                play()
            }
            // Küçük pencerenin düğmesi hemen ardından okunur; olay bildirimi bir tur geç gelir
            _showsPause.value = pressPauses(it)
        }
    }

    private var lastSeekTimestamp = 0L

    /**
     * G-062: Film/dizide kullanıcı sarması tamponun dışına düşüyorsa, sarmadan HEMEN ÖNCE boşta kalan eski
     * bağlantıları kapatır (tek bağlantı sınırı olan sağlayıcılarda yeni istek eski bağlantı yüzünden bekletilmesin).
     * Tampon içindeki sarmada çağrılırsa hiçbir şey yapmaz (gereksiz yeniden bağlantı olmasın).
     */
    private fun prepareVodSeek(target: Long) {
        if (isLiveStream) return
        val p = exoPlayer ?: return
        val outsideBuffer = target > p.bufferedPosition || target < p.currentPosition - 2000L
        PlaybackEventLog.add(
            "sarma",
            "hedef=${target / 1000} sn, şimdi=${p.currentPosition / 1000} sn, tampon=${p.bufferedPosition / 1000} sn, ${if (outsideBuffer) "tampon dışı, evictAll" else "tampon içi"}"
        )
        if (outsideBuffer) {
            streamingHttpClient.evictAll()
        }
    }

    fun seekTo(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        lastSeekTimestamp = System.currentTimeMillis()
        if (!isLiveStream) {
            exoPlayer?.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        }
        if (BuildConfig.DEBUG && !isLiveStream) {
            seekStartMs = System.currentTimeMillis()
            seekTargetMs = target
        }
        _currentPosition.value = target
        prepareVodSeek(target)
        exoPlayer?.seekTo(target)
    }

    fun forward10Seconds() {
        exoPlayer?.let {
            if (!isLiveStream) {
                it.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
            }
            val dur = it.duration
            val target = if (dur > 0) (it.currentPosition + 10_000L).coerceAtMost(dur) else it.currentPosition + 10_000L
            lastSeekTimestamp = System.currentTimeMillis()
            if (BuildConfig.DEBUG && !isLiveStream) {
                seekStartMs = System.currentTimeMillis()
                seekTargetMs = target
            }
            _currentPosition.value = target
            prepareVodSeek(target)
            it.seekTo(target)
        }
    }

    fun rewind10Seconds() {
        exoPlayer?.let {
            if (!isLiveStream) {
                it.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
            }
            val target = (it.currentPosition - 10_000L).coerceAtLeast(0L)
            lastSeekTimestamp = System.currentTimeMillis()
            if (BuildConfig.DEBUG && !isLiveStream) {
                seekStartMs = System.currentTimeMillis()
                seekTargetMs = target
            }
            _currentPosition.value = target
            prepareVodSeek(target)
            it.seekTo(target)
        }
    }

    fun forward30Seconds() {
        exoPlayer?.let {
            if (!isLiveStream) {
                it.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            }
            val dur = it.duration
            val target = if (dur > 0) (it.currentPosition + 30_000L).coerceAtMost(dur) else it.currentPosition + 30_000L
            lastSeekTimestamp = System.currentTimeMillis()
            if (BuildConfig.DEBUG && !isLiveStream) {
                seekStartMs = System.currentTimeMillis()
                seekTargetMs = target
            }
            _currentPosition.value = target
            prepareVodSeek(target)
            it.seekTo(target)
        }
    }

    fun rewind30Seconds() {
        exoPlayer?.let {
            if (!isLiveStream) {
                it.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            }
            val target = (it.currentPosition - 30_000L).coerceAtLeast(0L)
            lastSeekTimestamp = System.currentTimeMillis()
            if (BuildConfig.DEBUG && !isLiveStream) {
                seekStartMs = System.currentTimeMillis()
                seekTargetMs = target
            }
            _currentPosition.value = target
            prepareVodSeek(target)
            it.seekTo(target)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed
        exoPlayer?.setPlaybackSpeed(speed)
    }

    fun cyclePlaybackSpeed(): Float {
        val next = when (_playbackSpeed.value) {
            1.0f -> 1.25f
            1.25f -> 1.5f
            1.5f -> 2.0f
            2.0f -> 0.75f
            else -> 1.0f
        }
        setPlaybackSpeed(next)
        return next
    }

    fun cycleAspectRatio(): AspectRatioMode {
        val next = when (_aspectRatio.value) {
            AspectRatioMode.FIT -> AspectRatioMode.FILL
            AspectRatioMode.FILL -> AspectRatioMode.ZOOM
            AspectRatioMode.ZOOM -> AspectRatioMode.RATIO_16_9
            AspectRatioMode.RATIO_16_9 -> AspectRatioMode.RATIO_4_3
            AspectRatioMode.RATIO_4_3 -> AspectRatioMode.FIT
        }
        _aspectRatio.value = next
        return next
    }

    fun setAspectRatio(mode: AspectRatioMode) {
        _aspectRatio.value = mode
    }

    private val _liveOffsetMs = MutableStateFlow(0L)
    val liveOffsetMs: StateFlow<Long> = _liveOffsetMs.asStateFlow()

    private var autoSyncLive: Boolean = true

    fun setAutoSyncLive(enabled: Boolean) {
        this.autoSyncLive = enabled
    }

    fun syncToLive(): Boolean {
        val player = exoPlayer ?: return false
        if (!isLiveStream || currentUrl.isBlank()) return false

        player.seekToDefaultPosition()
        player.prepare()
        player.play()
        updateDiagnostics()
        return true
    }

    private fun startPositionUpdates() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive) {
                exoPlayer?.let { player ->
                    if (!isLiveStream) {
                        val pos = player.currentPosition
                        val timeSinceSeek = System.currentTimeMillis() - lastSeekTimestamp
                        if (timeSinceSeek > 800L || kotlin.math.abs(pos - _currentPosition.value) < 1500L) {
                            _currentPosition.value = pos
                        }
                        _duration.value = player.duration.coerceAtLeast(0L)
                        _bufferedPosition.value = player.bufferedPosition
                    } else {
                        val offset = player.currentLiveOffset
                        if (offset > 0) {
                            _liveOffsetMs.value = offset
                        }
                    }
                }
                delay(250)
            }
        }
    }

    private fun stopPositionUpdates() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun getReadableLanguage(lang: String): String {
        val clean = lang.trim().lowercase()
        return when (clean) {
            "tr", "tur", "turkish" -> "Türkçe"
            "en", "eng", "english" -> "İngilizce"
            "de", "deu", "ger", "german" -> "Almanca"
            "fr", "fra", "fre", "french" -> "Fransızca"
            "es", "spa", "spanish" -> "İspanyolca"
            "it", "ita", "italian" -> "İtalyanca"
            "ru", "rus", "russian" -> "Rusça"
            "ar", "ara", "arabic" -> "Arapça"
            "pt", "por", "portuguese" -> "Portekizce"
            "nl", "nld", "dut", "dutch" -> "Felemenkçe"
            "ja", "jpn", "japanese" -> "Japonca"
            "ko", "kor", "korean" -> "Korece"
            "zh", "zho", "chi", "chinese" -> "Çince"
            "hi", "hin", "hindi" -> "Hintçe"
            "und", "", "default" -> ""
            else -> try {
                val locale = java.util.Locale.forLanguageTag(clean)
                val display = locale.getDisplayLanguage(java.util.Locale.forLanguageTag("tr"))
                if (display.isNotBlank() && !display.equals(clean, ignoreCase = true)) {
                    display.replaceFirstChar { it.uppercase() }
                } else {
                    clean.uppercase()
                }
            } catch (e: Throwable) {
                clean.uppercase()
            }
        }
    }

    private fun getAudioChannelInfo(format: androidx.media3.common.Format): String {
        return when (format.channelCount) {
            1 -> "Mono"
            2 -> "Stereo"
            6 -> "5.1 kanal"
            8 -> "7.1 kanal"
            else -> if (format.channelCount > 0) "${format.channelCount} kanal" else ""
        }
    }

    private fun extractTracks(tracks: Tracks) {
        val audios = mutableListOf<TrackInfo>()
        val subtitles = mutableListOf<TrackInfo>()
        _videoHeights.value = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
            .flatMap { group -> List(group.length) { group.getTrackFormat(it).height } }

        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            val trackType = group.type
            if (trackType != C.TRACK_TYPE_AUDIO && trackType != C.TRACK_TYPE_TEXT) continue

            for (formatIndex in 0 until group.length) {
                if (!group.isTrackSupported(formatIndex, false)) continue
                val format = group.getTrackFormat(formatIndex)
                val isSelected = group.isTrackSelected(formatIndex)
                val rawLang = format.language ?: "und"
                val displayLang = getReadableLanguage(rawLang)

                val name = if (trackType == C.TRACK_TYPE_AUDIO) {
                    val channelDesc = getAudioChannelInfo(format)
                    val base = format.label?.takeIf { it.isNotBlank() } ?: displayLang.takeIf { it.isNotBlank() } ?: "Ses #${formatIndex + 1}"
                    // Yayıncının etiketi "Türkçe 5.1 Surround" olabilir: 5.1/7.1 yalnız sayısıyla aranır
                    // (tek haneli "3 kanal" sayısıyla aranmaz; "Ses #3" ile karışır)
                    val channelKey = if ('.' in channelDesc) channelDesc.substringBefore(' ') else channelDesc
                    if (channelDesc.isNotBlank() && !base.contains(channelKey, ignoreCase = true)) {
                        "$base ($channelDesc)"
                    } else {
                        base
                    }
                } else {
                    format.label?.takeIf { it.isNotBlank() } ?: displayLang.takeIf { it.isNotBlank() } ?: "Altyazı #${formatIndex + 1}"
                }

                val info = TrackInfo(
                    id = format.id ?: "$groupIndex-$formatIndex",
                    name = name,
                    language = rawLang,
                    isSelected = isSelected,
                    formatIndex = formatIndex,
                    groupIndex = groupIndex
                )

                if (trackType == C.TRACK_TYPE_AUDIO) {
                    audios.add(info)
                } else if (trackType == C.TRACK_TYPE_TEXT) {
                    subtitles.add(info)
                    if (isSelected && BuildConfig.DEBUG) {
                        Log.d("SubtitleInfo", "Mevcut seçili altyazı: sampleMimeType=${format.sampleMimeType}, language=${format.language}, label=${format.label}")
                    }
                }
            }
        }

        _audioTracks.value = audios
        _subtitleTracks.value = subtitles

        // Akıllı Altyazı Eşleme Mantığı:
        // Her adreste sadece BİR KEZ uygulanır ("Tekrar dene" aynı adrestir); elle yapılan seçim önce gelir.
        // Böylece kullanıcının sonradan yaptığı altyazı açma/kapama/değiştirme seçimleri asla ezilmez.
        if (currentPlayingUrl != null && tracksAppliedGeneration != contentGeneration && audios.isNotEmpty()) {
            tracksAppliedGeneration = contentGeneration
            applyTracksForNewContent(audios, subtitles)
        }
    }

    /** Dizide önceki bölümde elle seçilen ses/altyazı uygulanır; altyazı seçimi yoksa akıllı kural çalışır. */
    private fun applyTracksForNewContent(audios: List<TrackInfo>, subtitles: List<TrackInfo>) {
        val choice = trackChoices.current
        choice.audio?.let { TrackChoicePolicy.find(audios, it, ::normalizeLanguageCode) }
            ?.takeIf { !it.isSelected }
            ?.let { selectTrackInternal(it, C.TRACK_TYPE_AUDIO) }
        if (choice.subtitleOff) return
        val subtitle = choice.subtitle?.let { TrackChoicePolicy.find(subtitles, it, ::normalizeLanguageCode) }
        if (subtitle != null) {
            if (!subtitle.isSelected) selectTrackInternal(subtitle, C.TRACK_TYPE_TEXT)
            return
        }
        // Seçilen dil bu bölümde yok; ayar "kapalı" ise başka dilde altyazı kendiliğinden açılmasın
        if (choice.subtitle != null && preferredSubtitleLang == "none") {
            turnSubtitlesOffByRule()
            return
        }
        applySmartSubtitleLogic(_audioTracks.value, subtitles)
    }

    private fun normalizeLanguageCode(lang: String?, label: String?): String {
        // "İNGİLİZCE" lowercase() ile "ing" içermiyor; Türkçe harfler sadeleştirilerek karşılaştırılır
        val cleanLang = TurkishStringNormalizer.normalize(lang)
        val cleanLabel = TurkishStringNormalizer.normalize(label)
        return when {
            cleanLang in listOf("tr", "tur", "turkish") || cleanLabel.contains("turk") ||
                cleanLabel.contains("dublaj") || cleanLabel == "tr" || cleanLabel.startsWith("tr ") -> "tr"
            cleanLang in listOf("en", "eng", "english") || cleanLabel.contains("ing") || cleanLabel.contains("eng") -> "en"
            cleanLang in listOf("de", "deu", "ger", "german") || cleanLabel.contains("alm") || cleanLabel.contains("ger") -> "de"
            cleanLang in listOf("fr", "fra", "fre", "french") || cleanLabel.contains("fran") || cleanLabel.contains("fren") -> "fr"
            cleanLang in listOf("es", "spa", "spanish") || cleanLabel.contains("ispan") || cleanLabel.contains("span") -> "es"
            cleanLang in listOf("it", "ita", "italian") || cleanLabel.contains("ital") -> "it"
            cleanLang in listOf("ru", "rus", "russian") || cleanLabel.contains("rus") -> "ru"
            cleanLang in listOf("ar", "ara", "arabic") || cleanLabel.contains("arap") || cleanLabel.contains("arab") -> "ar"
            cleanLang.isNotBlank() && cleanLang !in listOf("und", "default") -> cleanLang
            else -> ""
        }
    }

    private fun applySmartSubtitleLogic(audios: List<TrackInfo>, subtitles: List<TrackInfo>) {
        if (subtitles.isEmpty()) return

        // Tercih "none" (Kapalı) ise akıllı kural altyazıyı AÇMASIN (sadece kapatma yönündeki kurallar çalışabilir)
        val prefNone = (preferredSubtitleLang == "none")

        val selectedAudio = audios.firstOrNull { it.isSelected } ?: audios.firstOrNull() ?: return
        val audioNorm = normalizeLanguageCode(selectedAudio.language, selectedAudio.name)

        // 1 & 2. Ses dili Türkçe ise veya seçili altyazı ile aynı dilde ise altyazıyı kapat
        if (audioNorm == "tr") {
            // Türkçe dublaj veya Türkçe ses: Altyazı kapalı gelsin
            val anySubSelected = subtitles.any { it.isSelected }
            if (anySubSelected) {
                turnSubtitlesOffByRule()
            }
            return
        }

        // 3. İngilizce ses seçiliyse:
        // Eğer kullanıcı ayarlarında altyazı "none" (kapalı) değilse Türkçe altyazıyı otomatik seç
        if (audioNorm == "en" && !prefNone) {
            val prefNorm = if (preferredSubtitleLang.isNotBlank() && preferredSubtitleLang != "auto") {
                normalizeLanguageCode(preferredSubtitleLang, null)
            } else {
                null
            }

            // Eğer ayarda özel bir dil istenmişse (ör. Almanca vb.) onu ara, yoksa varsayılan Türkçe
            val targetLang = if (!prefNorm.isNullOrBlank()) prefNorm else "tr"
            val selectedSub = subtitles.firstOrNull { it.isSelected }
            val subNorm = selectedSub?.let { normalizeLanguageCode(it.language, it.name) }
            if (subNorm != targetLang) {
                val targetSubtitle = subtitles.firstOrNull { normalizeLanguageCode(it.language, it.name) == targetLang }
                if (targetSubtitle != null) {
                    selectTrackInternal(targetSubtitle, C.TRACK_TYPE_TEXT)
                    return
                }
            }
        }

        // Genel kural: Ses dili ve altyazı dili aynı ise altyazıyı kapat
        val selectedSub = subtitles.firstOrNull { it.isSelected }
        if (selectedSub != null) {
            val subNorm = normalizeLanguageCode(selectedSub.language, selectedSub.name)
            if (audioNorm.isNotBlank() && audioNorm == subNorm) {
                turnSubtitlesOffByRule()
            }
        }
    }

    private fun selectTrackInternal(trackInfo: TrackInfo, trackType: Int) {
        val player = exoPlayer ?: return
        val tracks = player.currentTracks
        if (trackInfo.groupIndex < tracks.groups.size) {
            val group = tracks.groups[trackInfo.groupIndex]
            trackSelector.setParameters(
                trackSelector.buildUponParameters()
                    .setTrackTypeDisabled(trackType, false)
                    .clearOverridesOfType(trackType)
                    .setOverrideForType(
                        TrackSelectionOverride(group.mediaTrackGroup, listOf(trackInfo.formatIndex))
                    )
            )

            if (trackType == C.TRACK_TYPE_TEXT) {
                ruleTurnedSubtitleOff = false
                _subtitleTracks.value = _subtitleTracks.value.map {
                    it.copy(isSelected = (it.groupIndex == trackInfo.groupIndex && it.formatIndex == trackInfo.formatIndex))
                }
            } else if (trackType == C.TRACK_TYPE_AUDIO) {
                _audioTracks.value = _audioTracks.value.map {
                    it.copy(isSelected = (it.groupIndex == trackInfo.groupIndex && it.formatIndex == trackInfo.formatIndex))
                }
            }
        }
    }

    fun selectTrack(trackInfo: TrackInfo, trackType: Int) {
        val player = exoPlayer ?: return
        val tracks = player.currentTracks
        if (trackInfo.groupIndex < tracks.groups.size) {
            val group = tracks.groups[trackInfo.groupIndex]
            trackSelector.setParameters(
                trackSelector.buildUponParameters()
                    .setTrackTypeDisabled(trackType, false)
                    .clearOverridesOfType(trackType)
                    .setOverrideForType(
                        TrackSelectionOverride(group.mediaTrackGroup, listOf(trackInfo.formatIndex))
                    )
            )

            if (trackType == C.TRACK_TYPE_AUDIO) {
                _audioTracks.value = _audioTracks.value.map {
                    it.copy(isSelected = (it.groupIndex == trackInfo.groupIndex && it.formatIndex == trackInfo.formatIndex))
                }
                // Kullanıcı ses dilini değiştirdiğinde akıllı altyazı kuralını hemen uygula
                val subtitleBefore = _subtitleTracks.value.firstOrNull { it.isSelected }?.id
                applySmartSubtitleLogic(_audioTracks.value, _subtitleTracks.value)
                val subtitleAfter = _subtitleTracks.value.firstOrNull { it.isSelected }?.id
                trackChoices.pickAudio(
                    PickedTrack(trackInfo.language, trackInfo.name),
                    ruleChangedSubtitle = subtitleBefore != subtitleAfter
                )
            } else if (trackType == C.TRACK_TYPE_TEXT) {
                trackChoices.pickSubtitle(PickedTrack(trackInfo.language, trackInfo.name))
                ruleTurnedSubtitleOff = false
                if (BuildConfig.DEBUG) {
                    val format = group.mediaTrackGroup.getFormat(trackInfo.formatIndex)
                    Log.d("SubtitleInfo", "Altyazı seçildi: sampleMimeType=${format.sampleMimeType}, language=${format.language}, label=${format.label}")
                }
                _subtitleTracks.value = _subtitleTracks.value.map {
                    it.copy(isSelected = (it.groupIndex == trackInfo.groupIndex && it.formatIndex == trackInfo.formatIndex))
                }
            }
        }
    }

    /** Kullanıcı altyazıyı kapattı: aynı içerikte ve aynı dizinin sonraki bölümünde kapalı kalır. */
    fun disableSubtitles() {
        trackChoices.turnSubtitleOff()
        turnTextOff()
    }

    private fun turnSubtitlesOffByRule() {
        ruleTurnedSubtitleOff = true
        turnTextOff()
    }

    private fun turnTextOff() {
        trackSelector.setParameters(
            trackSelector.buildUponParameters()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        )
        _subtitleTracks.value = _subtitleTracks.value.map { it.copy(isSelected = false) }
    }

    fun setDefaultTrackLanguages(audioLang: String, subtitleLang: String) {
        if (audioLang != preferredAudioLang || subtitleLang != preferredSubtitleLang) {
            trackChoices.clear()
            ruleTurnedSubtitleOff = false
        }
        this.preferredAudioLang = audioLang
        this.preferredSubtitleLang = subtitleLang
        trackSelector.setParameters(fillTrackPreferences(trackSelector.buildUponParameters()))
    }

    /** Önbellek ve kare hızı sürekli değişir; bilgi ekranda durduğu sürece saniyede bir çağrılır. */
    fun updateDiagnostics() {
        val player = exoPlayer ?: return
        val vf = player.videoFormat
        val af = player.audioFormat

        val width = vf?.width ?: 0
        val height = vf?.height ?: 0

        val resBadge = when {
            height >= 2160 || width >= 3840 -> "4K UHD"
            height >= 1080 || width >= 1920 -> "FHD 1080p"
            height >= 720 || width >= 1280 -> "HD 720p"
            height > 0 -> "SD"
            else -> ""
        }

        val resText = if (height > 0) {
            if (width > 0 && resBadge.isNotBlank()) "${width}x${height} ($resBadge)"
            else if (width > 0) "${width}x${height}"
            else resBadge
        } else {
            ""
        }

        // Yayın kare hızını bildirmiyorsa çizilen karelerden ölçülür
        val counters = player.videoDecoderCounters
        val measuredFps = if (counters == null) 0 else frameRateMeter.sample(
            frames = counters.renderedOutputBufferCount + counters.droppedBufferCount + counters.skippedOutputBufferCount,
            timeMs = android.os.SystemClock.elapsedRealtime(),
            isPlaying = player.isPlaying
        )
        val declaredFps = vf?.frameRate ?: 0f
        val fpsVal = if (declaredFps > 0f) declaredFps.roundToInt() else measuredFps
        val fpsBadge = if (fpsVal > 0) "$fpsVal FPS" else ""

        val vMime = (vf?.sampleMimeType ?: "").lowercase()
        val vCodecBadge = when {
            vMime.isBlank() -> ""
            vMime.contains("hevc") || vMime.contains("h265") -> "HEVC"
            vMime.contains("avc") || vMime.contains("h264") -> "H.264"
            vMime.contains("vp9") -> "VP9"
            vMime.contains("av01") || vMime.contains("av1") -> "AV1"
            else -> vMime.substringAfterLast('/').uppercase()
        }

        val aMime = (af?.sampleMimeType ?: "").lowercase()
        val aCodecBadge = when {
            aMime.isBlank() -> ""
            aMime.contains("ac-3") || aMime.contains("ac3") -> "Dolby AC3"
            aMime.contains("eac3") || aMime.contains("e-ac-3") -> "Dolby E-AC3"
            aMime.contains("dts") -> "DTS"
            aMime.contains("mp4a") || aMime.contains("aac") -> "AAC"
            aMime.contains("opus") -> "Opus"
            else -> aMime.substringAfterLast('/').uppercase()
        }

        val bitrate = if (vf != null && vf.bitrate > 0) String.format(java.util.Locale.US, "%.1f Mbps", vf.bitrate / 1_000_000f) else ""
        val bufferSecs = String.format(java.util.Locale.forLanguageTag("tr"), "%.1f sn", (player.totalBufferedDuration / 1000f).coerceAtLeast(0f))

        _streamDiagnostics.value = StreamDiagnostics(
            resolution = resText,
            frameRate = fpsBadge,
            videoCodec = vCodecBadge,
            audioCodec = aCodecBadge,
            bitrate = bitrate,
            bufferHealthSecs = bufferSecs,
            resolutionBadge = resBadge,
            frameRateBadge = fpsBadge,
            videoCodecBadge = vCodecBadge,
            audioCodecBadge = aCodecBadge
        )
    }

    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        _sleepTimerSeconds.value = minutes * 60
        sleepTimerJob = scope.launch {
            var remaining = minutes * 60
            while (remaining > 0 && isActive) {
                delay(1000)
                remaining--
                // Ekranda dakika yazıyor; her saniye yayınlamak oynatıcıyı boşuna yeniden çizdirirdi
                if (remaining % 60 == 0) _sleepTimerSeconds.value = remaining
            }
            _sleepTimerSeconds.value = null
            val wasPlaying = isPlaybackRequested
            // Çift ekranda canlı bağlantı kapatılmaz; ikinci yayın bırakılmazsa iki bağlantı da sabaha kadar açık kalır
            pause()
            if (_isDualViewActive.value) closeDualView()
            suspendLiveForBackground()
            if (wasPlaying) UserMessages.show("Uyku zamanlayıcı oynatmayı durdurdu")
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerSeconds.value = null
    }

    // Uygulanmıyor: arayüzden kaldırıldı
    fun setAudioOffset(offsetMs: Long) {
        _audioOffsetMs.value = offsetMs
    }

    fun setSubtitleDelay(delayMs: Long) {
        _subtitleDelayMs.value = delayMs.coerceIn(0L, 5000L)
    }

    fun startDualView(requestedUrls: List<String>, title: String) {
        val urls = liveAddressMemory.order(requestedUrls)
        val url = urls.firstOrNull() ?: return
        // Çoklu ekran zaten açıksa yalnız ikinci kanal değişiyor: ses ve pencere yerleri olduğu gibi kalır
        val wasDualViewActive = _isDualViewActive.value
        val keepSecondaryAudio = wasDualViewActive && !_isPrimaryAudioActive.value
        secondaryUrl = url
        _secondaryChannelTitle.value = title
        _isDualViewActive.value = true
        if (!wasDualViewActive) _isScreensSwapped.value = false
        _secondaryIsBuffering.value = true
        _secondaryErrorMessage.value = null
        secondaryRetryJob?.cancel()
        secondaryRetryJob = null
        secondaryRetryAttempt = 0

        secondaryExoPlayer?.stop()
        secondaryExoPlayer?.release()
        secondaryExoPlayer = null

        val renderersFactory = DefaultRenderersFactory(context).apply {
            setEnableDecoderFallback(true)
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        }

        val secondaryTrackSelector = DefaultTrackSelector(context).apply {
            parameters = fillSecondaryVideoQuality(buildUponParameters())
                .setTunnelingEnabled(false)
                .build()
        }

        val httpFactory = createHttpFactory()
        val player = ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(secondaryTrackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, httpFactory)))
            .setLoadControl(createLoadControl(true))
            .setHandleAudioBecomingNoisy(!context.isTvDevice())
            .build()

        player.volume = 0f
        player.addListener(object : Player.Listener {
            private var urlIndex = 0
            private var isOpened = false

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) isOpened = true
                // Yeniden deneme beklenirken (IDLE) pencere kapkara kalmasın, yükleniyor görünsün
                _secondaryIsBuffering.value = playbackState == Player.STATE_BUFFERING ||
                    (playbackState == Player.STATE_IDLE && secondaryRetryJob?.isActive == true)
                // Sağlayıcı bağlantıyı hatasız kapatınca pencere son karede donup kalmasın
                if (playbackState == Player.STATE_ENDED && secondaryExoPlayer === player) scheduleRetry()
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("JawIPTV", "DualView ikincil oynatıcı hatası: ${error.errorCodeName} (${error.errorCode})", error)
                if (secondaryExoPlayer !== player) return
                scheduleRetry()
            }

            private fun scheduleRetry() {
                // Uzun süre sorunsuz oynadıktan sonraki kopuş yeni bir kopuştur
                if (SystemClock.elapsedRealtime() - lastSecondaryRetryMs > 60_000L) secondaryRetryAttempt = 0
                if (secondaryRetryAttempt >= 3) {
                    _secondaryIsBuffering.value = false
                    val isPrimaryPlaying = exoPlayer?.isPlaying == true
                    _secondaryErrorMessage.value = DualViewPolicy.secondaryError(isPrimaryPlaying)
                    // Açılamayan pencere sesi tutup çalışan kanalı susturmasın
                    if (isPrimaryPlaying && !_isPrimaryAudioActive.value) switchDualViewAudioFocus(primaryActive = true)
                    return
                }
                val delayMs = 1_000L shl secondaryRetryAttempt // 1, 2, 4 sn
                secondaryRetryAttempt++
                lastSecondaryRetryMs = SystemClock.elapsedRealtime()
                _secondaryIsBuffering.value = true
                secondaryRetryJob?.cancel()
                secondaryRetryJob = scope.launch {
                    delay(delayMs)
                    if (secondaryExoPlayer !== player) return@launch
                    // Sona ermiş yayında prepare() tek başına bir şey yapmaz; önce durdurulur
                    player.stop()
                    val nextIndex = OpeningPolicy.nextSecondaryIndex(urlIndex, urls.size, isOpened)
                    if (nextIndex != urlIndex) {
                        urlIndex = nextIndex
                        secondaryUrl = urls[nextIndex]
                        player.setMediaItem(liveMediaItem(urls[nextIndex], httpFactory))
                    } else {
                        player.seekToDefaultPosition()
                    }
                    player.prepare()
                }
            }
        })

        player.setMediaItem(liveMediaItem(url, httpFactory))
        player.prepare()
        player.playWhenReady = true
        secondaryExoPlayer = player
        // Ses düzeyleri göstergeyle eşitlenir; yoksa iki pencere de sessiz kalabiliyordu
        switchDualViewAudioFocus(primaryActive = !keepSecondaryAudio)
    }

    private fun liveMediaItem(url: String, httpFactory: OkHttpDataSource.Factory): MediaItem {
        val address = StreamAddress.parse(url)
        httpFactory.applyHeaders(address)
        val builder = MediaItem.Builder().setUri(address.url)
        resolveMimeType(url, isLive = true)?.let { builder.setMimeType(it) }
        return builder.build()
    }

    fun switchDualViewAudioFocus(primaryActive: Boolean) {
        _isPrimaryAudioActive.value = primaryActive
        if (primaryActive) {
            exoPlayer?.volume = 1f
            secondaryExoPlayer?.volume = 0f
        } else {
            exoPlayer?.volume = 0f
            secondaryExoPlayer?.volume = 1f
        }
    }

    fun swapDualViewScreens() {
        _isScreensSwapped.value = !_isScreensSwapped.value
    }

    fun closeDualView() {
        secondaryRetryJob?.cancel()
        secondaryRetryJob = null
        secondaryRetryAttempt = 0
        secondaryExoPlayer?.stop()
        secondaryExoPlayer?.release()
        secondaryExoPlayer = null
        _isDualViewActive.value = false
        _secondaryChannelTitle.value = ""
        _secondaryIsBuffering.value = false
        _secondaryErrorMessage.value = null
        _isScreensSwapped.value = false
        secondaryUrl = ""
        exoPlayer?.volume = 1f
        _isPrimaryAudioActive.value = true
    }

    fun release() {
        playbackGeneration++
        liveSuspendedInBackground = false
        cancelLiveStallWatchdog() // G-044
        cancelFrozenVideoWatchdog()
        cancelFirstFrameFallbackTimer()
        pendingRetryJob?.cancel()
        pendingRetryJob = null
        closeDualView()
        cancelSleepTimer()
        stopPositionUpdates()
        currentPlayingUrl = null
        playerLoadControlIsLive = null
        builtDecoderMode = null
        builtLiveBufferSec = null
        builtVodBufferSec = null
        isReconnecting = false
        firstFrameRendered = false
        hasRenderedFirstFrameOrReady = false
        liveEndRecoveries = 0
        behindLiveWindowRetries = 0
        liveStallRecoveries = 0
        networkRecoveryAttempt = 0
        frozenVideoRecoveries = 0
        decoderRecoveryAttempt = 0
        mediaSession?.release()
        mediaSession = null
        activePlayerView?.get()?.player = null
        exoPlayer?.let {
            it.clearVideoFrameMetadataListener(videoFrameMetadataListener)
            it.stop()
            it.clearMediaItems()
            it.release()
        }
        exoPlayer = null
        _showsPause.value = false
        activePlayerView = null
        isCurrentOwnerPrimary = false
        pendingSecondaryView = null
        streamingHttpClient.evictAll()
        _useTextureView.value = false
        _reconnectStatus.value = null
        _currentPosition.value = 0L
        _duration.value = 0L
        _bufferedPosition.value = 0L
        _isBuffering.value = false
        _isPlaying.value = false
    }
}

internal object PlayToggle {
    /** Yayın hazırken ya da yüklenirken "oynat" isteği sürüyorsa tuş duraklatır; durmuş ve bitmiş yayında oynatır. */
    fun isPauseRequest(playWhenReady: Boolean, playbackState: Int): Boolean =
        playWhenReady && (playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_READY)
}

object BufferPolicy {
    /** Az bellekte izlenmiş 20 saniye, ileriye ayrılan tamponu yiyip takılmaya yol açıyor. */
    fun vodBackBufferMs(targetBufferBytes: Int): Int = if (targetBufferBytes < 100 * 1024 * 1024) 5_000 else 20_000
}

/**
 * G-058: Takılma bekçisinin süre kuralı (saf; birim testle doğrulanır).
 * - Canlı: ilk kare öncesi 20 sn, sonrası 10 sn (G-044, değişmedi).
 * - Film/dizi: açılışta 30 sn hiç veri gelmezse (gelen her veri süreyi sıfırlar); ilk kare görüldükten sonra 15 sn;
 *   kullanıcı sarmasından ≤3 sn sonra başlayan takılmada 5 sn (G-062).
 */
object StallPolicy {
    /** G-062: Kullanıcı sarmasından bu yana bu süre içinde başlayan takılma "sarma kaynaklı" sayılır. */
    const val SEEK_WINDOW_MS = 3_000L
    /** G-062: Sarma kaynaklı takılmada bekçi süresi. */
    const val SEEK_STALL_MS = 5_000L
    /** Film/dizi açılışında hiç veri gelmeden beklenen süre. */
    const val VOD_OPENING_MS = 30_000L

    /** Takılma, kullanıcı sarmasından hemen sonra mı başladı? ([msSinceSeek] null = hiç sarma olmadı) */
    fun isSeekRelated(msSinceSeek: Long?): Boolean = msSinceSeek != null && msSinceSeek in 0..SEEK_WINDOW_MS

    fun timeoutMs(isLive: Boolean, firstFrameShown: Boolean, msSinceSeek: Long? = null): Long = when {
        isLive -> if (firstFrameShown) 10_000L else 20_000L
        firstFrameShown -> if (isSeekRelated(msSinceSeek)) SEEK_STALL_MS else 15_000L
        else -> VOD_OPENING_MS
    }

    /** Hata göstermeden önce kaç kez yeniden bağlanılır? Hiç açılmamış filmde bir kez. */
    fun maxRecoveries(isLive: Boolean, firstFrameShown: Boolean): Int = if (!isLive && !firstFrameShown) 1 else 3
}
