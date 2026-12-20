package com.tivimax.player.data.epg

/**
 * Toplu program rehberinin (XMLTV) hangi zaman aralığını tutacağını hesaplar (saf; birim testli).
 *
 * - Arşivi olmayan kanal: şimdiden 6 saat geri.
 * - Arşivi olan kanal (`tvArchive = 1`): arşiv süresi kadar geri (en çok 7 gün; süre 0/bilinmiyorsa 2 gün),
 *   böylece geri izleme "dünkü maçı" da gösterebilir.
 * - İleri: her kanal için 48 saat.
 */
object EpgWindow {
    const val HOUR_MS = 3600_000L
    const val DAY_MS = 24L * HOUR_MS
    /** Arşivi olmayan kanallar için geçmiş pencere. */
    const val DEFAULT_PAST_MS = 6L * HOUR_MS
    /** İleri pencere (tüm kanallar). */
    const val FUTURE_MS = 48L * HOUR_MS
    /** Arşiv süresi bundan uzunsa bu kadar tutulur (veritabanı şişmesin). */
    const val MAX_ARCHIVE_DAYS = 7
    /** Arşiv açık ama süresi 0/bilinmiyorsa. */
    const val UNKNOWN_ARCHIVE_DAYS = 2
    /** Herhangi bir kanal için en geniş geçmiş pencere. */
    const val MAX_PAST_MS = MAX_ARCHIVE_DAYS * DAY_MS

    /** Kanalın rehberde tutulacak arşiv günü; arşivi yoksa 0. */
    fun archiveDays(tvArchive: Int, tvArchiveDurationDays: Int): Int = when {
        tvArchive != 1 -> 0
        tvArchiveDurationDays <= 0 -> UNKNOWN_ARCHIVE_DAYS
        else -> minOf(tvArchiveDurationDays, MAX_ARCHIVE_DAYS)
    }

    /** Kanalın geçmiş penceresi (ms). */
    fun pastWindowMs(tvArchive: Int, tvArchiveDurationDays: Int): Long {
        val days = archiveDays(tvArchive, tvArchiveDurationDays)
        return if (days > 0) maxOf(days * DAY_MS, DEFAULT_PAST_MS) else DEFAULT_PAST_MS
    }

    /**
     * Arşivli kanalların (normalize edilmiş) rehber kimliği → geçmiş pencere. Aynı kimliği paylaşan birden fazla
     * kanal varsa en geniş pencere alınır. Listede olmayan kimlikler için [DEFAULT_PAST_MS] kullanılır.
     */
    fun pastWindowsByChannel(rows: Iterable<ArchiveChannel>): Map<String, Long> {
        val result = HashMap<String, Long>()
        for (row in rows) {
            val id = XmltvParser.normalizeChannelId(row.epgChannelId)
            if (id.isEmpty()) continue
            val window = pastWindowMs(row.tvArchive, row.tvArchiveDuration)
            if (window <= DEFAULT_PAST_MS) continue
            val current = result[id]
            if (current == null || window > current) result[id] = window
        }
        return result
    }

    /** Ayrıştırıcıya verilecek en erken başlangıç: tüm kanallar içinde en geniş geçmiş pencere. */
    fun widestPastMs(pastWindows: Map<String, Long>): Long =
        (pastWindows.values.maxOrNull() ?: DEFAULT_PAST_MS).coerceIn(DEFAULT_PAST_MS, MAX_PAST_MS)

    /** Program, kendi kanalının penceresiyle ([now - pastWindow, now + 48 saat]) çakışıyorsa tutulur. */
    fun keep(startMs: Long, endMs: Long, nowMs: Long, pastWindowMs: Long): Boolean =
        XmltvParser.overlapsWindow(startMs, endMs, nowMs - pastWindowMs, nowMs + FUTURE_MS)

    /** Veritabanındaki kanal satırının arşiv bilgisi (Room sorgu sonucu). */
    data class ArchiveChannel(
        val epgChannelId: String,
        val tvArchive: Int,
        val tvArchiveDuration: Int
    )
}
