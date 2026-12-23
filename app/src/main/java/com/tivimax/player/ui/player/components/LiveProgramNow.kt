package com.tivimax.player.ui.player.components

import com.tivimax.player.data.model.EpgProgram

/** Program listesinden "şimdi" ve "sonraki"yi sıraya göre değil saate göre seçer. */
object LiveProgramNow {

    /** Şu an yayındaki program ve ardından gelenler. Saati bilinmeyen listede sıra korunur. */
    fun split(list: List<EpgProgram>, nowSec: Long): Pair<EpgProgram?, List<EpgProgram>> {
        val remaining = list.dropWhile { it.stopTimestamp in 1L..nowSec }
        val first = remaining.firstOrNull() ?: return null to emptyList()
        // Arada yayın boşluğu varsa ilk program henüz başlamamıştır: şimdiki yok, hepsi sonraki
        return if (first.startTimestamp > nowSec) null to remaining else first to remaining.drop(1)
    }

    /** Bitmiş programda 5 dakikada bir değişen yeniden yükleme anahtarı; sürüyorsa ya da saati bilinmiyorsa 0. */
    fun reloadKey(epg: EpgProgram?, nowSec: Long): Long =
        if (epg != null && epg.stopTimestamp in 1L until nowSec) nowSec / 300L else 0L
}
