package com.tivimax.player.util

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Kullanıcıya kısa geri bildirim (Toast yerine). Her yerden, her iş parçacığından çağrılabilir;
 * mesajlar MainActivity'deki [com.tivimax.player.ui.components.UserMessageHost] tarafından
 * Material Snackbar olarak gösterilir. Yeni mesaj eskisinin yerini alır.
 */
object UserMessages {
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun show(text: String) {
        _messages.tryEmit(text)
    }
}
