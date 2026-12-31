package com.tivimax.player.data.transfer

import com.tivimax.player.data.config.AppConfig
import com.tivimax.player.data.network.UrlParts
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Semaphore

/** Telefondan gelen istek; metinler kırpılmış ve zorunlu alanları dolu gelir. */
sealed interface SetupAction {
    class Account(val name: String, val server: String, val username: String, val password: String) : SetupAction
    class M3u(val name: String, val url: String, val epgUrl: String) : SetupAction
    class Restore(val text: String) : SetupAction
}

/** Telefonda gösterilecek sonuç; [message] kullanıcıya olduğu gibi gösterilir. */
class SetupReply(val isOk: Boolean, val message: String)

/** İstek geçersiz; ayrıntısı bilerek taşınmaz. */
class HttpProblem(val status: Int) : IOException()

class HttpHead(val method: String, val path: String, val headers: Map<String, String>)

/** Yalnız bu ekranın ihtiyacı kadar HTTP: bozuk, çok uzun ya da çok yavaş girdi [HttpProblem] verir. */
object HttpReader {
    const val MAX_HEAD_BYTES = 16 * 1024

    fun readHead(input: InputStream, deadlineNanos: Long): HttpHead {
        var budget = MAX_HEAD_BYTES
        fun nextLine(): String {
            val line = StringBuilder()
            while (true) {
                val byte = input.read()
                if (byte < 0) throw HttpProblem(400)
                if (--budget < 0) throw HttpProblem(431)
                checkDeadline(deadlineNanos)
                if (byte == '\n'.code) return line.removeSuffix("\r").toString()
                line.append(byte.toChar())
            }
        }

        val parts = nextLine().split(' ')
        if (parts.size != 3 || !parts[1].startsWith("/") || !parts[2].startsWith("HTTP/1.")) throw HttpProblem(400)
        val headers = HashMap<String, String>()
        while (true) {
            val line = nextLine()
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon <= 0 || line[0].isWhitespace()) throw HttpProblem(400)
            val name = line.substring(0, colon).lowercase()
            val previous = headers.put(name, line.substring(colon + 1).trim())
            // İki farklı uzunluk ya da kaynak: hangisine güvenileceği belirsiz
            if (previous != null && name in SINGLE_HEADERS) throw HttpProblem(400)
        }
        return HttpHead(parts[0], parts[1].substringBefore('?'), headers)
    }

    fun readBody(input: InputStream, headers: Map<String, String>, maxBytes: Int, deadlineNanos: Long): String {
        if (headers.containsKey("transfer-encoding")) throw HttpProblem(411)
        val declared = headers["content-length"] ?: throw HttpProblem(411)
        if (declared.isEmpty() || declared.any { it !in '0'..'9' }) throw HttpProblem(400)
        val length = declared.toLongOrNull() ?: throw HttpProblem(413)
        if (length > maxBytes) throw HttpProblem(413)
        val body = ByteArray(length.toInt())
        var filled = 0
        while (filled < body.size) {
            val count = input.read(body, filled, body.size - filled)
            if (count < 0) throw HttpProblem(400)
            filled += count
            checkDeadline(deadlineNanos)
        }
        return String(body, Charsets.UTF_8)
    }

    private fun checkDeadline(deadlineNanos: Long) {
        if (System.nanoTime() - deadlineNanos > 0) throw HttpProblem(408)
    }

    private val SINGLE_HEADERS = setOf("host", "origin", "content-length")
}

/** Telefonun ulaşabileceği yerel adres. */
object SetupAddress {
    class Candidate(val interfaceName: String, val address: InetAddress)

    // Mobil veri, VPN ve sanal ağların yerel görünen adresine telefon ulaşamaz
    private val unreachable = listOf("rmnet", "ccmni", "pdp", "ppp", "tun", "tap", "wg", "ipsec", "dummy", "docker", "veth", "p2p")

    fun pick(candidates: List<Candidate>): InetAddress? = candidates
        .filter { it.address is Inet4Address && it.address.isSiteLocalAddress }
        .filter { candidate -> unreachable.none { candidate.interfaceName.lowercase().startsWith(it) } }
        .minByOrNull {
            when {
                it.interfaceName.startsWith("wlan") -> 0
                it.interfaceName.startsWith("eth") -> 1
                else -> 2
            }
        }?.address

    /** Ağ yoksa null. Ağ kartlarını sorduğu için ana iş parçacığında çağrılmaz. */
    fun find(): InetAddress? = try {
        pick(
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
                .flatMap { network -> network.inetAddresses.toList().map { Candidate(network.name.orEmpty(), it) } }
        )
    } catch (_: IOException) { // sessiz: ağ kartları okunamadıysa ağ yok sayılır, çağıran yeniden dener
        null
    }
}

/**
 * Telefonun tarayıcısına kurulum sayfasını veren küçük sunucu; yalnız kurulum ekranı açıkken yaşar.
 * Yalnız yerel adresi dinler ve yolun başındaki [code] bilinmeden hiçbir şey vermez.
 */
class LocalSetupServer(
    private val address: InetAddress,
    private val onAction: suspend (SetupAction) -> SetupReply,
    /** null ise sayfada yedek indirme bölümü görünmez. */
    private val exportBackup: (suspend () -> String?)?,
    private val code: String = newCode()
) {
    private val lock = Any()
    private var serverSocket: ServerSocket? = null
    private var isStopped = false
    private val readingSockets = HashSet<Socket>()
    private val slots = Semaphore(MAX_CONNECTIONS)

    @Volatile
    private var authority = ""

    /** Tarayıcıya yazılacak adres ("http://" olmadan). */
    val displayAddress: String get() = "$authority/$code"
    val url: String get() = "http://$displayAddress"

    /** Boş bir kapı açıp dinlemeye başlar; arada durdurulduysa false döner. */
    @Throws(IOException::class)
    fun open(scope: CoroutineScope): Boolean {
        val socket = ServerSocket()
        try {
            socket.bind(InetSocketAddress(address, 0), MAX_CONNECTIONS)
        } catch (e: IOException) {
            socket.close()
            throw e
        }
        synchronized(lock) {
            if (isStopped) {
                socket.close()
                return false
            }
            serverSocket = socket
            authority = "${address.hostAddress}:${socket.localPort}"
        }
        scope.launch(Dispatchers.IO) { acceptLoop(scope, socket) }
        return true
    }

    /** Yeni bağlantı almaz; tamamı gelmiş isteğin cevabı ise telefona ulaşsın diye kesilmez. */
    fun stop() {
        val toClose = synchronized(lock) {
            isStopped = true
            readingSockets.toList().also { readingSockets.clear() }
        }
        serverSocket?.closeQuietly()
        toClose.forEach { it.closeQuietly() }
    }

    private suspend fun acceptLoop(scope: CoroutineScope, server: ServerSocket) {
        while (!server.isClosed) {
            val socket = try {
                server.accept()
            } catch (_: IOException) { // sessiz: kapatılınca döngü biter, geçici hatada yeniden dinlenir
                delay(200)
                continue
            }
            if (!slots.tryAcquire()) {
                socket.closeQuietly()
                continue
            }
            // İş başlamadan iptal edilse de bağlantı ve yeri geri verilir
            scope.launch(Dispatchers.IO) { serve(socket) }.invokeOnCompletion {
                synchronized(lock) { readingSockets.remove(socket) }
                socket.closeQuietly()
                slots.release()
            }
        }
    }

    private suspend fun serve(socket: Socket) {
        try {
            synchronized(lock) {
                if (isStopped) return
                readingSockets.add(socket)
            }
            socket.soTimeout = READ_TIMEOUT_MS
            val input = BufferedInputStream(socket.getInputStream())
            var isFullyRead = false
            val response = try {
                respond(input) {
                    isFullyRead = true
                    synchronized(lock) { readingSockets.remove(socket) }
                }
            } catch (e: HttpProblem) {
                Response(e.status, "text/plain", "")
            }
            socket.getOutputStream().apply {
                write(response.toBytes())
                flush()
            }
            if (!isFullyRead) drain(socket, input)
        } catch (_: IOException) { // sessiz: telefon bağlantıyı kapattı ya da süre doldu
        }
    }

    /** Okunmamış veri varken kapanan bağlantı, cevabı telefona ulaşmadan düşürür. */
    private fun drain(socket: Socket, input: InputStream) {
        socket.shutdownOutput()
        socket.soTimeout = 300
        val buffer = ByteArray(8 * 1024)
        var left = 32
        while (left-- > 0 && input.read(buffer) >= 0) Unit
    }

    private suspend fun respond(input: InputStream, onFullyRead: () -> Unit): Response {
        val head = HttpReader.readHead(input, deadline(HEAD_DEADLINE_MS))
        // Başka bir alan adını bu adrese yönlendiren site buradan geçemez
        if (head.headers["host"] != authority) throw HttpProblem(404)
        val segments = head.path.trim('/').split('/')
        if (!isCode(segments.first())) throw HttpProblem(404)
        val route = segments.drop(1).joinToString("/")

        if (head.method == "GET") {
            onFullyRead()
            return when (route) {
                "" -> Response(200, HTML, SetupPage.html(canExport = exportBackup != null))
                "yedek" -> backupResponse()
                else -> throw HttpProblem(404)
            }
        }
        if (head.method != "POST") throw HttpProblem(405)
        if (route != "hesap" && route != "liste" && route != "yedek") throw HttpProblem(404)
        // Tarayıcı POST'ta kaynağı her zaman yazar; başka sitenin sayfası buraya bilgi gönderemez
        if (head.headers["origin"] != "http://$authority") throw HttpProblem(403)

        val limit = if (route == "yedek") MAX_BACKUP_BYTES else MAX_FORM_BYTES
        val body = HttpReader.readBody(input, head.headers, limit, deadline(BODY_DEADLINE_MS))
        onFullyRead()
        val reply = when (route) {
            "yedek" -> restore(body)
            else -> addPlaylist(route, body)
        }
        val json = JsonObject().apply {
            addProperty("ok", reply.isOk)
            addProperty("message", reply.message)
        }
        return Response(200, "application/json", json.toString())
    }

    private suspend fun restore(body: String): SetupReply {
        val text = body.removePrefix("\uFEFF")
        return if (text.isBlank()) SetupReply(false, "Seçtiğin dosya boş.") else onAction(SetupAction.Restore(text))
    }

    private suspend fun addPlaylist(route: String, body: String): SetupReply {
        val fields = try {
            JsonParser.parseString(body) as? JsonObject
        } catch (_: RuntimeException) { // sessiz: bozuk JSON aşağıda geçersiz istek sayılır
            null
        } ?: throw HttpProblem(400)

        fun field(name: String): String =
            fields.get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().trim()

        if (route == "liste") {
            val url = field("url")
            if (url.isEmpty()) return SetupReply(false, "Liste adresini yaz.")
            return onAction(SetupAction.M3u(field("name"), url, field("epg")))
        }
        val username = field("username")
        val password = field("password")
        if (username.isEmpty() || password.isEmpty()) return SetupReply(false, "Kullanıcı adını ve şifreyi yaz.")
        return onAction(SetupAction.Account(field("name"), chosenServer(field("server"), field("connection")), username, password))
    }

    private suspend fun backupResponse(): Response {
        val export = exportBackup ?: throw HttpProblem(404)
        val text = try {
            export()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { // sessiz: nedeni denetleyici günlüğe yazar
            null
        } ?: return Response(500, HTML, SetupPage.message("Yedek hazırlanamadı. Geri dönüp yeniden dene."))
        return Response(200, "application/json", text, "Content-Disposition: attachment; filename=\"jaw-iptv-yedek.json\"")
    }

    // Telefon klavyesi ilk harfi büyütebilir; süre farkından harf tahmin edilemesin diye sabit süreli karşılaştırma
    private fun isCode(segment: String): Boolean =
        MessageDigest.isEqual(segment.lowercase().toByteArray(), code.toByteArray())

    private fun deadline(durationMs: Long): Long = System.nanoTime() + durationMs * 1_000_000

    private class Response(val status: Int, val type: String, val body: String, val extraHeader: String? = null) {
        fun toBytes(): ByteArray {
            val content = body.toByteArray(Charsets.UTF_8)
            val head = buildString {
                append("HTTP/1.1 $status ${if (status == 200) "OK" else "Error"}\r\n")
                append("Content-Type: $type; charset=utf-8\r\n")
                append("Content-Length: ${content.size}\r\n")
                append("Connection: close\r\n")
                append("Cache-Control: no-store\r\n")
                append("X-Content-Type-Options: nosniff\r\n")
                append("X-Frame-Options: DENY\r\n")
                // "no-referrer" bazı tarayıcılarda kaynağı da silip kendi sayfamızı reddettirir
                append("Referrer-Policy: same-origin\r\n")
                append("Content-Security-Policy: $CONTENT_POLICY\r\n")
                extraHeader?.let { append(it).append("\r\n") }
                append("\r\n")
            }
            return head.toByteArray(Charsets.ISO_8859_1) + content
        }
    }

    companion object {
        const val MAX_FORM_BYTES = 16 * 1024
        const val MAX_BACKUP_BYTES = 8 * 1024 * 1024
        const val MAX_CONNECTIONS = 8
        private const val READ_TIMEOUT_MS = 10_000
        private const val HEAD_DEADLINE_MS = 15_000L
        private const val BODY_DEADLINE_MS = 60_000L
        private const val HTML = "text/html"
        private const val CONTENT_POLICY = "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; " +
            "connect-src 'self'; form-action 'none'; base-uri 'none'; frame-ancestors 'none'"

        // Elle yazarken karışan harf ve rakamlar (0-o, 1-l-i) yok
        private const val CODE_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"

        // 31 işaretten 26 tane: 128 bitin biraz üstü
        const val CODE_LENGTH = 26

        /** Telefonda seçilen bağlantı türü adrese uygulanır; boş adres JAW sunucusudur. Seçim gelmezse adres aynen kalır. */
        internal fun chosenServer(server: String, connection: String): String = when {
            connection != "secure" && connection != "normal" -> server
            server.isEmpty() -> AppConfig.jawServerUrl(secure = connection == "secure")
            else -> UrlParts.withSecurity(server, secure = connection == "secure")
        }

        fun newCode(random: SecureRandom = SecureRandom()): String =
            String(CharArray(CODE_LENGTH) { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] })
    }
}

private fun ServerSocket.closeQuietly() {
    try {
        close()
    } catch (_: IOException) { // sessiz: zaten kapanıyor
    }
}

private fun Socket.closeQuietly() {
    try {
        close()
    } catch (_: IOException) { // sessiz: zaten kapanıyor
    }
}
