package com.tivimax.player.data.network

import com.tivimax.player.data.network.DownloadSpeedMeter.Companion.mbps
import com.tivimax.player.data.network.DownloadSpeedMeter.Sample
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicLong

class DownloadSpeedMeterTest {
    private val sent = AtomicLong()

    /** Her 10 ms'de 10.000 bayt veren, kendiliğinden bitmeyen sahte sunucu. */
    private fun client(code: Int = 200) = OkHttpClient.Builder().addInterceptor { chain ->
        val endless = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                Thread.sleep(10)
                sink.write(ByteArray(10_000))
                sent.addAndGet(10_000)
                return 10_000
            }
            override fun timeout() = Timeout.NONE
            override fun close() = Unit
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
            .body(endless.buffer().asResponseBody()).build()
    }.build()

    @Test
    fun `isinma suresi sonuca katilmaz`() {
        val samples = listOf(Sample(0, 0), Sample(0, 500), Sample(100_000, 1_000), Sample(500_000, 2_000), Sample(2_500_000, 4_000))
        // 2.000. ms'den sonrası: 2 sn'de 2.000.000 bayt = 8 Mbps
        assertEquals(8.0, mbps(samples, warmUpMs = 1_500)!!, 0.001)
    }

    @Test
    fun `veri isinma bitmeden indiyse butun sure sayilir`() {
        assertEquals(400.0, mbps(listOf(Sample(0, 0), Sample(50_000_000, 1_000)), warmUpMs = 1_500)!!, 0.001)
    }

    @Test
    fun `veri gelmediyse sonuc yok`() {
        assertNull(mbps(emptyList(), 1_500))
        assertNull(mbps(listOf(Sample(0, 0), Sample(0, 8_000)), 1_500))
    }

    @Test
    fun `sure dolunca olcum biter ve indirme durur`() = runBlocking {
        val result = withTimeout(5_000) { DownloadSpeedMeter(client(), "http://hiz.test/", durationMs = 400, warmUpMs = 0).measureMbps() }
        assertTrue("sonuç: $result", result!! > 0.0)
        val atEnd = sent.get()
        delay(150)
        assertEquals(atEnd, sent.get())
    }

    @Test
    fun `veri siniri asilmaz`() = runBlocking {
        withTimeout(5_000) { DownloadSpeedMeter(client(), "http://hiz.test/", maxBytes = 200_000).measureMbps() }
        assertTrue("inen: ${sent.get()}", sent.get() in 200_000..400_000)
    }

    @Test
    fun `sunucu reddederse sonuc yok`() = runBlocking {
        assertNull(withTimeout(5_000) { DownloadSpeedMeter(client(code = 429), "http://hiz.test/").measureMbps() })
    }

    @Test
    fun `iptal indirmeyi keser`() = runBlocking {
        val job = launch { DownloadSpeedMeter(client(), "http://hiz.test/", durationMs = 60_000).measureMbps() }
        delay(200)
        withTimeout(2_000) { job.cancelAndJoin() }
        val atEnd = sent.get()
        delay(150)
        assertEquals(atEnd, sent.get())
    }
}
