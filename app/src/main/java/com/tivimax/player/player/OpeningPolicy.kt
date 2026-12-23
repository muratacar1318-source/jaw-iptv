package com.tivimax.player.player

/** Açılış kararları (saf; birim testle doğrulanır): hangi hatada beklenir, hangisinde sıradaki adrese geçilir. */
internal object OpeningPolicy {
    /** Sağlayıcının "meşgul / bağlantı sınırı" yanıtları: aynı adres beklenerek yeniden denenir. */
    private val BUSY_CODES = setOf(403, 429, 456, 458, 509)
    private val TEMPORARY_CODES = setOf(408, 425)

    /** Beklemekle düzelmeyecek yanıt mı (404, 410, 415 gibi)? */
    fun isPermanentHttpError(code: Int?): Boolean =
        code != null && code in 400..499 && code !in BUSY_CODES && code !in TEMPORARY_CODES

    /** Canlıda beklemeden sıradaki adrese geçilsin mi? Bir kez açılmış yayının adresi doğrudur, orada beklenir. */
    fun shouldSkipToNextAddress(code: Int?, opened: Boolean, hasNext: Boolean): Boolean =
        !opened && hasNext && isPermanentHttpError(code)

    /** Film/dizide öteki uzantılar denensin mi? Sunucuya hiç bağlanılamadıysa hepsi aynı sunucudadır, denenmez. */
    fun shouldTryOtherAddress(isLive: Boolean, isConnectionFailure: Boolean, httpCode: Int?): Boolean =
        isLive || !isConnectionFailure || httpCode != null

    private val MEDIA_EXTENSIONS = setOf(
        "mkv", "mp4", "m4v", "avi", "mov", "ts", "m2ts", "mpg", "mpeg", "flv", "webm", "wmv", "3gp", "mp3", "aac", "m4a"
    )

    /** Adres bir video/ses dosyasını mı gösteriyor? "play.php" gibi betikler sayılmaz. */
    fun hasMediaExtension(url: String): Boolean =
        url.substringBefore('?').substringBefore('#').substringAfterLast('/')
            .substringAfterLast('.', "").lowercase(java.util.Locale.US) in MEDIA_EXTENSIONS

    /** Uzantısından türü anlaşılmayan adres (ör. play.php?id=5) tanınmadıysa bir kez HLS olarak denensin mi? */
    fun shouldRetryAsHls(isUnrecognizedFormat: Boolean, isTypeKnown: Boolean, alreadyTried: Boolean): Boolean =
        isUnrecognizedFormat && !isTypeKnown && !alreadyTried

    /** İkinci ekranın sıradaki adresi: açılmış yayın koptuysa aynı adres, hiç açılmadıysa bir sonraki (sonda başa döner). */
    fun nextSecondaryIndex(current: Int, size: Int, opened: Boolean): Int =
        if (opened || size <= 1) current else (current + 1) % size

    enum class SurfaceStep { SWITCH, WAIT_AGAIN, STOP }

    /** Süre dolduğu hâlde ilk kare yok: görüntü verisi geldiyse yüzey değişir, henüz gelmediyse yeniden beklenir. */
    fun surfaceStep(isReady: Boolean, isBuffering: Boolean, hasVideoFormat: Boolean, hasVideoTrack: Boolean): SurfaceStep = when {
        isReady && (hasVideoFormat || hasVideoTrack) -> SurfaceStep.SWITCH
        isBuffering && hasVideoFormat -> SurfaceStep.SWITCH
        isBuffering -> SurfaceStep.WAIT_AGAIN
        else -> SurfaceStep.STOP
    }
}

/** Canlı yayın hatasız sona erdiğinde (sunucu bağlantıyı kapattı) yapılacaklar. */
internal object LiveEndPolicy {
    private val RETRY_DELAYS_MS = longArrayOf(600L, 1_500L, 3_000L)
    const val MAX_RETRIES = 3

    /** Aynı adrese yeniden bağlanmadan önceki bekleme; haklar bittiyse null (yedek adres, o da yoksa hata). */
    fun retryDelayMs(recoveries: Int): Long? = RETRY_DELAYS_MS.getOrNull(recoveries)
}

/**
 * Canlıda çalışan adres türünü (ts, m3u8, uzantısız) uygulama açık kaldıkça sunucu başına hatırlar; sonraki
 * kanallarda o tür başa alınır. İlk istenen tür de anahtardadır: kullanıcı yayın biçimi ayarını değiştirince
 * eski bilgi yeni seçimi ezmez.
 */
internal class LiveAddressMemory {
    private val workingKind = HashMap<String, String>()

    fun order(urls: List<String>): List<String> {
        val first = urls.firstOrNull() ?: return urls
        val kind = workingKind[key(first)] ?: return urls
        val index = urls.indexOfFirst { host(it) == host(first) && kind(it) == kind }
        if (index <= 0) return urls
        return listOf(urls[index]) + urls.filterIndexed { i, _ -> i != index }
    }

    /** [requestedFirst]: listenin sıralanmadan önceki ilk adresi. */
    fun remember(requestedFirst: String, workedUrl: String) {
        if (requestedFirst.isBlank() || host(requestedFirst) != host(workedUrl)) return
        workingKind[key(requestedFirst)] = kind(workedUrl)
    }

    private fun key(url: String) = host(url) + "|" + kind(url)

    private fun host(url: String) =
        url.substringAfter("://").substringBefore('/').substringAfterLast('@').lowercase(java.util.Locale.US)

    private fun kind(url: String): String {
        val path = url.substringAfter("://").substringBefore('?').substringAfter('/', "")
        val ext = path.substringAfterLast('/').substringAfterLast('.', "").lowercase(java.util.Locale.US)
        return (if (path.startsWith("live/")) "live." else ".") + ext
    }
}
