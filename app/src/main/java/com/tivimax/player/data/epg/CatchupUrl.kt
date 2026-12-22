package com.tivimax.player.data.epg

import com.tivimax.player.data.network.UrlParts
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * G-061: Geri izleme (arşivden geçmiş program) adresi ve uygunluk kuralı. Saf yardımcı; Android'e bağımlı değil.
 *
 * Xtream biçimi: `{sunucu}/timeshift/{kullanıcı}/{şifre}/{süreDakika}/{YYYY-MM-DD:HH-MM}/{streamId}.ts`
 * Başlangıç saati sunucunun saat diliminde yazılır; dilim bilinmiyorsa cihazın dilimi kullanılır.
 */
object CatchupUrl {
    /** Programın süresine eklenen pay (dakika): yayın birkaç dakika kaymışsa son kısım kesilmesin. */
    const val PADDING_MINUTES = 5

    private const val DAY_MS = 24L * 3600_000L

    fun build(
        server: String,
        user: String,
        pass: String,
        streamId: Int,
        startMs: Long,
        endMs: Long,
        serverZone: String?,
        extension: String = "ts"
    ): String {
        val base = server.trimEnd('/')
        val minutes = durationMinutes(startMs, endMs)
        val start = SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US).apply {
            timeZone = resolveZone(serverZone)
        }.format(java.util.Date(startMs))
        return "$base/timeshift/${UrlParts.path(user)}/${UrlParts.path(pass)}/$minutes/$start/$streamId.$extension"
    }

    /** Programın süresi (dakika, yukarı yuvarlanır) + [PADDING_MINUTES]. */
    fun durationMinutes(startMs: Long, endMs: Long): Int {
        val lengthMs = (endMs - startMs).coerceAtLeast(0L)
        val minutes = (lengthMs + 59_999L) / 60_000L
        return minutes.toInt() + PADDING_MINUTES
    }

    /** Sunucunun bildirdiği dilim (ör. "Europe/Istanbul"); boş ya da tanınmayan bir değerse cihazın dilimi. */
    fun resolveZone(serverZone: String?): TimeZone {
        val id = serverZone?.trim().orEmpty()
        if (id.isEmpty()) return TimeZone.getDefault()
        val zone = TimeZone.getTimeZone(id)
        // TimeZone.getTimeZone tanımadığı adda sessizce "GMT" döner; bu durumda cihaz dilimine düş.
        if (zone.id == "GMT" && !id.equals("GMT", ignoreCase = true)) return TimeZone.getDefault()
        return zone
    }

    /**
     * Program arşivden izlenebilir mi: kanalın arşivi açık, program bitmiş ve arşiv penceresinin (gün) içinde başlamış.
     */
    fun isAvailable(
        tvArchive: Int,
        tvArchiveDurationDays: Int,
        startMs: Long,
        endMs: Long,
        nowMs: Long
    ): Boolean {
        if (tvArchive != 1 || tvArchiveDurationDays <= 0) return false
        if (startMs <= 0L || endMs <= startMs) return false
        if (endMs >= nowMs) return false
        return startMs >= nowMs - tvArchiveDurationDays * DAY_MS
    }
}
