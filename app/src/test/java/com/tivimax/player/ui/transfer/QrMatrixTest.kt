package com.tivimax.player.ui.transfer

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Test

class QrMatrixTest {
    @Test
    fun `karekod okununca ayni adres cikar`() {
        val url = "http://192.168.100.200:54321/abcdefghjkmnpqrstuvwxyz234"
        val matrix = qrMatrix(url)
        val scale = 6
        val quiet = 4
        val side = (matrix.width + 2 * quiet) * scale
        val pixels = IntArray(side * side) { index ->
            val x = index % side / scale - quiet
            val y = index / side / scale - quiet
            val isDark = x in 0 until matrix.width && y in 0 until matrix.height && matrix.get(x, y)
            if (isDark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))
        assertEquals(url, QRCodeReader().decode(bitmap).text)
    }
}
