package com.tivimax.player.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.LocalLightMode

private enum class ImageLoadStatus { LOADING, SUCCESS, ERROR }

@Composable
fun AsyncShimmerImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholderIcon: ImageVector = Icons.Default.Image,
    crossfade: Boolean = false,
    maxDecodeWidthPx: Int? = null,
    maxDecodeHeightPx: Int? = null,
    alignment: Alignment = Alignment.Center,
    /** Kanal logosu yoksa ya da açılmazsa simge yerine baş harfleri yazılacak ad. */
    placeholderName: String? = contentDescription.takeIf { placeholderIcon == Icons.Default.Tv }
) {
    val context = LocalContext.current
    val initials = remember(placeholderName) { placeholderName?.let(ChannelInitials::of) }
    val isLightMode = LocalLightMode.current

    val imageRequest = remember(model, contentScale, placeholderIcon, crossfade, maxDecodeWidthPx, maxDecodeHeightPx, isLightMode) {
        when {
            model == null || (model is String && model.isBlank()) -> null
            model is ImageRequest -> model
            else -> {
                val isLogo = placeholderIcon == Icons.Default.Tv || contentScale == ContentScale.Fit
                ImageRequest.Builder(context)
                    .data(model)
                    .apply {
                        when {
                            maxDecodeWidthPx != null && maxDecodeHeightPx != null ->
                                size(maxDecodeWidthPx, maxDecodeHeightPx)
                            isLogo ->
                                size(144, 144)
                        }
                    }
                    .allowHardware(true)
                    .allowRgb565(isLightMode) // Hafif kipte afişler yarı bellek kullanır
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .crossfade(crossfade)
                    .build()
            }
        }
    }

    if (imageRequest == null) {
        Box(
            modifier = modifier
                .background(JawColors.Surface),
            contentAlignment = Alignment.Center
        ) {
            ImagePlaceholder(placeholderIcon, initials)
        }
        return
    }

    var loadStatus by remember(imageRequest) { mutableStateOf(ImageLoadStatus.LOADING) }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        if (loadStatus == ImageLoadStatus.LOADING) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(JawColors.Surface)
            )
        }

        if (loadStatus == ImageLoadStatus.ERROR) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(JawColors.Surface),
                contentAlignment = Alignment.Center
            ) {
                ImagePlaceholder(placeholderIcon, initials)
            }
        }

        AsyncImage(
            model = imageRequest,
            contentDescription = contentDescription,
            contentScale = contentScale,
            alignment = alignment,
            onLoading = { loadStatus = ImageLoadStatus.LOADING },
            onSuccess = { loadStatus = ImageLoadStatus.SUCCESS },
            onError = { loadStatus = ImageLoadStatus.ERROR },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun BoxScope.ImagePlaceholder(icon: ImageVector, initials: String?) {
    if (initials == null) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = JawColors.TextMuted.copy(alpha = 0.45f),
            modifier = Modifier.size(24.dp)
        )
    } else {
        Spacer(modifier = Modifier.matchParentSize().fittedText(initials, JawColors.TextSecondary))
    }
}

/** Logo kutuları 30 ile 180 dp arasında değişir: yazı kutuya göre büyür, sığmayan ad daralır. */
private fun Modifier.fittedText(text: String, textColor: Color): Modifier = drawWithCache {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
        color = textColor.toArgb()
        textSize = size.height * 0.46f
    }
    val textWidth = paint.measureText(text)
    val maxWidth = size.width * 0.86f
    if (textWidth > maxWidth) paint.textSize *= maxWidth / textWidth
    val baseline = size.height / 2f - (paint.ascent() + paint.descent()) / 2f
    onDrawBehind {
        drawIntoCanvas { it.nativeCanvas.drawText(text, size.width / 2f, baseline, paint) }
    }
}
