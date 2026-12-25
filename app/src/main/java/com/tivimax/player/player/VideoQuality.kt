package com.tivimax.player.player

/** Görüntü kalitesi sınırı. Yayın sınırın üstündeyse sınıra uyan en iyisi, uyan yoksa en düşüğü oynatılır. */
enum class VideoQuality(val maxHeight: Int, val label: String, val description: String) {
    AUTO(0, "Otomatik (önerilen)", "Bağlantına göre kendisi seçer"),
    UP_TO_1080(1080, "En çok 1080p", "4K yayında takılma olursa dene"),
    UP_TO_720(720, "En çok 720p", "Yavaş bağlantıda daha az takılır"),
    UP_TO_480(480, "En çok 480p", "En az internet harcayan seçenek");

    /** Ayar satırında görünen kısa ad. */
    val shortLabel: String get() = if (this == AUTO) "Otomatik" else label

    companion object {
        fun fromHeight(height: Int): VideoQuality = entries.firstOrNull { it.maxHeight == height } ?: AUTO

        /** [heights]: açık yayındaki görüntülerin yükseklikleri; henüz bilinmiyorsa boştur. */
        fun hasSingleQuality(heights: List<Int>): Boolean = heights.filter { it > 0 }.distinct().size == 1
    }
}
