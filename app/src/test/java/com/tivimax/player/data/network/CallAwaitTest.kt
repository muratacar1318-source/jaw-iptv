package com.tivimax.player.data.network

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class CallAwaitTest {

    private val client = OkHttpClient()

    private fun withServer(handle: (Socket) -> Unit, block: (url: String) -> Unit) {
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            thread(isDaemon = true) {
                try {
                    while (true) server.accept().use(handle)
                } catch (_: IOException) {
                    // sunucu kapandı
                }
            }
            block("http://127.0.0.1:${server.localPort}/")
        }
    }

    @Test
    fun `yanit doner`() = withServer({ socket ->
        socket.getInputStream().read(ByteArray(4096))
        socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray())
        socket.getOutputStream().flush()
    }) { url ->
        runBlocking {
            val call = client.newCall(Request.Builder().url(url).build())
            assertEquals("ok", withTimeout(10_000) { call.await() }.use { it.body!!.string() })
        }
    }

    @Test
    fun `iptal cagriyi keser`() {
        val received = CountDownLatch(1)
        val closed = CountDownLatch(1)
        withServer({ socket ->
            val input = socket.getInputStream()
            input.read(ByteArray(4096))
            received.countDown()
            // Yanıt verilmez; istemci bağlantıyı kesince okuma biter
            try { input.read() } catch (_: IOException) { }
            closed.countDown()
        }) { url ->
            runBlocking {
                val call = client.newCall(Request.Builder().url(url).build())
                val job = async(Dispatchers.Default, CoroutineStart.DEFAULT) { call.await() }
                assertTrue(received.await(10, TimeUnit.SECONDS))
                withTimeout(5_000) { job.cancelAndJoin() }
                assertTrue(call.isCanceled())
                assertTrue(closed.await(5, TimeUnit.SECONDS))
            }
        }
    }

    @Test
    fun `baglanti hatasi cagirana ulasir`() {
        val port = ServerSocket(0).use { it.localPort }
        runBlocking {
            try {
                client.newCall(Request.Builder().url("http://127.0.0.1:$port/").build()).await()
                fail("Hata bekleniyordu")
            } catch (e: IOException) {
                assertTrue(isConnectivityFailure(e))
            }
        }
    }
}
