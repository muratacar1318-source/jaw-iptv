package com.tivimax.player.player

internal object DualViewPolicy {
    /** Birinci kanal sorunsuz oynarken ikincinin açılamaması çoğunlukla aboneliğin bağlantı sınırındandır. */
    fun secondaryError(isPrimaryPlaying: Boolean): String =
        if (isPrimaryPlaying) "Bu kanal açılamadı. Aboneliğin aynı anda tek yayına izin veriyor olabilir."
        else "Bu kanal açılamadı."
}
