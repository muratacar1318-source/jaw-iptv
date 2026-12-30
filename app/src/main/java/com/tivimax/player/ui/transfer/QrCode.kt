package com.tivimax.player.ui.transfer

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlin.math.floor

/** Kenar boşluğu olmadan, her kare bir birim. */
internal fun qrMatrix(text: String): BitMatrix = QRCodeWriter().encode(
    text,
    BarcodeFormat.QR_CODE,
    0,
    0,
    mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
)

/** Kamera koyu temada da okusun diye zemin beyaz, çevresinde 4 karelik boşluk var. */
@Composable
internal fun QrCode(text: String, description: String, modifier: Modifier = Modifier) {
    val matrix = remember(text) { qrMatrix(text) }
    Canvas(modifier = modifier.semantics { contentDescription = description }) {
        drawRect(Color.White)
        val total = matrix.width + 2 * QUIET_ZONE
        // Tam piksel: kareler arasında ince çizgi kalmaz
        val cell = floor(size.minDimension / total).coerceAtLeast(1f)
        val left = floor((size.width - cell * matrix.width) / 2f)
        val top = floor((size.height - cell * matrix.height) / 2f)
        for (y in 0 until matrix.height) {
            var x = 0
            while (x < matrix.width) {
                if (!matrix.get(x, y)) {
                    x++
                    continue
                }
                val start = x
                while (x < matrix.width && matrix.get(x, y)) x++
                drawRect(
                    color = Color.Black,
                    topLeft = Offset(left + start * cell, top + y * cell),
                    size = Size((x - start) * cell, cell)
                )
            }
        }
    }
}

private const val QUIET_ZONE = 4
