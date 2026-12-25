package com.tivimax.player.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * İnternetin indirme hızını, herkese açık bir ölçüm sunucusundan deneme verisi indirerek ölçer. İstek yalnız bu
 * sunucuya gider; hesap ya da liste bilgisi içermez. Yayın sunucusu kullanılmaz: tek bağlantılı hesapta yayını keserdi.
 */
internal class DownloadSpeedMeter(
    private val client: OkHttpClient,
    private val url: String = TEST_URL,
    private val durationMs: Long = 8_000L,
    private val warmUpMs: Long = 1_500L,
    private val maxBytes: Long = MAX_BYTES
) {
    /** Saniyede megabit; hiç veri gelmediyse null. İptal edilince indirmeler de kesilir. */
    suspend fun measureMbps(): Double? = withContext(Dispatchers.IO) {
        val run = Run()
        val startNs = System.nanoTime()
        fun sample() = Sample(run.received.get(), (System.nanoTime() - startNs) / 1_000_000L)
        val samples = ArrayList<Sample>()
        coroutineScope {
            try {
                val workers = List(CONNECTIONS) { launch { run.downloadRepeatedly() } }
                val sampler = launch {
                    while (isActive) {
                        samples.add(sample())
                        delay(SAMPLE_MS)
                    }
                }
                withTimeoutOrNull(durationMs) { workers.joinAll() }
                sampler.cancelAndJoin()
                samples.add(sample())
            } finally {
                // Okuma iptali kendisi görmez; bağlantılar kesilmezse ölçüm bitince de veri inmeye devam eder
                run.stop()
            }
        }
        mbps(samples, warmUpMs)
    }

    private inner class Run {
        val received = AtomicLong()
        private val calls = ConcurrentLinkedQueue<Call>()
        private val isStopped = AtomicBoolean(false)

        private val shouldRead get() = !isStopped.get() && received.get() < maxBytes

        fun stop() {
            isStopped.set(true)
            calls.forEach { it.cancel() }
        }

        fun downloadRepeatedly() {
            try {
                while (shouldRead && downloadOnce()) Unit
            } catch (_: IOException) {
                // Kopan ya da süre dolunca kesilen bağlantı; ölçümü ötekiler sürdürür
            }
        }

        /** Deneme verisini bir kez indirir; sunucu veri vermediyse false. */
        private fun downloadOnce(): Boolean {
            val call = client.newCall(Request.Builder().url(url).build())
            calls.add(call)
            if (isStopped.get()) return false // stop() bu çağrıyı görmemiş olabilir
            call.execute().use { response ->
                val input = response.body?.takeIf { response.isSuccessful }?.byteStream() ?: return false
                val buffer = ByteArray(64 * 1024)
                var hasData = false
                while (shouldRead) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    hasData = hasData || n > 0
                    received.addAndGet(n.toLong())
                }
                return hasData
            }
        }
    }

    /** Ölçüm başından beri inen bayt ve geçen süre. */
    internal data class Sample(val bytes: Long, val atMs: Long)

    companion object {
        private const val TEST_URL = "https://speed.cloudflare.com/__down?bytes=25000000"
        private const val CONNECTIONS = 3
        private const val SAMPLE_MS = 100L
        const val MAX_BYTES = 60_000_000L

        /**
         * İlk veriden son örneğe ortalama hız. Bağlantının hızlandığı ilk [warmUpMs] sayılmaz; geriye 1 saniyeden
         * az ölçüm kalıyorsa (çok hızlı internet) bütün süre sayılır.
         */
        internal fun mbps(samples: List<Sample>, warmUpMs: Long): Double? {
            val end = samples.lastOrNull() ?: return null
            val first = samples.lastOrNull { it.bytes == 0L } ?: return null
            val warm = samples.firstOrNull { it.atMs >= first.atMs + warmUpMs && end.atMs - it.atMs >= 1_000L }
            return listOfNotNull(warm, first).firstNotNullOfOrNull { from ->
                val ms = end.atMs - from.atMs
                val bytes = end.bytes - from.bytes
                if (ms > 0L && bytes > 0L) bytes * 8.0 / 1000.0 / ms else null
            }
        }
    }
}
