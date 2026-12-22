package com.tivimax.player.ui.tv.guide

import androidx.compose.ui.input.key.Key

/** TV kumandasının rehber ve tam ekran oynatıcıda anlam taşıyan tuşları. */
enum class TvKey {
    OK, UP, DOWN, LEFT, RIGHT, BACK, MENU, INFO, GUIDE,
    CHANNEL_UP, CHANNEL_DOWN, LAST_CHANNEL, PAGE_UP, PAGE_DOWN,
    RED, GREEN, YELLOW, BLUE
}

/** Oynatıcı açıkken CH± kanal değiştirir; rehberde ise sayfa kaydırır (bkz. [TvKey]). */
fun tvKeyOf(key: Key): TvKey? = when (key) {
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA -> TvKey.OK
    Key.DirectionUp -> TvKey.UP
    Key.DirectionDown -> TvKey.DOWN
    Key.DirectionLeft -> TvKey.LEFT
    Key.DirectionRight -> TvKey.RIGHT
    Key.Back, Key.Escape -> TvKey.BACK
    Key.Menu -> TvKey.MENU
    Key.Info -> TvKey.INFO
    Key.Guide, Key.ButtonY -> TvKey.GUIDE
    Key.ChannelUp -> TvKey.CHANNEL_UP
    Key.ChannelDown -> TvKey.CHANNEL_DOWN
    Key.LastChannel, Key.MediaPrevious -> TvKey.LAST_CHANNEL
    Key.PageUp, Key.MediaRewind -> TvKey.PAGE_UP
    Key.PageDown, Key.MediaFastForward -> TvKey.PAGE_DOWN
    Key.ProgramRed -> TvKey.RED
    Key.ProgramGreen -> TvKey.GREEN
    Key.ProgramYellow -> TvKey.YELLOW
    Key.ProgramBlue -> TvKey.BLUE
    else -> null
}

/**
 * Ham tuş olaylarını tek bir "kısa" ya da "uzun" basışa çevirir.
 * - Uzun anlamı olan tuş kısa işini bırakılınca yapar; basılı tutulunca süre dolduğu an uzun işini yapar.
 * - OK her zaman bırakılınca çalışır; açılan pencere aynı basışın bırakılmasını yeni bir OK sanmaz.
 * - Uzun anlamı olmayan diğer tuşlar basıldığı an çalışır; yön ve sayfa tuşları basılı tutulunca tekrarlar.
 * - Basılı tutulurken panel değişirse tekrarlar yok sayılır; tek basış iki paneli birden geçmez.
 * - Basılışı başka ekranda başlamış tuşun tekrarı ve bırakılması yok sayılır.
 */
class TvKeyDispatcher(
    private val hasLongPress: (TvKey) -> Boolean,
    private val currentLayer: () -> Any,
    private val longPressMs: Long = LONG_PRESS_MS,
    /** Basılı tutulan tuş tekrarlasın mı? Kapalıysa (ör. iki kanal arasında geçiş) tek basışta bir kez çalışır. */
    private val canRepeat: (TvKey) -> Boolean = { true },
    private val onPress: (key: TvKey, isLong: Boolean) -> Unit
) {
    private var pressedKey: TvKey? = null
    private var downAt = 0L
    private var isLongKey = false
    private var isDone = false
    private var startLayer: Any? = null

    fun onDown(key: TvKey, timeMs: Long, isRepeat: Boolean) {
        if (pressedKey != key || !isRepeat) {
            if (isRepeat) return
            pressedKey = key
            downAt = timeMs
            startLayer = currentLayer()
            isLongKey = hasLongPress(key)
            isDone = !isLongKey && key != TvKey.OK
            if (isDone) onPress(key, false)
            return
        }
        if (isLongKey) {
            if (!isDone && timeMs - downAt >= longPressMs) {
                isDone = true
                onPress(key, true)
            }
        } else if (key in RepeatingKeys && currentLayer() == startLayer && canRepeat(key)) {
            onPress(key, false)
        }
    }

    fun onUp(key: TvKey, timeMs: Long) {
        if (pressedKey != key) return
        pressedKey = null
        if (isDone) return
        isDone = true
        onPress(key, isLongKey && timeMs - downAt >= longPressMs)
    }

    fun reset() {
        pressedKey = null
        isDone = true
    }

    companion object {
        const val LONG_PRESS_MS = 500L
        private val RepeatingKeys = setOf(
            TvKey.UP, TvKey.DOWN, TvKey.LEFT, TvKey.RIGHT,
            TvKey.PAGE_UP, TvKey.PAGE_DOWN, TvKey.CHANNEL_UP, TvKey.CHANNEL_DOWN
        )
    }
}
