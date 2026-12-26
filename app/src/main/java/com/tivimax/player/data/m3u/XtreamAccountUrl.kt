package com.tivimax.player.data.m3u

import com.tivimax.player.data.network.UrlParts
import java.util.Locale
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** `…/get.php?username=…&password=…` biçimindeki M3U adresinin gösterdiği tam hesap. */
internal data class XtreamAccountUrl(val serverUrl: String, val username: String, val password: String) {
    companion object {
        private val ACCOUNT_PAGES = setOf("get.php", "player_api.php", "panel_api.php", "xmltv.php")

        /** Adres bir hesabın liste adresiyse hesabı, değilse null döner. */
        fun parse(m3uUrl: String): XtreamAccountUrl? {
            val url = UrlParts.withScheme(m3uUrl).toHttpUrlOrNull() ?: return null
            if (!url.pathSegments.last().equals("get.php", ignoreCase = true)) return null
            val username = url.queryParameter("username")?.trim().orEmpty()
            val password = url.queryParameter("password")?.trim().orEmpty()
            if (username.isEmpty() || password.isEmpty()) return null
            return XtreamAccountUrl(serverOf(url), username, password)
        }

        /**
         * Sunucu kutusuna yazılan adres. Sağlayıcının verdiği tam bağlantı (`…/get.php?username=…`) yapıştırılmışsa
         * yalnız sunucu kısmı alınır; başka adres olduğu gibi kalır.
         */
        fun serverUrlFrom(input: String): String {
            val address = UrlParts.withScheme(input)
            val url = address.toHttpUrlOrNull()
            return if (url != null && url.pathSegments.last().lowercase(Locale.ROOT) in ACCOUNT_PAGES) serverOf(url)
            else address.trimEnd('/')
        }

        /** Kullanıcının girdiği rehber adresi boş ya da aynı hesabın kendi rehberi mi? Başka adres hesapta kullanılamaz. */
        fun isOwnGuide(epgUrl: String, account: XtreamAccountUrl): Boolean {
            if (epgUrl.isBlank()) return true
            val url = UrlParts.withScheme(epgUrl).toHttpUrlOrNull() ?: return false
            return url.pathSegments.last().equals("xmltv.php", ignoreCase = true) && serverOf(url) == account.serverUrl
        }

        private fun serverOf(url: HttpUrl): String =
            url.resolve("./")!!.newBuilder().username("").password("").build().toString().trimEnd('/')
    }
}
