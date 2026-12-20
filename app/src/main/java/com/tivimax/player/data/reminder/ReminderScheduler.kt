package com.tivimax.player.data.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.tivimax.player.MainActivity

/**
 * G-064: Hatırlatıcı alarmlarını kurar/kaldırır ve arka planda sistem bildirimini gösterir.
 *
 * - `AlarmManager.setAndAllowWhileIdle` (kesin alarm izni istenmez), başlangıçtan 1 dk önce.
 * - Cihaz yeniden başlayınca alarmlar silinir; uygulama bir sonraki açılışta yeniden kurar (BOOT alıcısı yok).
 */
object ReminderScheduler {
    const val ACTION_FIRE = "com.tivimax.player.REMINDER_FIRE"
    /** Bildirime dokununca MainActivity bu eylemle açılır; kanal oynatılır. */
    const val ACTION_OPEN = "com.tivimax.player.REMINDER_OPEN"
    const val EXTRA_STREAM_ID = "reminder_stream_id"
    private const val EXTRA_CHANNEL = "reminder_channel"
    private const val EXTRA_TITLE = "reminder_title"
    private const val EXTRA_START = "reminder_start"
    private const val EXTRA_END = "reminder_end"
    private const val CHANNEL_ID = "program_reminder"
    private const val TAG = "ProgramReminder"

    private val immutableFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun schedule(context: Context, reminder: ProgramReminder, nowMs: Long = System.currentTimeMillis()) {
        if (!ReminderRules.shouldSchedule(reminder, nowMs)) return
        try {
            val alarm = context.getSystemService(AlarmManager::class.java) ?: return
            alarm.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                ReminderRules.triggerAtMs(reminder, nowMs),
                alarmIntent(context, reminder)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Hatırlatıcı kurulamadı (${e.javaClass.simpleName})")
        }
    }

    fun cancel(context: Context, reminder: ProgramReminder) {
        try {
            context.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(context, reminder))
        } catch (e: Exception) {
            Log.w(TAG, "Hatırlatıcı kaldırılamadı (${e.javaClass.simpleName})")
        }
    }

    /** Uygulama açılışında: listedeki gelecek hatırlatıcıların alarmlarını (yeniden) kurar. */
    fun scheduleAll(context: Context, reminders: List<ProgramReminder>, nowMs: Long = System.currentTimeMillis()) {
        reminders.forEach { schedule(context, it, nowMs) }
    }

    private fun alarmIntent(context: Context, reminder: ProgramReminder): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_FIRE
            // Her hatırlatıcı ayrı alarm olsun (Intent eşitliği ekstraları saymaz)
            data = Uri.parse("jawreminder://program/${reminder.streamId}/${reminder.startMs}")
            putExtra(EXTRA_STREAM_ID, reminder.streamId)
            putExtra(EXTRA_CHANNEL, reminder.channelName)
            putExtra(EXTRA_TITLE, reminder.title)
            putExtra(EXTRA_START, reminder.startMs)
            putExtra(EXTRA_END, reminder.endMs)
        }
        return PendingIntent.getBroadcast(context, reminder.requestCode, intent, immutableFlags)
    }

    fun fromIntent(intent: Intent?): ProgramReminder? {
        if (intent == null) return null
        val streamId = intent.getIntExtra(EXTRA_STREAM_ID, 0)
        val start = intent.getLongExtra(EXTRA_START, 0L)
        if (streamId <= 0 || start <= 0L) return null
        return ProgramReminder(
            streamId = streamId,
            channelName = intent.getStringExtra(EXTRA_CHANNEL).orEmpty(),
            title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
            startMs = start,
            endMs = intent.getLongExtra(EXTRA_END, 0L)
        )
    }

    fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Arka planda: sistem bildirimi. İzin yoksa sessizce hiçbir şey yapmaz (hata gösterilmez). */
    fun showSystemNotification(context: Context, reminder: ProgramReminder) {
        if (!hasNotificationPermission(context)) return
        try {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Program hatırlatıcı", NotificationManager.IMPORTANCE_HIGH)
                )
            }
            val open = Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN
                putExtra(EXTRA_STREAM_ID, reminder.streamId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val contentIntent = PendingIntent.getActivity(context, reminder.requestCode, open, immutableFlags)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(startingText(reminder))
                .setContentText(reminder.channelName)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .build()
            manager.notify(reminder.requestCode, notification)
        } catch (e: Exception) {
            Log.w(TAG, "Bildirim gösterilemedi (${e.javaClass.simpleName})")
        }
    }

    /** "Maç başlıyor" — başlık boşsa kanal adı. */
    fun startingText(reminder: ProgramReminder): String =
        "${reminder.title.ifBlank { reminder.channelName }} başlıyor"
}
