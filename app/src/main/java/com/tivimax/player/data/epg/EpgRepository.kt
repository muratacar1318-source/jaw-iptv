package com.tivimax.player.data.epg

import android.content.Context
import android.util.Log
import android.util.Xml
import androidx.room.withTransaction
import com.tivimax.player.data.network.isConnectivityFailure
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.repository.XtreamRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParserException
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream

/**
 * G-060: Toplu program rehberini (XMLTV) arka planda indirip veritabanına yazar.
 *
 * - Dosya önce diske indirilir (G-028 yardımcısı), sonra akış halinde okunur; hiçbir zaman belleğe tamamen alınmaz.
 * - Ayrıştırma veritabanı kilidi tutulmadan ara dosyaya yapılır ([EpgStagingFile]).
 * - Yazma tek işlemde yapılır: önce `deleteAll()`, sonra 2.000'lik partilerle `insertAll`. Yarıda hata olursa işlem
 *   geri alınır ve eski rehber kalır. Dosyanın bir yeri bozuksa oraya kadar okunan kısım yeterliyse kullanılır.
 * - Aynı anda tek indirme. Hata/zaman aşımı sessizce eski veriyle devam eder; log'a yalnızca hata türü yazılır
 *   (sunucu adresi, kullanıcı adı ve şifre hiçbir log'a yazılmaz).
 */
class EpgRepository(
    private val context: Context,
    private val xtream: XtreamRepository,
    private val preferences: UserPreferences
) {
    private val running = AtomicBoolean(false)

    /**
     * Gerekirse (anahtar açık, son indirmeden 12 saat geçmiş ya da hiç veri yok) rehberi indirir.
     * @param ignoreFailure son başarısız denemenin ardından beklenmesin (kullanıcı güncelleme istedi)
     * @param xmltvUrl harici rehber adresi (ör. M3U listesinin `url-tvg` değeri); null ise sunucunun kendi rehberi.
     * @return yeni rehber yazıldıysa true
     */
    suspend fun syncIfNeeded(force: Boolean = false, xmltvUrl: String? = null, ignoreFailure: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (!preferences.epgDownloadEnabledFlow.first()) return@withContext false
        if (!running.compareAndSet(false, true)) return@withContext false
        var file: File? = null
        var stagingFile: File? = null
        var playlistId: String? = null
        val db = xtream.database
        try {
            if (db == null) return@withContext false
            // İndirme sürerken liste değişirse zaman damgası yanlış listeye yazılmasın
            playlistId = preferences.getActivePlaylistId()
            val now = System.currentTimeMillis()
            val epgDao = db.epgDao()
            if (!force) {
                val wanted = EpgSyncPolicy.shouldDownload(
                    lastSuccessMs = preferences.getEpgLastSyncMs(playlistId),
                    lastFailureMs = preferences.getEpgLastFailureMs(playlistId),
                    hasPrograms = epgDao.count() > 0,
                    ignoreFailure = ignoreFailure,
                    nowMs = now
                )
                if (!wanted) return@withContext false
            }

            val channelIds = db.liveDao().getDistinctEpgChannelIds()
                .map { XmltvParser.normalizeChannelId(it) }
                .filter { it.isNotEmpty() }
                .toHashSet()
            if (channelIds.isEmpty()) return@withContext false

            val dir = File(context.cacheDir, "epg")
            file = if (xmltvUrl.isNullOrBlank()) xtream.downloadXmltvToFile(dir) else xtream.downloadXmltvFromUrl(xmltvUrl, dir)
            // Geri izleme: arşivli kanallarda geçmiş, arşiv süresi kadar (en çok 7 gün) tutulur; diğerleri 6 saat.
            // Ayrıştırıcı en geniş pencereyle okur, her program kendi kanalının penceresine göre süzülür.
            val pastWindows = EpgWindow.pastWindowsByChannel(db.liveDao().getArchiveEpgChannels())
            val windowStart = now - EpgWindow.widestPastMs(pastWindows)
            val windowEnd = now + FUTURE_WINDOW_MS

            var saved = 0
            var broken: Exception? = null
            stagingFile = File(dir, "programs-${java.util.UUID.randomUUID()}.bin")
            val staging = EpgStagingFile(stagingFile)
            staging.Writer().use { writer ->
                openXmltvStream(file).use { input ->
                    val parser = Xml.newPullParser()
                    try {
                        parser.setInput(input, null)
                        XmltvParser.parse(parser, windowStart, windowEnd, channelIds) { program ->
                            val pastWindow = pastWindows[program.channelEpgId] ?: EpgWindow.DEFAULT_PAST_MS
                            if (!EpgWindow.keep(program.startMs, program.endMs, now, pastWindow)) return@parse
                            writer.add(program)
                            saved++
                        }
                    } catch (e: XmlPullParserException) {
                        broken = e
                    } catch (e: java.io.EOFException) {
                        broken = e
                    }
                }
            }
            // Boş ya da çok eksik sonuç: eski rehber korunur
            if (saved == 0) throw java.io.IOException("Boş program rehberi")
            broken?.let { if (!EpgSyncPolicy.acceptPartial(saved, epgDao.count())) throw it }

            db.withTransaction {
                epgDao.deleteAll()
                staging.readBatches(saved, BATCH_SIZE) { epgDao.insertAll(it) }
            }
            preferences.setEpgLastSyncMs(System.currentTimeMillis(), playlistId)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn("Program rehberi indirilemedi (${e.javaClass.simpleName})")
            // Sunucuya hiç ulaşılamadıysa dosya inmemiştir, bağlantı gelince beklemeden denenir.
            // Liste bu arada değiştiyse veritabanı kapanmıştır; hata rehberin değildir.
            if (!isConnectivityFailure(e) && xtream.database === db) playlistId?.let { preferences.setEpgLastFailureMs(System.currentTimeMillis(), it) }
            false
        } finally {
            try { stagingFile?.delete() } catch (_: Exception) { /* sessiz: geçici dosya silinemedi */ }
            try { file?.delete() } catch (_: Exception) { /* sessiz: geçici dosya silinemedi */ }
            running.set(false)
        }
    }

    /** Dosya gzip ile sıkıştırılmışsa (ilk iki bayt 1F 8B) açarak, değilse olduğu gibi okur. */
    private fun openXmltvStream(file: File): InputStream {
        val buffered = BufferedInputStream(FileInputStream(file), 64 * 1024)
        buffered.mark(2)
        val b0 = buffered.read()
        val b1 = buffered.read()
        buffered.reset()
        return if (b0 == 0x1f && b1 == 0x8b) BufferedInputStream(GZIPInputStream(buffered, 64 * 1024), 64 * 1024) else buffered
    }

    private fun logWarn(message: String) {
        try {
            Log.w("EpgRepository", message)
        } catch (_: Throwable) {
            // sessiz: JVM birim test ortamında Android Log mock'lu olmayabilir
        }
    }

    companion object {
        /** Son indirmeden bu kadar süre geçmeden yeniden indirilmez. */
        const val SYNC_INTERVAL_MS = 12L * 3600_000L
        /** Arşivi olmayan kanallarda şimdiden 6 saat geri (arşivli kanallar: [EpgWindow]). */
        const val PAST_WINDOW_MS = EpgWindow.DEFAULT_PAST_MS
        /** Şimdiden 48 saat ileri. */
        const val FUTURE_WINDOW_MS = EpgWindow.FUTURE_MS
        const val BATCH_SIZE = 2000
    }
}
