package com.tivimax.player.tv

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.net.Uri
import android.provider.BaseColumns
import android.util.Log
import com.tivimax.player.data.model.SeriesEpisode
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.VodStream
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * G-080: Android TV ana ekranındaki "Sıradaki" (Watch Next) satırı.
 *
 * - Yalnız TV cihazlarda (FEATURE_LEANBACK) çalışır; telefonda her çağrı hiçbir şey yapmadan döner.
 * - Kayıt kimliği internalProviderId: "vod:<streamId>" / "ep:<episodeId>". Aynı içerik ikinci kez eklenmez, güncellenir.
 * - Sorgu yalnız bu uygulamanın kayıtlarını döndürür; yalnız onlar güncellenir/silinir.
 * - Kullanıcı kaydı ana ekrandan kaldırdıysa (browsable = 0) yeniden eklenmez.
 * - Kayıtlar hangi oynatma listesi + profile aitse o anahtar saklanır; anahtar değişince eskiler silinir.
 *
 * Bütün fonksiyonlar askıya alınır ve çağıran tarafından Dispatchers.IO'da çalıştırılmalıdır. Hata olursa yalnız
 * sınıf adı loglanır, asla dışarı fırlatılmaz (oynatmayı etkilemez).
 */
class WatchNextPublisher(context: Context) {

    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Son yayınlama zamanları: oynatıcı 15 sn'de bir kaydeder; sağlayıcıya en fazla 30 sn'de bir yazılır. */
    private val lastPublishAt = HashMap<String, Long>()

    val isSupported: Boolean = runCatching {
        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }.getOrDefault(false)

    /** Watch Next'e yazılacak tek içerik. */
    data class Entry(
        val internalId: String,
        val isEpisode: Boolean,
        val title: String,
        val episodeTitle: String?,
        val seasonNumber: Int?,
        val episodeNumber: Int?,
        val posterUri: String?,
        val posterIsWide: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val deepLink: Uri
    )

    /** Aktif liste/profil değişti: saklanan anahtardan farklıysa bizim bütün kayıtlarımız silinir. */
    suspend fun onScopeChanged(scopeKey: String) {
        if (!isSupported) return
        mutex.withLock {
            val previous = prefs.getString(KEY_SCOPE, null)
            if (previous == scopeKey) return
            if (previous != null) deleteAllLocked()
            prefs.edit().putString(KEY_SCOPE, scopeKey).apply()
            lastPublishAt.clear()
        }
    }

    /** Kayıtlı ilerlemeye göre ekler/günceller (%2–%88) ya da kaldırır (%88 ve üstü). */
    suspend fun publish(entry: Entry) {
        if (!isSupported) return
        val duration = entry.durationMs
        if (duration <= 0L) return
        val fraction = entry.positionMs.toDouble() / duration.toDouble()
        if (fraction >= WATCHED_FRACTION) {
            remove(entry.internalId)
            return
        }
        if (fraction < MIN_FRACTION) return
        mutex.withLock {
            val now = System.currentTimeMillis()
            val last = lastPublishAt[entry.internalId]
            if (last != null && now - last < MIN_PUBLISH_INTERVAL_MS) return
            try {
                val existing = findLocked(entry.internalId)
                if (existing != null && !existing.browsable) {
                    // Kullanıcı ana ekrandan kaldırmış: tekrar eklenmez.
                    lastPublishAt[entry.internalId] = now
                    return
                }
                val values = buildValues(entry, now)
                if (existing != null) {
                    appContext.contentResolver.update(
                        TvContract.buildWatchNextProgramUri(existing.id), values, null, null
                    )
                } else {
                    appContext.contentResolver.insert(TvContract.WatchNextPrograms.CONTENT_URI, values)
                }
                lastPublishAt[entry.internalId] = now
            } catch (t: Throwable) {
                Log.w(TAG, "Watch Next yazılamadı (${t.javaClass.simpleName})")
            }
        }
    }

    /** Bizim eklediğimiz kaydı (varsa) siler. */
    suspend fun remove(internalId: String) {
        if (!isSupported) return
        mutex.withLock {
            lastPublishAt.remove(internalId)
            try {
                val existing = findLocked(internalId) ?: return
                // Kullanıcının kaldırdığı (browsable = 0) kayıt da silinir: içerik bittiği için artık önemi yok.
                appContext.contentResolver.delete(TvContract.buildWatchNextProgramUri(existing.id), null, null)
            } catch (t: Throwable) {
                Log.w(TAG, "Watch Next kaydı silinemedi (${t.javaClass.simpleName})")
            }
        }
    }

    private class Row(val id: Long, val browsable: Boolean)

    private fun findLocked(internalId: String): Row? {
        val projection = arrayOf(
            BaseColumns._ID,
            TvContract.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID,
            TvContract.WatchNextPrograms.COLUMN_BROWSABLE
        )
        appContext.contentResolver.query(
            TvContract.WatchNextPrograms.CONTENT_URI, projection, null, null, null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(BaseColumns._ID)
            val providerIdx = cursor.getColumnIndex(TvContract.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID)
            val browsableIdx = cursor.getColumnIndex(TvContract.WatchNextPrograms.COLUMN_BROWSABLE)
            if (idIdx < 0 || providerIdx < 0) return null
            while (cursor.moveToNext()) {
                if (cursor.getString(providerIdx) == internalId) {
                    val browsable = browsableIdx < 0 || cursor.isNull(browsableIdx) || cursor.getInt(browsableIdx) != 0
                    return Row(cursor.getLong(idIdx), browsable)
                }
            }
        }
        return null
    }

    private fun deleteAllLocked() {
        try {
            val projection = arrayOf(BaseColumns._ID, TvContract.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID)
            val ids = ArrayList<Long>()
            appContext.contentResolver.query(
                TvContract.WatchNextPrograms.CONTENT_URI, projection, null, null, null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(BaseColumns._ID)
                val providerIdx = cursor.getColumnIndex(TvContract.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID)
                if (idIdx >= 0 && providerIdx >= 0) {
                    while (cursor.moveToNext()) {
                        val providerId = cursor.getString(providerIdx) ?: continue
                        if (providerId.startsWith(PREFIX_VOD) || providerId.startsWith(PREFIX_EPISODE)) {
                            ids.add(cursor.getLong(idIdx))
                        }
                    }
                }
            }
            ids.forEach { id ->
                appContext.contentResolver.delete(TvContract.buildWatchNextProgramUri(id), null, null)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Watch Next temizlenemedi (${t.javaClass.simpleName})")
        }
    }

    private fun buildValues(entry: Entry, now: Long): ContentValues {
        val intentUri = Intent(Intent.ACTION_VIEW, entry.deepLink)
            .setPackage(appContext.packageName)
            .toUri(Intent.URI_INTENT_SCHEME)
        return ContentValues().apply {
            put(TvContract.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID, entry.internalId)
            put(TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
            put(
                TvContract.WatchNextPrograms.COLUMN_TYPE,
                if (entry.isEpisode) TvContract.WatchNextPrograms.TYPE_TV_EPISODE else TvContract.WatchNextPrograms.TYPE_MOVIE
            )
            put(TvContract.WatchNextPrograms.COLUMN_TITLE, entry.title)
            if (entry.isEpisode) {
                entry.episodeTitle?.let { put(TvContract.WatchNextPrograms.COLUMN_EPISODE_TITLE, it) }
                entry.seasonNumber?.let { put(TvContract.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER, it.toString()) }
                entry.episodeNumber?.let { put(TvContract.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER, it.toString()) }
            }
            if (!entry.posterUri.isNullOrBlank()) {
                put(TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI, entry.posterUri)
                put(
                    TvContract.WatchNextPrograms.COLUMN_POSTER_ART_ASPECT_RATIO,
                    if (entry.posterIsWide) TvContract.WatchNextPrograms.ASPECT_RATIO_16_9 else TvContract.WatchNextPrograms.ASPECT_RATIO_2_3
                )
            }
            put(TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, entry.positionMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
            put(TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS, entry.durationMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
            put(TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, now)
            put(TvContract.WatchNextPrograms.COLUMN_INTENT_URI, intentUri)
        }
    }

    companion object {
        private const val TAG = "WatchNextPublisher"
        private const val PREFS_NAME = "watch_next_state"
        private const val KEY_SCOPE = "scope_key"
        private const val MIN_FRACTION = 0.02
        private const val WATCHED_FRACTION = 0.88
        private const val MIN_PUBLISH_INTERVAL_MS = 30_000L

        const val DEEP_LINK_SCHEME = "jawiptv"
        const val DEEP_LINK_HOST = "watch"
        private const val PREFIX_VOD = "vod:"
        private const val PREFIX_EPISODE = "ep:"

        fun vodId(streamId: Int): String = "$PREFIX_VOD$streamId"
        fun episodeId(episodeId: String): String = "$PREFIX_EPISODE$episodeId"

        fun vodDeepLink(streamId: Int): Uri = Uri.parse("$DEEP_LINK_SCHEME://$DEEP_LINK_HOST/vod/$streamId")
        fun episodeDeepLink(seriesId: Int, episodeId: String): Uri =
            Uri.parse("$DEEP_LINK_SCHEME://$DEEP_LINK_HOST/episode/$seriesId/${Uri.encode(episodeId)}")

        fun vodEntry(vod: VodStream, positionMs: Long, durationMs: Long) = Entry(
            internalId = vodId(vod.streamId),
            isEpisode = false,
            title = vod.name,
            episodeTitle = null,
            seasonNumber = null,
            episodeNumber = null,
            posterUri = vod.streamIcon,
            posterIsWide = false,
            positionMs = positionMs,
            durationMs = durationMs,
            deepLink = vodDeepLink(vod.streamId)
        )

        /** Başlık dizi adı, alt başlık "S1 · B3 · bölüm adı". */
        fun episodeEntry(series: SeriesStream, episode: SeriesEpisode, positionMs: Long, durationMs: Long): Entry {
            val episodeName = episode.title.trim().takeIf { it.isNotBlank() }
            val subtitle = listOfNotNull("S${episode.season}", "B${episode.episodeNum}", episodeName).joinToString(" · ")
            val still = episode.info?.movieImage?.takeIf { it.isNotBlank() }
            return Entry(
                internalId = episodeId(episode.id),
                isEpisode = true,
                title = series.name,
                episodeTitle = subtitle,
                seasonNumber = episode.season,
                episodeNumber = episode.episodeNum,
                posterUri = still ?: series.cover,
                posterIsWide = still != null,
                positionMs = positionMs,
                durationMs = durationMs,
                deepLink = episodeDeepLink(series.seriesId, episode.id)
            )
        }

        /** Derin bağlantıyı çözer. Tanınmazsa null. */
        fun parseDeepLink(uri: Uri?): DeepLink? {
            if (uri == null || uri.scheme != DEEP_LINK_SCHEME || uri.host != DEEP_LINK_HOST) return null
            val segments = uri.pathSegments ?: return null
            return when (segments.firstOrNull()) {
                "vod" -> segments.getOrNull(1)?.toIntOrNull()?.let { DeepLink.Vod(it) }
                "episode" -> {
                    val seriesId = segments.getOrNull(1)?.toIntOrNull()
                    val episodeId = segments.getOrNull(2)?.takeIf { it.isNotBlank() }
                    if (seriesId != null && episodeId != null) DeepLink.Episode(seriesId, episodeId) else null
                }
                else -> null
            }
        }
    }

    sealed class DeepLink {
        data class Vod(val streamId: Int) : DeepLink()
        data class Episode(val seriesId: Int, val episodeId: String) : DeepLink()
    }
}
