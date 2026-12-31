package com.tivimax.player.data.transfer

import com.tivimax.player.data.config.AppConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class LocalSetupServerTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val loopback = InetAddress.getByName("127.0.0.1")
    private val received = CopyOnWriteArrayList<SetupAction>()
    private val servers = mutableListOf<LocalSetupServer>()

    @After
    fun kapat() {
        servers.forEach { it.stop() }
        scope.cancel()
    }

    private fun server(
        export: (suspend () -> String?)? = null,
        onAction: suspend (SetupAction) -> SetupReply = { SetupReply(true, "Liste eklendi") }
    ) = LocalSetupServer(loopback, { received.add(it); onAction(it) }, export).also {
        servers.add(it)
        assertTrue(it.open(scope))
    }

    private fun LocalSetupServer.authority() = displayAddress.substringBefore('/')
    private fun LocalSetupServer.code() = displayAddress.substringAfter('/')

    private fun LocalSetupServer.send(raw: String): String = Socket(loopback, authority().substringAfter(':').toInt()).use {
        it.soTimeout = 10_000
        it.getOutputStream().write(raw.toByteArray())
        it.getOutputStream().flush()
        it.getInputStream().readBytes().toString(Charsets.UTF_8)
    }

    private fun LocalSetupServer.get(path: String, host: String = authority()) =
        send("GET $path HTTP/1.1\r\nHost: $host\r\n\r\n")

    private fun LocalSetupServer.post(route: String, body: String, origin: String? = "http://${authority()}"): String {
        val originLine = origin?.let { "Origin: $it\r\n" }.orEmpty()
        return send(
            "POST /${code()}/$route HTTP/1.1\r\nHost: ${authority()}\r\n${originLine}" +
                "Content-Length: ${body.toByteArray().size}\r\n\r\n$body"
        )
    }

    private fun String.status() = substringAfter(' ').substringBefore(' ').toInt()

    @Test
    fun `kod dogruysa sayfa acilir ve saklanmaz`() {
        val server = server()
        val response = server.get("/${server.code()}")
        assertEquals(200, response.status())
        assertTrue(response.contains("Cache-Control: no-store"))
        assertTrue(response.contains("Hesap bilgileri"))
        assertEquals(200, server.get("/${server.code().uppercase()}/").status())
    }

    @Test
    fun `kod yoksa ya da yanlissa sayfa bulunamaz`() {
        val server = server(export = { "gizli" })
        listOf("/", "/yedek", "/favicon.ico", "/${LocalSetupServer.newCode()}/yedek", "/${server.code()}/baska").forEach {
            val response = server.get(it)
            assertEquals(it, 404, response.status())
            assertFalse(response.contains("gizli"))
        }
    }

    @Test
    fun `baska alan adiyla gelen istek reddedilir`() {
        val server = server()
        assertEquals(404, server.get("/${server.code()}", host = "kotu.example").status())
    }

    @Test
    fun `baska siteden ya da kaynagi belirsiz gonderim reddedilir`() {
        val server = server()
        val body = """{"username":"a","password":"b"}"""
        assertEquals(403, server.post("hesap", body, origin = "http://kotu.example").status())
        assertEquals(403, server.post("hesap", body, origin = "null").status())
        assertEquals(403, server.post("hesap", body, origin = null).status())
        assertTrue(received.isEmpty())
    }

    @Test
    fun `hesap bilgileri kirpilip iletilir, sonuc telefona doner`() {
        val server = server()
        val response = server.post("hesap", """{"name":"Ev ığüş","server":"","username":" ali ","password":"p&=ş"}""")
        assertEquals(200, response.status())
        assertTrue(response.endsWith("""{"ok":true,"message":"Liste eklendi"}"""))
        val account = received.single() as SetupAction.Account
        assertEquals(listOf("Ev ığüş", "", "ali", "p&=ş"), listOf(account.name, account.server, account.username, account.password))
    }

    @Test
    fun `telefonda secilen baglanti turu sunucuya uygulanir`() {
        val server = server()
        server.post("hesap", """{"server":"","connection":"secure","username":"ali","password":"p"}""")
        server.post("hesap", """{"server":"ornek.test:8080","connection":"secure","username":"ali","password":"p"}""")
        server.post("hesap", """{"server":"","connection":"normal","username":"ali","password":"p"}""")
        server.post("hesap", """{"server":"https://ornek.test","username":"ali","password":"p"}""")
        assertEquals(
            listOf(AppConfig.SERVER_URL_HTTPS, "https://ornek.test:8080", AppConfig.SERVER_URL_HTTP, "https://ornek.test"),
            received.map { (it as SetupAction.Account).server }
        )
    }

    @Test
    fun `liste adresi iletilir, hata metni telefona doner`() {
        val server = server { SetupReply(false, "Liste açılamadı. Adresi kontrol et.") }
        val response = server.post("liste", """{"url":"http://ornek/liste.m3u","epg":null}""")
        assertTrue(response.endsWith("""{"ok":false,"message":"Liste açılamadı. Adresi kontrol et."}"""))
        val m3u = received.single() as SetupAction.M3u
        assertEquals("http://ornek/liste.m3u", m3u.url)
        assertEquals("", m3u.epgUrl)
    }

    @Test
    fun `eksik bilgi uygulamaya gitmeden geri doner`() {
        val server = server()
        assertTrue(server.post("hesap", """{"username":"ali"}""").contains("\"ok\":false"))
        assertTrue(server.post("liste", "{}").contains("\"ok\":false"))
        assertTrue(server.post("yedek", " ").contains("\"ok\":false"))
        assertTrue(received.isEmpty())
    }

    @Test
    fun `bozuk govde cokertmez`() {
        val server = server()
        listOf("{", "[]", "null", "", "[".repeat(10_000)).forEach {
            assertEquals(400, server.post("hesap", it).status())
        }
        assertEquals(200, server.get("/${server.code()}").status())
    }

    @Test
    fun `bozuk istek cokertmez`() {
        val server = server()
        assertEquals(400, server.send("\u0016\u0003\u0001 bozuk\r\n\r\n").status())
        assertEquals(400, server.send("GET / HTTP/1.1\r\nbaslik\r\n\r\n").status())
        assertEquals(405, server.send("PUT /${server.code()} HTTP/1.1\r\nHost: ${server.authority()}\r\n\r\n").status())
        assertEquals(200, server.get("/${server.code()}").status())
    }

    @Test
    fun `cok buyuk form okunmadan reddedilir`() {
        val server = server()
        assertEquals(413, server.post("hesap", "a".repeat(LocalSetupServer.MAX_FORM_BYTES + 1)).status())
        assertTrue(received.isEmpty())
    }

    @Test
    fun `yedek yuklenir ve indirilir`() {
        val server = server(export = { """{"app":"jaw-iptv"}""" })
        val backup = """{"not":"${"ş".repeat(50_000)}"}"""
        assertEquals(200, server.post("yedek", "\uFEFF$backup").status())
        assertEquals(backup, (received.single() as SetupAction.Restore).text)

        val download = server.get("/${server.code()}/yedek")
        assertTrue(download.contains("Content-Disposition: attachment"))
        assertTrue(download.endsWith("""{"app":"jaw-iptv"}"""))
        assertTrue(server.get("/${server.code()}").contains("id=\"download\""))
    }

    @Test
    fun `yedek indirme kapaliysa sayfada da adreste de yoktur`() {
        val server = server(export = null)
        assertFalse(server.get("/${server.code()}").contains("id=\"download\""))
        assertEquals(404, server.get("/${server.code()}/yedek").status())
    }

    @Test
    fun `yedek hazirlanamazsa anlasilir sayfa gelir`() {
        val server = server(export = { null })
        val response = server.get("/${server.code()}/yedek")
        assertEquals(500, response.status())
        assertTrue(response.contains("Yedek hazırlanamadı"))
    }

    @Test
    fun `durdurulunca suren istegin cevabi yine gider, yenisi baglanamaz`() {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val server = server { started.complete(Unit); finish.await(); SetupReply(true, "Bitti") }
        var response = ""
        val client = thread { response = server.post("hesap", """{"username":"a","password":"b"}""") }
        kotlinx.coroutines.runBlocking { started.await() }
        server.stop()
        val isRefused = try {
            server.get("/${server.code()}").isEmpty()
        } catch (_: IOException) {
            true
        }
        assertTrue(isRefused)
        finish.complete(Unit)
        client.join(5_000)
        assertTrue(response.contains("Bitti"))
    }

    @Test
    fun `acilmadan durdurulan sunucu acilmaz`() {
        val server = LocalSetupServer(loopback, { SetupReply(true, "") }, null)
        server.stop()
        assertFalse(server.open(scope))
    }

    @Test
    fun `fazla baglanti kapatilir, yer acilinca yeniden hizmet verilir`() {
        val server = server()
        val port = server.authority().substringAfter(':').toInt()
        val idle = List(LocalSetupServer.MAX_CONNECTIONS) { Socket(loopback, port) }
        Thread.sleep(300)
        val extra = try {
            server.get("/${server.code()}")
        } catch (_: IOException) {
            ""
        }
        assertEquals("", extra)
        idle.forEach { it.close() }
        Thread.sleep(300)
        assertEquals(200, server.get("/${server.code()}").status())
    }

    @Test
    fun `kod her seferinde baska ve en az 128 bit`() {
        assertNotEquals(LocalSetupServer.newCode(), LocalSetupServer.newCode())
        assertTrue(LocalSetupServer.newCode().matches(Regex("[a-z2-9]{26}")))
        assertTrue(LocalSetupServer.CODE_LENGTH * Math.log(31.0) / Math.log(2.0) >= 128)
    }

    private fun problem(raw: String, deadlineNanos: Long = System.nanoTime() + 5_000_000_000): Int? = try {
        val input = ByteArrayInputStream(raw.toByteArray())
        HttpReader.readBody(input, HttpReader.readHead(input, deadlineNanos).headers, 10, deadlineNanos)
        null
    } catch (e: HttpProblem) {
        e.status
    }

    @Test
    fun `basliklar ve uzunluk denetlenir`() {
        val start = "POST /a HTTP/1.1\r\n"
        assertNull(problem("${start}Content-Length: 3\r\n\r\nabc"))
        assertEquals(411, problem("$start\r\n"))
        assertEquals(411, problem("${start}Transfer-Encoding: chunked\r\nContent-Length: 1\r\n\r\na"))
        assertEquals(400, problem("${start}Content-Length: -1\r\n\r\n"))
        assertEquals(413, problem("${start}Content-Length: 99999999999999999999\r\n\r\n"))
        assertEquals(413, problem("${start}Content-Length: 11\r\n\r\n"))
        assertEquals(400, problem("${start}Content-Length: 5\r\n\r\nabc"))
        assertEquals(400, problem("${start}Content-Length: 1\r\nContent-Length: 2\r\n\r\nab"))
        assertEquals(431, problem("${start}X: ${"a".repeat(HttpReader.MAX_HEAD_BYTES)}\r\n\r\n"))
        assertEquals(400, problem("POST /a"))
        assertEquals(408, problem(start, deadlineNanos = System.nanoTime() - 1))
    }

    private fun candidate(name: String, ip: String) = SetupAddress.Candidate(name, InetAddress.getByName(ip))

    @Test
    fun `yalniz telefonun ulasabilecegi yerel adres secilir`() {
        assertNull(SetupAddress.pick(emptyList()))
        assertNull(SetupAddress.pick(listOf(candidate("rmnet0", "10.1.2.3"), candidate("tun0", "10.8.0.2"), candidate("wlan0", "8.8.8.8"), candidate("wlan0", "fe80::1"))))
        assertEquals("192.168.1.5", SetupAddress.pick(listOf(candidate("eth0", "10.0.0.4"), candidate("wlan0", "192.168.1.5")))?.hostAddress)
        assertEquals("10.0.0.4", SetupAddress.pick(listOf(candidate("br0", "172.16.0.1"), candidate("eth0", "10.0.0.4")))?.hostAddress)
    }
}
