package com.tivimax.player.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import android.view.ViewConfiguration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.LocalKeySoundMode
import com.tivimax.player.ui.design.jawInvertedFocusRing
import com.tivimax.player.ui.design.playKeyClick
import com.tivimax.player.ui.design.playKeyMove
import com.tivimax.player.util.LocalIsTvDevice

private class PendingClickHolder(
    var pending: Boolean = false,
    var longPressConsumed: Boolean = false
)

/**
 * Güvenli odak istemi yardımcısı.
 * Yalnız odak gerçekten alındıysa true döner; öğe henüz ekranda değilse çağıran yeniden deneyebilir.
 */
fun FocusRequester.requestFocusSafely(): Boolean =
    runCatching { requestFocus(FocusDirection.Enter) }.getOrDefault(false)

/**
 * TV kumandası odağı ve tıklama. Odaktaki öğe büyümez: çerçeve öğenin kendi sınırına, kendi köşesiyle çizilir.
 * Büyüyen öğe, kendi kırpma alanına ya da listenin kenarına takılıp köşeleri kesik görünüyordu.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.dpadFocusable(
    focusedBorderColor: Color = JawColors.FocusBorder,
    shape: Shape = RoundedCornerShape(10.dp),
    onClick: (() -> Unit)? = null,
    onFocusStateChange: ((Boolean) -> Unit)? = null,
    drawFocusBorder: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    // Zemini vurgu rengi (kırık beyaz) olan öğe: beyaz çerçeve görünmeyeceği için koyu halka çizilir
    isAccentFilled: Boolean = false
): Modifier = composed {
    val isTv = LocalIsTvDevice.current

    // Mobil cihazlarda sıfır GPU katmanı, sıfır Animatable, sıfır tuş dinleyici maliyeti;
    // yalnız dokunma tepkisi (dalga) gösterilir
    if (!isTv) {
        return@composed when {
            onLongClick != null -> this.clip(shape).combinedClickable(
                interactionSource = null,
                indication = LocalIndication.current,
                onClick = { onClick?.invoke() },
                onLongClick = onLongClick
            )
            onClick != null -> this.clip(shape).clickable(
                interactionSource = null,
                indication = LocalIndication.current,
                onClick = onClick
            )
            else -> this
        }
    }

    val view = LocalView.current
    val keySound by rememberUpdatedState(LocalKeySoundMode.current)
    var isFocused by remember { mutableStateOf(false) }
    val clickHolder = remember { PendingClickHolder() }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentOnFocusStateChange by rememberUpdatedState(onFocusStateChange)

    val performClick: () -> Unit = {
        view.playKeyClick(keySound)
        currentOnClick?.invoke()
    }

    val performLongClick: () -> Unit = {
        view.playKeyClick(keySound)
        currentOnLongClick?.invoke()
    }

    val hasClickHandler = onClick != null || onLongClick != null

    this
        .onFocusChanged { state ->
            val nowFocused = state.isFocused
            if (nowFocused && !isFocused) {
                view.playKeyMove(keySound)
            }
            if (!nowFocused) {
                clickHolder.pending = false
                clickHolder.longPressConsumed = false
            }
            isFocused = nowFocused
            currentOnFocusStateChange?.invoke(nowFocused)
        }
        .then(
            if (hasClickHandler) {
                val clickModifier = if (onLongClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = performClick,
                        onLongClick = performLongClick
                    )
                } else {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = performClick
                    )
                }
                Modifier
                    .onPreviewKeyEvent { event ->
                        if (!isFocused) return@onPreviewKeyEvent false
                        val native = event.nativeKeyEvent
                        val code = native.keyCode
                        val isConfirmKey = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                            code == AndroidKeyEvent.KEYCODE_ENTER ||
                            code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER ||
                            code == AndroidKeyEvent.KEYCODE_BUTTON_A ||
                            code == AndroidKeyEvent.KEYCODE_SPACE
                        if (!isConfirmKey) return@onPreviewKeyEvent false
                        when (event.type) {
                            KeyEventType.KeyDown -> {
                                if (native.repeatCount == 0) {
                                    clickHolder.pending = true
                                    clickHolder.longPressConsumed = false
                                } else if (
                                    currentOnLongClick != null &&
                                    !clickHolder.longPressConsumed &&
                                    (native.isLongPress || (native.eventTime - native.downTime) >= ViewConfiguration.getLongPressTimeout())
                                ) {
                                    clickHolder.longPressConsumed = true
                                    clickHolder.pending = false
                                    performLongClick()
                                }
                                true
                            }
                            KeyEventType.KeyUp -> {
                                if (clickHolder.longPressConsumed) {
                                    clickHolder.longPressConsumed = false
                                    clickHolder.pending = false
                                } else if (clickHolder.pending) {
                                    clickHolder.pending = false
                                    performClick()
                                }
                                true
                            }
                            else -> false
                        }
                    }
                    .then(clickModifier)
            } else {
                Modifier.focusable()
            }
        )
        .then(
            when {
                !isFocused || !drawFocusBorder -> Modifier
                isAccentFilled -> Modifier.jawInvertedFocusRing(shape)
                else -> Modifier.border(2.dp, focusedBorderColor, shape)
            }
        )
}

fun extractQualityBadges(channelName: String): List<String> {
    val upper = channelName.uppercase()
    val badges = mutableListOf<String>()
    if (upper.contains("4K") || upper.contains("UHD")) {
        badges.add("4K")
    } else if (upper.contains("FHD") || upper.contains("1080")) {
        badges.add("FHD")
    } else if (upper.contains("HD") || upper.contains("720")) {
        badges.add("HD")
    }

    if (upper.contains("100FPS") || upper.contains("100 FPS")) {
        badges.add("100FPS")
    } else if (upper.contains("50FPS") || upper.contains("50 FPS") || upper.contains("60FPS") || upper.contains("60 FPS")) {
        badges.add("50FPS")
    }

    if (upper.contains("HEVC") || upper.contains("H.265") || upper.contains("H265")) {
        badges.add("HEVC")
    }
    return badges
}

@Composable
fun QualityBadge(tag: String) {
    val (bg, textColor) = when (tag) {
        "4K" -> JawColors.Gold to Color.Black
        "FHD" -> JawColors.SurfaceAccent to JawColors.TextPrimary
        "HD" -> JawColors.Success to Color.White
        "100FPS" -> JawColors.Accent to JawColors.OnAccent
        "50FPS" -> JawColors.Accent.copy(alpha = 0.7f) to Color.Black
        else -> JawColors.SurfaceVariant to JawColors.TextPrimary
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(bg)
            .padding(horizontal = 4.dp, vertical = 1.dp)
    ) {
        Text(
            text = tag,
            color = textColor,
            fontSize = JawText.Caption,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
