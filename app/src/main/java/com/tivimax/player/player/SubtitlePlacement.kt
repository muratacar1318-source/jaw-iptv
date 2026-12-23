package com.tivimax.player.player

import android.text.SpannableStringBuilder
import androidx.annotation.OptIn
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi

/** Altyazının boyu ve ekrandaki yeri. Oynatıcı, TV ve ayarlardaki örnek aynı değerleri kullanır. */
@OptIn(UnstableApi::class)
internal object SubtitlePlacement {
    /** Altyazının altında bırakılan boşluk (görünen görüntü yüksekliğinin oranı). */
    const val BOTTOM_GAP = 0.12f

    private const val SIZE_SCALE = 1.2f

    /** Kayıtlı boy seçeneğinin ekrandaki yazı boyu (sp). */
    fun textSp(size: String): Float {
        val base = when (size) {
            "KUCUK" -> 14f
            "ORTA" -> 18f
            "BUYUK" -> 22f
            "COK_BUYUK" -> 26f
            else -> size.toFloatOrNull() ?: 18f
        }
        return base * SIZE_SCALE
    }

    /**
     * Alt boşluk oranı. Yakınlaştırılan görüntünün altı ekrandan taşar; taşan kısım boşluğa eklenir ki
     * altyazı ekranın dışında ya da dibinde kalmasın.
     */
    fun bottomPadding(frameHeight: Int, viewHeight: Int, scale: Float): Float {
        val shown = frameHeight * scale
        if (shown <= 0f || viewHeight <= 0) return BOTTOM_GAP
        val overflow = ((shown - viewHeight) / 2f).coerceAtLeast(0f)
        return (overflow + BOTTOM_GAP * minOf(shown, viewHeight.toFloat())) / shown
    }

    /** Satır sıradan alt yazı mı? Üstteki ya da ortadaki yazıların yeri değiştirilmez. */
    fun isBottomLine(line: Float, lineType: Int, lineAnchor: Int): Boolean = when {
        line == Cue.DIMEN_UNSET -> true
        // Yeri belirtilmemiş WebVTT yazıları en alttan yukarı -1, -2, -3 diye numaralanır
        lineType == Cue.LINE_TYPE_NUMBER -> line < 0f && line >= -3f
        lineAnchor == Cue.ANCHOR_TYPE_END -> line > 1f - BOTTOM_GAP
        else -> line >= 0.75f
    }

    /**
     * Bazı altyazı türleri yazıyı en alt satıra sabitler ve alt boşluk ayarı onlara işlemez.
     * Bu yazıların satır bilgisi kaldırılır; aynı anda görünenler üst üste binmesin diye tek yazıda birleşir.
     */
    fun liftBottomCues(cues: List<Cue>): List<Cue> {
        val (bottom, others) = cues.partition {
            it.bitmap == null && it.verticalType == Cue.TYPE_UNSET && isBottomLine(it.line, it.lineType, it.lineAnchor)
        }
        if (bottom.isEmpty()) return cues
        return others + bottom.groupBy { it.position to it.positionAnchor }.values.map(::mergeBottomCues)
    }

    private fun mergeBottomCues(cues: List<Cue>): Cue {
        val ordered = cues.sortedBy {
            if (it.line != Cue.DIMEN_UNSET && it.lineType == Cue.LINE_TYPE_NUMBER) it.line else 0f
        }
        val builder = ordered.first().buildUpon()
        if (ordered.size > 1) {
            val text = SpannableStringBuilder()
            ordered.forEach { cue ->
                if (text.isNotEmpty()) text.append("\n")
                text.append(cue.text ?: "")
            }
            builder.setText(text)
        }
        return builder
            .setLine(Cue.DIMEN_UNSET, Cue.TYPE_UNSET)
            .setLineAnchor(Cue.TYPE_UNSET)
            .build()
    }
}
