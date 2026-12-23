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
