package com.tivimax.player.player

import android.text.Layout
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
        val groups = bottomGroups(cues)
        if (groups.isEmpty()) return cues
        val lifted = groups.flatten()
        return cues.filter { cue -> lifted.none { it === cue } } + groups.map(::mergeBottomCues)
    }

    /**
     * Birlikte gösterilecek alt yazılar. Satır numaralılar yatay yerleri farklı olsa da tek gruptur ve satır
     * sırasındadır (CEA-608 her satırı ayrı yazı olarak, kendi girintisiyle gönderir).
     */
    fun bottomGroups(cues: List<Cue>): List<List<Cue>> {
        val candidates = cues.filter { it.bitmap == null && it.verticalType == Cue.TYPE_UNSET }
        val lowestLine = bottomBlockTop(candidates.filter(::isNumbered).map { it.line to rowCount(it) })
        val bottom = candidates.filter {
            isBottomLine(it.line, it.lineType, it.lineAnchor) ||
                (lowestLine != null && isNumbered(it) && it.line < 0f && it.line >= lowestLine)
        }
        val firstNumbered = bottom.firstOrNull(::isNumbered)
        return bottom
            .groupBy { cue -> (if (firstNumbered != null && isNumbered(cue)) firstNumbered else cue).let { it.position to it.positionAnchor } }
            .values
            .map { group -> group.sortedBy { if (isNumbered(it)) it.line else 0f } }
    }

    /**
     * Alttan kesintisiz gelen satır bloğunun en üst satırı; altta satır yoksa null.
     * [lines]: satır numarası ve yazının kaç satır tuttuğu. Blok yarıda kesilirse üstte kalan satır,
     * yukarı alınan yazının üstüne biner.
     */
    fun bottomBlockTop(lines: List<Pair<Float, Int>>): Float? {
        val sorted = lines.filter { it.first < 0f }.sortedByDescending { it.first }
        var top: Float? = null
        var reach = -3f
        for ((line, rows) in sorted) {
            if (line < reach) break
            top = line
            reach = minOf(reach, line - rows)
        }
        return top
    }

    private fun isNumbered(cue: Cue) = cue.line != Cue.DIMEN_UNSET && cue.lineType == Cue.LINE_TYPE_NUMBER

    private fun rowCount(cue: Cue) = 1 + (cue.text?.count { it == '\n' } ?: 0)

    private fun mergeBottomCues(cues: List<Cue>): Cue {
        val first = cues.first()
        val builder = first.buildUpon()
        if (cues.any { it.position != first.position || it.positionAnchor != first.positionAnchor }) {
            // Satırların girintisi farklı: birinin yeri ötekine uymaz, yazı ortalanır
            builder.setPosition(Cue.DIMEN_UNSET)
                .setPositionAnchor(Cue.TYPE_UNSET)
                .setSize(Cue.DIMEN_UNSET)
                .setTextAlignment(Layout.Alignment.ALIGN_CENTER)
        }
        if (cues.size > 1) {
            val text = SpannableStringBuilder()
            cues.forEach { cue ->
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
