package com.tivimax.player.ui.tv

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.focus.onFocusChanged
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.tv.guide.TvKeyDispatcher
import com.tivimax.player.ui.tv.guide.tvKeyOf

/**
 * Rehber ve oynatıcının tek odak hedefi: gezinme tuşlarını [dispatcher]'a, rakamları numarayla geçişe,
 * oynat/duraklat tuşlarını oynatıcıya verir.
 */
internal fun Modifier.tvKeyInput(
    viewModel: MainViewModel,
    focusRequester: FocusRequester,
    dispatcher: TvKeyDispatcher,
    onFocusChanged: (Boolean) -> Unit = {}
): Modifier = this
    .focusRequester(focusRequester)
    .onFocusChanged {
        if (!it.isFocused) dispatcher.reset()
        onFocusChanged(it.isFocused)
    }
    .onKeyEvent { event ->
        val native = event.nativeKeyEvent
        val isDown = native.action == AndroidKeyEvent.ACTION_DOWN
        if (isDown && handleDigitOrMedia(viewModel, native)) return@onKeyEvent true

        val key = tvKeyOf(event.key) ?: return@onKeyEvent false
        if (isDown) dispatcher.onDown(key, native.eventTime, isRepeat = native.repeatCount > 0)
        else dispatcher.onUp(key, native.eventTime)
        true
    }
    .focusable()

private fun handleDigitOrMedia(viewModel: MainViewModel, event: AndroidKeyEvent): Boolean {
    val digit = when (event.keyCode) {
        in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> event.keyCode - AndroidKeyEvent.KEYCODE_0
        in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9 -> event.keyCode - AndroidKeyEvent.KEYCODE_NUMPAD_0
        else -> null
    }
    if (digit != null) {
        if (event.repeatCount == 0) viewModel.onNumericKeyPressed(digit)
        return true
    }
    val player = viewModel.playerManager
    val isFirstPress = event.repeatCount == 0 // Basılı tutunca yayın durup başlamasın
    when (event.keyCode) {
        AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (isFirstPress) player.togglePlayPause()
        AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> if (isFirstPress) player.play()
        AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> if (isFirstPress) player.pause()
        AndroidKeyEvent.KEYCODE_MEDIA_STOP -> player.stop()
        else -> return false
    }
    return true
}
