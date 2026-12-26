package com.tivimax.player.ui.vm

import kotlin.math.roundToInt

/** Bağlantı testi sonucunu kullanıcının anlayacağı cümleye çevirir (saf; birim testle doğrulanır). */
internal object ConnectionTestText {
    /** [mbps]: internet hızı, ölçülemediyse null. [pingMs]: yayın sunucusunun yanıt süresi, ulaşılamadıysa null. */
    fun result(mbps: Double?, pingMs: Long?): String = when {
        mbps == null && pingMs == null -> "Bağlantı kurulamadı. İnternetini kontrol et."
        mbps == null -> "${server(pingMs!!)}. İnternet hızı ölçülemedi."
        pingMs == null -> "${speed(mbps)}\nİnternetin çalışıyor ama yayın sunucusuna ulaşılamadı. Biraz sonra tekrar dene."
        else -> "${speed(mbps)}\n${server(pingMs)}."
    }

    private fun speed(mbps: Double): String {
        val value = if (mbps < 10) String.format(java.util.Locale("tr"), "%.1f", mbps) else mbps.roundToInt().toString()
        return "İnternet hızın $value Mbps: ${advice(mbps)}"
    }

    /** Yaklaşık ihtiyaç: HD 5, Full HD 10, 4K 25 Mbps. */
    private fun advice(mbps: Double): String = when {
        mbps < 3 -> "yayınlar takılabilir."
        mbps < 6 -> "düşük kalite ve HD için yeterli."
        mbps < 12 -> "HD için rahat, Full HD için sınırda."
        mbps < 25 -> "Full HD için rahat."
        else -> "4K için yeterli."
    }

    private fun server(pingMs: Long): String = when {
        pingMs < 150 -> "Yayın sunucusu iyi yanıt veriyor ($pingMs ms)"
        pingMs < 400 -> "Yayın sunucusu orta hızda yanıt veriyor ($pingMs ms)"
        else -> "Yayın sunucusu yavaş yanıt veriyor ($pingMs ms)"
    }
}
