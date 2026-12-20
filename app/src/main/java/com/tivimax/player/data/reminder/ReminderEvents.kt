package com.tivimax.player.data.reminder

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * G-064: Zamanı gelen hatırlatıcıyı uygulama ön plandaysa arayüze iletir (uygulama içi bildirim kartı).
 * Ön planda değilse alıcı sistem bildirimi gösterir.
 */
object ReminderEvents {
    /** MainActivity görünürken (küçük pencere hariç) true. */
    @Volatile
    var isForeground: Boolean = false

    private val _events = MutableSharedFlow<ProgramReminder>(extraBufferCapacity = 8)
    val events: SharedFlow<ProgramReminder> = _events.asSharedFlow()

    /** Uygulama ön planda ve dinleyen varsa kartı gösterir; gösterildiyse true. */
    fun deliverInApp(reminder: ProgramReminder): Boolean =
        isForeground && _events.subscriptionCount.value > 0 && _events.tryEmit(reminder)
}
