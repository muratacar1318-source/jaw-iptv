package com.tivimax.player.data.network

import com.tivimax.player.data.config.AppConfig
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailoverInterceptorTest {

    @Test
    fun testSetWorkingBaseUrlTrimsSlash() {
        FailoverInterceptor.setWorkingBaseUrl("http://example.com:8080/")
        assertEquals("http://example.com:8080", FailoverInterceptor.currentWorkingBaseUrl)
    }

    @Test
    fun testSetWorkingBaseUrlIgnoresBlank() {
        val previous = FailoverInterceptor.currentWorkingBaseUrl
        FailoverInterceptor.setWorkingBaseUrl("   ")
        assertEquals(previous, FailoverInterceptor.currentWorkingBaseUrl)
    }

    @Test
    fun testCandidateDomainsOrderAndUniqueness() {
        val defaultUrl = "http://main.server.com:8080"
        val fallbacks = listOf("http://backup1.server.com:8080", "http://backup2.server.com:8080", defaultUrl)
        val currentWorking = "http://backup1.server.com:8080"

        val candidates = LinkedHashSet<String>().apply {
            add(defaultUrl)
            addAll(fallbacks)
            add(currentWorking)
        }.map { it.trimEnd('/') }.filter { it.isNotBlank() }

        // Duplikasyonlar temizlenmeli ve sıra korunmalı
        assertEquals(3, candidates.size)
        assertEquals(defaultUrl, candidates[0])
        assertEquals("http://backup1.server.com:8080", candidates[1])
        assertEquals("http://backup2.server.com:8080", candidates[2])
    }

    /** Etkin sunucu adresi [active] iken [requested] adresine giden isteğin gerçekte kullandığı bağlantı türü. */
    private fun sentScheme(active: String, requested: String): String {
        val previous = FailoverInterceptor.currentWorkingBaseUrl
        val client = OkHttpClient.Builder()
            .addInterceptor(FailoverInterceptor())
            .addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body("".toResponseBody()).build()
            }
            .build()
        try {
            FailoverInterceptor.setWorkingBaseUrl(active)
            return client.newCall(Request.Builder().url("$requested/player_api.php").build()).execute()
                .use { it.request.url.scheme }
        } finally {
            FailoverInterceptor.setWorkingBaseUrl(previous)
        }
    }

    @Test
    fun `secilen baglanti turu yonlendirmede degismez`() {
        val normal = AppConfig.SERVER_URL_HTTP
        val secure = AppConfig.SERVER_URL_HTTPS
        assertEquals("https", sentScheme(active = secure, requested = secure))
        assertEquals("https", sentScheme(active = normal, requested = secure))
        assertEquals("http", sentScheme(active = secure, requested = normal))
        assertEquals("http", sentScheme(active = normal, requested = normal))
    }

    @Test
    fun `yedek adres baglanti turunu degistiremez`() {
        val normal = AppConfig.SERVER_URL_HTTP.toHttpUrl()
        val secure = AppConfig.SERVER_URL_HTTPS.toHttpUrl()
        assertFalse(FailoverInterceptor.keepsConnectionType(normal, secure))
        assertFalse(FailoverInterceptor.keepsConnectionType(secure, normal))
        assertTrue(FailoverInterceptor.keepsConnectionType(secure, secure))
    }
}
