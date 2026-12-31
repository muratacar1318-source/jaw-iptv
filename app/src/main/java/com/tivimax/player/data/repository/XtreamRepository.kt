package com.tivimax.player.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.paging.PagingSource
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.tivimax.player.BuildConfig
import com.tivimax.player.data.config.AppConfig
import com.tivimax.player.data.local.AppDatabase
import com.tivimax.player.data.local.entity.*
import com.tivimax.player.data.model.*
import com.tivimax.player.data.network.BoundedDns
import com.tivimax.player.data.network.FailoverInterceptor
import com.tivimax.player.data.network.UrlParts
import com.tivimax.player.data.network.await
import com.tivimax.player.data.network.isConnectivityFailure
import com.tivimax.player.data.network.isServerUnreachable
import com.tivimax.player.data.preferences.CategoryKind
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.preferences.appDataStore
import com.tivimax.player.ui.live.modern.TurkishStringNormalizer
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

data class CategorySyncResult(
    val liveCount: Int,
    val vodCount: Int,
    val seriesCount: Int,
    val totalCount: Int
)
class XtreamRepository(private val context: Context? = null) {
    // Paneller sayı alanlarında sık sık "" veya "N/A" gönderiyor: o kayıt düşmesin, alan 0 sayılsın.
    // Ayrıca her kayıt önce bütünüyle okunuyor (JsonParser), böylece tek bozuk kayıt listenin geri kalanını bozmuyor.
    private val gson: Gson = createXtreamGson()

    /** Etkin listenin veritabanı; ilk [switchDatabase] çağrısına dek null (açılışta yanlış dosya açılıp kapanmasın). */
    @Volatile
    var database: AppDatabase? = null
        private set

    /** Gelen kategoriler, tabloya yazılmadan hemen önce buraya verilir: (gelenler, tabloda duranlar). */
    var onCategoriesSeen: (suspend (Map<CategoryKind, Set<String>>, Map<CategoryKind, List<String>>) -> Unit)? = null

    private suspend fun reportCategories(db: AppDatabase, kind: CategoryKind, seen: Set<String>) {
        onCategoriesSeen?.invoke(
            mapOf(kind to seen),
            mapOf(
                CategoryKind.LIVE to db.liveDao().getAllCategoryIds(),
                CategoryKind.MOVIE to db.vodDao().getAllCategoryIds(),
                CategoryKind.SERIES to db.seriesDao().getAllCategoryIds()
            )
        )
    }

    private val _activeDb = MutableStateFlow<AppDatabase?>(null)
    val activeDbFlow: StateFlow<AppDatabase?> = _activeDb.asStateFlow()

    private val dbSwitchMutex = Mutex()

    suspend fun switchDatabase(dbName: String) {
        val ctx = context ?: return
        dbSwitchMutex.withLock {
            withContext(Dispatchers.IO) {
                if (database != null && AppDatabase.getCurrentDbName() == dbName) {
                    _activeDb.value = database
                    return@withContext
                }
                val hadOpenDatabase = database != null
                _activeDb.value = null
                database = null
                clearMemoryCaches()
                if (hadOpenDatabase) {
                    // Aktif Flow toplayıcılarının eski Room örneğinden ayrılması için kısa bekleme
                    delay(100L)
                    AppDatabase.close()
                }
                val newDb = AppDatabase.open(ctx, dbName)
                database = newDb
                _activeDb.value = newDb
            }
        }
    }

    suspend fun closeActiveDatabase() {
        dbSwitchMutex.withLock {
            withContext(Dispatchers.IO) {
                _activeDb.value = null
                database = null
                clearMemoryCaches()
                delay(100L)
                AppDatabase.close()
            }
        }
    }

    fun clearMemoryCaches() {
        m3uUrlCache.clear()
        liveStreamsCache.clear()
        vodStreamsCache.clear()
        seriesStreamsCache.clear()
        liveCategoriesCache.clear()
        vodCategoriesCache.clear()
        seriesCategoriesCache.clear()
    }

    /**
     * Liste başka sağlayıcıya çevrilince eski içeriği (kanal, film, dizi, kategoriler, rehber) siler.
     * Veri sildiği için yalnız [dbName] hâlâ açık veritabanıysa çalışır; bu arada geçilen başka liste boşalmaz.
     */
    suspend fun clearContent(dbName: String) {
        dbSwitchMutex.withLock {
            val db = database ?: return
            if (AppDatabase.getCurrentDbName() != dbName) return
            db.withTransaction {
                db.liveDao().clearAllStreams()
                db.liveDao().clearCategories()
                db.vodDao().clearAllStreams()
                db.vodDao().clearCategories()
                db.seriesDao().clearAllStreams()
                db.seriesDao().clearCategories()
                db.epgDao().deleteAll()
            }
            clearMemoryCaches()
        }
    }

    // 0ms gecikme için Bellek İçi Önbellek (In-Memory Cache)
    private val liveStreamsCache = ConcurrentHashMap<String, List<LiveStream>>()
    private val vodStreamsCache = ConcurrentHashMap<String, List<VodStream>>()
    private val seriesStreamsCache = ConcurrentHashMap<String, List<SeriesStream>>()

    private val liveCategoriesCache = CopyOnWriteArrayList<LiveCategory>()
    private val vodCategoriesCache = CopyOnWriteArrayList<VodCategory>()
    private val seriesCategoriesCache = CopyOnWriteArrayList<SeriesCategory>()

    fun getCachedLiveStreams(categoryId: String?): List<LiveStream>? = liveStreamsCache[categoryId ?: "all"]
    fun getCachedVodStreams(categoryId: String?): List<VodStream>? = vodStreamsCache[categoryId ?: "all"]
    fun getCachedSeriesStreams(categoryId: String?): List<SeriesStream>? = seriesStreamsCache[categoryId ?: "all"]

    fun getCachedLiveCategories(): List<LiveCategory> = liveCategoriesCache.toList()
    fun getCachedVodCategories(): List<VodCategory> = vodCategoriesCache.toList()
    fun getCachedSeriesCategories(): List<SeriesCategory> = seriesCategoriesCache.toList()

    fun clearCache() {
        liveStreamsCache.clear()
        vodStreamsCache.clear()
        seriesStreamsCache.clear()
        liveCategoriesCache.clear()
        vodCategoriesCache.clear()
        seriesCategoriesCache.clear()
    }

    /** G-028: Senkron indirmelerinin geçici dosya klasörü (cacheDir/sync). Context yoksa null. */
    private val syncTempDir: java.io.File?
        get() = context?.let { java.io.File(it.cacheDir, "sync") }

    /** G-028: Uygulama açılışında önceki oturumdan kalan geçici dosyaları temizler. */
    fun cleanupSyncTempFiles() {
        syncTempDir?.let { clearSyncTempDir(it) }
        // Rehber (EpgRepository) ve M3U (M3uSync) klasörleri: süren indirme silinmesin diye yalnız eski dosyalar
        context?.let {
            clearOldTempFiles(java.io.File(it.cacheDir, "epg"))
            clearOldTempFiles(java.io.File(it.cacheDir, "m3u"))
        }
    }

    // İlk istekte kurulur; açılışta ana iş parçacığını bekletmesin
    private val client by lazy { OkHttpClient.Builder()
        .dns(BoundedDns.instance)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor(FailoverInterceptor())
        .addInterceptor { chain ->
            val original = chain.request()
            val request = original.newBuilder()
                .header("User-Agent", "IPTV Smarters Pro")
                .header("Connection", "close")
                .header("Accept", "*/*")
                .build()
            chain.proceed(request)
        }
        .build() }

    /** Kategori istekleri küçüktür: yanıt vermeyen sunucuda hata kısa sürede görünsün. Havuz [client] ile ortaktır. */
    private val categoryClient by lazy {
        client.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /** Kullanıcının başında beklediği istekler (giriş, ayrıntı, kısa rehber): kısa süreler, [client] ile ortak havuz. */
    private val interactiveClient by lazy {
        client.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private var customServerUrl: String = ""

    var serverUrl: String
        get() = if (customServerUrl.isNotBlank()) customServerUrl else FailoverInterceptor.currentWorkingBaseUrl
        set(value) {
            val clean = value.trimEnd('/')
            customServerUrl = clean
            if (AppConfig.isJawServer(clean)) {
                FailoverInterceptor.setWorkingBaseUrl(clean)
            }
        }

    var username: String = ""
    var password: String = ""

    /**
     * G-082: Etkin liste M3U mu? M3U listede Xtream API çağrısı yapılmaz ve oynatma adresi kayıttaki
     * doğrudan adrestir. Her updateCredentials çağrısında yeniden belirlenir (varsayılan Xtream).
     */
    @Volatile
    var isM3uPlaylist: Boolean = false
        private set

    /** G-082: M3U doğrudan adres önbelleği ("live:12" / "vod:34" -> adres). Liste değişince temizlenir. */
    private val m3uUrlCache = ConcurrentHashMap<String, String>()

    fun updateCredentials(url: String, user: String, pass: String, isM3u: Boolean = false) {
        this.serverUrl = url.trimEnd('/')
        this.username = user.trim()
        this.password = pass.trim()
        this.isM3uPlaylist = isM3u
        shortEpgPausedUntilNs = Long.MIN_VALUE
        m3uUrlCache.clear()
    }

    /**
     * G-082: M3U listede kaydın doğrudan oynatma adresini veritabanından okur (tek satır, birincil anahtarla).
     * Canlı: live_streams.directSource; film: vod_streams.streamType (M3uSync film adresini orada tutar).
     */
    private fun m3uDirectUrl(isVod: Boolean, streamId: Int): String? {
        val key = (if (isVod) "vod:" else "live:") + streamId
        m3uUrlCache[key]?.let { return it }
        val db = database ?: return null
        val sql = if (isVod) {
            "SELECT streamType FROM vod_streams WHERE streamId = ? LIMIT 1"
        } else {
            "SELECT directSource FROM live_streams WHERE streamId = ? LIMIT 1"
        }
        return try {
            db.openHelper.readableDatabase.query(sql, arrayOf<Any?>(streamId)).use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
            }?.takeIf { it.contains("://") }?.also { m3uUrlCache[key] = it }
        } catch (e: Exception) {
            logWarn("M3U adresi okunamadı (${e.javaClass.simpleName})")
            null
        }
    }

    private fun buildApiUrl(action: String? = null, extraParams: Map<String, String> = emptyMap()): String {
        val base = "$serverUrl/player_api.php?username=${UrlParts.query(username)}&password=${UrlParts.query(password)}"
        val actionParam = if (action != null) "&action=$action" else ""
        val extra = extraParams.entries.joinToString("") { "&${it.key}=${it.value}" }
        return "$base$actionParam$extra"
    }

    /**
     * G-060: Toplu program rehberini (XMLTV) önce dosyaya indirir (G-028 yardımcısıyla, akış halinde).
     * Adres kullanıcı adı ve şifre içerir: hiçbir log'a ya da hata metnine yazılmaz.
     */
    suspend fun downloadXmltvToFile(dir: java.io.File): java.io.File =
        if (isM3uPlaylist) throw java.io.IOException("M3U listede sunucu rehberi yok") else downloadXmltvFromUrl("$serverUrl/xmltv.php?username=${UrlParts.query(username)}&password=${UrlParts.query(password)}", dir)

    /** G-060: Verilen program rehberi adresini (ör. M3U listesindeki harici adres) dosyaya indirir. Adres log'a yazılmaz. */
    suspend fun downloadXmltvFromUrl(url: String, dir: java.io.File): java.io.File = withContext(Dispatchers.IO) {
        val response = client.newCall(Request.Builder().url(url).get().build()).await()
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw java.io.IOException("HTTP $code")
        }
        downloadBodyToFile(response, dir, "xmltv")
    }

    /**
     * Ortak yeniden deneme motoru:
     * HTTP 429, 503, 502 ve SocketTimeout / IO istisnalarında en fazla 3 deneme yapar.
     * Bekleme süresi Retry-After başlığından okunur; yoksa sırasıyla 2s, 5s, 10s uygulanır.
     * Bağlanamama ve zaman aşımında en fazla [MAX_CONNECTIVITY_ATTEMPTS] deneme: her biri zaten uzun bekletir.
     */
    suspend fun executeWithRetry(
        request: Request,
        httpClient: OkHttpClient = client,
        onRetry: ((attempt: Int, max: Int, waitSec: Int) -> Unit)? = null
    ): okhttp3.Response {
        val maxAttempts = 3
        var lastException: Exception? = null
        val actionName = request.url.queryParameter("action") ?: "auth_or_base"

        for (attempt in 1..maxAttempts) {
            val startMs = System.currentTimeMillis()
            try {
                val response = httpClient.newCall(request).await()
                val firstByteMs = System.currentTimeMillis() - startMs
                val code = response.code

                if (BuildConfig.DEBUG) {
                    val networkResp = response.networkResponse
                    val contentEncoding = networkResp?.header("Content-Encoding") ?: response.header("Content-Encoding") ?: "none"
                    val contentLength = networkResp?.header("Content-Length") ?: response.header("Content-Length") ?: "unknown"
                    val retryAfter = response.header("Retry-After") ?: "none"
                    android.util.Log.d(
                        "SyncTiming",
                        "İstek: $actionName, HTTP: $code, İlk bayt: ${firstByteMs}ms, Boyut: $contentLength, gzip: $contentEncoding, Retry-After: $retryAfter, Deneme: $attempt"
                    )
                }

                if (response.isSuccessful) {
                    return response
                }

                if (code == 429 || code == 503 || code == 502) {
                    if (attempt < maxAttempts) {
                        val retryAfterHeader = response.header("Retry-After")?.toLongOrNull()
                        val waitSec = (retryAfterHeader ?: when (attempt) {
                            1 -> 2L
                            2 -> 5L
                            else -> 10L
                        }).coerceIn(1L, 30L).toInt()

                        response.close()
                        android.util.Log.w("XtreamRepository", "HTTP $code alındı, $waitSec sn sonra tekrar deneniyor ($attempt/$maxAttempts)")
                        onRetry?.invoke(attempt, maxAttempts, waitSec)
                        delay(waitSec * 1000L)
                        continue
                    }
                }

                // Yeniden denenmeyecek durum veya deneme hakları bitti
                return response
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                lastException = e
                val isNetworkOrTimeout = e is SocketTimeoutException || e is java.io.IOException
                val attemptLimit = if (isConnectivityFailure(e)) MAX_CONNECTIVITY_ATTEMPTS else maxAttempts
                if (attempt < attemptLimit && isNetworkOrTimeout) {
                    val waitSec = when (attempt) {
                        1 -> 2
                        2 -> 5
                        else -> 10
                    }
                    android.util.Log.w("XtreamRepository", "Bağlantı hatası (${e.javaClass.simpleName}), $waitSec sn sonra tekrar deneniyor ($attempt/$attemptLimit)")
                    onRetry?.invoke(attempt, attemptLimit, waitSec)
                    delay(waitSec * 1000L)
                } else {
                    throw e
                }
            }
        }
        throw lastException ?: java.io.IOException("İstek başarısız oldu")
    }

    suspend fun authenticate(url: String, user: String, pass: String): Result<XtreamAuthResponse> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = url.trim().trimEnd('/')
            val cleanUser = user.trim()
            val cleanPass = pass.trim()
            val apiUrl = "$cleanUrl/player_api.php?username=${UrlParts.query(cleanUser)}&password=${UrlParts.query(cleanPass)}"
            val request = Request.Builder().url(apiUrl).get().build()
            val authResponse = interactiveClient.newCall(request).await().use { resp ->
                if (!resp.isSuccessful) {
                    try {
                        android.util.Log.w("XtreamRepository", "Authentication failed with HTTP code ${resp.code}")
                    } catch (_: Throwable) {} // sessiz: günlük yazılamazsa akış etkilenmesin
                    val message = if (resp.code == 401 || resp.code == 403) WRONG_CREDENTIALS_MESSAGE
                        else "Sunucu şu an yanıt vermiyor. Biraz sonra tekrar dene."
                    return@withContext Result.failure(Exception(message))
                }
                val body = resp.body?.string() ?: ""
                gson.fromJson(body, XtreamAuthResponse::class.java)
            }

            // G-046: Sunucunun (çoğu zaman İngilizce) mesajını gösterme; sade Türkçe mesaj
            val status = authResponse?.userInfo?.status
            val problem = accountProblem(authResponse?.userInfo?.auth, status)
            when {
                authResponse != null && problem == null -> {
                    // Geri izleme aynı bilgiyi ayrıca istemesin
                    authResponse.serverInfo?.timezone?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        serverTimezone = "$cleanUrl|$cleanUser" to it
                    }
                    Result.success(authResponse)
                }
                authResponse != null && subscriptionProblem(status) != null ->
                    Result.failure(SubscriptionInactiveException(problem.orEmpty(), authResponse))
                else -> Result.failure(Exception(problem))
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            try {
                android.util.Log.w("XtreamRepository", "Authentication error (${e.javaClass.simpleName})")
            } catch (_: Throwable) {} // sessiz: günlük yazılamazsa akış etkilenmesin
            Result.failure(Exception(toUserMessage(e)))
        }
    }

    // ============================================================================
    // OYNATMA LİSTESİ ADIM ADIM TAM SENKRONİZASYON (5 ADIMLI ÇEKİRDEK MOTOR)
    // ============================================================================

    suspend fun syncAllCategories(
        onRetry: ((attempt: Int, max: Int, waitSec: Int) -> Unit)? = null
    ): Result<CategorySyncResult> = withContext(Dispatchers.IO) {
        try {
            // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
            if (isM3uPlaylist) return@withContext Result.success(CategorySyncResult(0, 0, 0, 0))
            val liveRes = fetchAndSaveLiveCategories(onRetry)
            // Sunucuya ulaşılamıyorsa öteki iki istek de aynı süreyi bekletir; yalnız yanıtı geciken sunucuda sürdürülür
            liveRes.exceptionOrNull()?.let { if (isServerUnreachable(it)) return@withContext Result.failure(it) }
            val vodRes = fetchAndSaveVodCategories(onRetry)
            val seriesRes = fetchAndSaveSeriesCategories(onRetry)

            if (liveRes.isFailure && vodRes.isFailure && seriesRes.isFailure) {
                val firstErr = liveRes.exceptionOrNull()
                    ?: vodRes.exceptionOrNull()
                    ?: seriesRes.exceptionOrNull()
                    ?: Exception("Kategoriler alınamadı")
                return@withContext Result.failure(firstErr)
            }

            val liveCount = liveRes.getOrNull()?.size ?: 0
            val vodCount = vodRes.getOrNull()?.size ?: 0
            val seriesCount = seriesRes.getOrNull()?.size ?: 0
            val total = liveCount + vodCount + seriesCount

            Result.success(CategorySyncResult(liveCount, vodCount, seriesCount, total))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Bir türün içeriği kaydedilmeden önce kategorileri hazır olmalı: kategorisiz inen içerikte +18 süzgeci çalışmaz.
     * İlk istekte alınamayan kategoriler burada yeniden istenir; yine alınamazsa hata döner. Çağıran, bu hatayı
     * yalnız sunucuda o türden içerik varsa ([jsonArrayHasItems]) adımı başarısız saymak için kullanır: yalnız
     * canlı yayın veren sağlayıcıda film ve dizi kategorisi isteği hata verse de eşitleme tamamlanabilsin.
     * Ekrandan istenen indirmede (fetchAndSave…Streams) hata doğrudan döner; içerik hiç istenmez.
     */
    private suspend fun missingCategoriesError(localIds: List<String>, fetch: suspend () -> Result<*>): Throwable? {
        if (localIds.isNotEmpty()) return null
        return fetch().exceptionOrNull()
    }

    /** [db] için sunucunun son gönderdiği kategori kimlikleri. */
    private class ServerCategories(val db: AppDatabase, val ids: Set<String>)

    private val serverCategories = java.util.concurrent.ConcurrentHashMap<String, ServerCategories>()

    /** Kategoriler bu oturumda bu veritabanı için alınmadıysa boştur. */
    private fun serverCategoryIds(type: String, db: AppDatabase): Set<String> =
        serverCategories[type]?.takeIf { it.db === db }?.ids.orEmpty()

    private suspend fun deleteEmptyLiveCategories(db: AppDatabase) {
        val seen = serverCategoryIds(CATEGORY_LIVE, db).ifEmpty { return }
        emptyStaleCategories(db.liveDao().getCategoriesList().map { it.categoryId to it.itemCount }, seen)
            .chunked(900).forEach { db.liveDao().deleteCategoriesByIds(it) }
    }

    private suspend fun deleteEmptyVodCategories(db: AppDatabase) {
        val seen = serverCategoryIds(CATEGORY_VOD, db).ifEmpty { return }
        emptyStaleCategories(db.vodDao().getCategoriesList().map { it.categoryId to it.itemCount }, seen)
            .chunked(900).forEach { db.vodDao().deleteCategoriesByIds(it) }
    }

    private suspend fun deleteEmptySeriesCategories(db: AppDatabase) {
        val seen = serverCategoryIds(CATEGORY_SERIES, db).ifEmpty { return }
        emptyStaleCategories(db.seriesDao().getCategoriesList().map { it.categoryId to it.itemCount }, seen)
            .chunked(900).forEach { db.seriesDao().deleteCategoriesByIds(it) }
    }

    /**
     * Yeni liste eldekinin yarısından azsa silmeye izin var mı? İlk seferinde sayı saklanır; sonraki tam indirme
     * aynı sayıyı verirse paket gerçekten küçülmüştür. Süresi dolan hesapta bazı paneller birkaç kayıtlık sahte
     * liste gönderir: içerik boşa silinmesin diye hesap silmeden hemen önce sunucuya sorulur.
     */
    private suspend fun shrinkConfirmed(existingCount: Int, seenCount: Int, label: String): Boolean {
        val store = context?.appDataStore ?: return false
        val key = stringPreferencesKey(UserPreferences.shrunkSyncKey(AppDatabase.getCurrentDbName(), label))
        if (!isShrunk(existingCount, seenCount)) {
            if (seenCount > 0 && store.data.first()[key] != null) store.edit { it.remove(key) }
            return false
        }
        val now = System.currentTimeMillis()
        return when (shrinkDecision(ShrunkSync.decode(store.data.first()[key]), seenCount, now)) {
            ShrinkDecision.REMEMBER -> {
                store.edit { it[key] = ShrunkSync(seenCount, now).encode() }
                false
            }
            ShrinkDecision.WAIT -> false
            ShrinkDecision.CONFIRMED -> {
                val active = authenticate(serverUrl, username, password).isSuccess
                if (active) store.edit { it.remove(key) }
                active
            }
        }
    }

    suspend fun syncLiveStreams(
        onProgress: ((savedCount: Int) -> Unit)? = null,
        onRetry: ((attempt: Int, max: Int, waitSec: Int) -> Unit)? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        val db = database ?: return@withContext Result.failure(Exception("Veritabanı başlatılamadı"))
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.success(0)
        val syncStartMs = System.currentTimeMillis()
        try {
            val categoryError =
                missingCategoriesError(db.liveDao().getAllCategoryIds()) { fetchAndSaveLiveCategories(onRetry) }
            val url = buildApiUrl("get_live_streams")
            val request = Request.Builder().url(url).get().build()
            var totalSaved = 0
            val seenIds = HashSet<Int>()

            val tempFile = executeWithRetry(request, onRetry = onRetry).use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP Hatası: ${response.code}"))
                }
                if (response.body == null) {
                    return@withContext Result.failure(Exception("Boş sunucu yanıtı"))
                }
                val tempDir = syncTempDir ?: throw java.io.IOException("Geçici klasör yok")
                downloadBodyToFile(response, tempDir, "live") { }
            }

            try {
                // Kategorisi alınamayan içerik kaydedilmez
                if (categoryError != null && jsonArrayHasItems(tempFile)) {
                    return@withContext Result.failure(categoryError)
                }
                tempFile.bufferedReader(Charsets.UTF_8).use { reader ->
                    val jsonReader = JsonReader(reader)
                    jsonReader.isLenient = true

                    if (jsonReader.peek() != JsonToken.BEGIN_ARRAY) {
                        return@withContext Result.failure(Exception("HTTP Hatası: geçersiz yanıt"))
                    }

                    jsonReader.beginArray()
                    val chunk = ArrayList<LiveStreamEntity>(2000)

                    while (jsonReader.hasNext()) {
                        gson.readRecord(jsonReader, LiveStream::class.java) { stream ->
                            if (stream.streamId > 0 && !stream.name.isNullOrBlank()) {
                                chunk.add(stream.toEntity())
                                seenIds.add(stream.streamId)
                            }
                        }
                        if (chunk.size >= 2000) {
                            val toInsert = ArrayList(chunk)
                            db.withTransaction {
                                db.writeChangedLive(toInsert)
                            }
                            totalSaved += toInsert.size
                            onProgress?.invoke(totalSaved)
                            chunk.clear()
                        }
                    }

                    if (chunk.isNotEmpty()) {
                        val toInsert = ArrayList(chunk)
                        db.withTransaction {
                            db.writeChangedLive(toInsert)
                        }
                        totalSaved += toInsert.size
                        onProgress?.invoke(totalSaved)
                        chunk.clear()
                    }

                    try { jsonReader.endArray() } catch (_: Exception) {} // sessiz: akış sonu temizliği
                }
            } finally {
                tempFile.delete()
            }

            // Sunucuda artık bulunmayan eski canlı yayınları temizle
            val existingIds = db.liveDao().getAllStreamIds()
            val staleIds = safeStaleIds(existingIds, seenIds, "LiveStreams", shrinkConfirmed(existingIds.size, seenIds.size, "LiveStreams"))
            if (staleIds.isNotEmpty()) {
                db.withTransaction {
                    staleIds.chunked(900).forEach { chunk ->
                        db.liveDao().deleteStreamsByIds(chunk)
                    }
                }
            }

            db.liveDao().updateAllCategoryItemCounts()
            // Eski içerik az önce silindi: sunucudan kalkmış kategori şimdi boşaldıysa listede kalmasın
            deleteEmptyLiveCategories(db)
            if (BuildConfig.DEBUG) {
                val duration = System.currentTimeMillis() - syncStartMs
                android.util.Log.d(
                    "SyncTiming",
                    "Akış tamamlandı: get_live_streams, Toplam süre: ${duration}ms, Kayıt sayısı: $totalSaved"
                )
            }
            Result.success(totalSaved)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    private suspend fun parseAndInsertVodChunk(
        reader: java.io.Reader,
        db: AppDatabase,
        chunkSize: Int = 1000,
        dbMutex: Mutex? = null,
        onIdSeen: ((Int) -> Unit)? = null,
        onChunkInserted: (count: Int) -> Unit
    ): Int {
        var count = 0
        val jsonReader = JsonReader(reader)
        jsonReader.isLenient = true
        if (jsonReader.peek() == JsonToken.BEGIN_ARRAY) {
            jsonReader.beginArray()
            val chunk = ArrayList<VodStreamEntity>(chunkSize)
            while (jsonReader.hasNext()) {
                gson.readRecord(jsonReader, VodStream::class.java) { stream ->
                    if (stream.streamId > 0 && !stream.name.isNullOrBlank()) {
                        chunk.add(stream.toEntity())
                        onIdSeen?.invoke(stream.streamId)
                    }
                }
                if (chunk.size >= chunkSize) {
                    val toInsert = ArrayList(chunk)
                    if (dbMutex != null) {
                        dbMutex.withLock {
                            db.withTransaction {
                                db.writeChangedVod(toInsert)
                            }
                        }
                    } else {
                        db.withTransaction {
                            db.writeChangedVod(toInsert)
                        }
                    }
                    count += toInsert.size
                    onChunkInserted(toInsert.size)
                    chunk.clear()
                }
            }
            if (chunk.isNotEmpty()) {
                val toInsert = ArrayList(chunk)
                if (dbMutex != null) {
                    dbMutex.withLock {
                        db.withTransaction {
                            db.writeChangedVod(toInsert)
                        }
                    }
                } else {
                    db.withTransaction {
                        db.writeChangedVod(toInsert)
                    }
                }
                count += toInsert.size
                onChunkInserted(toInsert.size)
                chunk.clear()
            }
            try { jsonReader.endArray() } catch (_: Exception) {} // sessiz: akış sonu temizliği
        } else {
            throw Exception("HTTP Hatası: geçersiz yanıt")
        }
        return count
    }

    private suspend fun parseAndInsertSeriesChunk(
        reader: java.io.Reader,
        db: AppDatabase,
        chunkSize: Int = 1000,
        dbMutex: Mutex? = null,
        onIdSeen: ((Int) -> Unit)? = null,
        onChunkInserted: (count: Int) -> Unit
    ): Int {
        var count = 0
        val jsonReader = JsonReader(reader)
        jsonReader.isLenient = true
        if (jsonReader.peek() == JsonToken.BEGIN_ARRAY) {
            jsonReader.beginArray()
            val chunk = ArrayList<SeriesStreamEntity>(chunkSize)
            while (jsonReader.hasNext()) {
                gson.readRecord(jsonReader, SeriesStream::class.java) { stream ->
                    if (stream.seriesId > 0 && !stream.name.isNullOrBlank()) {
                        chunk.add(stream.toEntity())
                        onIdSeen?.invoke(stream.seriesId)
                    }
                }
                if (chunk.size >= chunkSize) {
                    val toInsert = ArrayList(chunk)
                    if (dbMutex != null) {
                        dbMutex.withLock {
                            db.withTransaction {
                                db.writeChangedSeries(toInsert)
                            }
                        }
                    } else {
                        db.withTransaction {
                            db.writeChangedSeries(toInsert)
                        }
                    }
                    count += toInsert.size
                    onChunkInserted(toInsert.size)
                    chunk.clear()
                }
            }
            if (chunk.isNotEmpty()) {
                val toInsert = ArrayList(chunk)
                if (dbMutex != null) {
                    dbMutex.withLock {
                        db.withTransaction {
                            db.writeChangedSeries(toInsert)
                        }
                    }
                } else {
                    db.withTransaction {
                        db.writeChangedSeries(toInsert)
                    }
                }
                count += toInsert.size
                onChunkInserted(toInsert.size)
                chunk.clear()
            }
            try { jsonReader.endArray() } catch (_: Exception) {} // sessiz: akış sonu temizliği
        } else {
            throw Exception("HTTP Hatası: geçersiz yanıt")
        }
        return count
    }

    suspend fun syncVodStreams(
        onProgress: ((savedCount: Int, statusText: String) -> Unit)? = null,
        onRetry: ((attempt: Int, max: Int, waitSec: Int) -> Unit)? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        val db = database ?: return@withContext Result.failure(Exception("Veritabanı başlatılamadı"))
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.success(0)
        val syncStartMs = System.currentTimeMillis()
        try {
            val categoryError =
                missingCategoriesError(db.vodDao().getAllCategoryIds()) { fetchAndSaveVodCategories(onRetry) }
            var totalSaved = 0
            var bulkSucceeded = false
            val seenIds = HashSet<Int>()
            val seenMutex = Mutex()

            // 1. Önce tek parça tüm VOD listesini çekmeyi dene (Hızlı yöntem)
            val bulkUrl = buildApiUrl("get_vod_streams")
            var bulkAttempt = 0
            val maxBulkAttempts = 2
            var lastBulkHttpCode = 0

            while (bulkAttempt < maxBulkAttempts && !bulkSucceeded) {
                bulkAttempt++
                var responded = false
                try {
                    val request = Request.Builder().url(bulkUrl).get().build()
                    executeWithRetry(request, onRetry = onRetry).use { response ->
                        responded = true
                        if (response.isSuccessful) {
                            val body = response.body
                            if (body != null) {
                                var currentBulkSaved = 0
                                val tempDir = syncTempDir ?: throw java.io.IOException("Geçici klasör yok")
                                val tempFile = downloadBodyToFile(response, tempDir, "vod") { bytes ->
                                    onProgress?.invoke(0, "Filmler indiriliyor… ${formatMegabytes(bytes)}")
                                }
                                if (BuildConfig.DEBUG) {
                                    android.util.Log.d("SyncTiming", "Dosyaya indirildi: vod, ${tempFile.length()} bayt")
                                }
                                try {
                                    // Kategorisi alınamayan içerik kaydedilmez
                                    if (categoryError != null && jsonArrayHasItems(tempFile)) {
                                        return@withContext Result.failure(categoryError)
                                    }
                                    tempFile.bufferedReader(Charsets.UTF_8).use { reader ->
                                        parseAndInsertVodChunk(
                                            reader, db, chunkSize = 2000,
                                            onIdSeen = { seenIds.add(it) }
                                        ) { added ->
                                            currentBulkSaved += added
                                            onProgress?.invoke(currentBulkSaved, "$currentBulkSaved film kaydedildi")
                                        }
                                    }
                                } finally {
                                    tempFile.delete()
                                }
                                totalSaved = currentBulkSaved
                                bulkSucceeded = true
                            }
                        } else {
                            lastBulkHttpCode = response.code
                            android.util.Log.w("XtreamRepository", "Bulk get_vod_streams attempt $bulkAttempt returned HTTP ${response.code}")
                            if (bulkAttempt < maxBulkAttempts && response.code in listOf(500, 502, 503, 504)) {
                                delay(2000)
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    lastBulkHttpCode = 0
                    android.util.Log.w("XtreamRepository", "Bulk get_vod_streams attempt $bulkAttempt failed (${e.javaClass.simpleName})")
                    // Sunucuya ulaşılamıyor: ikinci tur ve kategori kategori indirme de aynı süreyi bekletip sonuç vermez
                    if (!responded && isServerUnreachable(e)) return@withContext Result.failure(e)
                    // Sunucu ayakta ama bütün listeyi süresinde hazırlayamıyor: aynı uzun bekleme yinelenmeden parçalı indirmeye geçilir
                    if (!responded && e is SocketTimeoutException) break
                    if (bulkAttempt < maxBulkAttempts && (e is SocketTimeoutException || e is java.io.IOException)) {
                        delay(2000)
                    }
                }
            }

            // 2. Eğer toplu liste 502 Bad Gateway / 500 / 503 / 504 veya zaman aşımı nedeniyle başarısız olduysa:
            // Sunucunun PHP-FPM belleğini zorlamadan Kategori Bazlı Parçalı İndirme (Category-by-Category Fallback) moduna geç
            var failedCategoryCount = 0
            var totalCategoryCount = 0
            if (!bulkSucceeded) {
                // Sunucu hesabı reddetti ya da yoğun: yüzlerce kategori isteği adres engeline yol açabilir
                if (lastBulkHttpCode == 401 || lastBulkHttpCode == 429) {
                    return@withContext Result.failure(Exception("HTTP Hatası: $lastBulkHttpCode"))
                }
                android.util.Log.i("XtreamRepository", "Switching to Category-by-Category fallback for VOD streams...")
                seenIds.clear()
                val onServer = serverCategoryIds(CATEGORY_VOD, db)
                // Sunucudan kalkmış kategori istenmez: hata dönerse gerçek kategorilerin indirilmesini durdurur
                val categories = db.vodDao().getCategoriesList().filter {
                    it.categoryId.isNotBlank() && it.categoryId != "all" && (onServer.isEmpty() || it.categoryId in onServer)
                }.ifEmpty {
                    fetchAndSaveVodCategories(onRetry).getOrNull()?.map { it.toEntity() }?.filter {
                        it.categoryId.isNotBlank() && it.categoryId != "all"
                    } ?: emptyList()
                }

                if (categories.isNotEmpty()) {
                    totalCategoryCount = categories.size
                    val totalCategories = totalCategoryCount
                    val processedCategories = AtomicInteger(0)
                    val failedCategories = AtomicInteger(0)
                    val consecutiveFailures = AtomicInteger(0)
                    val lastExceptionRef = AtomicReference<Exception?>(null)
                    val totalSavedAtomic = AtomicInteger(totalSaved)
                    val semaphore = Semaphore(3)
                    val dbWriteMutex = Mutex()

                    onProgress?.invoke(totalSavedAtomic.get(), "Kategori bazlı parçalı indirme başlatılıyor (0/$totalCategories)...")

                    coroutineScope {
                        categories.map { cat ->
                            async(Dispatchers.IO) {
                                semaphore.withPermit<Unit> {
                                    try {
                                        // Art arda hatalarda sunucu yanıt vermiyor demektir: kalanlara istek atma
                                        if (consecutiveFailures.get() >= MAX_CONSECUTIVE_CATEGORY_FAILURES) {
                                            failedCategories.incrementAndGet()
                                            return@withPermit
                                        }
                                        val catUrl = buildApiUrl("get_vod_streams", mapOf("category_id" to cat.categoryId))
                                        val catRequest = Request.Builder().url(catUrl).get().build()
                                        executeWithRetry(catRequest, onRetry = onRetry).use { catResponse ->
                                            if (catResponse.isSuccessful) {
                                                val catBody = catResponse.body
                                                if (catBody != null) {
                                                    val tempDir = syncTempDir ?: throw java.io.IOException("Geçici klasör yok")
                                                    val tempFile = downloadBodyToFile(catResponse, tempDir, "vod-cat-${cat.categoryId}") { }
                                                    try {
                                                        tempFile.bufferedReader(Charsets.UTF_8).use { reader ->
                                                            parseAndInsertVodChunk(
                                                                reader, db, chunkSize = 500, dbMutex = dbWriteMutex,
                                                                onIdSeen = { id ->
                                                                    synchronized(seenIds) {
                                                                        seenIds.add(id)
                                                                    }
                                                                }
                                                            ) { added ->
                                                                val currentTotal = totalSavedAtomic.addAndGet(added)
                                                                val curCatIdx = processedCategories.get()
                                                                onProgress?.invoke(
                                                                    currentTotal,
                                                                    "$currentTotal film kaydedildi - Kategori $curCatIdx/$totalCategories"
                                                                )
                                                            }
                                                        }
                                                    } finally {
                                                        tempFile.delete()
                                                    }
                                                    consecutiveFailures.set(0)
                                                } else {
                                                    failedCategories.incrementAndGet()
                                                    consecutiveFailures.incrementAndGet()
                                                    lastExceptionRef.set(Exception("Boş sunucu yanıtı"))
                                                }
                                            } else {
                                                failedCategories.incrementAndGet()
                                                consecutiveFailures.incrementAndGet()
                                                lastExceptionRef.set(Exception("HTTP Hatası: ${catResponse.code}"))
                                            }
                                        }
                                    } catch (catEx: Exception) {
                                        if (catEx is CancellationException) throw catEx
                                        failedCategories.incrementAndGet()
                                        consecutiveFailures.incrementAndGet()
                                        lastExceptionRef.set(catEx)
                                        android.util.Log.w("XtreamRepository", "Category ${cat.categoryName} (${cat.categoryId}) VOD sync failed (${catEx.javaClass.simpleName})")
                                    } finally {
                                        val curCatIdx = processedCategories.incrementAndGet()
                                        val currentTotal = totalSavedAtomic.get()
                                        onProgress?.invoke(
                                            currentTotal,
                                            "$currentTotal film kaydedildi - Kategori $curCatIdx/$totalCategories"
                                        )
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                    totalSaved = totalSavedAtomic.get()
                    failedCategoryCount = failedCategories.get()
                    if (failedCategoryCount == totalCategories) {
                        return@withContext Result.failure(lastExceptionRef.get() ?: Exception("HTTP Hatası: Tüm kategoriler başarısız oldu"))
                    }
                } else {
                    return@withContext Result.failure(Exception("VOD kategorileri bulunamadı ve toplu indirme başarısız oldu"))
                }
            }

            // Sunucuda artık bulunmayan eski VOD filmlerini temizle
            if (bulkSucceeded || failedCategoryCount == 0) {
                val existingIds = db.vodDao().getAllStreamIds()
                val staleIds = safeStaleIds(existingIds, seenIds, "VodStreams", shrinkConfirmed(existingIds.size, seenIds.size, "VodStreams"))
                if (staleIds.isNotEmpty()) {
                    db.withTransaction {
                        staleIds.chunked(900).forEach { chunk ->
                            db.vodDao().deleteStreamsByIds(chunk)
                        }
                    }
                }
            } else {
                android.util.Log.w("XtreamRepository", "Kısmi senkron, eski içerik korunuyor ($failedCategoryCount/$totalCategoryCount kategori başarısız)")
            }

            db.vodDao().updateAllCategoryItemCounts()
            // Eski içerik az önce silindi: sunucudan kalkmış kategori şimdi boşaldıysa listede kalmasın
            deleteEmptyVodCategories(db)
            if (BuildConfig.DEBUG) {
                val duration = System.currentTimeMillis() - syncStartMs
                val method = if (bulkSucceeded) "toplu" else "kategori_yedek"
                android.util.Log.d(
                    "SyncTiming",
                    "Akış tamamlandı: get_vod_streams, Yöntem: $method, Toplam süre: ${duration}ms, Kayıt sayısı: $totalSaved"
                )
            }
            Result.success(totalSaved)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun syncSeriesStreams(
        onProgress: ((savedCount: Int, statusText: String) -> Unit)? = null,
        onRetry: ((attempt: Int, max: Int, waitSec: Int) -> Unit)? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        val db = database ?: return@withContext Result.failure(Exception("Veritabanı başlatılamadı"))
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.success(0)
        val syncStartMs = System.currentTimeMillis()
        try {
            val categoryError =
                missingCategoriesError(db.seriesDao().getAllCategoryIds()) { fetchAndSaveSeriesCategories(onRetry) }
            var totalSaved = 0
            var bulkSucceeded = false
            val seenIds = HashSet<Int>()

            // 1. Önce tek parça toplu isteği dene (Hızlı yöntem)
            val bulkUrl = buildApiUrl("get_series")
            var bulkAttempt = 0
            val maxBulkAttempts = 2
            var lastBulkHttpCode = 0

            while (bulkAttempt < maxBulkAttempts && !bulkSucceeded) {
                bulkAttempt++
                var responded = false
                try {
                    val request = Request.Builder().url(bulkUrl).get().build()
                    executeWithRetry(request, onRetry = onRetry).use { response ->
                        responded = true
                        if (response.isSuccessful) {
                            val body = response.body
                            if (body != null) {
                                var currentBulkSaved = 0
                                val tempDir = syncTempDir ?: throw java.io.IOException("Geçici klasör yok")
                                val tempFile = downloadBodyToFile(response, tempDir, "series") { bytes ->
                                    onProgress?.invoke(0, "Diziler indiriliyor… ${formatMegabytes(bytes)}")
                                }
                                if (BuildConfig.DEBUG) {
                                    android.util.Log.d("SyncTiming", "Dosyaya indirildi: series, ${tempFile.length()} bayt")
                                }
                                try {
                                    // Kategorisi alınamayan içerik kaydedilmez
                                    if (categoryError != null && jsonArrayHasItems(tempFile)) {
                                        return@withContext Result.failure(categoryError)
                                    }
                                    tempFile.bufferedReader(Charsets.UTF_8).use { reader ->
                                        parseAndInsertSeriesChunk(
                                            reader, db, chunkSize = 2000,
                                            onIdSeen = { seenIds.add(it) }
                                        ) { added ->
                                            currentBulkSaved += added
                                            onProgress?.invoke(currentBulkSaved, "$currentBulkSaved dizi kaydedildi")
                                        }
                                    }
                                } finally {
                                    tempFile.delete()
                                }
                                totalSaved = currentBulkSaved
                                bulkSucceeded = true
                            }
                        } else {
                            lastBulkHttpCode = response.code
                            android.util.Log.w("XtreamRepository", "Bulk get_series attempt $bulkAttempt returned HTTP ${response.code}")
                            if (bulkAttempt < maxBulkAttempts && response.code in listOf(500, 502, 503, 504)) {
                                delay(2000)
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    lastBulkHttpCode = 0
                    android.util.Log.w("XtreamRepository", "Bulk get_series attempt $bulkAttempt failed (${e.javaClass.simpleName})")
                    // Sunucuya ulaşılamıyor: ikinci tur ve kategori kategori indirme de aynı süreyi bekletip sonuç vermez
                    if (!responded && isServerUnreachable(e)) return@withContext Result.failure(e)
                    // Sunucu ayakta ama bütün listeyi süresinde hazırlayamıyor: aynı uzun bekleme yinelenmeden parçalı indirmeye geçilir
                    if (!responded && e is SocketTimeoutException) break
                    if (bulkAttempt < maxBulkAttempts && (e is SocketTimeoutException || e is java.io.IOException)) {
                        delay(2000)
                    }
                }
            }

            // 2. Kategori bazlı parçalı indirmeye geç (Category-by-Category Fallback)
            var failedCategoryCount = 0
            var totalCategoryCount = 0
            if (!bulkSucceeded) {
                // Sunucu hesabı reddetti ya da yoğun: yüzlerce kategori isteği adres engeline yol açabilir
                if (lastBulkHttpCode == 401 || lastBulkHttpCode == 429) {
                    return@withContext Result.failure(Exception("HTTP Hatası: $lastBulkHttpCode"))
                }
                android.util.Log.i("XtreamRepository", "Switching to Category-by-Category fallback for Series streams...")
                seenIds.clear()
                val onServer = serverCategoryIds(CATEGORY_SERIES, db)
                // Sunucudan kalkmış kategori istenmez: hata dönerse gerçek kategorilerin indirilmesini durdurur
                val categories = db.seriesDao().getCategoriesList().filter {
                    it.categoryId.isNotBlank() && it.categoryId != "all" && (onServer.isEmpty() || it.categoryId in onServer)
                }.ifEmpty {
                    fetchAndSaveSeriesCategories(onRetry).getOrNull()?.map { it.toEntity() }?.filter {
                        it.categoryId.isNotBlank() && it.categoryId != "all"
                    } ?: emptyList()
                }

                if (categories.isNotEmpty()) {
                    totalCategoryCount = categories.size
                    val totalCategories = totalCategoryCount
                    val processedCategories = AtomicInteger(0)
                    val failedCategories = AtomicInteger(0)
                    val consecutiveFailures = AtomicInteger(0)
                    val lastExceptionRef = AtomicReference<Exception?>(null)
                    val totalSavedAtomic = AtomicInteger(totalSaved)
                    val semaphore = Semaphore(3)
                    val dbWriteMutex = Mutex()

                    onProgress?.invoke(totalSavedAtomic.get(), "Kategori bazlı parçalı indirme başlatılıyor (0/$totalCategories)...")

                    coroutineScope {
                        categories.map { cat ->
                            async(Dispatchers.IO) {
                                semaphore.withPermit<Unit> {
                                    try {
                                        // Art arda hatalarda sunucu yanıt vermiyor demektir: kalanlara istek atma
                                        if (consecutiveFailures.get() >= MAX_CONSECUTIVE_CATEGORY_FAILURES) {
                                            failedCategories.incrementAndGet()
                                            return@withPermit
                                        }
                                        val catUrl = buildApiUrl("get_series", mapOf("category_id" to cat.categoryId))
                                        val catRequest = Request.Builder().url(catUrl).get().build()
                                        executeWithRetry(catRequest, onRetry = onRetry).use { catResponse ->
                                            if (catResponse.isSuccessful) {
                                                val catBody = catResponse.body
                                                if (catBody != null) {
                                                    val tempDir = syncTempDir ?: throw java.io.IOException("Geçici klasör yok")
                                                    val tempFile = downloadBodyToFile(catResponse, tempDir, "series-cat-${cat.categoryId}") { }
                                                    try {
                                                        tempFile.bufferedReader(Charsets.UTF_8).use { reader ->
                                                            parseAndInsertSeriesChunk(
                                                                reader, db, chunkSize = 500, dbMutex = dbWriteMutex,
                                                                onIdSeen = { id ->
                                                                    synchronized(seenIds) {
                                                                        seenIds.add(id)
                                                                    }
                                                                }
                                                            ) { added ->
                                                                val currentTotal = totalSavedAtomic.addAndGet(added)
                                                                val curCatIdx = processedCategories.get()
                                                                onProgress?.invoke(
                                                                    currentTotal,
                                                                    "$currentTotal dizi kaydedildi - Kategori $curCatIdx/$totalCategories"
                                                                )
                                                            }
                                                        }
                                                    } finally {
                                                        tempFile.delete()
                                                    }
                                                    consecutiveFailures.set(0)
                                                } else {
                                                    failedCategories.incrementAndGet()
                                                    consecutiveFailures.incrementAndGet()
                                                    lastExceptionRef.set(Exception("Boş sunucu yanıtı"))
                                                }
                                            } else {
                                                failedCategories.incrementAndGet()
                                                consecutiveFailures.incrementAndGet()
                                                lastExceptionRef.set(Exception("HTTP Hatası: ${catResponse.code}"))
                                            }
                                        }
                                    } catch (catEx: Exception) {
                                        if (catEx is CancellationException) throw catEx
                                        failedCategories.incrementAndGet()
                                        consecutiveFailures.incrementAndGet()
                                        lastExceptionRef.set(catEx)
                                        android.util.Log.w("XtreamRepository", "Category ${cat.categoryName} (${cat.categoryId}) Series sync failed (${catEx.javaClass.simpleName})")
                                    } finally {
                                        val curCatIdx = processedCategories.incrementAndGet()
                                        val currentTotal = totalSavedAtomic.get()
                                        onProgress?.invoke(
                                            currentTotal,
                                            "$currentTotal dizi kaydedildi - Kategori $curCatIdx/$totalCategories"
                                        )
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                    totalSaved = totalSavedAtomic.get()
                    failedCategoryCount = failedCategories.get()
                    if (failedCategoryCount == totalCategories) {
                        return@withContext Result.failure(lastExceptionRef.get() ?: Exception("HTTP Hatası: Tüm kategoriler başarısız oldu"))
                    }
                } else {
                    return@withContext Result.failure(Exception("Dizi kategorileri bulunamadı ve toplu indirme başarısız oldu"))
                }
            }

            // Sunucuda artık bulunmayan eski dizileri temizle
            if (bulkSucceeded || failedCategoryCount == 0) {
                val existingIds = db.seriesDao().getAllSeriesIds()
                val staleIds = safeStaleIds(existingIds, seenIds, "SeriesStreams", shrinkConfirmed(existingIds.size, seenIds.size, "SeriesStreams"))
                if (staleIds.isNotEmpty()) {
                    db.withTransaction {
                        staleIds.chunked(900).forEach { chunk ->
                            db.seriesDao().deleteSeriesByIds(chunk)
                        }
                    }
                }
            } else {
                android.util.Log.w("XtreamRepository", "Kısmi senkron, eski içerik korunuyor ($failedCategoryCount/$totalCategoryCount kategori başarısız)")
            }

            db.seriesDao().updateAllCategoryItemCounts()
            // Eski içerik az önce silindi: sunucudan kalkmış kategori şimdi boşaldıysa listede kalmasın
            deleteEmptySeriesCategories(db)
            if (BuildConfig.DEBUG) {
                val duration = System.currentTimeMillis() - syncStartMs
                val method = if (bulkSucceeded) "toplu" else "kategori_yedek"
                android.util.Log.d(
                    "SyncTiming",
                    "Akış tamamlandı: get_series, Yöntem: $method, Toplam süre: ${duration}ms, Kayıt sayısı: $totalSaved"
                )
            }
            Result.success(totalSaved)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun optimizeAndPreload(): Result<Unit> = withContext(Dispatchers.IO) {
        val db = database ?: return@withContext Result.failure(Exception("Veritabanı başlatılamadı"))
        try {
            // Öğe sayılarını güncelle
            db.liveDao().updateAllCategoryItemCounts()
            db.vodDao().updateAllCategoryItemCounts()
            db.seriesDao().updateAllCategoryItemCounts()

            // Yalnızca hafif kategori listelerini önbelleğe al (tüm akış tabloları belleğe yüklenmez -> OOM önlenir)
            val liveCats = db.liveDao().getCategories().firstOrNull() ?: emptyList()
            val vodCats = db.vodDao().getCategories().firstOrNull() ?: emptyList()
            val seriesCats = db.seriesDao().getCategories().firstOrNull() ?: emptyList()

            liveCategoriesCache.clear()
            liveCategoriesCache.addAll(liveCats.map { it.toModel() })

            vodCategoriesCache.clear()
            vodCategoriesCache.addAll(vodCats.map { it.toModel() })

            seriesCategoriesCache.clear()
            seriesCategoriesCache.addAll(seriesCats.map { it.toModel() })

            liveStreamsCache.clear()
            vodStreamsCache.clear()
            seriesStreamsCache.clear()

            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    // ============================================================================
    // CANLI YAYIN: STREAMING (JSONREADER) & ROOM SENKRONİZASYONU
    // ============================================================================

    suspend fun fetchAndSaveLiveCategories(
        onRetry: ((attempt: Int, max: Int, waitSec: Int) -> Unit)? = null
    ): Result<List<LiveCategory>> = withContext(Dispatchers.IO) {
        val db = database ?: return@withContext Result.failure(Exception("Veritabanı başlatılamadı"))
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.success(db.liveDao().getCategoriesList().map { it.toModel() })
        try {
            val url = buildApiUrl("get_live_categories")
            val request = Request.Builder().url(url).get().build()
            val categories = mutableListOf<LiveCategory>()
            val seenCategoryIds = HashSet<String>()

            executeWithRetry(request, categoryClient, onRetry).use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP Hatası: ${response.code}"))
                }

                val body = response.body ?: return@withContext Result.failure(Exception("Boş yanıt"))
                body.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                    val jsonReader = JsonReader(reader)
                    jsonReader.isLenient = true
                    if (jsonReader.peek() != JsonToken.BEGIN_ARRAY) {
                        return@withContext Result.failure(Exception("HTTP Hatası: geçersiz yanıt"))
                    }
                    jsonReader.beginArray()
                    while (jsonReader.hasNext()) {
                        gson.readRecord(jsonReader, LiveCategory::class.java) { cat ->
                            // Gson açık null'u null olamaz alana yazar; adsız kategori bütün kaydı düşürmesin
                            val id: String? = cat.categoryId
                            val name: String? = cat.categoryName
                            if (!id.isNullOrBlank()) {
                                categories.add(LiveCategory(id, name ?: "", cat.parentId, cat.itemCount))
                                seenCategoryIds.add(id)
                            }
                        }
                    }
                    try { jsonReader.endArray() } catch (_: Exception) {} // sessiz: akış sonu temizliği
                }
            }

            reportCategories(db, CategoryKind.LIVE, seenCategoryIds)
            db.withTransaction {
                db.liveDao().insertCategories(categories.map { it.toEntity() })

                // Yeni yazılan satırlarda sayı 0'dır; güncelleme yarıda kalsa da eski içerik sayısı görünsün
                db.liveDao().updateAllCategoryItemCounts()
                // Sunucuda artık olmayan kategori ancak içi boşalınca silinir: +18 süzgeci kategori adından çalışır,
                // içeriği duran kategori silinirse o içerik süzülmeden görünür
                serverCategories[CATEGORY_LIVE] = ServerCategories(db, seenCategoryIds)
                deleteEmptyLiveCategories(db)
            }

            Result.success(categories)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun fetchAndSaveLiveStreams(
        categoryId: String? = null,
        onProgress: ((Int) -> Unit)? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        val db = database ?: return@withContext Result.failure(Exception("Veritabanı başlatılamadı"))
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.success(0)
        try {
            // Kategorisi alınamayan içerik kaydedilmez (eşitleme adımlarıyla aynı kural)
            missingCategoriesError(db.liveDao().getAllCategoryIds()) { fetchAndSaveLiveCategories() }
                ?.let { return@withContext Result.failure(it) }
            val params = if (!categoryId.isNullOrEmpty() && categoryId != "all") mapOf("category_id" to categoryId) else emptyMap()
            val url = buildApiUrl("get_live_streams", params)
            val request = Request.Builder().url(url).get().build()
            var count = 0

            client.newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP Hatası: ${response.code}"))
                }

                val body = response.body ?: return@withContext Result.failure(Exception("Boş yanıt"))
                body.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                    val jsonReader = JsonReader(reader)
                    jsonReader.isLenient = true
                    if (jsonReader.peek() == JsonToken.BEGIN_ARRAY) {
                        jsonReader.beginArray()
                        val chunk = ArrayList<LiveStreamEntity>(500)

                        while (jsonReader.hasNext()) {
                            gson.readRecord(jsonReader, LiveStream::class.java) { stream ->
                                if (stream.streamId > 0 && !stream.name.isNullOrBlank()) {
                                    chunk.add(stream.toEntity())
                                }
                            }
                            if (chunk.size >= 500) {
                                val toInsert = ArrayList(chunk)
                                db.withTransaction {
                                    db.liveDao().insertStreams(toInsert)
                                }
                                count += toInsert.size
                                onProgress?.invoke(count)
                                chunk.clear()
                            }
                        }

                        if (chunk.isNotEmpty()) {
                            val toInsert = ArrayList(chunk)
                            db.withTransaction {
                                db.liveDao().insertStreams(toInsert)
                            }
                            count += toInsert.size
                            onProgress?.invoke(count)
                            chunk.clear()
                        }

                        try { jsonReader.endArray() } catch (_: Exception) {} // sessiz: akış sonu temizliği
                    } else {
                        jsonReader.skipValue()
                    }
                }
            }

            Result.success(count)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /** Kayıtlı kanal var mı? İçerik sonradan gelince kategorisiz tür denetimi yeniden yapılır. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun hasLiveStreamsFlow(): Flow<Boolean> = activeDbFlow.flatMapLatest { db ->
        db?.liveDao()?.hasStreamsFlow() ?: flowOf(false)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getLiveCategoriesFlow(): Flow<List<LiveCategory>> = activeDbFlow.flatMapLatest { db ->
        db?.liveDao()?.getCategories()?.map { list ->
            list.map { it.toModel() }
        } ?: flowOf(emptyList())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getLiveStreamsFlow(categoryId: String? = null): Flow<List<LiveStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.liveDao() ?: return@flatMapLatest flowOf(emptyList())
        val sourceFlow = if (categoryId.isNullOrEmpty() || categoryId == "all") {
            dao.getAllStreams()
        } else {
            dao.getStreamsByCategory(categoryId)
        }
        sourceFlow.map { list -> list.map { it.toModel() } }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getLiveStreamsByIdsFlow(ids: List<Int>): Flow<List<LiveStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.liveDao() ?: return@flatMapLatest flowOf(emptyList())
        val distinctIds = ids.distinct()
        if (distinctIds.isEmpty()) return@flatMapLatest flowOf(emptyList())
        if (distinctIds.size <= 900) {
            dao.getStreamsByIds(distinctIds).map { list -> list.map { it.toModel() } }
        } else {
            val flows = distinctIds.chunked(900).map { chunk -> dao.getStreamsByIds(chunk) }
            combine(flows) { arrays -> arrays.flatMap { list -> list.map { it.toModel() } } }
        }
    }

    /** Sorgu değişkeni sınırı aşılmasın: çok uzun kümede sorguda eleme yapılmaz, çağıran zaten süzer. */
    private fun searchExclusions(ids: Set<String>): List<String> = if (ids.size > 900) emptyList() else ids.toList()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun searchLiveStreamsFlow(query: String, categoryId: String? = null, excludedCategoryIds: Set<String> = emptySet()): Flow<List<LiveStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.liveDao() ?: return@flatMapLatest flowOf(emptyList())
        val sourceFlow = if (categoryId.isNullOrEmpty() || categoryId == "all") {
            dao.searchStreams(
                TurkishStringNormalizer.toGlobPattern(query),
                TurkishStringNormalizer.toGlobPrefixPattern(query),
                searchExclusions(excludedCategoryIds)
            )
        } else {
            dao.searchStreamsInCategory(categoryId, TurkishStringNormalizer.toGlobPattern(query))
        }
        sourceFlow.map { list -> list.map { it.toModel() } }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getLiveStreamsFilteredFlow(categoryId: String? = null, query: String = "", sort: String = "DEFAULT"): Flow<List<LiveStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.liveDao() ?: return@flatMapLatest flowOf(emptyList())
        val cleanCat = if (categoryId.isNullOrEmpty() || categoryId == "all") null else categoryId
        val rows = when {
            // Sıralama ve arama yoksa kategori dizinini kullanan hazır sorgu çalışır (aynı sıra, daha hızlı)
            query.isNotBlank() || sort in SORTED_QUERIES -> dao.getStreamsFiltered(cleanCat, TurkishStringNormalizer.toGlobPattern(query), sort)
            cleanCat == null -> dao.getAllStreams()
            else -> dao.getStreamsByCategory(cleanCat)
        }
        rows.map { list -> list.map { it.toModel() } }
    }

    fun getPagedLiveStreams(categoryId: String? = null): PagingSource<Int, LiveStreamEntity>? {
        val dao = database?.liveDao() ?: return null
        return if (categoryId.isNullOrEmpty() || categoryId == "all") {
            dao.getPagedAllStreams()
        } else {
            dao.getPagedStreamsByCategory(categoryId)
        }
    }

    // ============================================================================
    // VOD (FİLM): STREAMING (JSONREADER) & ROOM SENKRONİZASYONU
    // ============================================================================

    suspend fun fetchAndSaveVodCategories(
        onRetry: ((attempt: Int, max: Int, waitSec: Int) -> Unit)? = null
    ): Result<List<VodCategory>> = withContext(Dispatchers.IO) {
        val db = database ?: return@withContext Result.failure(Exception("Veritabanı başlatılamadı"))
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.success(db.vodDao().getCategoriesList().map { it.toModel() })
        try {
            val url = buildApiUrl("get_vod_categories")
            val request = Request.Builder().url(url).get().build()
            val categories = mutableListOf<VodCategory>()
            val seenCategoryIds = HashSet<String>()

            executeWithRetry(request, categoryClient, onRetry).use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP Hatası: ${response.code}"))
                }

                val body = response.body ?: return@withContext Result.failure(Exception("Boş yanıt"))
                body.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                    val jsonReader = JsonReader(reader)
                    jsonReader.isLenient = true
                    if (jsonReader.peek() != JsonToken.BEGIN_ARRAY) {
                        return@withContext Result.failure(Exception("HTTP Hatası: geçersiz yanıt"))
                    }
                    jsonReader.beginArray()
                    while (jsonReader.hasNext()) {
                        gson.readRecord(jsonReader, VodCategory::class.java) { cat ->
                            // Gson açık null'u null olamaz alana yazar; adsız kategori bütün kaydı düşürmesin
                            val id: String? = cat.categoryId
                            val name: String? = cat.categoryName
                            if (!id.isNullOrBlank()) {
                                categories.add(VodCategory(id, name ?: "", cat.parentId, cat.itemCount))
                                seenCategoryIds.add(id)
                            }
                        }
                    }
                    try { jsonReader.endArray() } catch (_: Exception) {} // sessiz: akış sonu temizliği
                }
            }

            reportCategories(db, CategoryKind.MOVIE, seenCategoryIds)
            db.withTransaction {
                db.vodDao().insertCategories(categories.map { it.toEntity() })

                // Yeni yazılan satırlarda sayı 0'dır; güncelleme yarıda kalsa da eski içerik sayısı görünsün
                db.vodDao().updateAllCategoryItemCounts()
                // Sunucuda artık olmayan kategori ancak içi boşalınca silinir: +18 süzgeci kategori adından çalışır,
                // içeriği duran kategori silinirse o içerik süzülmeden görünür
                serverCategories[CATEGORY_VOD] = ServerCategories(db, seenCategoryIds)
                deleteEmptyVodCategories(db)
            }

            Result.success(categories)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun fetchAndSaveVodStreams(
        categoryId: String? = null,
        onProgress: ((Int) -> Unit)? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        val db = database ?: return@withContext Result.failure(Exception("Veritabanı başlatılamadı"))
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.success(0)
        try {
            // Kategorisi alınamayan içerik kaydedilmez (eşitleme adımlarıyla aynı kural)
            missingCategoriesError(db.vodDao().getAllCategoryIds()) { fetchAndSaveVodCategories() }
                ?.let { return@withContext Result.failure(it) }
            val params = if (!categoryId.isNullOrEmpty() && categoryId != "all") mapOf("category_id" to categoryId) else emptyMap()
            val url = buildApiUrl("get_vod_streams", params)
            val request = Request.Builder().url(url).get().build()
            var count = 0

            client.newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP Hatası: ${response.code}"))
                }

                val body = response.body ?: return@withContext Result.failure(Exception("Boş yanıt"))
                body.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                    val jsonReader = JsonReader(reader)
                    jsonReader.isLenient = true
                    if (jsonReader.peek() == JsonToken.BEGIN_ARRAY) {
                        jsonReader.beginArray()
                        val chunk = ArrayList<VodStreamEntity>(500)

                        while (jsonReader.hasNext()) {
                            gson.readRecord(jsonReader, VodStream::class.java) { stream ->
                                if (stream.streamId > 0 && !stream.name.isNullOrBlank()) {
                                    chunk.add(stream.toEntity())
                                }
                            }
                            if (chunk.size >= 500) {
                                val toInsert = ArrayList(chunk)
                                db.withTransaction {
                                    db.vodDao().insertStreams(toInsert)
                                }
                                count += toInsert.size
                                onProgress?.invoke(count)
                                chunk.clear()
                            }
                        }

                        if (chunk.isNotEmpty()) {
                            val toInsert = ArrayList(chunk)
                            db.withTransaction {
                                db.vodDao().insertStreams(toInsert)
                            }
                            count += toInsert.size
                            onProgress?.invoke(count)
                            chunk.clear()
                        }

                        try { jsonReader.endArray() } catch (_: Exception) {} // sessiz: akış sonu temizliği
                    } else {
                        jsonReader.skipValue()
                    }
                }
            }

            Result.success(count)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /** Kayıtlı film var mı? İçerik sonradan gelince kategorisiz tür denetimi yeniden yapılır. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun hasVodStreamsFlow(): Flow<Boolean> = activeDbFlow.flatMapLatest { db ->
        db?.vodDao()?.hasStreamsFlow() ?: flowOf(false)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getVodCategoriesFlow(): Flow<List<VodCategory>> = activeDbFlow.flatMapLatest { db ->
        db?.vodDao()?.getCategories()?.map { list ->
            list.map { it.toModel() }
        } ?: flowOf(emptyList())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getVodStreamsFlow(categoryId: String? = null): Flow<List<VodStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.vodDao() ?: return@flatMapLatest flowOf(emptyList())
        val sourceFlow = if (categoryId.isNullOrEmpty() || categoryId == "all") {
            dao.getAllStreams()
        } else {
            dao.getStreamsByCategory(categoryId)
        }
        sourceFlow.map { list -> list.map { it.toModel() } }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getVodStreamsByIdsFlow(ids: List<Int>): Flow<List<VodStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.vodDao() ?: return@flatMapLatest flowOf(emptyList())
        val distinctIds = ids.distinct()
        if (distinctIds.isEmpty()) return@flatMapLatest flowOf(emptyList())
        if (distinctIds.size <= 900) {
            dao.getStreamsByIds(distinctIds).map { list -> list.map { it.toModel() } }
        } else {
            val flows = distinctIds.chunked(900).map { chunk -> dao.getStreamsByIds(chunk) }
            combine(flows) { arrays -> arrays.flatMap { list -> list.map { it.toModel() } } }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getRecentVodStreamsFlow(excludedCategoryIds: Set<String> = emptySet(), limit: Int = 20): Flow<List<VodStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.vodDao() ?: return@flatMapLatest flowOf(emptyList())
        val sourceFlow = if (excludedCategoryIds.isEmpty() || excludedCategoryIds.size > 900) {
            dao.getRecentStreams(limit)
        } else {
            dao.getRecentStreamsExcluding(excludedCategoryIds.toList(), limit)
        }
        sourceFlow.map { list -> list.map { it.toModel() } }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun searchVodStreamsFlow(query: String, categoryId: String? = null, excludedCategoryIds: Set<String> = emptySet()): Flow<List<VodStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.vodDao() ?: return@flatMapLatest flowOf(emptyList())
        val sourceFlow = if (categoryId.isNullOrEmpty() || categoryId == "all") {
            dao.searchStreams(
                TurkishStringNormalizer.toGlobPattern(query),
                TurkishStringNormalizer.toGlobPrefixPattern(query),
                searchExclusions(excludedCategoryIds)
            )
        } else {
            dao.searchStreamsInCategory(categoryId, TurkishStringNormalizer.toGlobPattern(query))
        }
        sourceFlow.map { list -> list.map { it.toModel() } }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getVodStreamsFilteredFlow(categoryId: String? = null, query: String = "", sort: String = "DEFAULT"): Flow<List<VodStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.vodDao() ?: return@flatMapLatest flowOf(emptyList())
        val cleanCat = if (categoryId.isNullOrEmpty() || categoryId == "all") null else categoryId
        val rows = when {
            // Sıralama ve arama yoksa kategori dizinini kullanan hazır sorgu çalışır (aynı sıra, daha hızlı)
            query.isNotBlank() || sort in SORTED_QUERIES -> dao.getStreamsFiltered(cleanCat, TurkishStringNormalizer.toGlobPattern(query), sort)
            cleanCat == null -> dao.getAllStreams()
            else -> dao.getStreamsByCategory(cleanCat)
        }
        rows.map { list -> orderVodRows(list, isM3uPlaylist, sort).map { it.toModel() } }
    }

    fun getPagedVodStreams(categoryId: String? = null): PagingSource<Int, VodStreamEntity>? {
        val dao = database?.vodDao() ?: return null
        return if (categoryId.isNullOrEmpty() || categoryId == "all") {
            dao.getPagedAllStreams()
        } else {
            dao.getPagedStreamsByCategory(categoryId)
        }
    }

    // ============================================================================
    // DİZİ: STREAMING (JSONREADER) & ROOM SENKRONİZASYONU
    // ============================================================================

    suspend fun fetchAndSaveSeriesCategories(
        onRetry: ((attempt: Int, max: Int, waitSec: Int) -> Unit)? = null
    ): Result<List<SeriesCategory>> = withContext(Dispatchers.IO) {
        val db = database ?: return@withContext Result.failure(Exception("Veritabanı başlatılamadı"))
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.success(db.seriesDao().getCategoriesList().map { it.toModel() })
        try {
            val url = buildApiUrl("get_series_categories")
            val request = Request.Builder().url(url).get().build()
            val categories = mutableListOf<SeriesCategory>()
            val seenCategoryIds = HashSet<String>()

            executeWithRetry(request, categoryClient, onRetry).use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP Hatası: ${response.code}"))
                }

                val body = response.body ?: return@withContext Result.failure(Exception("Boş yanıt"))
                body.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                    val jsonReader = JsonReader(reader)
                    jsonReader.isLenient = true
                    if (jsonReader.peek() != JsonToken.BEGIN_ARRAY) {
                        return@withContext Result.failure(Exception("HTTP Hatası: geçersiz yanıt"))
                    }
                    jsonReader.beginArray()
                    while (jsonReader.hasNext()) {
                        gson.readRecord(jsonReader, SeriesCategory::class.java) { cat ->
                            // Gson açık null'u null olamaz alana yazar; adsız kategori bütün kaydı düşürmesin
                            val id: String? = cat.categoryId
                            val name: String? = cat.categoryName
                            if (!id.isNullOrBlank()) {
                                categories.add(SeriesCategory(id, name ?: "", cat.parentId, cat.itemCount))
                                seenCategoryIds.add(id)
                            }
                        }
                    }
                    try { jsonReader.endArray() } catch (_: Exception) {} // sessiz: akış sonu temizliği
                }
            }

            reportCategories(db, CategoryKind.SERIES, seenCategoryIds)
            db.withTransaction {
                db.seriesDao().insertCategories(categories.map { it.toEntity() })

                // Yeni yazılan satırlarda sayı 0'dır; güncelleme yarıda kalsa da eski içerik sayısı görünsün
                db.seriesDao().updateAllCategoryItemCounts()
                // Sunucuda artık olmayan kategori ancak içi boşalınca silinir: +18 süzgeci kategori adından çalışır,
                // içeriği duran kategori silinirse o içerik süzülmeden görünür
                serverCategories[CATEGORY_SERIES] = ServerCategories(db, seenCategoryIds)
                deleteEmptySeriesCategories(db)
            }

            Result.success(categories)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun fetchAndSaveSeriesStreams(
        categoryId: String? = null,
        onProgress: ((Int) -> Unit)? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        val db = database ?: return@withContext Result.failure(Exception("Veritabanı başlatılamadı"))
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.success(0)
        try {
            // Kategorisi alınamayan içerik kaydedilmez (eşitleme adımlarıyla aynı kural)
            missingCategoriesError(db.seriesDao().getAllCategoryIds()) { fetchAndSaveSeriesCategories() }
                ?.let { return@withContext Result.failure(it) }
            val params = if (!categoryId.isNullOrEmpty() && categoryId != "all") mapOf("category_id" to categoryId) else emptyMap()
            val url = buildApiUrl("get_series", params)
            val request = Request.Builder().url(url).get().build()
            var count = 0

            client.newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP Hatası: ${response.code}"))
                }

                val body = response.body ?: return@withContext Result.failure(Exception("Boş yanıt"))
                body.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                    val jsonReader = JsonReader(reader)
                    jsonReader.isLenient = true
                    if (jsonReader.peek() == JsonToken.BEGIN_ARRAY) {
                        jsonReader.beginArray()
                        val chunk = ArrayList<SeriesStreamEntity>(500)

                        while (jsonReader.hasNext()) {
                            gson.readRecord(jsonReader, SeriesStream::class.java) { stream ->
                                if (stream.seriesId > 0 && !stream.name.isNullOrBlank()) {
                                    chunk.add(stream.toEntity())
                                }
                            }
                            if (chunk.size >= 500) {
                                val toInsert = ArrayList(chunk)
                                db.withTransaction {
                                    db.seriesDao().insertStreams(toInsert)
                                }
                                count += toInsert.size
                                onProgress?.invoke(count)
                                chunk.clear()
                            }
                        }

                        if (chunk.isNotEmpty()) {
                            val toInsert = ArrayList(chunk)
                            db.withTransaction {
                                db.seriesDao().insertStreams(toInsert)
                            }
                            count += toInsert.size
                            onProgress?.invoke(count)
                            chunk.clear()
                        }

                        try { jsonReader.endArray() } catch (_: Exception) {} // sessiz: akış sonu temizliği
                    } else {
                        jsonReader.skipValue()
                    }
                }
            }

            Result.success(count)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /** Kayıtlı dizi var mı? İçerik sonradan gelince kategorisiz tür denetimi yeniden yapılır. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun hasSeriesStreamsFlow(): Flow<Boolean> = activeDbFlow.flatMapLatest { db ->
        db?.seriesDao()?.hasStreamsFlow() ?: flowOf(false)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getSeriesCategoriesFlow(): Flow<List<SeriesCategory>> = activeDbFlow.flatMapLatest { db ->
        db?.seriesDao()?.getCategories()?.map { list ->
            list.map { it.toModel() }
        } ?: flowOf(emptyList())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getSeriesStreamsFlow(categoryId: String? = null): Flow<List<SeriesStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.seriesDao() ?: return@flatMapLatest flowOf(emptyList())
        val sourceFlow = if (categoryId.isNullOrEmpty() || categoryId == "all") {
            dao.getAllStreams()
        } else {
            dao.getStreamsByCategory(categoryId)
        }
        sourceFlow.map { list -> list.map { it.toModel() } }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getSeriesStreamsByIdsFlow(ids: List<Int>): Flow<List<SeriesStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.seriesDao() ?: return@flatMapLatest flowOf(emptyList())
        val distinctIds = ids.distinct()
        if (distinctIds.isEmpty()) return@flatMapLatest flowOf(emptyList())
        if (distinctIds.size <= 900) {
            dao.getSeriesByIds(distinctIds).map { list -> list.map { it.toModel() } }
        } else {
            val flows = distinctIds.chunked(900).map { chunk -> dao.getSeriesByIds(chunk) }
            combine(flows) { arrays -> arrays.flatMap { list -> list.map { it.toModel() } } }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getRecentSeriesStreamsFlow(excludedCategoryIds: Set<String> = emptySet(), limit: Int = 20): Flow<List<SeriesStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.seriesDao() ?: return@flatMapLatest flowOf(emptyList())
        val sourceFlow = if (excludedCategoryIds.isEmpty() || excludedCategoryIds.size > 900) {
            dao.getRecentStreams(limit)
        } else {
            dao.getRecentStreamsExcluding(excludedCategoryIds.toList(), limit)
        }
        sourceFlow.map { list -> list.map { it.toModel() } }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun searchSeriesStreamsFlow(query: String, categoryId: String? = null, excludedCategoryIds: Set<String> = emptySet()): Flow<List<SeriesStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.seriesDao() ?: return@flatMapLatest flowOf(emptyList())
        val sourceFlow = if (categoryId.isNullOrEmpty() || categoryId == "all") {
            dao.searchStreams(
                TurkishStringNormalizer.toGlobPattern(query),
                TurkishStringNormalizer.toGlobPrefixPattern(query),
                searchExclusions(excludedCategoryIds)
            )
        } else {
            dao.searchStreamsInCategory(categoryId, TurkishStringNormalizer.toGlobPattern(query))
        }
        sourceFlow.map { list -> list.map { it.toModel() } }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getSeriesStreamsFilteredFlow(categoryId: String? = null, query: String = "", sort: String = "DEFAULT"): Flow<List<SeriesStream>> = activeDbFlow.flatMapLatest { db ->
        val dao = db?.seriesDao() ?: return@flatMapLatest flowOf(emptyList())
        val cleanCat = if (categoryId.isNullOrEmpty() || categoryId == "all") null else categoryId
        val rows = when {
            // Sıralama ve arama yoksa kategori dizinini kullanan hazır sorgu çalışır (aynı sıra, daha hızlı)
            query.isNotBlank() || sort in SORTED_QUERIES -> dao.getStreamsFiltered(cleanCat, TurkishStringNormalizer.toGlobPattern(query), sort)
            cleanCat == null -> dao.getAllStreams()
            else -> dao.getStreamsByCategory(cleanCat)
        }
        rows.map { list -> list.map { it.toModel() } }
    }

    fun getPagedSeriesStreams(categoryId: String? = null): PagingSource<Int, SeriesStreamEntity>? {
        val dao = database?.seriesDao() ?: return null
        return if (categoryId.isNullOrEmpty() || categoryId == "all") {
            dao.getPagedAllStreams()
        } else {
            dao.getPagedStreamsByCategory(categoryId)
        }
    }

    // ============================================================================
    // BİLGİ & EPG & DETAY SORGULARI
    // ============================================================================

    suspend fun getLiveCategories(): Result<List<LiveCategory>> = fetchAndSaveLiveCategories()

    suspend fun getVodCategories(): Result<List<VodCategory>> = fetchAndSaveVodCategories()

    suspend fun getSeriesCategories(): Result<List<SeriesCategory>> = fetchAndSaveSeriesCategories()

    suspend fun getVodInfo(vodId: Int): Result<VodInfoResponse> = withContext(Dispatchers.IO) {
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.success(VodInfoResponse())
        try {
            val url = buildApiUrl("get_vod_info", mapOf("vod_id" to vodId.toString()))
            val request = Request.Builder().url(url).get().build()
            val vodInfo: VodInfoResponse? = interactiveClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP Hatası: ${response.code}"))
                }
                val body = response.body?.string() ?: "{}"
                gson.fromJson(body, VodInfoResponse::class.java)
            }
            Result.success(vodInfo ?: VodInfoResponse())
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun getSeriesInfo(seriesId: Int): Result<SeriesInfoResponse> = withContext(Dispatchers.IO) {
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.failure(Exception("Bu listede dizi yok"))
        try {
            val url = buildApiUrl("get_series_info", mapOf("series_id" to seriesId.toString()))
            val request = Request.Builder().url(url).get().build()
            val seriesInfo: SeriesInfoResponse? = interactiveClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP Hatası: ${response.code}"))
                }
                val body = response.body?.string() ?: "{}"
                gson.fromJson(body, SeriesInfoResponse::class.java)
            }
            if (seriesInfo != null) Result.success(seriesInfo) else Result.failure(Exception("Boş yanıt"))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    @Volatile private var shortEpgPausedUntilNs: Long = Long.MIN_VALUE

    suspend fun getShortEpg(streamId: Int): Result<List<EpgProgram>> = withContext(Dispatchers.IO) {
        // G-082: M3U listede Xtream API çağrısı yapılmaz; içerik M3uSync ile yazılır.
        if (isM3uPlaylist) return@withContext Result.success(emptyList())
        if (System.nanoTime() < shortEpgPausedUntilNs) return@withContext Result.failure(ShortEpgPausedException())
        try {
            val url = buildApiUrl("get_short_epg", mapOf("stream_id" to streamId.toString(), "limit" to "5"))
            val request = Request.Builder().url(url).get().build()
            val listings = interactiveClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    if (shouldPauseShortEpg(response.code)) {
                        shortEpgPausedUntilNs = System.nanoTime() + SHORT_EPG_PAUSE_MS * 1_000_000L
                        return@withContext Result.failure(ShortEpgPausedException())
                    }
                    return@withContext Result.failure(Exception("HTTP Hatası: ${response.code}"))
                }
                parseShortEpg(gson, response.body?.string().orEmpty())
            }
            Result.success(listings)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    // ============================================================================
    // OYNATMA URL ÜRETİCİLERİ
    // ============================================================================

    fun buildLiveStreamUrls(streamId: Int, preferHls: Boolean = false): List<String> {
        // G-082: M3U listede adres üretilmez; kayıttaki doğrudan adres kullanılır
        if (isM3uPlaylist) return listOfNotNull(m3uDirectUrl(isVod = false, streamId = streamId))
        val urls = mutableListOf<String>()
        val firstExt = if (preferHls) "m3u8" else "ts"
        val secondExt = if (preferHls) "ts" else "m3u8"

        urls.add("$serverUrl/live/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.$firstExt")
        urls.add("$serverUrl/live/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.$secondExt")
        urls.add("$serverUrl/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId")
        urls.add("$serverUrl/live/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId")

        // Güvenli bağlantı seçiliyken normal bağlantıya düşülmez
        if (AppConfig.isJawServer(serverUrl) && UrlParts.secureChoiceIn(serverUrl) != true) {
            AppConfig.FALLBACK_DOMAINS.forEach { backup ->
                val clean = backup.trimEnd('/')
                if (!clean.equals(serverUrl.trimEnd('/'), ignoreCase = true)) {
                    urls.add("$clean/live/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.$firstExt")
                    urls.add("$clean/live/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.$secondExt")
                }
            }
        }
        return urls
    }

    fun buildLiveStreamUrl(streamId: Int, useHls: Boolean = false): String {
        if (isM3uPlaylist) return m3uDirectUrl(isVod = false, streamId = streamId).orEmpty()
        val ext = if (useHls) "m3u8" else "ts"
        return "$serverUrl/live/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.$ext"
    }

    /**
     * G-061: Geçmiş programın arşiv (geri izleme) adresleri: önce TS, açılmazsa aynı adresin m3u8 biçimi.
     * Adres kullanıcı adı ve şifre içerir: log'a yazılmaz.
     */
    fun buildCatchupUrl(streamId: Int, startMs: Long, endMs: Long, serverZone: String?): List<String> =
        listOf("ts", "m3u8").map { ext ->
            com.tivimax.player.data.epg.CatchupUrl.build(
                serverUrl, username, password, streamId, startMs, endMs, serverZone, ext
            )
        }

    // G-061: Sunucunun saat dilimi (player_api.php → server_info.timezone); hesap başına bir kez okunur.
    /** Hesap anahtarı → saat dilimi; tek alanda durur ki başka hesabın değeri okunmasın. */
    @Volatile private var serverTimezone: Pair<String, String?>? = null

    /** Sunucunun saat dilimini döner (ör. "Europe/Istanbul"); okunamazsa null (çağıran cihaz dilimine düşer). */
    suspend fun getServerTimezone(): String? = withContext(Dispatchers.IO) {
        val key = "$serverUrl|$username"
        serverTimezone?.let { if (it.first == key) return@withContext it.second }
        try {
            val request = Request.Builder().url(buildApiUrl()).get().build()
            val timezone = interactiveClient.newCall(request).await().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                gson.fromJson(body, XtreamAuthResponse::class.java)?.serverInfo?.timezone?.trim()?.takeIf { it.isNotEmpty() }
            }
            serverTimezone = key to timezone
            timezone
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            android.util.Log.w("XtreamRepository", "Sunucu saat dilimi okunamadı (${e.javaClass.simpleName})")
            null
        }
    }

    fun buildVodStreamUrls(streamId: Int, extension: String = "mp4"): List<String> {
        // G-082: M3U listede adres üretilmez; kayıttaki doğrudan adres kullanılır
        if (isM3uPlaylist) return listOfNotNull(m3uDirectUrl(isVod = true, streamId = streamId))
        val ext = extension.trim().removePrefix(".").ifEmpty { "mp4" }
        val urls = mutableListOf<String>()
        urls.add("$serverUrl/movie/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.$ext")
        if (ext != "mkv") urls.add("$serverUrl/movie/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.mkv")
        if (ext != "mp4") urls.add("$serverUrl/movie/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.mp4")
        if (ext != "ts") urls.add("$serverUrl/movie/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.ts")
        return urls
    }

    fun buildVodStreamUrl(streamId: Int, extension: String = "mp4"): String {
        if (isM3uPlaylist) return m3uDirectUrl(isVod = true, streamId = streamId).orEmpty()
        val ext = extension.trim().removePrefix(".").ifEmpty { "mp4" }
        return "$serverUrl/movie/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.$ext"
    }

    fun buildSeriesStreamUrls(streamId: String, extension: String = "mp4"): List<String> {
        val cleanExt = extension.trim().removePrefix(".").ifEmpty { "mp4" }
        val urls = mutableListOf<String>()
        urls.add("$serverUrl/series/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.$cleanExt")
        if (cleanExt != "mkv") urls.add("$serverUrl/series/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.mkv")
        if (cleanExt != "mp4") urls.add("$serverUrl/series/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.mp4")
        if (cleanExt != "ts") urls.add("$serverUrl/series/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.ts")
        return urls
    }

    fun buildSeriesStreamUrl(streamId: String, extension: String = "mp4"): String {
        val cleanExt = extension.trim().removePrefix(".").ifEmpty { "mp4" }
        return "$serverUrl/series/${UrlParts.path(username)}/${UrlParts.path(password)}/$streamId.$cleanExt"
    }

    companion object {
        // [serverCategories] anahtarları
        private const val CATEGORY_LIVE = "live"
        private const val CATEGORY_VOD = "vod"
        private const val CATEGORY_SERIES = "series"

        /** Kategori kategori indirmede bu kadar art arda hatadan sonra kalanlar denenmez. */
        private const val MAX_CONSECUTIVE_CATEGORY_FAILURES = 5

        private const val MAX_CONNECTIVITY_ATTEMPTS = 2

        /** Hazır sorguların veremediği sıralamalar; ötekiler listenin kendi sırasıdır. */
        private val SORTED_QUERIES = setOf("NAME_ASC", "NAME_DESC", "RATING_DESC", "ADDED_DESC")

        /**
         * M3U'da film kimliği adresten üretildiği için veritabanı sırası rastgeledir; varsayılan sırada
         * filmler listedeki yerine (num) göre dizilir. Xtream'de ve seçilmiş sıralamada sıra değişmez.
         */
        internal fun orderVodRows(rows: List<VodStreamEntity>, isM3u: Boolean, sort: String): List<VodStreamEntity> =
            if (isM3u && sort !in SORTED_QUERIES) rows.sortedBy { it.num } else rows

        /**
         * Eski içerik/kategori silme için ortak güvenlik filtresi:
         * - Görülen kimlikler boşsa silme yapılmaz (boş liste döner).
         * - Görülen kimlik sayısı mevcut kimliklerin yarısından azsa silme yapılmaz (boş liste döner);
         *   küçülme ardışık iki indirmede doğrulandıysa ([shrinkConfirmed]) yapılır.
         * - Normal durumda mevcut - görülen farkı döndürülür.
         */
        internal fun <T> safeStaleIds(
            existing: Collection<T>,
            seen: Set<T>,
            label: String,
            shrinkConfirmed: Boolean = false
        ): List<T> {
            if (seen.isEmpty()) {
                logWarn("[$label] Görülen liste boş, silme atlandı")
                return emptyList()
            }
            if (!shrinkConfirmed && isShrunk(existing.size, seen.size)) {
                logWarn("[$label] Yeni liste mevcut listenin yarısından az (${seen.size} < ${existing.size / 2}), silme atlandı")
                return emptyList()
            }
            return (existing.toSet() - seen).toList()
        }

        private fun logWarn(msg: String) {
            try {
                android.util.Log.w("XtreamRepository", msg)
            } catch (_: Throwable) {
                // JVM birim test ortamında Android Log mock'lu olmayabilir
            }
        }
    }
}

fun toUserMessage(e: Throwable): String {
    val cause = e.cause ?: e
    return when {
        e is java.net.UnknownHostException || cause is java.net.UnknownHostException ||
        e is java.net.ConnectException || cause is java.net.ConnectException ||
        e is java.net.SocketTimeoutException || cause is java.net.SocketTimeoutException ||
        e is java.io.IOException || cause is java.io.IOException -> "Sunucuya ulaşılamadı. İnternetini kontrol et."
        else -> "Bağlanılamadı. Bilgilerini kontrol edip tekrar dene."
    }
}

/**
 * G-028: Yanıt gövdesini geçici dosyaya yazar ve bağlantıyı kapatır.
 * Eksik indirme, okuma hatası veya iptal durumunda dosyayı siler ve hatayı yukarı fırlatır.
 */
internal suspend fun downloadBodyToFile(
    response: okhttp3.Response,
    dir: java.io.File,
    prefix: String,
    onBytes: ((Long) -> Unit)? = null
): java.io.File {
    dir.mkdirs()
    val file = java.io.File(dir, "$prefix-${System.currentTimeMillis()}-${java.util.UUID.randomUUID()}.json")
    try {
        response.use { resp ->
            val body = resp.body ?: throw java.io.IOException("Boş sunucu yanıtı")
            val expected = body.contentLength()
            var total = 0L
            var lastReported = 0L
            body.byteStream().use { input ->
                java.io.FileOutputStream(file).buffered(64 * 1024).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        total += read
                        if (total - lastReported >= 512 * 1024) {
                            lastReported = total
                            onBytes?.invoke(total)
                        }
                    }
                }
            }
            if (expected > 0 && total != expected) {
                throw java.io.IOException("Eksik indirme: $total / $expected bayt")
            }
            onBytes?.invoke(total)
        }
        return file
    } catch (e: Throwable) {
        file.delete()
        throw e
    }
}

/**
 * İndirilen dosya en az bir kayıt içeren bir JSON dizisi mi? Boş dizi, dizi olmayan ya da okunamayan içerik
 * "kayıt yok" sayılır; bunların hatasını asıl ayrıştırma bildirir.
 */
internal fun jsonArrayHasItems(file: java.io.File): Boolean = try {
    file.bufferedReader(Charsets.UTF_8).use { reader ->
        val jsonReader = JsonReader(reader)
        jsonReader.isLenient = true
        if (jsonReader.peek() != JsonToken.BEGIN_ARRAY) return@use false
        jsonReader.beginArray()
        jsonReader.hasNext()
    }
} catch (_: Exception) {
    false
}

/** G-028: "12,4 MB" biçiminde Türkçe boyut metni. */
internal fun formatMegabytes(bytes: Long): String =
    String.format(java.util.Locale("tr", "TR"), "%.1f MB", bytes / (1024.0 * 1024.0))

/** G-028: Geçici indirme klasöründeki tüm dosyaları siler. Hata fırlatmaz. */
internal fun clearSyncTempDir(dir: java.io.File) {
    try {
        dir.listFiles()?.forEach { it.delete() }
    } catch (e: Throwable) {
        try {
            android.util.Log.w("XtreamRepository", "Geçici klasör temizlenemedi (${e.javaClass.simpleName})")
        } catch (_: Throwable) {
            // sessiz: JVM birim test ortamında Android Log mock'lu olmayabilir
        }
    }
}

/** Klasördeki [maxAgeMs]'den (1 saat) eski dosyaları siler; yenilere dokunmaz. Hata fırlatmaz. */
internal fun clearOldTempFiles(
    dir: java.io.File,
    nowMs: Long = System.currentTimeMillis(),
    maxAgeMs: Long = 60L * 60_000L
) {
    try {
        dir.listFiles()?.forEach { if (it.isFile && nowMs - it.lastModified() > maxAgeMs) it.delete() }
    } catch (e: Throwable) {
        try {
            android.util.Log.w("XtreamRepository", "Geçici klasör temizlenemedi (${e.javaClass.simpleName})")
        } catch (_: Throwable) {
            // sessiz: JVM birim test ortamında Android Log mock'lu olmayabilir
        }
    }
}
