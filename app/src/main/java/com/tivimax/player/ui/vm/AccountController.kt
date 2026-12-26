package com.tivimax.player.ui.vm

import android.util.Log
import com.tivimax.player.data.config.AppConfig
import com.tivimax.player.data.model.XtreamUserInfo
import com.tivimax.player.data.network.BoundedDns
import com.tivimax.player.data.network.DownloadSpeedMeter
import com.tivimax.player.data.network.await
import com.tivimax.player.data.playlist.PlaylistRepository
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.repository.SubscriptionInactiveException
import com.tivimax.player.data.repository.XtreamRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** M3U bağlantı testi adresi: yalnız sunucu kökü. Liste adresi şifre içerir, isteği de listeyi baştan ürettirebilir. */
internal fun testAddress(m3uUrl: String): String = m3uUrl.toHttpUrl().resolve("/")!!.toString()

/**
 * G-054: Hesap/abonelik bilgisi, içerik sayıları ve bağlantı (hız) testi
 * (MainViewModel'den taşındı; mantık değişmedi). `userInfo` MainViewModel'de yaşar, kurucudan verilir.
 */
class AccountController(
    private val scope: CoroutineScope,
    private val repository: XtreamRepository,
    private val preferences: UserPreferences,
    private val playlistRepository: PlaylistRepository,
    private val userInfo: MutableStateFlow<XtreamUserInfo?>
) {
    // Hız Testi Durumu
    val speedTestResult = MutableStateFlow<String?>(null)
    val isTestingSpeed = MutableStateFlow(false)

    // Hesap ve Liste Bilgileri & İçerik Sayıları (MainViewModel'den taşındı)
    private val _accountContentCounts = MutableStateFlow<Triple<Int, Int, Int>?>(null)
    val accountContentCounts: StateFlow<Triple<Int, Int, Int>?> = _accountContentCounts.asStateFlow()

    private val _accountRefreshing = MutableStateFlow(false)
    val accountRefreshing: StateFlow<Boolean> = _accountRefreshing.asStateFlow()

    private var lastAccountRefreshTimeMs: Long = 0L

    private val speedTestClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(BoundedDns.instance)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    /** Liste değişince hesap bilgisi hemen tazelenebilsin diye 5 dk'lık sessiz yenileme sınırını sıfırlar. */
    fun resetRefreshThrottle() {
        lastAccountRefreshTimeMs = 0L
    }

    fun loadAccountContentCounts() {
        scope.launch(Dispatchers.IO) {
            try {
                val liveCount = repository.database?.liveDao()?.getTotalStreamCount() ?: 0
                val vodCount = repository.database?.vodDao()?.getTotalStreamCount() ?: 0
                val seriesCount = repository.database?.seriesDao()?.getTotalStreamCount() ?: 0
                _accountContentCounts.value = Triple(liveCount, vodCount, seriesCount)
            } catch (e: Exception) {
                // Liste değişirken veritabanı kapanabilir; sayılar yeni liste açılınca yeniden okunur
                if (e is CancellationException) throw e
                Log.w("AccountController", "İçerik sayıları okunamadı (${e.javaClass.simpleName})")
            }
        }
    }

    fun refreshAccountInfo(
        silent: Boolean = false,
        onResult: ((success: Boolean, message: String) -> Unit)? = null
    ) {
        val now = System.currentTimeMillis()
        if (silent && (now - lastAccountRefreshTimeMs) < 5 * 60 * 1000L) {
            return
        }

        scope.launch {
            _accountRefreshing.value = true
            try {
                val active = playlistRepository.getActivePlaylist()
                if (active == null) {
                    _accountRefreshing.value = false
                    if (!silent) {
                        onResult?.invoke(false, "Aktif liste bulunamadı")
                    }
                    return@launch
                }

                // G-082: M3U listede abonelik/hesap bilgisi yok; Xtream sunucusuna istek atılmaz
                if (active.isM3u) {
                    _accountRefreshing.value = false
                    if (!silent) {
                        onResult?.invoke(false, "Bu listede hesap bilgisi yok")
                    }
                    return@launch
                }

                val user = active.username
                val pass = active.password
                val server = active.serverUrl
                val effectiveServer = if (server.isBlank() || server.contains("my-iptv-server")) {
                    AppConfig.DEFAULT_SERVER_URL
                } else {
                    server
                }

                if (user.isBlank() || pass.isBlank()) {
                    _accountRefreshing.value = false
                    if (!silent) {
                        onResult?.invoke(false, "Bilgiler alınamadı, bağlantını kontrol et")
                    }
                    return@launch
                }

                val authResult = repository.authenticate(effectiveServer, user, pass)
                // Süresi dolan ya da kapatılan hesapta da durum tazelenir; liste ve içerik yerinde kalır
                val inactive = (authResult.exceptionOrNull() as? SubscriptionInactiveException)?.response
                val result = if (inactive != null) Result.success(inactive) else authResult
                result.fold(
                    onSuccess = { authResp ->
                        // Sorgu sürerken liste ya da hesabı değiştiyse geç gelen yanıt yeni bilgilerin üstüne yazılmaz
                        val current = playlistRepository.getActivePlaylist()
                        if (current?.id != active.id || current?.serverUrl != server ||
                            current?.username != user || current?.password != pass
                        ) return@launch
                        lastAccountRefreshTimeMs = System.currentTimeMillis()
                        val uInfo = authResp.userInfo
                        if (uInfo != null) {
                            userInfo.value = if (inactive == null) uInfo
                                else uInfo.copy(expDate = uInfo.expDate ?: userInfo.value?.expDate)
                            val currentExp = preferences.expDateFlow.first()
                            val currentMax = preferences.maxConnectionsFlow.first()
                            val currentActive = preferences.activeConnectionsFlow.first()
                            val currentStatus = preferences.statusFlow.first()
                            val currentTrial = preferences.isTrialFlow.first()
                            val currentCreated = preferences.createdAtFlow.first()

                            preferences.saveAuth(
                                username = user,
                                password = pass,
                                serverUrl = effectiveServer,
                                expDate = uInfo.expDate ?: currentExp,
                                maxCons = uInfo.maxConnections ?: currentMax,
                                activeCons = uInfo.activeCons ?: currentActive,
                                status = uInfo.status ?: currentStatus,
                                isTrial = uInfo.isTrial ?: currentTrial,
                                createdAt = uInfo.createdAt ?: currentCreated,
                                playlistId = active.id
                            )
                        }
                        if (!silent) {
                            onResult?.invoke(true, "Hesap bilgileri güncellendi")
                        }
                    },
                    onFailure = {
                        if (!silent) {
                            onResult?.invoke(false, "Bilgiler alınamadı, bağlantını kontrol et")
                        }
                    }
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (!silent) {
                    onResult?.invoke(false, "Bilgiler alınamadı, bağlantını kontrol et")
                }
            } finally {
                _accountRefreshing.value = false
            }
        }
    }

    /** Yayın sunucusunun yanıt süresi ve internetin indirme hızı; hangisi sorunluysa kullanıcı onu görür. */
    fun runSpeedTest() {
        if (isTestingSpeed.value) return
        isTestingSpeed.value = true
        speedTestResult.value = "Ölçülüyor…"
        scope.launch {
            try {
                val ping = measureServerPing()
                val mbps = DownloadSpeedMeter(speedTestClient).measureMbps()
                speedTestResult.value = ConnectionTestText.result(mbps, ping)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("AccountController", "Bağlantı testi yapılamadı (${e.javaClass.simpleName})")
                speedTestResult.value = ConnectionTestText.result(null, null)
            } finally {
                isTestingSpeed.value = false
            }
        }
    }

    /** Yayın sunucusunun yanıt süresi (ms); ulaşılamazsa null. */
    private suspend fun measureServerPing(): Long? = withContext(Dispatchers.IO) {
        try {
            // M3U listede sunucu adresi boştur; varsayılan sunucu değil listenin kendi sunucusu ölçülür
            val active = playlistRepository.getActivePlaylist()
            val target = if (active?.isM3u == true) testAddress(active.m3uUrl) else repository.serverUrl
            val req = Request.Builder().url(target).head().build()
            val startTime = System.currentTimeMillis()
            speedTestClient.newCall(req).await().use { System.currentTimeMillis() - startTime }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("AccountController", "Yayın sunucusu yanıt vermedi (${e.javaClass.simpleName})")
            null
        }
    }
}
