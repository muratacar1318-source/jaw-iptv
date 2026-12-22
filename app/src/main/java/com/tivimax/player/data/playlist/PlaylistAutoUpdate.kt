package com.tivimax.player.data.playlist

import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

/** "Listeyi otomatik güncelle" ayarının seçenekleri ve zaman hesabı. */
object PlaylistAutoUpdate {
    const val OFF = 0
    const val DEFAULT_HOURS = 24

    /** Açılışta ekran ve önizleme otursun diye ilk denetim bu kadar bekler. */
    const val FIRST_CHECK_DELAY_MS = 20_000L
    const val CHECK_INTERVAL_MS = 5 * 60_000L

    /** Sunucuya ulaşılamadığında yeniden denemeden önceki bekleme. */
    const val RETRY_AFTER_FAILURE_MS = 60 * 60_000L

    /** Ayarda gösterilen seçenekler: saat → etiket. */
    val OPTIONS: List<Pair<Int, String>> = listOf(
        OFF to "Kapalı",
        6 to "6 saatte bir",
        12 to "12 saatte bir",
        24 to "Her gün",
        72 to "3 günde bir",
        168 to "Haftada bir"
    )

    /** Tanınmayan (ör. eski sürümden kalan) değer varsayılana döner. */
    fun normalize(hours: Int): Int = if (OPTIONS.any { it.first == hours }) hours else DEFAULT_HOURS

    fun label(hours: Int): String = OPTIONS.first { it.first == normalize(hours) }.second

    /** Listenin "dd.MM.yyyy HH:mm" biçimindeki son güncelleme metni; okunamazsa 0. */
    fun parseSyncTime(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        return try {
            SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).parse(text)?.time ?: 0L
        } catch (_: Exception) {
            0L // sessiz: tarih okunamazsa liste hiç güncellenmemiş sayılır
        }
    }

    /**
     * Güncelleme zamanı geldi mi?
     * Fark mutlak alınır: cihaz saati bir ara ileri kalmışsa kayıt gelecekte görünür ve ayar kilitlenmemelidir.
     */
    fun isDue(lastUpdateMs: Long, hours: Int, nowMs: Long): Boolean {
        val interval = normalize(hours)
        if (interval == OFF) return false
        if (lastUpdateMs <= 0L) return true
        return abs(nowMs - lastUpdateMs) >= interval * 3_600_000L
    }

    /** Güncelleme aralığın iki katından çok gecikti mi? (İzlerken ertelenen güncelleme süresiz beklemesin.) */
    fun isOverdue(lastUpdateMs: Long, hours: Int, nowMs: Long): Boolean {
        val interval = normalize(hours)
        if (interval == OFF) return false
        if (lastUpdateMs <= 0L) return true
        return abs(nowMs - lastUpdateMs) >= 2 * interval * 3_600_000L
    }
}
