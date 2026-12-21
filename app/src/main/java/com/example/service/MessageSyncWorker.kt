package com.example.service

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.NotificationSoundPreferences
import com.example.util.ChatNotificationHelper
import com.example.util.NotificationSyncStore
import com.example.util.SoundEffectsEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/**
 * Free-tier (Spark plan) friendly background sync worker.
 * Runs via WorkManager on Android 8–16 without requiring Blaze Cloud Functions or persistent foreground services.
 */
class MessageSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val settings = try {
            NotificationSoundPreferences(applicationContext).load()
        } catch (_: Throwable) {
            return Result.success()
        }
        if (!settings.backgroundAlertsEnabled) return Result.success()

        val uid = try { Firebase.auth.currentUser?.uid } catch (_: Throwable) { null }
        if (uid.isNullOrBlank()) return Result.success()
        if (ChatBackgroundService.isAppInForeground) return Result.success()

        val firestore = try {
            val dbId = try { applicationContext.getString(R.string.firestore_database_id) } catch (_: Throwable) { "" }
            if (dbId.isNotBlank() && dbId != "(default)") {
                FirebaseFirestore.getInstance(dbId)
            } else {
                FirebaseFirestore.getInstance()
            }
        } catch (_: Throwable) {
            return Result.retry()
        }

        // 1. Check unread messages across chats
        try {
            val chatSnap = firestore.collection("chats")
                .whereArrayContains("participants", uid)
                .get()
                .await()

            val initialized = NotificationSyncStore.isInitialized(applicationContext)
            if (!initialized) {
                val seedMap = mutableMapOf<String, Long>()
                for (doc in chatSnap.documents) {
                    val tsMs = doc.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                    seedMap[doc.id] = tsMs
                }
                NotificationSyncStore.seedInitialTimes(applicationContext, seedMap)
            } else {
                var notifiedAny = false
                for (doc in chatSnap.documents) {
                    val chatId = doc.id
                    val updatedMs = doc.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                    val prevMs = NotificationSyncStore.getLastChatTime(applicationContext, chatId)
                    val unreadMap = doc.get("unreadCounts") as? Map<*, *>
                    val unreadCount = (unreadMap?.get(uid) as? Number)?.toInt() ?: 0
                    val mutedList = doc.get("mutedBy") as? List<*>
                    val isMuted = mutedList?.any { it == uid } == true
                    val lastSenderId = doc.getString("lastSenderId").orEmpty()
                    val fromOther = lastSenderId.isNotBlank() && lastSenderId != uid

                    if (NotificationSyncStore.shouldNotifyChat(
                            prevMs = prevMs,
                            updatedMs = updatedMs,
                            unreadCount = unreadCount,
                            isMuted = isMuted,
                            fromOther = fromOther,
                            isForeground = ChatBackgroundService.isAppInForeground
                        )
                    ) {
                        val isAi = doc.getBoolean("aiChat") == true
                        val isGroup = doc.getBoolean("group") == true
                        val groupName = doc.getString("groupName").orEmpty()
                        val participantNames = doc.get("participantNames") as? Map<*, *>
                        val peerName = participantNames?.entries
                            ?.firstOrNull { (k, _) -> k?.toString() != uid }
                            ?.value?.toString()
                            .orEmpty()
                        val senderTitle = when {
                            isAi -> "ChatWave AI"
                            isGroup -> groupName.ifBlank { "Group Chat" }
                            else -> peerName.ifBlank { "ChatWave" }
                        }
                        val lastMessage = doc.getString("lastMessage").orEmpty().ifBlank { "New message" }
                        val previewSender = if (isGroup) {
                            participantNames?.get(lastSenderId)?.toString()?.takeIf { it.isNotBlank() } ?: senderTitle
                        } else {
                            senderTitle
                        }

                        if (settings.showMessagePreviewInNotif) {
                            NotificationSyncStore.appendMessageHistory(
                                context = applicationContext,
                                chatId = chatId,
                                senderName = previewSender,
                                text = lastMessage,
                                isSelf = false,
                                timestampMs = updatedMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                            )
                        }

                        ChatNotificationHelper.showMessageNotification(
                            context = applicationContext,
                            chatId = chatId,
                            senderTitle = senderTitle,
                            messagePreview = lastMessage,
                            showPreview = settings.showMessagePreviewInNotif
                        )
                        notifiedAny = true
                    }
                    if (updatedMs > prevMs) {
                        NotificationSyncStore.setLastChatTime(applicationContext, chatId, updatedMs)
                    }
                }
                if (notifiedAny) {
                    SoundEffectsEngine.playNotificationChime(
                        context = applicationContext,
                        preset = settings.soundPreset,
                        vibrate = settings.vibrationEnabled
                    )
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Chat sync skipped: ${t.message}")
            return Result.retry()
        }

        // 2. Check active incoming calls
        try {
            val callSnap = firestore.collection("calls")
                .whereEqualTo("calleeId", uid)
                .whereEqualTo("status", "ringing")
                .get()
                .await()

            for (doc in callSnap.documents) {
                val callId = doc.id
                if (!NotificationSyncStore.hasNotifiedCall(applicationContext, callId) && !ChatBackgroundService.isAppInForeground) {
                    NotificationSyncStore.markCallNotified(applicationContext, callId)
                    val callerName = doc.getString("callerName").orEmpty().ifBlank { "ChatWave User" }
                    val callType = doc.getString("callType").orEmpty().ifBlank { "audio" }
                    ChatNotificationHelper.showIncomingCallNotification(
                        context = applicationContext,
                        callId = callId,
                        callerName = callerName,
                        callType = callType
                    )
                    SoundEffectsEngine.startRingtone(
                        context = applicationContext,
                        preset = settings.ringtonePreset,
                        vibrate = settings.vibrationEnabled
                    )
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Call sync skipped: ${t.message}")
        }

        return Result.success()
    }

    companion object {
        private const val TAG = "MessageSyncWorker"
        private const val PERIODIC_WORK_NAME = "chatwave_periodic_message_sync"
        private const val FAST_CHECK_WORK_NAME = "chatwave_fast_message_check"

        fun schedulePeriodic(context: Context) {
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val req = PeriodicWorkRequestBuilder<MessageSyncWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(
                        PERIODIC_WORK_NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        req
                    )
            } catch (t: Throwable) {
                Log.w(TAG, "schedulePeriodic safe: ${t.message}")
            }
        }

        fun enqueueFastCheck(context: Context, delaySec: Long = 25L) {
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val req = OneTimeWorkRequestBuilder<MessageSyncWorker>()
                    .setConstraints(constraints)
                    .setInitialDelay(delaySec.coerceAtLeast(10L), TimeUnit.SECONDS)
                    .build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(
                        FAST_CHECK_WORK_NAME,
                        ExistingWorkPolicy.REPLACE,
                        req
                    )
            } catch (t: Throwable) {
                Log.w(TAG, "enqueueFastCheck safe: ${t.message}")
            }
        }

        fun cancelAll(context: Context) {
            try {
                val wm = WorkManager.getInstance(context.applicationContext)
                wm.cancelUniqueWork(PERIODIC_WORK_NAME)
                wm.cancelUniqueWork(FAST_CHECK_WORK_NAME)
            } catch (t: Throwable) {
                Log.w(TAG, "cancelAll safe: ${t.message}")
            }
        }
    }
}
