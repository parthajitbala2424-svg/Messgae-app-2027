package com.example.service

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.ChatRepository
import com.example.data.NotificationSoundPreferences
import com.example.data.ScheduledMessageItem
import com.example.data.ScheduledMessagesPreferences
import com.example.util.ChatNotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.concurrent.TimeUnit

class ScheduledMessageWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val targetId = inputData.getString(KEY_ITEM_ID) ?: return Result.success()
        val user = Firebase.auth.currentUser ?: return Result.retry()

        val prefs = ScheduledMessagesPreferences(applicationContext)
        val item = prefs.loadAll().firstOrNull { it.id == targetId } ?: return Result.success()

        return try {
            val repo = ChatRepository(applicationContext)
            val profile = repo.getUser(user.uid)
            val senderName = profile?.name?.ifBlank { user.displayName ?: "User" } ?: (user.displayName ?: "User")

            repo.sendMessage(
                chatId = item.chatId,
                senderId = user.uid,
                senderName = senderName,
                text = item.text,
                fileData = "",
                fileName = "",
                fileType = "text",
                fileSize = 0L,
                audioDurationSec = 0,
                replyTo = null,
                forwarded = false,
                spoiler = item.spoiler,
                silent = item.silent
            )
            prefs.remove(item.id)

            val settings = NotificationSoundPreferences(applicationContext).load()
            if (settings.backgroundAlertsEnabled && !ChatBackgroundService.isAppInForeground) {
                ChatNotificationHelper.showMessageNotification(
                    context = applicationContext,
                    chatId = item.chatId,
                    senderTitle = "Scheduled Sent → ${item.chatTitle}",
                    messagePreview = item.text,
                    showPreview = settings.showMessagePreviewInNotif
                )
            }
            Result.success()
        } catch (e: Exception) {
            Log.w("ScheduledWorker", "Delivery failed, retrying: ${e.message}")
            if (runAttemptCount < 4) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val KEY_ITEM_ID = "scheduled_item_id"

        fun schedule(context: Context, item: ScheduledMessageItem) {
            val delayMs = (item.deliverAtMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<ScheduledMessageWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_ITEM_ID to item.id))
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                uniqueWorkName(item.id),
                ExistingWorkPolicy.REPLACE,
                req
            )
        }

        fun cancel(context: Context, itemId: String) {
            WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(itemId))
        }

        private fun uniqueWorkName(itemId: String) = "chatwave_sched_$itemId"
    }
}
