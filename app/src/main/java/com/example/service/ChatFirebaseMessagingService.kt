package com.example.service

import android.util.Log
import com.example.R
import com.example.data.NotificationSoundPreferences
import com.example.util.ChatNotificationHelper
import com.example.util.NotificationSyncStore
import com.example.util.SoundEffectsEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class ChatFirebaseMessagingService : FirebaseMessagingService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val uid = try { Firebase.auth.currentUser?.uid } catch (_: Throwable) { null } ?: return
        serviceScope.launch {
            try {
                val dbId = try { getString(R.string.firestore_database_id) } catch (_: Throwable) { "" }
                val fs = if (dbId.isNotBlank() && dbId != "(default)") {
                    FirebaseFirestore.getInstance(dbId)
                } else {
                    FirebaseFirestore.getInstance()
                }
                fs.collection("users")
                    .document(uid)
                    .set(mapOf("fcmToken" to token), SetOptions.merge())
            } catch (t: Throwable) {
                Log.w("ChatFCM", "Failed saving FCM token: ${t.message}")
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        try {
            val settings = try {
                NotificationSoundPreferences(applicationContext).load()
            } catch (_: Throwable) {
                com.example.data.NotificationSettingsConfig()
            }
            val data = remoteMessage.data
            val type = data["type"] ?: "message"

            if (ChatBackgroundService.isAppInForeground && type != "call") {
                return
            }

            if (type == "call") {
                val callId = data["callId"] ?: return
                val callerName = data["callerName"] ?: remoteMessage.notification?.title ?: "ChatWave Call"
                val callType = data["callType"] ?: "audio"
                NotificationSyncStore.markCallNotified(applicationContext, callId)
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
            } else {
                val chatId = data["chatId"] ?: "general"
                val senderTitle = data["senderTitle"] ?: remoteMessage.notification?.title ?: "ChatWave"
                val preview = data["preview"] ?: remoteMessage.notification?.body ?: "New encrypted message"
                val nowMs = System.currentTimeMillis()
                NotificationSyncStore.setLastChatTime(applicationContext, chatId, nowMs)
                if (settings.showMessagePreviewInNotif) {
                    NotificationSyncStore.appendMessageHistory(
                        context = applicationContext,
                        chatId = chatId,
                        senderName = data["senderName"]?.takeIf { it.isNotBlank() } ?: senderTitle,
                        text = preview,
                        isSelf = false,
                        timestampMs = nowMs
                    )
                }
                ChatNotificationHelper.showMessageNotification(
                    context = applicationContext,
                    chatId = chatId,
                    senderTitle = senderTitle,
                    messagePreview = preview,
                    showPreview = settings.showMessagePreviewInNotif
                )
                SoundEffectsEngine.playNotificationChime(
                    context = applicationContext,
                    preset = settings.soundPreset,
                    vibrate = settings.vibrationEnabled
                )
            }
        } catch (t: Throwable) {
            Log.e("ChatFCM", "Error handling FCM message: ${t.message}", t)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
