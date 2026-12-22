package com.tivimax.player.ui.player

/** Film ve dizide 10 saniyelik sarma hesabı. */
internal object VodSeek {
    const val STEP_MS = 10_000L

    /** Tuş basılı tutulurken yeni tekrar gelmezse bu süre sonunda sarılır. */
    const val REPEAT_DELAY_MS = 250L

    fun target(fromMs: Long, forward: Boolean, durationMs: Long): Long {
        val moved = (fromMs + if (forward) STEP_MS else -STEP_MS).coerceAtLeast(0L)
        // Süre henüz bilinmiyorsa (0) üst sınır uygulanmaz
        return if (durationMs > 0L) moved.coerceAtMost(durationMs) else moved
    }
}
