package com.tivimax.player.cast

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.images.WebImage
import com.tivimax.player.data.m3u.StreamAddress
import com.tivimax.player.util.UserMessages
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Chromecast yansıtma denetleyicisi. Google Play Hizmetleri yoksa ya da Cast başlatılamazsa
 * [isAvailable] false kalır ve hiçbir çağrı hata vermez (uygulama çökmez).
 */
object CastController {
    private const val TAG = "CastController"

    private var castContext: CastContext? = null
    private var initTried = false
    /** TV'ye en son gönderilen adres; konum yalnız bu içerik TV'de açıkken geçerlidir. */
    private var loadedUrl: String? = null

    private val _isAvailable = MutableStateFlow(false)
    /** Cast kullanılabilir mi (yansıtma düğmesi yalnız bu true iken gösterilir). */
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val _isCasting = MutableStateFlow(false)
    val isCasting: StateFlow<Boolean> = _isCasting.asStateFlow()

    private val _deviceName = MutableStateFlow("")
    val deviceName: StateFlow<String> = _deviceName.asStateFlow()

    private val _isRemotePlaying = MutableStateFlow(false)
    val isRemotePlaying: StateFlow<Boolean> = _isRemotePlaying.asStateFlow()

    private val remoteCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            val state = currentSession()?.remoteMediaClient?.playerState
            _isRemotePlaying.value = state == MediaStatus.PLAYER_STATE_PLAYING ||
                state == MediaStatus.PLAYER_STATE_BUFFERING ||
                state == MediaStatus.PLAYER_STATE_LOADING
        }
    }

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {}
        override fun onSessionStarted(session: CastSession, sessionId: String) = attach(session)
        override fun onSessionStartFailed(session: CastSession, error: Int) {
            Log.w(TAG, "Oturum başlatılamadı: $error")
            UserMessages.show("TV'ye bağlanılamadı.")
            detach()
        }
        override fun onSessionEnding(session: CastSession) {}
        override fun onSessionEnded(session: CastSession, error: Int) = detach()
        override fun onSessionResuming(session: CastSession, sessionId: String) {}
        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = attach(session)
        override fun onSessionResumeFailed(session: CastSession, error: Int) = detach()
        override fun onSessionSuspended(session: CastSession, reason: Int) {}
    }

    /** CastContext'i güvenle edinir; başarısızsa sessizce null kalır. Birden çok kez çağrılabilir. */
    fun init(context: Context) {
        if (initTried) return
        initTried = true
        try {
            val ctx = CastContext.getSharedInstance(context.applicationContext)
            castContext = ctx
            ctx.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
            _isAvailable.value = true
            currentSession()?.let { attach(it) }
        } catch (t: Throwable) {
            Log.w(TAG, "Cast başlatılamadı (Play Hizmetleri yok olabilir)", t)
            castContext = null
            _isAvailable.value = false
        }
    }

    private fun currentSession(): CastSession? = try {
        castContext?.sessionManager?.currentCastSession
    } catch (t: Throwable) {
        Log.w(TAG, "Oturum okunamadı", t)
        null
    }

    private fun attach(session: CastSession) {
        try {
            _deviceName.value = session.castDevice?.friendlyName.orEmpty()
            session.remoteMediaClient?.registerCallback(remoteCallback)
            _isCasting.value = true
        } catch (t: Throwable) {
            Log.w(TAG, "Oturum bağlanamadı", t)
        }
    }

    private fun detach() {
        _isCasting.value = false
        _isRemotePlaying.value = false
        _deviceName.value = ""
    }

    /** Canlı kanalı TV'ye gönderir; gönderilemeyen biçimde (ham .ts) false döner ve bildirim gösterir. */
    fun castLive(channelName: String, logoUrl: String?, url: String): Boolean {
        val kind = CastMediaFormat.kindForLiveUrl(url)
        if (kind == null) {
            UserMessages.show("Bu kanal TV'ye gönderilemiyor.")
            return false
        }
        return load(channelName, logoUrl, url, kind, isLive = true, startMs = 0L)
    }

    /** Film/bölümü TV'ye gönderir; gönderilemeyen biçimde (mkv/avi/ts) false döner ve bildirim gösterir. */
    fun castVod(title: String, posterUrl: String?, url: String, startMs: Long): Boolean {
        val kind = CastMediaFormat.kindForUrl(url)
        if (kind == null) {
            UserMessages.show("Bu video biçimi TV'ye gönderilemiyor.")
            return false
        }
        return load(title, posterUrl, url, kind, isLive = false, startMs = startMs)
    }

    private fun load(
        title: String,
        imageUrl: String?,
        address: String,
        kind: CastMediaKind,
        isLive: Boolean,
        startMs: Long
    ): Boolean {
        val url = StreamAddress.parse(address).url // TV'ye başlık gönderilemez, yalnız adres gider
        return try {
            val client = currentSession()?.remoteMediaClient ?: return false
            val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
                putString(MediaMetadata.KEY_TITLE, title)
                if (!imageUrl.isNullOrBlank()) addImage(WebImage(Uri.parse(imageUrl)))
            }
            val info = MediaInfo.Builder(url)
                .setStreamType(if (isLive) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
                .setContentType(kind.contentType)
                .setMetadata(metadata)
                .build()
            val request = MediaLoadRequestData.Builder()
                .setMediaInfo(info)
                .setAutoplay(true)
                .setCurrentTime(startMs.coerceAtLeast(0L))
                .build()
            loadedUrl = url
            client.load(request).setResultCallback { result ->
                // Yerine yeni yayın gönderilmiş ya da yansıtma bitmişse eski isteğin sonucu gösterilmez
                if (!result.status.isSuccess && loadedUrl == url && _isCasting.value) {
                    Log.w(TAG, "TV yayını açamadı: ${result.status.statusCode}")
                    UserMessages.show("TV'ye gönderilemedi.")
                }
            }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Yayın TV'ye gönderilemedi", t)
            UserMessages.show("TV'ye gönderilemedi.")
            false
        }
    }

    fun play() = remote { it.play() }
    fun pause() = remote { it.pause() }
    fun togglePlayPause() = remote { it.togglePlayback() }

    /** Gönderilen içeriğin TV'deki konumu; oturum yoksa ya da TV'de başka içerik açıksa 0. */
    fun positionMs(): Long = try {
        activeClient()?.approximateStreamPosition ?: 0L
    } catch (t: Throwable) {
        Log.w(TAG, "TV konumu okunamadı", t)
        0L
    }

    /** Gönderilen içeriğin TV'deki süresi; bilinmiyorsa 0. */
    fun durationMs(): Long = try {
        (activeClient()?.streamDuration ?: 0L).coerceAtLeast(0L)
    } catch (t: Throwable) {
        Log.w(TAG, "TV süresi okunamadı", t)
        0L
    }

    private fun activeClient(): RemoteMediaClient? =
        currentSession()?.remoteMediaClient?.takeIf { loadedUrl != null && it.mediaInfo?.contentId == loadedUrl }

    /** Yansıtmayı bitirir (TV'deki oynatma da durur). */
    fun stopCasting() {
        try {
            castContext?.sessionManager?.endCurrentSession(true)
        } catch (t: Throwable) {
            Log.w(TAG, "Yansıtma durdurulamadı", t)
        }
        detach()
    }

    private inline fun remote(block: (RemoteMediaClient) -> Unit) {
        try {
            currentSession()?.remoteMediaClient?.let(block)
        } catch (t: Throwable) {
            Log.w(TAG, "TV komutu gönderilemedi", t)
        }
    }
}
