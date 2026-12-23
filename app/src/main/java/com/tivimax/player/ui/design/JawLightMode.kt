package com.tivimax.player.ui.design

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale

/** Hafif kip açık mı: açıksa bulanıklık, giriş geçişi ve yüksek renkli görseller de kullanılmaz. */
val LocalLightMode = staticCompositionLocalOf { false }

/**
 * Bütün Compose animasyonlarının süresi tek yerden yönetilir. Hafif kipte 0 olur: açılıp kapanan paneller,
 * liste kaydırmaları ve sürekli dönen efektler ara kare çizmeden son hâline geçer.
 * Normal kipte cihazın kendi animasyon ayarı geçerlidir.
 */
class JawMotionScale(context: Context) : MotionDurationScale {
    private val systemScale =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

    // Compose değeri izler; ayar değişince uygulamayı yeniden açmak gerekmez
    override var scaleFactor by mutableFloatStateOf(systemScale)
        private set

    fun setLightMode(enabled: Boolean) {
        scaleFactor = if (enabled) 0f else systemScale
    }
}
