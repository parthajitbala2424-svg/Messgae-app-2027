package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.data.ChatRepository
import com.example.data.NotificationSoundPreferences
import com.example.util.ChatNotificationHelper
import com.example.util.NotificationSyncStore
import com.example.util.SoundEffectsEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ChatBackgroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null

    private val lastNotifiedChatTimes = mutableMapOf<String, Long>()
    private val notifiedCallIds = mutableSetOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = ChatNotificationHelper.buildBackgroundServiceNotification(this)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    ChatNotificationHelper.FOREGROUND_SERVICE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(ChatNotificationHelper.FOREGROUND_SERVICE_NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            android.util.Log.w("ChatBgService", "startForeground skipped: ${t.message}")
            stopSelf()
            return START_NOT_STICKY
        }

        val prefs = NotificationSoundPreferences(this).load()
        val uid = try { Firebase.auth.currentUser?.uid } catch (_: Exception) { null }
        if (!prefs.backgroundAlertsEnabled || uid.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        startMonitoring(uid)
        return START_STICKY
    }

    private fun startMonitoring(uid: String) {
        if (monitorJob?.isActive == true) return
        val repo = ChatRepository(applicationContext)

        monitorJob = serviceScope.launch {
            launch {
                try {
                    var initialLoaded = false
                    repo.observeChats(uid).collectLatest { chats ->
                        val settings = NotificationSoundPreferences(applicationContext).load()
                        if (!initialLoaded) {
                            val seed = mutableMapOf<String, Long>()
                            chats.forEach { c ->
                                val ts = c.updatedAt?.toDate()?.time ?: 0L
                                lastNotifiedChatTimes[c.id] = ts
                                seed[c.id] = ts
                            }
                            NotificationSyncStore.seedInitialTimes(applicationContext, seed)
                            initialLoaded = true
                            return@collectLatest
                        }

                    if (!settings.backgroundAlertsEnabled) return@collectLatest

                    for (chat in chats) {
                        val updatedMs = chat.updatedAt?.toDate()?.time ?: 0L
                        val prevMs = maxOf(
                            lastNotifiedChatTimes[chat.id] ?: 0L,
                            NotificationSyncStore.getLastChatTime(applicationContext, chat.id)
                        )
                        val unread = chat.unreadCounts[uid] ?: 0
                        val isMuted = uid in chat.mutedBy
                        val fromOther = chat.lastSenderId.isNotBlank() && chat.lastSenderId != uid

                        if (NotificationSyncStore.shouldNotifyChat(
                                prevMs = prevMs,
                                updatedMs = updatedMs,
                                unreadCount = unread,
                                isMuted = isMuted,
                                fromOther = fromOther,
                                isForeground = isAppInForeground
                            )
                        ) {
                            val title = when {
                                chat.aiChat -> "ChatWave AI"
                                chat.group -> chat.groupName.ifBlank { "Group Chat" }
                                else -> chat.participantNames.entries.firstOrNull { it.key != uid }?.value ?: "ChatWave"
                            }
                            if (settings.showMessagePreviewInNotif) {
                                val senderName = if (chat.group) {
                                    chat.participantNames[chat.lastSenderId]?.takeIf { it.isNotBlank() } ?: title
                                } else {
                                    title
                                }
                                NotificationSyncStore.appendMessageHistory(
                                    context = applicationContext,
                                    chatId = chat.id,
                                    senderName = senderName,
                                    text = chat.lastMessage,
                                    isSelf = false,
                                    timestampMs = updatedMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                                )
                            }
                            ChatNotificationHelper.showMessageNotification(
                                context = applicationContext,
                                chatId = chat.id,
                                senderTitle = title,
                                messagePreview = chat.lastMessage,
                                showPreview = settings.showMessagePreviewInNotif
                            )
                            SoundEffectsEngine.playNotificationChime(
                                context = applicationContext,
                                preset = settings.soundPreset,
                                vibrate = settings.vibrationEnabled
                            )
                        }
                        if (updatedMs > prevMs) {
                            NotificationSyncStore.setLastChatTime(applicationContext, chat.id, updatedMs)
                        }
                        lastNotifiedChatTimes[chat.id] = maxOf(prevMs, updatedMs)
                    }
                }
                } catch (_: Throwable) {}
            }

            launch {
                try {
                    repo.observeIncomingCalls(uid).collectLatest { calls ->
                        val settings = NotificationSoundPreferences(applicationContext).load()
                        val activeRinging = calls.filter { it.status == "ringing" }
                        for (call in activeRinging) {
                            if (call.id !in notifiedCallIds && !NotificationSyncStore.hasNotifiedCall(applicationContext, call.id) && !isAppInForeground) {
                                notifiedCallIds.add(call.id)
                                NotificationSyncStore.markCallNotified(applicationContext, call.id)
                                ChatNotificationHelper.showIncomingCallNotification(
                                    context = applicationContext,
                                    callId = call.id,
                                    callerName = call.callerName,
                                    callType = call.callType
                                )
                                SoundEffectsEngine.startRingtone(
                                    context = applicationContext,
                                    preset = settings.ringtonePreset,
                                    vibrate = settings.vibrationEnabled
                                )
                            }
                        }
                        if (activeRinging.isEmpty() && !isAppInForeground) {
                            SoundEffectsEngine.stopRingtone()
                        }
                    }
                } catch (_: Throwable) {}
            }
        }
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var isAppInForeground: Boolean = false

        fun syncState(context: Context, enabled: Boolean, isSignedIn: Boolean) {
            try {
                if (enabled && isSignedIn) {
                    MessageSyncWorker.schedulePeriodic(context)
                } else {
                    MessageSyncWorker.cancelAll(context)
                }
                val intent = Intent(context, ChatBackgroundService::class.java)
                // On Android 12+ (SDK 31+ / 34 / 35 / 36), MessageSyncWorker + FCM handle background alerts
                // natively without risking fatal ForegroundServiceStartNotAllowedException crashes.
                if (enabled && isSignedIn && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    try { context.stopService(intent) } catch (_: Throwable) {}
                }
            } catch (t: Throwable) {
                android.util.Log.w("ChatBgService", "syncState safe: ${t.message}")
            }
        }
    }
}
