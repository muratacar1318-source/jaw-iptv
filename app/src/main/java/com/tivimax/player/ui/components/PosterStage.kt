package com.tivimax.player.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.LocalLightMode

/**
 * Kapağın kendi renklerinden zemin: çok küçük örneklenen kapak büyütülüp yumuşatılır, üstü karartılır.
 * Yazı kapağın değil bu düz zeminin üstüne geldiği için parlak kapakta da okunur.
 */
@Composable
fun PosterAmbience(
    model: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isLightMode = LocalLightMode.current
    val saturate = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.35f) }) }
    Box(modifier = modifier.clipToBounds()) {
        if (!model.isNullOrBlank()) {
            val request = remember(model) {
                ImageRequest.Builder(context)
                    .data(model)
                    .size(18, 27)
                    .precision(Precision.EXACT)
                    .memoryCacheKey("zemin:$model")
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = saturate,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isLightMode) Modifier.blur(40.dp) else Modifier)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(JawColors.Background.copy(alpha = 0.76f))
        )
    }
}

/** Kesilmeden gösterilen 2:3 kapak. */
@Composable
fun UncroppedPoster(
    model: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholderIcon: ImageVector = Icons.Default.Movie
) {
    AsyncShimmerImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        placeholderIcon = placeholderIcon,
        modifier = modifier
            .aspectRatio(2f / 3f)
            .clip(JawShapes.Medium)
            .border(0.5.dp, JawColors.Border, JawShapes.Medium)
    )
}
