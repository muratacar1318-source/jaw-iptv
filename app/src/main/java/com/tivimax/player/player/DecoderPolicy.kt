package com.tivimax.player.player

/** Görüntü çözücüsü seçimi (saf; birim testle doğrulanır). */
internal object DecoderPolicy {
    private const val MAX_SOFTWARE_HEIGHT = 1080

    fun <T> softwareFirst(decoders: List<T>, isSoftware: (T) -> Boolean): List<T> {
        val (software, others) = decoders.partition(isSoftware)
        return if (software.isEmpty()) decoders else software + others
    }

    /** Yazılım çözücüsü 1080p'den büyük ya da boyu bilinmeyen görüntüde yetişemeyebilir; orada donanımda kalınır. */
    fun shouldUseSoftware(hardwareErrors: Int, height: Int): Boolean =
        hardwareErrors >= 2 && height in 1..MAX_SOFTWARE_HEIGHT
}
