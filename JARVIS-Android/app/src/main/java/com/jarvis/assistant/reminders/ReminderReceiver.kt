package com.jarvis.assistant.reminders

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.data.local.JarvisLocalStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_ID).orEmpty()
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_TITLE).orEmpty().ifBlank { "JARVIS Reminder" }
        val note = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_NOTE).orEmpty()
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        when (intent.action) {
            ReminderScheduler.ACTION_REMINDER_TRIGGER -> {
                ReminderScheduler(context).ensureNotificationChannel()
                val notifId = reminderId.hashCode()

                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openPi = PendingIntent.getActivity(
                    context,
                    notifId,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val doneIntent = Intent(context, ReminderReceiver::class.java).apply {
                    action = ReminderScheduler.ACTION_REMINDER_DONE
                    putExtra(ReminderScheduler.EXTRA_REMINDER_ID, reminderId)
                }
                val donePi = PendingIntent.getBroadcast(
                    context,
                    notifId + 1,
                    doneIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val snoozeIntent = Intent(context, ReminderReceiver::class.java).apply {
                    action = ReminderScheduler.ACTION_REMINDER_SNOOZE
                    putExtra(ReminderScheduler.EXTRA_REMINDER_ID, reminderId)
                    putExtra(ReminderScheduler.EXTRA_REMINDER_TITLE, title)
                    putExtra(ReminderScheduler.EXTRA_REMINDER_NOTE, note)
                }
                val snoozePi = PendingIntent.getBroadcast(
                    context,
                    notifId + 2,
                    snoozeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle(title)
                    .setContentText(note.ifBlank { "Scheduled reminder from JARVIS 2.0" })
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(openPi)
                    .addAction(0, "Done", donePi)
                    .addAction(0, "Snooze 10m", snoozePi)
                    .build()

                notificationManager.notify(notifId, notification)
            }

            ReminderScheduler.ACTION_REMINDER_DONE -> {
                notificationManager.cancel(reminderId.hashCode())
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        JarvisLocalStore(context.applicationContext).markReminderDone(reminderId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ReminderScheduler.ACTION_REMINDER_SNOOZE -> {
                notificationManager.cancel(reminderId.hashCode())
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val snoozeAt = System.currentTimeMillis() + 10 * 60_000L
                        val updated = JarvisLocalStore(context.applicationContext)
                            .updateReminderTime(reminderId, snoozeAt)
                        if (updated != null) {
                            ReminderScheduler(context.applicationContext).schedule(updated)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
