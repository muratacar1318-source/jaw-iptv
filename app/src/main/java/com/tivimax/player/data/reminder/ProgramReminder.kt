package com.tivimax.player.data.reminder

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken

/**
 * G-064: "Başlayınca haber ver" hatırlatıcısı. Oynatma listesi + profil başına saklanır (UserPreferences, JSON).
 */
// JSON anahtarları sabittir (G-048): v2.4.0 ve öncesinde R8'in kısalttığı adlar (a..e) okurken kabul edilir.
data class ProgramReminder(
    @SerializedName(value = "streamId", alternate = ["a"])
    val streamId: Int,
    @SerializedName(value = "channelName", alternate = ["b"])
    val channelName: String,
    @SerializedName(value = "title", alternate = ["c"])
    val title: String,
    @SerializedName(value = "startMs", alternate = ["d"])
    val startMs: Long,
    @SerializedName(value = "endMs", alternate = ["e"])
    val endMs: Long,
    @SerializedName("playlistId")
    val playlistId: String = ""
) {
    /** Aynı kanalın aynı saatteki programı tek hatırlatıcıdır. */
    val key: String get() = "$streamId:$startMs"

    /** Alarm ve bildirim kimliği (aynı hatırlatıcı her zaman aynı kimliği alır). */
    val requestCode: Int get() = key.hashCode()
}

/** Hatırlatıcı kuralları (saf; birim testli). */
object ReminderRules {
    /** En fazla bu kadar hatırlatıcı. */
    const val MAX_REMINDERS = 100
    /** Bildirim, programın başlangıcından bu kadar önce gelir. */
    const val LEAD_MS = 60_000L
    /** Başlangıcından bu kadar süre geçmiş kayıtlar temizlenir. */
    const val KEEP_AFTER_START_MS = 30L * 60_000L

    private val gson = Gson()
    private val listType = object : TypeToken<List<ProgramReminder>>() {}.type

    /** Program hâlâ hatırlatıcı kurulabilecek kadar ileride mi (başlamamış). */
    fun canRemind(startMs: Long, nowMs: Long): Boolean = startMs > nowMs

    /** Bozuk/eski kayıtları ve başlangıcından 30 dk geçmiş olanları atar; tekrarları siler, başlangıca göre sıralar. */
    fun prune(list: List<ProgramReminder>, nowMs: Long): List<ProgramReminder> =
        list.asSequence()
            .filter { it.streamId > 0 && it.startMs > 0L && it.startMs > nowMs - KEEP_AFTER_START_MS }
            .distinctBy { it.key }
            .sortedBy { it.startMs }
            .take(MAX_REMINDERS)
            .toList()

    /** Hatırlatıcıyı ekler; zaten varsa liste aynen döner. Sınır doluysa null. */
    fun add(list: List<ProgramReminder>, reminder: ProgramReminder, nowMs: Long): List<ProgramReminder>? {
        val current = prune(list, nowMs)
        if (current.any { it.key == reminder.key }) return current
        if (current.size >= MAX_REMINDERS) return null
        return (current + reminder).sortedBy { it.startMs }
    }

    fun remove(list: List<ProgramReminder>, key: String): List<ProgramReminder> = list.filterNot { it.key == key }

    /** Alarmın kurulacağı an: başlangıçtan 1 dk önce (geçmişte kalıyorsa hemen). */
    fun triggerAtMs(reminder: ProgramReminder, nowMs: Long): Long = maxOf(reminder.startMs - LEAD_MS, nowMs)

    /** Alarm kurulmalı mı: program henüz başlamadıysa. */
    fun shouldSchedule(reminder: ProgramReminder, nowMs: Long): Boolean = reminder.startMs > nowMs

    /**
     * Alarm tam saatinde kurulabilir mi. Android 12 öncesinde izin gerekmez; sonrasında sistem izin veriyorsa.
     * İzin yoksa alarm yine kurulur ama sistem birkaç dakika geciktirebilir.
     */
    fun useExactAlarm(sdkInt: Int, canScheduleExact: Boolean): Boolean = sdkInt < 31 || canScheduleExact

    /**
     * Kayıtlardan silinen hatırlatıcılardan alarmı kaldırılacak olanlar. Aynı kanalın aynı saatteki programı
     * başka bir listede ya da profilde hâlâ kayıtlıysa alarm ortaktır, kaldırılmaz.
     */
    fun orphaned(removed: List<ProgramReminder>, remaining: List<ProgramReminder>): List<ProgramReminder> {
        val kept = remaining.mapTo(HashSet()) { it.key }
        return removed.filter { it.key !in kept }.distinctBy { it.key }
    }

    fun toJson(list: List<ProgramReminder>): String = gson.toJson(list)

    /** Bozuk metin → boş liste (sessiz). */
    fun fromJson(json: String?): List<ProgramReminder> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val parsed: List<ProgramReminder?>? = gson.fromJson(json, listType)
            // Gson eksik alanları null bırakabilir; geçersiz kayıtlar atılır
            parsed.orEmpty().filterNotNull().filter { (it.channelName as String?) != null && (it.title as String?) != null }
                // Eski kayıtlarda liste kimliği yok; null kalırsa nesne kullanılırken çöker
                .map {
                    if ((it.playlistId as String?) != null) it
                    else ProgramReminder(it.streamId, it.channelName, it.title, it.startMs, it.endMs)
                }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
