package com.tivimax.player.data.network

import java.net.URLEncoder

/** Kullanıcı adı/şifre gibi değerleri adrese güvenle yerleştirir. Harf, rakam, `_`, `-`, `.` aynen kalır. */
object UrlParts {
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")

    /** Kullanıcının yazdığı adres: baştaki "http://" yoksa eklenir; boş değer boş kalır. */
    fun withScheme(v: String): String {
        val t = v.trim()
        return if (t.isEmpty() || SCHEME.containsMatchIn(t)) t else "http://$t"
    }

    /** Adresin başında yazan bağlantı türü: "https" güvenli (true), "http" normal (false); yazmıyorsa null. */
    fun secureChoiceIn(v: String): Boolean? {
        val t = v.trim()
        return when {
            t.startsWith("https://", ignoreCase = true) -> true
            t.startsWith("http://", ignoreCase = true) -> false
            else -> null
        }
    }

    /** Adresi seçilen bağlantı türüne çevirir; boş değer ve http dışındaki adresler aynen kalır. */
    fun withSecurity(v: String, secure: Boolean): String {
        val t = v.trim()
        // Türü zaten uyan adres harfi harfine kalır; kayıtlı adres boşuna değişmiş sayılmasın
        if (t.isEmpty() || secureChoiceIn(t) == secure || (SCHEME.containsMatchIn(t) && secureChoiceIn(t) == null)) return t
        return (if (secure) "https://" else "http://") + withoutHttpScheme(t)
    }

    /** Baştaki "http://" ya da "https://" olmadan. */
    fun withoutHttpScheme(v: String): String =
        if (secureChoiceIn(v) == null) v.trim() else v.trim().substringAfter("://")

    /** Sorgu parametresi değeri (`?username=…`). */
    fun query(v: String): String = URLEncoder.encode(v, "UTF-8")

    /** Yol parçası (`/live/…/…`): yalnız adresi bozan karakterler kodlanır, çalışan hesapların adresi değişmez. */
    fun path(v: String): String = v
        .replace("%", "%25") // önce: sonraki kodların yüzdesi ikinci kez kodlanmasın
        .replace("#", "%23")
        .replace("?", "%3F")
        .replace(" ", "%20")
        .replace("/", "%2F")
}
