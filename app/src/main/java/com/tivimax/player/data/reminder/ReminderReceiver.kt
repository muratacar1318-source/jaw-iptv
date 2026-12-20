package com.tivimax.player.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * G-064: Hatırlatıcı alarmı gelince çalışır. Uygulama ön plandaysa uygulama içi kart, değilse sistem bildirimi.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ReminderScheduler.ACTION_FIRE) return
        val reminder = ReminderScheduler.fromIntent(intent) ?: return
        if (ReminderEvents.deliverInApp(reminder)) return
        ReminderScheduler.showSystemNotification(context.applicationContext, reminder)
    }
}
