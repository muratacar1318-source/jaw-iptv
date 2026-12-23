package com.tivimax.player.ui.live

import com.tivimax.player.data.model.LiveStream

/** Liste anahtarı yalnız kanal kimliğidir; yinelenen kimlik listeyi çökertir. */
internal object UniqueChannels {
    /** Elle oluşan listeler (favoriler, gruplar, son izlenenler) bu sayıya ulaşmaz. */
    const val HAND_MADE_LIMIT = 2_000

    /**
     * Büyük listeler yalnız veritabanından gelir ve orada kanal kimliği birincil anahtardır, yani zaten tekildir.
     * Onlar olduğu gibi döner; 20 bin kanal ekrana her girişte ana iş parçacığında taranmaz.
     */
    fun of(channels: List<LiveStream>): List<LiveStream> =
        if (channels.size > HAND_MADE_LIMIT) channels else channels.distinctBy { it.streamId }
}
