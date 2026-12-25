package com.tivimax.player.data.m3u

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Yayın adresi ve o yayının istediği istek başlıkları. Bazı yayınlar yalnız listede yazan `User-Agent` / `Referer`
 * ile açılır (yoksa sunucu 403 döner).
 *
 * Başlıklar adresin sonunda `adres|User-Agent=…&Referer=…` biçiminde taşınır: listelerde de kullanılan yaygın
 * yazımdır, veritabanı şeması değişmez. Oynatmadan önce [parse] ile ayrılır.
 */
data class StreamAddress(val url: String, val headers: Map<String, String> = emptyMap()) {

    /** Veritabanına yazılacak tek metin; başlık yoksa adresin kendisi. */
    fun encode(): String =
        if (headers.isEmpty()) url
        else url + "|" + headers.entries.joinToString("&") { "${it.key}=${encodeValue(it.value)}" }

    companion object {
        /** Küçük harfli yazım -> gönderilecek başlık adı. Listedeki başka anahtarlar yok sayılır. */
        private val HEADER_NAMES = mapOf(
            "user-agent" to "User-Agent",
            "referer" to "Referer",
            "referrer" to "Referer",
            "origin" to "Origin",
            "cookie" to "Cookie"
        )

        /** Adresin sonundaki başlıkları ayırır. Tanınan başlık yoksa adres hiç değişmez. */
        fun parse(address: String): StreamAddress {
            val bar = address.indexOf('|')
            if (bar <= 0) return StreamAddress(address)
            val headers = LinkedHashMap<String, String>()
            var isHeaderList = false
            for (pair in address.substring(bar + 1).split('&')) {
                val name = headerName(pair.substringBefore('=', "")) ?: continue
                isHeaderList = true
                headerValue(decodeValue(pair.substringAfter('=')))?.let { headers[name] = it }
            }
            return if (isHeaderList) StreamAddress(address.substring(0, bar).trimEnd(), headers) else StreamAddress(address)
        }

        fun headerName(raw: String): String? = HEADER_NAMES[raw.trim().lowercase(java.util.Locale.US)]

        /** Başlıkta gönderilebilecek değer; boş ya da ASCII dışı ise null (geçersiz karakter isteği çökertir). */
        fun headerValue(raw: String): String? =
            raw.trim().takeIf { v -> v.isNotEmpty() && v.all { it in ' '..'~' } }

        private fun encodeValue(v: String): String = URLEncoder.encode(v, "UTF-8").replace("+", "%20")

        /** `%20` gibi kodlar çözülür; kodlanmadan yazılmış değerdeki `+` boşluğa dönmez. */
        private fun decodeValue(v: String): String = try {
            URLDecoder.decode(v.replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) {
            v
        }
    }
}
