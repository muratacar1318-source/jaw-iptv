package com.tivimax.player.ui.design

import android.view.SoundEffectConstants
import android.view.View
import androidx.compose.runtime.staticCompositionLocalOf
import com.tivimax.player.data.preferences.KeySoundMode

/** Ayarlar → Kumanda ve ses → Tuş sesi. Pencereler de aynı ayarı devralır. */
val LocalKeySoundMode = staticCompositionLocalOf { KeySoundMode.OFF }

fun View.playKeyClick(mode: KeySoundMode) {
    if (mode != KeySoundMode.OFF) runCatching { playSoundEffect(SoundEffectConstants.CLICK) }
}

fun View.playKeyMove(mode: KeySoundMode) {
    if (mode == KeySoundMode.ALL) runCatching { playSoundEffect(SoundEffectConstants.NAVIGATION_RIGHT) }
}
