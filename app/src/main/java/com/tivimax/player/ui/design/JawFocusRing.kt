package com.tivimax.player.ui.design

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Vurgu renkli (kırık beyaz) dolgulu öğenin odak çerçevesi. Beyaz çerçeve beyaz düğmede görünmediği için renk
 * tersine döner: dıştaki açık kenarın hemen içine koyu halka çizilir. Öğenin boyutu ve yerleşimi değişmez.
 */
fun Modifier.jawInvertedFocusRing(shape: Shape): Modifier = drawWithCache {
    val strokeWidth = 3.dp.toPx()
    val inset = 3.dp.toPx() + strokeWidth / 2f
    val outer = when (val outline = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rounded -> outline.roundRect
        is Outline.Rectangle -> RoundRect(outline.rect, CornerRadius.Zero)
        is Outline.Generic -> RoundRect(outline.path.getBounds(), CornerRadius.Zero)
    }
    val ring = Path().apply { addRoundRect(outer.insetBy(inset)) }
    val color = JawColors.OnAccent
    onDrawWithContent {
        drawContent()
        drawPath(path = ring, color = color, style = Stroke(width = strokeWidth))
    }
}

/** Her kenardan [amount] kadar içeri çekilmiş, köşeleri dıştakiyle eş merkezli dikdörtgen. */
internal fun RoundRect.insetBy(amount: Float): RoundRect {
    val dx = amount.coerceIn(0f, (width / 2f).coerceAtLeast(0f))
    val dy = amount.coerceIn(0f, (height / 2f).coerceAtLeast(0f))
    fun CornerRadius.shrink() = CornerRadius((x - dx).coerceAtLeast(0f), (y - dy).coerceAtLeast(0f))
    return RoundRect(
        left = left + dx,
        top = top + dy,
        right = right - dx,
        bottom = bottom - dy,
        topLeftCornerRadius = topLeftCornerRadius.shrink(),
        topRightCornerRadius = topRightCornerRadius.shrink(),
        bottomRightCornerRadius = bottomRightCornerRadius.shrink(),
        bottomLeftCornerRadius = bottomLeftCornerRadius.shrink()
    )
}
