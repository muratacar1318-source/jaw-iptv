package com.tivimax.player.ui.vm

import android.util.Log
import com.tivimax.player.BuildConfig
import com.tivimax.player.data.epg.XmltvParser
import com.tivimax.player.data.local.entity.EpgProgramEntity
import com.tivimax.player.data.model.EpgProgram
import com.tivimax.player.data.repository.ShortEpgPausedException
import com.tivimax.player.data.repository.XtreamRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * G-054: Canlı TV kanal kartlarındaki kısa EPG önbelleği (MainViewModel'den taşındı).
 * Eşzamanlılık sınırı (Semaphore(3)), uçuş içi tekilleştirme, boş yanıt TTL'si (5 dk),
 * program bitiş süresi kontrolü ve 200 kayıtlık LRU sınırı uygular.
 *
 * G-060: Önce toplu program rehberi (veritabanı); kanal için veri yoksa eski yol (kanal başına `get_short_epg`).
 */
class EpgCache(
    private val scope: CoroutineScope,
    private val repository: XtreamRepository
) {
    companion object {
        private const val MAX_CONCURRENT_REQUESTS = 3
        private const val MAX_CACHE_ENTRIES = 200
        private const val EMPTY_TTL_MS = 5 * 60 * 1000L
        private const val PAST_GRACE_MS = 15L * 60_000L
        private const val AHEAD_MS = 24L * 3600_000L

        /** Bu süre içinde gelen kanallar ekrana tek seferde yansır; her kanal ayrı çizim başlatmaz. */
        private const val PUBLISH_WINDOW_MS = 48L
    }

    val epgSummaryMap = MutableStateFlow<Map<Int, EpgProgram>>(emptyMap())
    val epgProgramsMap = MutableStateFlow<Map<Int, List<EpgProgram>>>(emptyMap())

    private val semaphore = Semaphore(MAX_CONCURRENT_REQUESTS)
    private val inFlightIds = ConcurrentHashMap.newKeySet<Int>()
    private val emptyIds = ConcurrentHashMap<Int, Long>()
    private val activeJobs = CopyOnWriteArrayList<Job>()
    private val generation = AtomicLong(0L)

    private class PendingEpg(val current: EpgProgram, val list: List<EpgProgram>, val generation: Long)

    private val pending = ConcurrentHashMap<Int, PendingEpg>()
    private val isFlushScheduled = AtomicBoolean(false)

    fun loadEpgSummary(streamId: Int) {
        if (streamId <= 0) return
        val nowMs = System.currentTimeMillis()
        val nowSec = nowMs / 1000L
        if (isCacheFresh(streamId, nowSec)) return
        if (isEmptyCached(streamId, nowMs)) return
        if (!inFlightIds.add(streamId)) return

        val expectedGen = generation.get()
        val job = scope.launch(Dispatchers.IO) {
            try {
                semaphore.withPermit {
                    fetchAndStore(streamId, expectedGen)
                }
            } finally {
                inFlightIds.remove(streamId)
            }
        }
        activeJobs.add(job)
        job.invokeOnCompletion { activeJobs.remove(job) }
    }

    fun loadEpgSummariesBatch(streamIds: List<Int>) {
        if (streamIds.isEmpty()) return
        val nowMs = System.currentTimeMillis()
        val nowSec = nowMs / 1000L
        val toFetch = ArrayList<Int>()
        for (id in streamIds.distinct()) {
            if (id <= 0) continue
            if (isCacheFresh(id, nowSec)) continue
            if (isEmptyCached(id, nowMs)) continue
            if (inFlightIds.add(id)) {
                toFetch.add(id)
            }
        }
        if (toFetch.isEmpty()) return

        val expectedGen = generation.get()
        val job = scope.launch(Dispatchers.IO) {
            try {
                coroutineScope {
                    toFetch.map { id ->
                        async {
                            try {
                                semaphore.withPermit {
                                    fetchAndStore(id, expectedGen)
                                }
                            } finally {
                                inFlightIds.remove(id)
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                toFetch.forEach { inFlightIds.remove(it) }
            }
        }
        activeJobs.add(job)
        job.invokeOnCompletion { activeJobs.remove(job) }
    }

    fun clear() {
        generation.incrementAndGet()
        activeJobs.forEach { it.cancel() }
        activeJobs.clear()
        inFlightIds.clear()
        emptyIds.clear()
        pending.clear()
        epgSummaryMap.value = emptyMap()
        epgProgramsMap.value = emptyMap()
    }

    /** G-060: Yeni rehber indirilince bellekteki kanalları veritabanından tazeler. */
    fun refreshFromDatabase() {
        val expectedGen = generation.get()
        val emptyBefore = HashMap<Int, Long>(emptyIds)
        emptyIds.clear() // boş işaretli kanallar artık rehberde olabilir
        val job = scope.launch(Dispatchers.IO) {
            for (streamId in refreshIds(epgSummaryMap.value.keys, emptyBefore)) {
                if (generation.get() != expectedGen) return@launch
                val fresh = loadFromDatabase(streamId) ?: continue
                publish(streamId, fresh.first, fresh.second, expectedGen)
            }
        }
        activeJobs.add(job)
        job.invokeOnCompletion { activeJobs.remove(job) }
    }

    private fun isCacheFresh(streamId: Int, nowSec: Long): Boolean {
        if (pending[streamId]?.generation == generation.get()) return true
        val cached = epgSummaryMap.value[streamId] ?: return false
        if (cached.stopTimestamp in 1 until nowSec) {
            return false
        }
        return true
    }

    private fun isEmptyCached(streamId: Int, nowMs: Long): Boolean {
        val fetchedAt = emptyIds[streamId] ?: return false
        if (nowMs - fetchedAt < EMPTY_TTL_MS) {
            return true
        }
        emptyIds.remove(streamId, fetchedAt)
        return false
    }

    private suspend fun fetchAndStore(streamId: Int, expectedGen: Long) {
        if (generation.get() != expectedGen) return
        try {
            // G-060: Önce veritabanındaki toplu rehber; varsa ağ isteği yapılmaz.
            val fromDatabase = loadFromDatabase(streamId)
            if (fromDatabase != null) {
                emptyIds.remove(streamId)
                publish(streamId, fromDatabase.first, fromDatabase.second, expectedGen)
                return
            }
            repository.getShortEpg(streamId).onSuccess { list ->
                if (generation.get() != expectedGen) return@onSuccess
                if (list.isNotEmpty()) {
                    emptyIds.remove(streamId)
                    val nowSec = System.currentTimeMillis() / 1000L
                    val currentProgram = list.firstOrNull {
                        it.nowPlaying == 1 || (it.startTimestamp > 0 && it.stopTimestamp > 0 && nowSec in it.startTimestamp..it.stopTimestamp)
                    } ?: list.first()
                    list.forEach { it.warmText() }

                    publish(streamId, currentProgram, list, expectedGen)
                    if (BuildConfig.DEBUG) {
                        Log.d("G005_EPG", "EPG parsed: streamId=$streamId, title='${currentProgram.getDecodedTitle()}', rawStart='${currentProgram.start}', startTimestamp=${currentProgram.startTimestamp}, getFormattedTime='${currentProgram.getFormattedTime()}', LiveTimeFormatter='${com.tivimax.player.ui.player.components.LiveTimeFormatter.formatTimeRange(currentProgram)}'")
                    }
                } else {
                    emptyIds[streamId] = System.currentTimeMillis()
                }
            }.onFailure { e ->
                // Hata veren kanal her kaydırmada yeniden istenmesin; duraklatmada istek gitmedi, işaretlenmez
                if (generation.get() == expectedGen && e !is ShortEpgPausedException) {
                    emptyIds[streamId] = System.currentTimeMillis()
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("EpgCache", "EPG fetch failed for $streamId (${e.javaClass.simpleName})")
        }
    }

    private fun publish(streamId: Int, current: EpgProgram, list: List<EpgProgram>, expectedGen: Long) {
        if (generation.get() != expectedGen) return
        pending[streamId] = PendingEpg(current, list, expectedGen)
        if (!isFlushScheduled.compareAndSet(false, true)) return
        scope.launch(Dispatchers.Main) {
            delay(PUBLISH_WINDOW_MS)
            isFlushScheduled.set(false)
            flushPending()
        }
    }

    private fun flushPending() {
        val currentGen = generation.get()
        val batch = LinkedHashMap<Int, PendingEpg>()
        for (streamId in pending.keys.toList()) {
            val item = pending.remove(streamId) ?: continue
            if (item.generation == currentGen) batch[streamId] = item
        }
        if (batch.isEmpty()) return
        epgSummaryMap.update { current -> putCapped(current, batch.mapValues { it.value.current }) }
        epgProgramsMap.update { current -> putCapped(current, batch.mapValues { it.value.list }) }
    }

    /** Kanalın şu anki programı ve şimdiden 24 saat ilerisi (15 dk geriden başlar); veri yoksa null. */
    private suspend fun loadFromDatabase(streamId: Int): Pair<EpgProgram, List<EpgProgram>>? {
        val db = repository.database ?: return null
        return try {
            val epgId = db.liveDao().getStreamById(streamId)?.epgChannelId
                ?.let { XmltvParser.normalizeChannelId(it) }
                ?.takeIf { it.isNotEmpty() } ?: return null
            val now = System.currentTimeMillis()
            val entities = db.epgDao().programsFor(epgId, now - PAST_GRACE_MS, now + AHEAD_MS)
            if (entities.isEmpty()) return null
            val list = entities.map { it.toEpgProgram(now) }
            val current = list.firstOrNull { it.nowPlaying == 1 } ?: list.first()
            current to list
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (BuildConfig.DEBUG) Log.w("EpgCache", "Program rehberi okunamadı (${e.javaClass.simpleName})")
            null
        }
    }

    private fun <V> putCapped(current: Map<Int, V>, added: Map<Int, V>): Map<Int, V> {
        val next = LinkedHashMap<Int, V>(current.size + added.size)
        next.putAll(current)
        added.forEach { (key, value) ->
            next.remove(key)
            next[key] = value
        }
        while (next.size > MAX_CACHE_ENTRIES) {
            val oldestKey = next.keys.firstOrNull() ?: break
            next.remove(oldestKey)
        }
        return next
    }
}

/** Tazelemede yeniden okunan boş işaretli kanal sayısı; ekrandakiler en son işaretlenenlerdir. */
private const val MAX_EMPTY_REFRESH = 100

/**
 * Yeni rehber inince okunacak kanallar: önce bilgisi olanlar, sonra en son boş işaretlenenler (eskiden yeniye).
 * Boşlar sonda okunur ki önbellek sınırında yeni gelenler elenmesin. [empty]: kanal → boş işaretlendiği an.
 */
internal fun refreshIds(filled: Set<Int>, empty: Map<Int, Long>): List<Int> {
    val recentEmpty = empty.entries.sortedBy { it.value }.takeLast(MAX_EMPTY_REFRESH).map { it.key }
    return (filled + recentEmpty).toList()
}

private val epgDateFormat = object : ThreadLocal<java.text.SimpleDateFormat>() {
    override fun initialValue() = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
}

/**
 * G-060: Veritabanı programını mevcut arayüzün kullandığı `EpgProgram`'a çevirir. Arayüz başlık/açıklamayı
 * `decodeBase64IfNeeded` ile çözdüğü için düz metin Base64 olarak verilir (ör. "News" yanlışlıkla çözülmesin).
 */
internal fun EpgProgramEntity.toEpgProgram(nowMs: Long): EpgProgram {
    fun b64(text: String) = android.util.Base64.encodeToString(text.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
    val format = epgDateFormat.get() ?: java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
    return EpgProgram(
        id = id.toString(),
        epgId = channelEpgId,
        title = b64(title),
        start = format.format(java.util.Date(startMs)),
        end = format.format(java.util.Date(endMs)),
        description = description?.let { b64(it) },
        startTimestamp = startMs / 1000L,
        stopTimestamp = endMs / 1000L,
        nowPlaying = if (nowMs in startMs until endMs) 1 else 0
    ).withPlainText(title, description)
}
