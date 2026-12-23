package com.tivimax.player.player

import com.tivimax.player.player.OpeningPolicy.SurfaceStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningPolicyTest {
    private fun urls(id: Int, host: String = "http://a.test:80", first: String = "ts", second: String = "m3u8") = listOf(
        "$host/live/u/p/$id.$first", "$host/live/u/p/$id.$second", "$host/u/p/$id", "$host/live/u/p/$id"
    )

    @Test
    fun `kalici hatada acilista hemen siradaki adres`() {
        for (code in listOf(400, 401, 404, 410, 415)) {
            assertTrue(OpeningPolicy.shouldSkipToNextAddress(code, opened = false, hasNext = true))
        }
    }

    @Test
    fun `mesgul sunucuda ve ag hatasinda beklenir`() {
        for (code in listOf(403, 408, 429, 456, 458, 500, 503, 509, null)) {
            assertFalse(OpeningPolicy.shouldSkipToNextAddress(code, opened = false, hasNext = true))
        }
    }

    @Test
    fun `acilmis yayinda ve yedek yokken beklenir`() {
        assertFalse(OpeningPolicy.shouldSkipToNextAddress(404, opened = true, hasNext = true))
        assertFalse(OpeningPolicy.shouldSkipToNextAddress(404, opened = false, hasNext = false))
    }

    @Test
    fun `filmde baglanti kurulamazsa oteki uzantilar denenmez`() {
        assertFalse(OpeningPolicy.shouldTryOtherAddress(isLive = false, isConnectionFailure = true, httpCode = null))
        assertTrue(OpeningPolicy.shouldTryOtherAddress(isLive = false, isConnectionFailure = false, httpCode = 404))
        assertTrue(OpeningPolicy.shouldTryOtherAddress(isLive = true, isConnectionFailure = true, httpCode = null))
    }

    @Test
    fun `yuzey yalniz goruntu verisi gelince degisir`() {
        assertEquals(SurfaceStep.SWITCH, OpeningPolicy.surfaceStep(true, false, false, true))
        assertEquals(SurfaceStep.SWITCH, OpeningPolicy.surfaceStep(false, true, true, true))
        assertEquals(SurfaceStep.WAIT_AGAIN, OpeningPolicy.surfaceStep(false, true, false, true))
        assertEquals(SurfaceStep.STOP, OpeningPolicy.surfaceStep(true, false, false, false)) // yalnız sesli yayın
        assertEquals(SurfaceStep.STOP, OpeningPolicy.surfaceStep(false, false, true, true))
    }

    @Test
    fun `calisan tur sonraki kanalda basa gelir ve oteki adresler kalir`() {
        val memory = LiveAddressMemory()
        assertEquals(urls(1), memory.order(urls(1)))
        memory.remember(urls(1)[0], urls(1)[1])
        val next = urls(2)
        assertEquals(listOf(next[1], next[0], next[2], next[3]), memory.order(next))
        // Öne alınan tür bozulur, ilk tür çalışırsa sıra eskisine döner
        memory.remember(next[0], next[0])
        assertEquals(urls(3), memory.order(urls(3)))
    }

    @Test
    fun `uzantisiz iki adres birbirine karismaz`() {
        val memory = LiveAddressMemory()
        memory.remember(urls(1)[0], urls(1)[3])
        assertEquals(urls(2)[3], memory.order(urls(2)).first())
    }

    @Test
    fun `baska sunucu ve degisen bicim ayari etkilenmez`() {
        val memory = LiveAddressMemory()
        memory.remember(urls(1)[0], urls(1)[1])
        val other = urls(2, host = "http://b.test")
        assertEquals(other, memory.order(other))
        val hlsFirst = urls(2, first = "m3u8", second = "ts")
        assertEquals(hlsFirst, memory.order(hlsFirst))
        memory.remember(other[0], urls(2)[1])
        assertEquals(other, memory.order(other))
    }

    @Test
    fun `biten canli yayin uc kez artan beklemeyle denenir`() {
        assertEquals(listOf(600L, 1_500L, 3_000L), (0 until LiveEndPolicy.MAX_RETRIES).map { LiveEndPolicy.retryDelayMs(it) })
        assertNull(LiveEndPolicy.retryDelayMs(3))
    }

    @Test
    fun `turu belirsiz adres yalniz bir kez HLS olarak denenir`() {
        assertTrue(OpeningPolicy.shouldRetryAsHls(isUnrecognizedFormat = true, isTypeKnown = false, alreadyTried = false))
        assertFalse(OpeningPolicy.shouldRetryAsHls(isUnrecognizedFormat = true, isTypeKnown = false, alreadyTried = true))
        assertFalse(OpeningPolicy.shouldRetryAsHls(isUnrecognizedFormat = true, isTypeKnown = true, alreadyTried = false))
        assertFalse(OpeningPolicy.shouldRetryAsHls(isUnrecognizedFormat = false, isTypeKnown = false, alreadyTried = false))
    }

    @Test
    fun `dosya uzantisi betikten ayrilir`() {
        assertTrue(OpeningPolicy.hasMediaExtension("http://a.test/movie/u/p/1.MKV?x=1"))
        assertFalse(OpeningPolicy.hasMediaExtension("http://a.test/play.php?id=5"))
        assertFalse(OpeningPolicy.hasMediaExtension("http://a.test/play?file=x.mp4"))
        assertFalse(OpeningPolicy.hasMediaExtension("http://a.test/u/p/5"))
    }

    @Test
    fun `ikinci ekran acilamayinca siradaki adrese gecer`() {
        assertEquals(1, OpeningPolicy.nextSecondaryIndex(0, 4, opened = false))
        assertEquals(0, OpeningPolicy.nextSecondaryIndex(3, 4, opened = false))
        assertEquals(1, OpeningPolicy.nextSecondaryIndex(1, 4, opened = true))
        assertEquals(0, OpeningPolicy.nextSecondaryIndex(0, 1, opened = false))
    }

    @Test
    fun `bos ve tek adresli liste aynen doner`() {
        val memory = LiveAddressMemory()
        assertEquals(emptyList<String>(), memory.order(emptyList()))
        assertEquals(listOf("http://a.test/x.ts"), memory.order(listOf("http://a.test/x.ts")))
    }
}
