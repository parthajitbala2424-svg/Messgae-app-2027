package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.example.MainActivity
import com.example.R
import com.example.data.ChatRepository
import com.example.util.ChatNotificationHelper
import com.example.util.SoundEffectsEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        scope.launch {
            try {
                val uid = try { Firebase.auth.currentUser?.uid } catch (_: Throwable) { null }
                val dbId = try { context.getString(R.string.firestore_database_id) } catch (_: Throwable) { "" }
                val firestore = try {
                    if (dbId.isNotBlank() && dbId != "(default)") {
                        FirebaseFirestore.getInstance(dbId)
                    } else {
                        FirebaseFirestore.getInstance()
                    }
                } catch (_: Throwable) {
                    FirebaseFirestore.getInstance()
                }

                when (action) {
                    ChatNotificationHelper.ACTION_DIRECT_REPLY -> {
                        val chatId = intent.getStringExtra(ChatNotificationHelper.EXTRA_CHAT_ID).orEmpty()
                        val chatTitle = intent.getStringExtra(ChatNotificationHelper.EXTRA_CHAT_TITLE).orEmpty()
                        val remoteInput = RemoteInput.getResultsFromIntent(intent)
                        val replyText = remoteInput?.getCharSequence(ChatNotificationHelper.KEY_DIRECT_REPLY)?.toString()?.trim().orEmpty()
                        if (uid != null && chatId.isNotBlank() && replyText.isNotBlank()) {
                            val userName = try {
                                val doc = firestore.collection("users").document(uid).get().await()
                                doc.getString("name")?.takeIf { it.isNotBlank() }
                                    ?: Firebase.auth.currentUser?.displayName
                                    ?: "Me"
                            } catch (_: Throwable) {
                                Firebase.auth.currentUser?.displayName ?: "Me"
                            }
                            ChatRepository(context.applicationContext).sendMessage(
                                chatId = chatId,
                                senderId = uid,
                                senderName = userName,
                                text = replyText
                            )
                            // Refresh notification to confirm reply was sent and dismiss inline spinner
                            val notifId = (chatId.hashCode() and 0x7fffffff).coerceAtLeast(1000)
                            NotificationManagerCompat.from(context).cancel(notifId)
                            ChatNotificationHelper.showMessageNotification(
                                context = context,
                                chatId = chatId,
                                senderTitle = chatTitle.ifBlank { "ChatWave" },
                                messagePreview = "You replied: $replyText",
                                showPreview = true
                            )
                        }
                    }

                    ChatNotificationHelper.ACTION_DECLINE_CALL -> {
                        val callId = intent.getStringExtra(ChatNotificationHelper.EXTRA_CALL_ID).orEmpty()
                        SoundEffectsEngine.stopRingtone()
                        ChatNotificationHelper.cancelCallNotification(context, callId)
                        if (callId.isNotBlank() && uid != null) {
                            firestore.collection("calls").document(callId)
                                .update("status", "declined")
                                .await()
                        }
                    }

                    ChatNotificationHelper.ACTION_HANGUP_CALL -> {
                        val callId = intent.getStringExtra(ChatNotificationHelper.EXTRA_CALL_ID).orEmpty()
                        SoundEffectsEngine.stopRingtone()
                        ChatNotificationHelper.cancelCallNotification(context, callId)
                        if (callId.isNotBlank() && uid != null) {
                            firestore.collection("calls").document(callId)
                                .update("status", "ended")
                                .await()
                        }
                    }

                    ChatNotificationHelper.ACTION_ACCEPT_CALL -> {
                        val callId = intent.getStringExtra(ChatNotificationHelper.EXTRA_CALL_ID).orEmpty()
                        SoundEffectsEngine.stopRingtone()
                        ChatNotificationHelper.cancelCallNotification(context, callId)
                        if (callId.isNotBlank() && uid != null) {
                            runCatching {
                                firestore.collection("calls").document(callId)
                                    .update("status", "active")
                                    .await()
                            }
                        }
                        val openIntent = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(ChatNotificationHelper.EXTRA_CALL_ID, callId)
                        }
                        context.startActivity(openIntent)
                    }
                }
            } catch (t: Throwable) {
                Log.w("NotifActionRx", "Action $action error: ${t.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
