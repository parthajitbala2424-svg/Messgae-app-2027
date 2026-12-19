package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.PersonalProductivityPrefs

/**
 * Fires local Smart Reminder notifications created inside ChatWave's Power Utility Hub.
 */
class ReminderNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val title = inputData.getString(KEY_TITLE)?.ifBlank { "ChatWave Reminder" } ?: "ChatWave Reminder"
        val note = inputData.getString(KEY_NOTE)?.ifBlank { "Tap to open ChatWave" } ?: "Tap to open ChatWave"
        val reminderId = inputData.getString(KEY_REMINDER_ID).orEmpty()
        val id = inputData.getInt(KEY_NOTIF_ID, (System.currentTimeMillis() and 0x7FFF).toInt())

        if (reminderId.isNotBlank()) {
            try { PersonalProductivityPrefs.markReminderDelivered(applicationContext, reminderId) } catch (_: Throwable) {}
        }

        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return Result.failure()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "ChatWave Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
            }
            nm.createNotificationChannel(ch)
        }
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val contentIntent = PendingIntent.getActivity(applicationContext, id, openIntent, pendingFlags)

        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(note)
            .setStyle(NotificationCompat.BigTextStyle().bigText(note))
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        nm.notify(id, notif)
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "chatwave_reminders"
        const val KEY_TITLE = "reminder_title"
        const val KEY_NOTE = "reminder_note"
        const val KEY_NOTIF_ID = "reminder_notif_id"
        const val KEY_REMINDER_ID = "reminder_id"
    }
}
