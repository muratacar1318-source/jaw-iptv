package com.tivimax.player.data.m3u

import java.io.BufferedReader

/** G-082: M3U listesindeki tek kayıt (kanal ya da film). */
data class M3uEntry(
    val name: String,
    val url: String,
    val tvgId: String,
    val tvgName: String,
    val tvgLogo: String,
    /** Boş group-title "Diğer" olur. */
    val groupTitle: String,
    val isMovie: Boolean,
    /** Yalnız film için anlamlı: adresin uzantısı (yoksa "mp4"). */
    val containerExtension: String,
    /** Oynatıcıya verilecek adres: kanalın istediği başlıklar sonuna eklenmiştir ([StreamAddress]). */
    val playbackAddress: String = url
)

/** G-082: Ayrıştırma özeti. */
data class M3uParseResult(
    /** İlk dolu satır `#EXTM3U` ile başlıyor mu? false ise hiçbir kayıt bildirilmez. */
    val isValid: Boolean,
    /** Başlıktaki `url-tvg` / `x-tvg-url` değeri (birden çok adres varsa ilki); yoksa null. */
    val epgUrl: String?,
    /** Bildirilen (geçerli) kayıt sayısı. */
    val entryCount: Int,
    /** Atlanan bozuk kayıt sayısı. */
    val skippedCount: Int
)

/**
 * G-082: Saf, akış hâlinde M3U ayrıştırıcı. Dosya satır satır okunur; liste hiçbir zaman belleğe tamamen alınmaz.
 *
 * Desteklenen biçim: `#EXTINF:-1 tvg-id="" tvg-name="" tvg-logo="" group-title="",Ad` ve sonraki dolu satırda adres.
 * Öznitelik değerleri çift/tek tırnaklı ya da tırnaksız olabilir. BOM ve CRLF satır sonları desteklenir.
 * `#EXTVLCOPT:` satırındaki tarayıcı kimliği ve yönlendiren adres kanalla birlikte saklanır.
 * `#EXTGRP:` satırı group-title yoksa grup olarak kullanılır. Bozuk kayıtlar (adresi olmayan EXTINF, EXTINF'siz
 * adres, adı boş kayıt) sessizce atlanır.
 */
object M3uParser {

    const val DEFAULT_GROUP = "Diğer"
    private val MOVIE_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "m4v")
    private val ATTR_REGEX = Regex("""([A-Za-z0-9_\-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,"']+))""")

    /** İlk dolu satırın (BOM atlanarak) `#EXTM3U` ile başlayıp başlamadığını söyler. */
    fun isM3uHeader(line: String): Boolean =
        line.removePrefix("\uFEFF").trimStart().startsWith("#EXTM3U", ignoreCase = true)

    fun parse(reader: BufferedReader, onEntry: (M3uEntry) -> Unit): M3uParseResult =
        parse(reader.lineSequence(), onEntry)

    fun parse(lines: Sequence<String>, onEntry: (M3uEntry) -> Unit): M3uParseResult {
        val stream = Stream(lines.iterator())
        while (true) {
            val entry = stream.next() ?: break
            onEntry(entry)
        }
        return stream.result()
    }

    /**
     * Çekme (pull) tabanlı okuyucu: her `next()` bir sonraki geçerli kaydı döner, bitince null.
     * Askıya alınabilen (suspend) döngülerde kayıt kayıt veritabanına yazmak için kullanılır.
     */
    class Stream(private val lines: Iterator<String>) {
        private var headerChecked = false
        private var valid = false
        private var epgUrl: String? = null
        private var pending: PendingInfo? = null
        private var extGroup: String? = null
        private val extHeaders = LinkedHashMap<String, String>()
        private var count = 0
        private var skipped = 0
        private var finished = false

        fun result(): M3uParseResult =
            M3uParseResult(isValid = valid, epgUrl = epgUrl, entryCount = count, skippedCount = skipped)

        fun next(): M3uEntry? {
            if (finished) return null
            while (lines.hasNext()) {
                val line = lines.next().removePrefix("\uFEFF").trim()
                if (line.isEmpty()) continue

                if (!headerChecked) {
                    headerChecked = true
                    if (!line.startsWith("#EXTM3U", ignoreCase = true)) {
                        finished = true
                        return null
                    }
                    valid = true
                    val attrs = parseAttributes(line.substring("#EXTM3U".length))
                    epgUrl = (attrs["url-tvg"] ?: attrs["x-tvg-url"])
                        ?.split(',')
                        ?.map { it.trim() }
                        ?.firstOrNull { it.isNotEmpty() }
                    continue
                }

                when {
                    line.startsWith("#EXTINF", ignoreCase = true) -> {
                        if (pending != null) skipped++ // önceki EXTINF'in adresi yoktu
                        pending = parseExtInf(line)
                        extGroup = null
                        extHeaders.clear()
                        if (pending == null) skipped++
                    }
                    line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        extGroup = line.substring("#EXTGRP:".length).trim().ifEmpty { null }
                    }
                    line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                        val option = line.substring("#EXTVLCOPT:".length)
                        val key = option.substringBefore('=', "").trim()
                        if (key.startsWith("http-", ignoreCase = true)) {
                            val name = StreamAddress.headerName(key.substring("http-".length))
                            val value = StreamAddress.headerValue(option.substringAfter('='))
                            if (name != null && value != null) extHeaders[name] = value
                        }
                    }
                    line.startsWith("#") -> {
                        // #KODIPROP vb.: desteklenmez, atlanır
                    }
                    else -> {
                        val info = pending
                        val group = extGroup
                        val optionHeaders = extHeaders.toMap()
                        pending = null
                        extGroup = null
                        extHeaders.clear()
                        if (info == null || !looksLikeUrl(line)) {
                            skipped++
                            continue
                        }
                        val name = info.name.ifBlank { info.tvgName }.trim()
                        if (name.isEmpty()) {
                            skipped++
                            continue
                        }
                        val groupTitle = info.groupTitle.ifBlank { group.orEmpty() }.trim().ifEmpty { DEFAULT_GROUP }
                        val address = StreamAddress.parse(line)
                        val movieExt = movieExtension(address.url)
                        count++
                        return M3uEntry(
                            name = name,
                            url = line,
                            tvgId = info.tvgId.trim(),
                            tvgName = info.tvgName.trim(),
                            tvgLogo = info.tvgLogo.trim(),
                            groupTitle = groupTitle,
                            isMovie = movieExt != null,
                            containerExtension = movieExt ?: "mp4",
                            playbackAddress = address.copy(headers = optionHeaders + address.headers).encode()
                        )
                    }
                }
            }
            if (pending != null) {
                skipped++
                pending = null
            }
            finished = true
            return null
        }
    }

    /**
     * Film mi? Adres (sorgu/parça hariç) .mp4/.mkv/.avi/.mov/.m4v ile bitiyorsa ya da yolunda `/movie/` geçiyorsa film sayılır.
     * Film ise uzantıyı (yoksa "mp4"), değilse null döner.
     */
    fun movieExtension(url: String): String? {
        val path = url.substringBefore('?').substringBefore('#')
        val lower = path.lowercase()
        val lastSegment = lower.substringAfterLast('/')
        val ext = if (lastSegment.contains('.')) lastSegment.substringAfterLast('.') else ""
        if (ext in MOVIE_EXTENSIONS) return ext
        if (lower.contains("/movie/")) return ext.ifEmpty { "mp4" }.takeIf { it.length in 2..4 } ?: "mp4"
        return null
    }

    /** Kararlı pozitif kimlik: aynı adres her zaman aynı sayıyı verir (String.hashCode tanımı JVM'de sabittir). */
    fun stableId(url: String): Int {
        val h = url.hashCode() and 0x7FFFFFFF
        return if (h == 0) 1 else h
    }

    /** Kanal kategorisinin kimliği: grup adının kararlı pozitif özeti (metin olarak). */
    fun categoryIdFor(groupTitle: String): String = stableId(groupTitle).toString()

    /** Film kategorisinin kimliği. Aynı adlı kanal grubundan farklıdır: birini gizlemek ötekini etkilemez. */
    fun movieCategoryIdFor(groupTitle: String): String = stableId("film:$groupTitle").toString()

    /** Çakışmada kimliği +1 kaydırarak benzersiz kimlik dağıtır. Aynı sırayla aynı kimlikleri üretir. */
    class IdAllocator {
        private val used = HashSet<Int>()
        fun allocate(url: String): Int {
            var id = stableId(url)
            while (!used.add(id)) {
                id = if (id == Int.MAX_VALUE) 1 else id + 1
            }
            return id
        }
    }

    private class PendingInfo(
        val name: String,
        val tvgId: String,
        val tvgName: String,
        val tvgLogo: String,
        val groupTitle: String
    )

    private fun looksLikeUrl(line: String): Boolean {
        val idx = line.indexOf("://")
        return idx > 0 && idx + 3 < line.length && line.substring(0, idx).all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }
    }

    /** `#EXTINF:-1 a="b" c=d,Ad` → öznitelikler ve ad. Tırnak içindeki virgüller adı bölmez. */
    private fun parseExtInf(line: String): PendingInfo? {
        val colon = line.indexOf(':')
        if (colon < 0) return null
        val body = line.substring(colon + 1)
        var inQuote: Char? = null
        var commaAt = -1
        for (i in body.indices) {
            val c = body[i]
            if (inQuote != null) {
                if (c == inQuote) inQuote = null
            } else if (c == '"' || c == '\'') {
                // Yalnız öznitelik değeri başındaki tırnak (= işaretinden hemen sonra) tırnak sayılır
                val prev = body.substring(0, i).trimEnd().lastOrNull()
                if (prev == '=') inQuote = c
            } else if (c == ',') {
                commaAt = i
                break
            }
        }
        // Kapanmamış tırnak bütün satırı yutar: ad, son tırnaktan sonraki ilk virgülden (o da yoksa son virgülden) sonradır
        if (commaAt < 0) commaAt = body.indexOf(',', body.lastIndexOfAny(charArrayOf('"', '\'')) + 1)
        if (commaAt < 0) commaAt = body.lastIndexOf(',')
        val attrPart = if (commaAt >= 0) body.substring(0, commaAt) else body
        val name = if (commaAt >= 0) body.substring(commaAt + 1).trim() else ""
        val attrs = parseAttributes(attrPart)
        return PendingInfo(
            name = name,
            tvgId = attrs["tvg-id"].orEmpty(),
            tvgName = attrs["tvg-name"].orEmpty(),
            tvgLogo = attrs["tvg-logo"].orEmpty(),
            groupTitle = attrs["group-title"].orEmpty()
        )
    }

    private fun parseAttributes(text: String): Map<String, String> {
        val map = HashMap<String, String>()
        for (m in ATTR_REGEX.findAll(text)) {
            val key = m.groupValues[1].lowercase()
            val value = m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value ?: ""
            if (key !in map) map[key] = value
        }
        return map
    }
}
