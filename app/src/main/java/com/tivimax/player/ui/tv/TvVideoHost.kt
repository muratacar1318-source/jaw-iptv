package com.tivimax.player.ui.tv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.tivimax.player.ui.MainViewModel
import kotlin.math.roundToInt

/** Canlı yayın görüntüsünün o an durduğu yer. */
internal sealed interface TvVideoPlacement {
    data object Hidden : TvVideoPlacement
    data object Full : TvVideoPlacement
    data class Slot(val rect: Rect) : TvVideoPlacement
}

/**
 * Rehberdeki küçük görüntü ile tam ekran aynı görüntü yüzeyini kullanır; yüzey yeniden kurulmaz,
 * yalnız yeri ve boyutu değişir. Böylece büyütüp küçültürken kod çözücü yüzey değiştirmek zorunda kalmaz
 * (bazı TV'lerde yüzey değişimi görüntünün aynı bir saniyeyi tekrar etmesine yol açıyordu).
 */
@Stable
internal class TvVideoHostState {
    var coordinates: LayoutCoordinates? = null
    var isFullScreen by mutableStateOf(false)
    var isGuideCovered by mutableStateOf(false)
    var isPlayerVideoHidden by mutableStateOf(false)
    var guideSlot by mutableStateOf<Rect?>(null)
    var playerSlot by mutableStateOf<Rect?>(null)

    val placement: TvVideoPlacement
        get() = if (isFullScreen) {
            val slot = playerSlot
            when {
                isPlayerVideoHidden -> TvVideoPlacement.Hidden
                slot != null -> TvVideoPlacement.Slot(slot)
                else -> TvVideoPlacement.Full
            }
        } else {
            val slot = guideSlot
            if (isGuideCovered || slot == null) TvVideoPlacement.Hidden else TvVideoPlacement.Slot(slot)
        }

    fun rectOf(child: LayoutCoordinates): Rect? {
        val parent = coordinates ?: return null
        if (!parent.isAttached || !child.isAttached) return null
        return parent.localBoundingBoxOf(child, clipBounds = false)
    }
}

/** Görüntünün oturacağı yeri bildirir. */
internal fun Modifier.tvVideoSlot(host: TvVideoHostState, onRect: (Rect) -> Unit): Modifier =
    onGloballyPositioned { coordinates -> host.rectOf(coordinates)?.let { if (it.width > 0f && it.height > 0f) onRect(it) } }

/** Arka planı görüntünün durduğu yer açık kalacak biçimde boyar. */
internal fun Modifier.tvVideoCutoutBackground(
    color: Color,
    host: TvVideoHostState,
    shape: Shape = RectangleShape
): Modifier = drawBehind {
    when (val placement = host.placement) {
        TvVideoPlacement.Full -> Unit
        TvVideoPlacement.Hidden -> drawRect(color)
        is TvVideoPlacement.Slot -> {
            val path = Path().apply {
                addOutline(shape.createOutline(placement.rect.size, layoutDirection, this@drawBehind))
                translate(placement.rect.topLeft)
            }
            clipPath(path, clipOp = ClipOp.Difference) { drawRect(color) }
        }
    }
}

/** Tek görüntü yüzeyi; [host] nereyi gösteriyorsa oraya oturur. */
@Composable
internal fun TvHostedVideo(viewModel: MainViewModel, host: TvVideoHostState) {
    val placement = host.placement
    if (placement == TvVideoPlacement.Hidden) return
    val density = LocalDensity.current
    val modifier = when (placement) {
        is TvVideoPlacement.Slot -> with(density) {
            Modifier
                .offset { IntOffset(placement.rect.left.roundToInt(), placement.rect.top.roundToInt()) }
                .size(placement.rect.width.toDp(), placement.rect.height.toDp())
        }
        else -> Modifier.fillMaxSize()
    }
    Box(modifier = modifier) {
        TvLiveVideo(viewModel, isCompact = placement is TvVideoPlacement.Slot)
    }
}
