package com.tivimax.player.data.epg

/** Rehber indirme ve onaylama kararları (saf; birim testli). */
internal object EpgSyncPolicy {
    /** Başarısız denemeden sonra büyük dosya bu süre geçmeden yeniden indirilmez. */
    const val RETRY_AFTER_FAILURE_MS = 3L * 3600_000L

    fun shouldDownload(
        lastSuccessMs: Long,
        lastFailureMs: Long,
        hasPrograms: Boolean,
        ignoreFailure: Boolean,
        nowMs: Long
    ): Boolean {
        if (lastSuccessMs > 0L && nowMs - lastSuccessMs < EpgRepository.SYNC_INTERVAL_MS && hasPrograms) return false
        // Cihaz saati geri alınmışsa kayıt gelecekte görünür; bekleme kilitlenmesin
        val waiting = lastFailureMs > 0L && nowMs - lastFailureMs in 0 until RETRY_AFTER_FAILURE_MS
        return ignoreFailure || !waiting
    }

    /** Yarıda bozulan rehber kullanılsın mı? Eski rehber boşsa ya da okunan kısım onun en az yarısıysa evet. */
    fun acceptPartial(readCount: Int, previousCount: Int): Boolean =
        readCount > 0 && (previousCount == 0 || readCount * 2L >= previousCount)
}
