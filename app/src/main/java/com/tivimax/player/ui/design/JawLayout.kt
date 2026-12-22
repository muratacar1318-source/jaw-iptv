package com.tivimax.player.ui.design

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import com.tivimax.player.util.DeviceMode
import com.tivimax.player.util.LocalDeviceMode
import com.tivimax.player.util.LocalIsTvDevice

/**
 * Geniş (tablet/TV) düzen mi kurulsun?
 *
 * "Telefon" kipinde yön dikeye kilitlidir; oynatıcıdan çıkarken ekran bir an yatay kalır ve yalnız yöne bakan
 * koşul o arada tablet düzenini kurup hemen atıyordu (sıçrama + boşa çift çizim). Bölünmüş ekranda da pencere
 * genişliği yüksekliği geçince dar pencereye üç sütun sığdırılmaya çalışılıyordu. Telefon kipinde bu yüzden
 * döndürmeyle değişmeyen en küçük genişliğe bakılır; öteki kiplerde davranış eskisiyle aynıdır.
 */
@Composable
fun isWideLayout(): Boolean {
    if (LocalIsTvDevice.current) return true
    val configuration = LocalConfiguration.current
    return if (LocalDeviceMode.current == DeviceMode.PHONE) {
        configuration.smallestScreenWidthDp >= 600
    } else {
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE || configuration.screenWidthDp >= 600
    }
}
