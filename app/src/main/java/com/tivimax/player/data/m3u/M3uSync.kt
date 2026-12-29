package com.tivimax.player.data.m3u

import android.content.Context
import androidx.room.withTransaction
import com.tivimax.player.data.local.AppDatabase
import com.tivimax.player.data.local.entity.LiveCategoryEntity
import com.tivimax.player.data.local.entity.LiveStreamEntity
import com.tivimax.player.data.local.entity.VodCategoryEntity
import com.tivimax.player.data.local.entity.VodStreamEntity
import com.tivimax.player.data.network.BoundedDns
import com.tivimax.player.data.network.await
import com.tivimax.player.data.preferences.CategoryKind
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.repository.downloadBodyToFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * G-082: M3U listesini indirir ve veritabanına yazar (şema değişmez).
 *
 * - Liste önce diske indirilir (G-028 yardımcısı), sonra satır satır okunur; belleğe tamamen alınmaz.
 * - Kanallar `live_streams`'e, filmler `vod_streams`'e yazılır. Yazma tek işlemdedir: yarıda hata olursa eski içerik kalır.
 * - Film satırında oynatma adresi `streamType` sütununda tutulur (vod_streams'te directSource sütunu yok, şema
 *   değişmesin diye). XtreamRepository M3U listede bu adresi okur.
 * - Liste adresi hiçbir log'a ya da hata metnine yazılmaz.
 */
class M3uSync(private val context: Context, private val preferences: UserPreferences) {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(BoundedDns.instance)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val tempDir: File get() = File(context.cacheDir, "m3u")

    /** Kanal/film yazma sonucu. */
    data class ImportResult(val savedCount: Int, val epgUrl: String?)

    /**
     * Ekleme doğrulaması: adres açılıyor ve ilk dolu satır `#EXTM3U` mi? Yalnız dosyanın başı okunur.
     */
    suspend fun probe(url: String): Boolean = withContext(Dispatchers.IO) {
        try {
            client.newCall(buildRequest(url)).await().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body ?: return@use false
                body.byteStream().bufferedReader(Charsets.UTF_8).use { reader ->
                    var checked = 0
                    while (checked < 20) {
                        val line = reader.readLine() ?: return@use false
                        checked++
                        if (line.removePrefix("\uFEFF").isBlank()) continue
                        return@use M3uParser.isM3uHeader(line)
                    }
                    false
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            logWarn("Liste doğrulanamadı (${e.javaClass.simpleName})")
            false
        }
    }

    /** Listeyi geçici dosyaya indirir ve başlığını doğrular. Geçersizse dosyayı silip IOException fırlatır. */
    suspend fun download(url: String, onBytes: ((Long) -> Unit)? = null): File = withContext(Dispatchers.IO) {
        cleanupTempFiles()
        val response = client.newCall(buildRequest(url)).await()
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw IOException("HTTP $code")
        }
        val file = downloadBodyToFile(response, tempDir, "m3u", onBytes)
        val valid = try {
            file.bufferedReader(Charsets.UTF_8).use { r ->
                r.lineSequence().firstOrNull { it.removePrefix("\uFEFF").isNotBlank() }?.let { M3uParser.isM3uHeader(it) } ?: false
            }
        } catch (e: Exception) {
            false
        }
        if (!valid) {
            file.delete()
            throw IOException("Geçersiz liste")
        }
        file
    }

    /** Yazma başlamadan önce süzgecin tanıması gereken kategori kimlikleri. */
    data class PreparedCategories(
        val adultLive: Set<String> = emptySet(),
        val adultMovies: Set<String> = emptySet(),
        val hiddenMovies: Set<String> = emptySet(),
        val hiddenLive: Set<String> = emptySet()
    )

    /**
     * Kanallar ve filmler yazılmadan önce çağrılır: listedeki yeni +18 kategorileri şimdiden kaydeder, böylece
     * içerikleri geldiğinde süzgeç onları tanır. Film kategorilerinin eski kimliği (kanal gruplarıyla ortaktı)
     * değiştiği için gizleme ve sabitleme seçimleri de yeni kimliklere taşınır. "Yeni gelen kategorileri gizle" ayarı
     * açıksa ilk kez gelen kategoriler de burada gizlenir.
     */
    suspend fun prepareCategories(
        db: AppDatabase,
        file: File,
        playlistId: String,
        isAdult: (String) -> Boolean
    ): PreparedCategories = withContext(Dispatchers.IO) {
        val liveIds = db.liveDao().getAllCategoryIds().toSet()
        val movieCategories = db.vodDao().getCategoriesList()
        val movieIds = movieCategories.mapTo(HashSet()) { it.categoryId }
        val renamed = movieCategories
            .filter { it.categoryId == M3uParser.categoryIdFor(it.categoryName) }
            .associate { it.categoryId to M3uParser.movieCategoryIdFor(it.categoryName) }
        val hiddenMovies = if (renamed.isEmpty()) emptySet() else preferences.copyCategoryChoices(renamed, playlistId)

        // İlk kurulumda süzgeç zaten kategorileri bekler; boş tabloya yalnız +18'leri yazmak onu erken açardı
        if (liveIds.isEmpty() && movieIds.isEmpty()) return@withContext PreparedCategories(hiddenMovies = hiddenMovies)
        val adultLive = LinkedHashMap<String, String>() // kimlik -> ad
        val adultMovies = LinkedHashMap<String, String>()
        val liveGroups = HashSet<String>()
        val movieGroups = HashSet<String>()
        file.bufferedReader(Charsets.UTF_8).use { reader ->
            val stream = M3uParser.Stream(reader.lineSequence().iterator())
            while (true) {
                coroutineContext.ensureActive()
                val entry = stream.next() ?: break
                (if (entry.isMovie) movieGroups else liveGroups).add(entry.groupTitle)
                if (!isAdult(entry.groupTitle)) continue
                if (entry.isMovie) adultMovies[M3uParser.movieCategoryIdFor(entry.groupTitle)] = entry.groupTitle
                else adultLive[M3uParser.categoryIdFor(entry.groupTitle)] = entry.groupTitle
            }
        }
        // Tabloya yazmadan önce: güncelleme arada kesilirse yeni kategori "bilinen" sayılmasın.
        // Eski kimliğiyle duran film kategorisi (yukarıda taşınanlar) yeni değildir.
        val movieGroupIds = movieGroups.map { M3uParser.movieCategoryIdFor(it) }
        val hidden = preferences.registerCategories(
            seen = mapOf(CategoryKind.LIVE to liveGroups.map { M3uParser.categoryIdFor(it) }, CategoryKind.MOVIE to movieGroupIds),
            existing = mapOf(CategoryKind.LIVE to liveIds, CategoryKind.MOVIE to movieIds - renamed.keys + renamed.values),
            playlistId = playlistId
        )
        if (liveIds.isEmpty()) adultLive.clear() else adultLive.keys.removeAll(liveIds)
        if (movieIds.isEmpty()) adultMovies.clear() else adultMovies.keys.removeAll(movieIds)
        db.liveDao().insertCategories(adultLive.map { (id, name) -> LiveCategoryEntity(categoryId = id, categoryName = name) })
        db.vodDao().insertCategories(adultMovies.map { (id, name) -> VodCategoryEntity(categoryId = id, categoryName = name) })
        val movieHidden = movieGroupIds.filterTo(HashSet()) { it in hidden }
        PreparedCategories(adultLive.keys.toSet(), adultMovies.keys.toSet(), hiddenMovies + movieHidden, hidden - movieHidden)
    }

    /**
     * [write] listeyi yazar ve bitince kimliği değişen kayıtların eşlemesini verir; favoriler ve öteki kişisel
     * kayıtlar yeni kimliklere [move] ile taşınır. Güncelleme yazmanın sonunda durdurulursa Room yazmayı yine
     * tamamlar; eski kanallar silindiği için sonradan eşlenemez, bu yüzden sonuç ve taşıma iptalden etkilenmez.
     * Durdurma isteğini [write], satırları okurken çağıranın işinden kendisi denetler.
     */
    private suspend fun writeAndMoveIds(
        db: AppDatabase,
        write: suspend () -> Map<Int, Int>,
        move: suspend (Map<Int, Int>) -> Unit
    ) = withContext(NonCancellable) {
        val moved = db.withTransaction { write() }
        if (moved.isEmpty()) return@withContext
        try {
            move(moved)
        } catch (e: Exception) {
            logWarn("Kişisel kayıtlar taşınamadı (${e.javaClass.simpleName})")
        }
    }

    /** Kanalları yazar. Listede hiç geçerli kayıt yoksa IOException fırlatır (eski içerik korunur). */
    suspend fun importLive(
        db: AppDatabase,
        file: File,
        playlistId: String,
        onProgress: ((Int) -> Unit)? = null
    ): ImportResult =
        withContext(Dispatchers.IO) {
            var saved = 0
            var epgUrl: String? = null
            val personalIds = preferences.personalLiveIds(playlistId)
            val importContext = coroutineContext
            writeAndMoveIds(db, write = {
                val matcher = M3uIdMatcher(
                    personalIds.chunked(QUERY_CHUNK).flatMap { db.liveDao().getStreamRows(it) }
                        .map { M3uIdMatcher.Item(it.streamId, it.name, it.categoryId, it.directSource.orEmpty()) }
                )
                db.liveDao().clearAllStreams()
                db.liveDao().clearCategories()
                val ids = M3uParser.IdAllocator()
                val categories = LinkedHashMap<String, String>() // kimlik -> ad
                val chunk = ArrayList<LiveStreamEntity>(CHUNK_SIZE)
                val result = file.bufferedReader(Charsets.UTF_8).use { reader ->
                    val stream = M3uParser.Stream(reader.lineSequence().iterator())
                    while (true) {
                        importContext.ensureActive()
                        val entry = stream.next() ?: break
                        if (entry.isMovie) continue
                        val catId = M3uParser.categoryIdFor(entry.groupTitle)
                        if (catId !in categories) categories[catId] = entry.groupTitle
                        saved++
                        val streamId = ids.allocate(entry.url)
                        matcher.offer(M3uIdMatcher.Item(streamId, entry.name, catId, entry.playbackAddress))
                        chunk.add(
                            LiveStreamEntity(
                                streamId = streamId,
                                num = saved,
                                name = entry.name,
                                streamType = "live",
                                streamIcon = entry.tvgLogo.ifBlank { null },
                                epgChannelId = entry.tvgId.ifBlank { entry.tvgName }.ifBlank { null },
                                categoryId = catId,
                                directSource = entry.playbackAddress
                            )
                        )
                        if (chunk.size >= CHUNK_SIZE) {
                            db.liveDao().insertStreams(ArrayList(chunk))
                            chunk.clear()
                            onProgress?.invoke(saved)
                        }
                    }
                    stream.result()
                }
                // Geçerli kayıt yoksa istisna işlemi geri alır; eski içerik korunur
                if (!result.isValid || result.entryCount == 0) throw IOException("Boş liste")
                epgUrl = result.epgUrl
                if (chunk.isNotEmpty()) {
                    db.liveDao().insertStreams(ArrayList(chunk))
                    chunk.clear()
                    onProgress?.invoke(saved)
                }
                db.liveDao().insertCategories(categories.map { (id, name) -> LiveCategoryEntity(categoryId = id, categoryName = name) })
                db.liveDao().updateAllCategoryItemCounts()
                matcher.result()
            }, move = { preferences.moveLiveIds(it, playlistId) })
            ImportResult(saved, epgUrl)
        }

    /** Filmleri yazar (oynatma adresi streamType sütununda). Dizi sınıflandırması yapılmaz. */
    suspend fun importMovies(
        db: AppDatabase,
        file: File,
        playlistId: String,
        onProgress: ((Int) -> Unit)? = null
    ): Int =
        withContext(Dispatchers.IO) {
            var saved = 0
            val personalIds = preferences.personalMovieIds(playlistId)
            val importContext = coroutineContext
            writeAndMoveIds(db, write = {
                // Kategori kimliğinin biçimi değiştiği için gruplar adlarıyla karşılaştırılır
                val oldGroups = db.vodDao().getCategoriesList().associate { it.categoryId to it.categoryName }
                val matcher = M3uIdMatcher(
                    personalIds.chunked(QUERY_CHUNK).flatMap { db.vodDao().getStreamRows(it) }
                        .map { M3uIdMatcher.Item(it.streamId, it.name, oldGroups[it.categoryId].orEmpty(), it.streamType) }
                )
                db.vodDao().clearAllStreams()
                db.vodDao().clearCategories()
                val ids = M3uParser.IdAllocator()
                val categories = LinkedHashMap<String, String>()
                val chunk = ArrayList<VodStreamEntity>(CHUNK_SIZE)
                file.bufferedReader(Charsets.UTF_8).use { reader ->
                    val stream = M3uParser.Stream(reader.lineSequence().iterator())
                    while (true) {
                        importContext.ensureActive()
                        val entry = stream.next() ?: break
                        if (!entry.isMovie) continue
                        val catId = M3uParser.movieCategoryIdFor(entry.groupTitle)
                        if (catId !in categories) categories[catId] = entry.groupTitle
                        saved++
                        val streamId = ids.allocate(entry.url)
                        matcher.offer(M3uIdMatcher.Item(streamId, entry.name, entry.groupTitle, entry.playbackAddress))
                        chunk.add(
                            VodStreamEntity(
                                streamId = streamId,
                                num = saved,
                                name = entry.name,
                                streamType = entry.playbackAddress,
                                streamIcon = entry.tvgLogo.ifBlank { null },
                                categoryId = catId,
                                containerExtension = entry.containerExtension
                            )
                        )
                        if (chunk.size >= CHUNK_SIZE) {
                            db.vodDao().insertStreams(ArrayList(chunk))
                            chunk.clear()
                            onProgress?.invoke(saved)
                        }
                    }
                }
                if (chunk.isNotEmpty()) {
                    db.vodDao().insertStreams(ArrayList(chunk))
                    chunk.clear()
                    onProgress?.invoke(saved)
                }
                db.vodDao().insertCategories(categories.map { (id, name) -> VodCategoryEntity(categoryId = id, categoryName = name) })
                db.vodDao().updateAllCategoryItemCounts()
                matcher.result()
            }, move = { preferences.moveMovieIds(it, playlistId) })
            saved
        }

    /** Geçici liste dosyalarını siler. Hata fırlatmaz. */
    fun cleanupTempFiles() {
        try {
            tempDir.listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
            logWarn("Geçici liste dosyası silinemedi (${e.javaClass.simpleName})")
        }
    }

    private fun buildRequest(url: String): Request = listRequest(url)

    private fun logWarn(message: String) {
        try {
            android.util.Log.w("M3uSync", message)
        } catch (_: Throwable) {
            // sessiz: JVM birim test ortamında Android Log mock'lu olmayabilir
        }
    }

    companion object {
        const val CHUNK_SIZE = 2000

        /** Tek sorguda en çok bu kadar kimlik (SQLite değişken sınırı). */
        private const val QUERY_CHUNK = 900

        /** `http://ad:şifre@sunucu/…` biçimindeki adreste giriş bilgisi başlıkla gönderilir; OkHttp bunu kendisi yapmaz. */
        internal fun listRequest(url: String): Request {
            val builder = Request.Builder()
                .url(url.trim())
                .header("User-Agent", "IPTV Smarters Pro")
                .header("Accept", "*/*")
                .get()
            val address = builder.build().url
            if (address.username.isNotEmpty()) {
                builder.header("Authorization", Credentials.basic(address.username, address.password, Charsets.UTF_8))
            }
            return builder.build()
        }
    }
}
