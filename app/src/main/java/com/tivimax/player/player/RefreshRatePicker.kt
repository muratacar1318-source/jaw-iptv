package com.tivimax.player.player

import kotlin.math.abs
import kotlin.math.roundToInt

/** Ekranın desteklediği bir görüntü kipi (Android türü içermez; birim testle doğrulanır). */
data class ModeInfo(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

/** Yayının kare hızına uyan ekran kipini seçer; çözünürlüğü asla değiştirmez. */
object RefreshRatePicker {

    /** Geçilecek kipin kimliği; mevcut kip zaten uygunsa ya da uygun kip yoksa null. */
    fun pick(current: ModeInfo, modes: List<ModeInfo>, fps: Float): Int? {
        if (fps.isNaN() || fps <= 0f) return null
        if (isMultiple(current.refreshRate, fps)) return null
        return modes
            .filter { it.width == current.width && it.height == current.height && isMultiple(it.refreshRate, fps) }
            .maxByOrNull { it.refreshRate }
            ?.id
    }

    /** Yenileme hızı kare hızının tam katı mı? (23,976 -> 24/48, 25 -> 25/50, 29,97 -> 30/60) */
    private fun isMultiple(rate: Float, fps: Float): Boolean {
        val k = (rate / fps).roundToInt()
        return k >= 1 && abs(rate - fps * k) <= 0.1f * k
    }
}
