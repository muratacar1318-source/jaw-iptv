package com.tivimax.player.data.preferences

import com.google.gson.annotations.SerializedName

/** Listede son görülen yeni filmler ve diziler. JSON adları sabittir; eksik alan varsayılanıyla okunur. */
data class NewContentRecord(
    @SerializedName("movieIds") val movieIds: List<Int> = emptyList(),
    @SerializedName("seriesIds") val seriesIds: List<Int> = emptyList(),
    /** Ekranda gösterildi mi? Gösterilen kayıt yeniden açılmaz, sıradaki yenilikler onun yerine yazılır. */
    @SerializedName("isSeen") val isSeen: Boolean = true,
    @SerializedName("shownAt") val shownAt: Long = 0L
) {
    val isEmpty: Boolean get() = movieIds.isEmpty() && seriesIds.isEmpty()

    /** Görülmemiş yeniliklere ekler; öncekiler görüldüyse baştan başlar. */
    fun plus(movies: List<Int> = emptyList(), series: List<Int> = emptyList()): NewContentRecord {
        if (movies.isEmpty() && series.isEmpty()) return this
        val base = if (isSeen) copy(movieIds = emptyList(), seriesIds = emptyList()) else this
        return base.copy(
            movieIds = (movies + base.movieIds).distinct().take(MAX_IDS),
            seriesIds = (series + base.seriesIds).distinct().take(MAX_IDS),
            isSeen = false
        )
    }

    companion object {
        const val MAX_IDS = 500

        /** Kart en sık bu aralıkla açılır; arada gelen yenilikler birikir. */
        const val MIN_INTERVAL_MS = 12 * 3_600_000L

        /** Listenin bu payından fazlası bir anda "yeni" ise içerik değil kimlikler ya da paket değişmiştir. */
        private const val MAX_NEW_SHARE = 4

        /**
         * Güncellemeden önce olmayan kayıtlar. İlk kurulumda (önce boşsa) ve listenin büyük kısmı bir anda
         * değiştiğinde boş döner; kullanıcıya binlerce "yeni" içerik gösterilmez.
         */
        fun newIds(before: Set<Int>, after: List<Int>): List<Int> {
            if (before.isEmpty()) return emptyList()
            val added = after.filter { it !in before }
            return if (added.size > after.size / MAX_NEW_SHARE) emptyList() else added
        }

        fun canShow(record: NewContentRecord, nowMs: Long): Boolean =
            !record.isSeen && !record.isEmpty && nowMs - record.shownAt !in 0 until MIN_INTERVAL_MS
    }
}
