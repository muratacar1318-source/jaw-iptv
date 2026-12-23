package com.tivimax.player.player

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Yayının saniyedeki kare sayısını oynatıcının kare sayacından ölçer. Canlı yayınların çoğu kare hızını
 * bildirmez; bildirilmeyince ekranda hiç görünmüyordu.
 */
class FrameRateMeter {
    private var lastFrames = -1
    private var lastTimeMs = 0L

    /** Son güvenilir ölçüm; 0 ise henüz bilinmiyor. */
    var fps: Int = 0
        private set

    fun reset() {
        lastFrames = -1
        fps = 0
    }

    /**
     * [frames] oynatıcının bu yayında işlediği toplam karedir. [isPlaying] false iken ya da ölçüme uzun ara
     * verilince eski değer korunur; duraklama düşük kare hızı gibi görünmez.
     */
    fun sample(frames: Int, timeMs: Long, isPlaying: Boolean): Int {
        val elapsedMs = timeMs - lastTimeMs
        if (lastFrames >= 0 && isPlaying && frames >= lastFrames && elapsedMs < MIN_WINDOW_MS) return fps
        if (lastFrames >= 0 && isPlaying && frames >= lastFrames && elapsedMs <= MAX_WINDOW_MS) {
            val measured = (frames - lastFrames) * 1000f / elapsedMs
            if (measured >= MIN_FPS) fps = snap(measured)
        }
        lastFrames = if (isPlaying) frames else -1
        lastTimeMs = timeMs
        return fps
    }

    companion object {
        private const val MIN_WINDOW_MS = 900L
        private const val MAX_WINDOW_MS = 3_000L
        private const val MIN_FPS = 10f
        private val COMMON = intArrayOf(24, 25, 30, 50, 60)

        /** Bir saniyelik ölçüm bir iki kare oynar; yaygın bir hıza yakınsa o yazılır. */
        fun snap(measured: Float): Int {
            val nearest = COMMON.minBy { abs(it - measured) }
            return if (abs(nearest - measured) <= nearest * 0.08f) nearest else measured.roundToInt()
        }
    }
}
