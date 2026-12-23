package com.tivimax.player.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Ekran/sekme girişi süresi: kısa tutulur, gezinmeyi yavaşlatmaz, ani "zıplama" hissini giderir. */
const val JAW_ENTER_DURATION_MS = 160

/**
 * Yeni açılan ekranı hafif yukarı kayarak ve belirerek gösterir. [key] değişince yeniden oynar.
 * Yalnız çizim katmanında çalışır (yeniden yerleşim/bileşim yok); içerik ilk karede tıklanabilir ve odaklanabilir.
 * Video yüzeyi içeren ekranlarda (canlı TV, oynatıcı) KULLANMA: SurfaceView saydamlığı izlemez.
 */
@Composable
fun JawEnterTransition(
    key: Any?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    // Hafif kipte ayrı çizim katmanı da açılmaz
    if (LocalLightMode.current) {
        Box(modifier = modifier.fillMaxSize()) { content() }
        return
    }
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        progress.animateTo(1f, tween(JAW_ENTER_DURATION_MS, easing = FastOutSlowInEasing))
    }
    val offsetPx = with(LocalDensity.current) { 10.dp.toPx() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = progress.value
                alpha = p
                translationY = (1f - p) * offsetPx
            }
    ) {
        content()
    }
}
