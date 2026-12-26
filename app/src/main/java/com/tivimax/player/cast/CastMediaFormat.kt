package com.tivimax.player.cast

import com.tivimax.player.data.m3u.StreamAddress

/**
 * Yansıtılacak videonun biçimi: uzantıdan içerik türü ve gönderilebilirlik.
 * Varsayılan Chromecast alıcısı yalnız mp4 ve HLS (m3u8) oynatır; mkv/avi/ts gönderilmez.
 */
enum class CastMediaKind(val contentType: String) {
    MP4("video/mp4"),
    HLS("application/x-mpegURL")
}

object CastMediaFormat {
    /** Adresin uzantısını (sorgu ve parça kısmı olmadan, küçük harfle) verir; yoksa boş. */
    fun extensionOf(url: String): String {
        val path = StreamAddress.parse(url).url.substringBefore('#').substringBefore('?')
        val lastSegment = path.substringAfterLast('/')
        if (!lastSegment.contains('.')) return ""
        return lastSegment.substringAfterLast('.').lowercase()
    }

    /** Uzantıdan tür; gönderilemeyen biçimlerde null. */
    fun kindForExtension(extension: String): CastMediaKind? =
        when (extension.trim().removePrefix(".").lowercase()) {
            "mp4", "m4v" -> CastMediaKind.MP4
            "m3u8" -> CastMediaKind.HLS
            else -> null
        }

    fun kindForUrl(url: String): CastMediaKind? = kindForExtension(extensionOf(url))

    /**
     * Canlı yayın adresinden tür. Uzantısı olmayan ya da tanınmayan adres HLS sayılır (canlı yayın çoğunlukla
     * böyle verilir); ham aktarım akışı (.ts) alıcıda oynamadığı için gönderilmez.
     */
    fun kindForLiveUrl(url: String): CastMediaKind? {
        val extension = extensionOf(url)
        if (extension == "ts") return null
        return kindForExtension(extension) ?: CastMediaKind.HLS
    }
}
