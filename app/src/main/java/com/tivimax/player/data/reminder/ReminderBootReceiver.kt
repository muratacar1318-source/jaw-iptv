package com.tivimax.player.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.tivimax.player.data.preferences.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Cihaz yeniden açılınca sistem bütün alarmları siler; bu alıcı kayıtlı hatırlatıcılardan alarmları yeniden kurar.
 * Uygulama güncellenince ve tam saatli alarm izni sonradan verilince de çalışır.
 * Uygulama açılmaz, ekranda hiçbir şey gösterilmez.
 */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in ACTIONS) return
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(TIMEOUT_MS) {
                    val now = System.currentTimeMillis()
                    val stored = UserPreferences(appContext).storedProgramReminders()
                    ReminderScheduler.scheduleAll(appContext, ReminderRules.prune(stored, now), now)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Hatırlatıcılar yeniden kurulamadı (${e.javaClass.simpleName})")
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "ProgramReminder"
        /** Alıcıya tanınan sürenin (yaklaşık 10 sn) altında kalır. */
        const val TIMEOUT_MS = 8_000L
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        )
    }
}
