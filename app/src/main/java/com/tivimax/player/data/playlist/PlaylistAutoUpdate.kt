package com.tivimax.player.data.playlist

import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/** "Listeyi otomatik güncelle" ayarının seçenekleri ve zaman hesabı. */
object PlaylistAutoUpdate {
    const val OFF = 0
    const val DEFAULT_HOURS = 24

    /** Uygulamaya girince ya da ekran değişince denetim, ekran otursun diye bu kadar bekler. */
    const val ENTRY_CHECK_DELAY_MS = 4_000L
    const val CHECK_INTERVAL_MS = 5 * 60_000L

    /** Uygulamaya yeniden girildiğinde başarısız denemenin ardından en az bu kadar beklenir. */
    const val RETRY_ON_ENTRY_MS = 5 * 60_000L
    private const val MAX_RETRY_WAIT_MS = 60 * 60_000L

    /** İzlerken ertelenen güncelleme, zamanı geldikten sonra en çok bu kadar bekler. */
    private const val MAX_POSTPONE_HOURS = 24

    /** Ayarda gösterilen seçenekler: saat → etiket. */
    val OPTIONS: List<Pair<Int, String>> = listOf(
        OFF to "Kapalı",
        6 to "6 saatte bir",
        12 to "12 saatte bir",
        24 to "Her gün",
        72 to "3 günde bir",
        168 to "Haftada bir"
    )

    /**
     * Üst üste [failures] başarısız denemeden sonraki bekleme: 5, 10, 20, 40, en çok 60 dakika.
     * İlk bekleme kısadır; TV kutusu uyanınca ağ birkaç saniye geç bağlanabilir.
     */
    fun retryWaitMs(failures: Int): Long =
        (RETRY_ON_ENTRY_MS shl (failures - 1).coerceIn(0, 4)).coerceAtMost(MAX_RETRY_WAIT_MS)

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

    /**
     * Güncelleme bir aralık daha (en çok bir gün) gecikti mi?
     * Gecikmişse izlemeyi beklemez; yoksa uygulamayı hep bir şey izleyerek kullananın listesi hiç yenilenmez.
     */
    fun isOverdue(lastUpdateMs: Long, hours: Int, nowMs: Long): Boolean {
        val interval = normalize(hours)
        if (interval == OFF) return false
        if (lastUpdateMs <= 0L) return true
        return abs(nowMs - lastUpdateMs) >= (interval + min(interval, MAX_POSTPONE_HOURS)) * 3_600_000L
    }
}
