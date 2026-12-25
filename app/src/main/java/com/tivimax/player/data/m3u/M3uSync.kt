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
import com.tivimax.player.data.repository.downloadBodyToFile
import kotlinx.coroutines.Dispatchers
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
class M3uSync(private val context: Context) {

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

    /** Kanalları yazar. Listede hiç geçerli kayıt yoksa IOException fırlatır (eski içerik korunur). */
    suspend fun importLive(db: AppDatabase, file: File, onProgress: ((Int) -> Unit)? = null): ImportResult =
        withContext(Dispatchers.IO) {
            var saved = 0
            var epgUrl: String? = null
            db.withTransaction {
                db.liveDao().clearAllStreams()
                db.liveDao().clearCategories()
                val ids = M3uParser.IdAllocator()
                val categories = LinkedHashMap<String, String>() // kimlik -> ad
                val chunk = ArrayList<LiveStreamEntity>(CHUNK_SIZE)
                val result = file.bufferedReader(Charsets.UTF_8).use { reader ->
                    val stream = M3uParser.Stream(reader.lineSequence().iterator())
                    while (true) {
                        coroutineContext.ensureActive()
                        val entry = stream.next() ?: break
                        if (entry.isMovie) continue
                        val catId = M3uParser.categoryIdFor(entry.groupTitle)
                        if (catId !in categories) categories[catId] = entry.groupTitle
                        saved++
                        chunk.add(
                            LiveStreamEntity(
                                streamId = ids.allocate(entry.url),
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
            }
            ImportResult(saved, epgUrl)
        }

    /** Filmleri yazar (oynatma adresi streamType sütununda). Dizi sınıflandırması yapılmaz. */
    suspend fun importMovies(db: AppDatabase, file: File, onProgress: ((Int) -> Unit)? = null): Int =
        withContext(Dispatchers.IO) {
            var saved = 0
            db.withTransaction {
                db.vodDao().clearAllStreams()
                db.vodDao().clearCategories()
                val ids = M3uParser.IdAllocator()
                val categories = LinkedHashMap<String, String>()
                val chunk = ArrayList<VodStreamEntity>(CHUNK_SIZE)
                file.bufferedReader(Charsets.UTF_8).use { reader ->
                    val stream = M3uParser.Stream(reader.lineSequence().iterator())
                    while (true) {
                        coroutineContext.ensureActive()
                        val entry = stream.next() ?: break
                        if (!entry.isMovie) continue
                        val catId = M3uParser.categoryIdFor(entry.groupTitle)
                        if (catId !in categories) categories[catId] = entry.groupTitle
                        saved++
                        chunk.add(
                            VodStreamEntity(
                                streamId = ids.allocate(entry.url),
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
            }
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
