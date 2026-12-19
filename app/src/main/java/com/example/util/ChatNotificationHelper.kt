package com.example.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.service.NotificationActionReceiver

object ChatNotificationHelper {
    const val CHANNEL_MESSAGES = "chatwave_messages_v2"
    const val CHANNEL_CALLS = "chatwave_calls_v2"
    const val CHANNEL_BACKGROUND_SYNC = "chatwave_sync_v2"

    const val EXTRA_CHAT_ID = "extra_open_chat_id"
    const val EXTRA_CHAT_TITLE = "extra_open_chat_title"
    const val EXTRA_CALL_ID = "extra_open_call_id"

    const val KEY_DIRECT_REPLY = "key_direct_reply"
    const val ACTION_DIRECT_REPLY = "com.example.chatwave.ACTION_DIRECT_REPLY"
    const val ACTION_ACCEPT_CALL = "com.example.chatwave.ACTION_ACCEPT_CALL"
    const val ACTION_DECLINE_CALL = "com.example.chatwave.ACTION_DECLINE_CALL"
    const val ACTION_HANGUP_CALL = "com.example.chatwave.ACTION_HANGUP_CALL"

    const val FOREGROUND_SERVICE_NOTIFICATION_ID = 9001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val msgChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            "ChatWave Messages",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Instant message alerts with custom chimes"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 60, 50, 70)
        }

        val callChannel = NotificationChannel(
            CHANNEL_CALLS,
            "Voice & Video Calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Incoming audio & video call rings"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 350, 180, 350)
        }

        val syncChannel = NotificationChannel(
            CHANNEL_BACKGROUND_SYNC,
            "Live Background Monitor",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps incoming messages and call alerts active in background"
            setShowBadge(false)
        }

        mgr.createNotificationChannel(msgChannel)
        mgr.createNotificationChannel(callChannel)
        mgr.createNotificationChannel(syncChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun buildBackgroundServiceNotification(context: Context): Notification {
        ensureChannels(context)
        val openAppIntent = PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_BACKGROUND_SYNC)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("ChatWave Live Sync")
            .setContentText("Listening for new messages & incoming calls")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .build()
    }

    fun showMessageNotification(
        context: Context,
        chatId: String,
        senderTitle: String,
        messagePreview: String,
        showPreview: Boolean
    ) {
        if (!hasNotificationPermission(context) || chatId.isBlank()) return
        ensureChannels(context)

        val notifId = (chatId.hashCode() and 0x7fffffff).coerceAtLeast(1000)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CHAT_ID, chatId)
            putExtra(EXTRA_CHAT_TITLE, senderTitle)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_DIRECT_REPLY
            putExtra(EXTRA_CHAT_ID, chatId)
            putExtra(EXTRA_CHAT_TITLE, senderTitle)
        }
        val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 1,
            replyIntent,
            replyFlags
        )
        val remoteInput = RemoteInput.Builder(KEY_DIRECT_REPLY)
            .setLabel("Reply to $senderTitle...")
            .build()
        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Reply",
            replyPendingIntent
        ).addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(true)
            .build()

        val bodyText = if (showPreview) messagePreview else "New encrypted message received"
        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle(senderTitle)
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(replyAction)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: Throwable) {
        }
    }

    fun showIncomingCallNotification(
        context: Context,
        callId: String,
        callerName: String,
        callType: String
    ) {
        if (!hasNotificationPermission(context) || callId.isBlank()) return
        ensureChannels(context)

        val notifId = ((callId.hashCode() and 0x3fffffff) + 5000)
        val fullScreenIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, callId)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_ACCEPT_CALL
            putExtra(EXTRA_CALL_ID, callId)
        }
        val answerPendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 1,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_DECLINE_CALL
            putExtra(EXTRA_CALL_ID, callId)
        }
        val declinePendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callerPerson = Person.Builder()
            .setName(callerName.ifBlank { "ChatWave User" })
            .setImportant(true)
            .build()

        val label = if (callType == "video") "Incoming Video Call" else "Incoming Voice Call"
        val callStyle = NotificationCompat.CallStyle
            .forIncomingCall(callerPerson, declinePendingIntent, answerPendingIntent)
            .setIsVideo(callType == "video")

        val notification = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle(callerName.ifBlank { "ChatWave User" })
            .setContentText(label)
            .setStyle(callStyle)
            .addPerson(callerPerson)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: Throwable) {
        }
    }

    fun showOngoingCallNotification(
        context: Context,
        callId: String,
        peerName: String,
        callType: String
    ) {
        if (!hasNotificationPermission(context) || callId.isBlank()) return
        ensureChannels(context)

        val notifId = ((callId.hashCode() and 0x3fffffff) + 5000)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, callId)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hangupIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_HANGUP_CALL
            putExtra(EXTRA_CALL_ID, callId)
        }
        val hangupPendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 3,
            hangupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val callerPerson = Person.Builder()
            .setName(peerName.ifBlank { "ChatWave Call" })
            .setImportant(true)
            .build()
        val callStyle = NotificationCompat.CallStyle
            .forOngoingCall(callerPerson, hangupPendingIntent)
            .setIsVideo(callType == "video")

        val notification = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setStyle(callStyle)
            .addPerson(callerPerson)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(openPendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: Throwable) {
        }
    }

    fun cancelCallNotification(context: Context, callId: String) {
        if (callId.isBlank()) return
        try {
            val notifId = ((callId.hashCode() and 0x3fffffff) + 5000)
            NotificationManagerCompat.from(context).cancel(notifId)
        } catch (_: Throwable) {
        }
    }

    fun showAppUpdateNotification(
        context: Context,
        versionName: String,
        releaseNotes: String,
        downloadUrl: String
    ) {
        if (!hasNotificationPermission(context) || downloadUrl.isBlank()) return
        ensureChannels(context)

        val parsedUri = try { android.net.Uri.parse(downloadUrl.trim()) } catch (_: Throwable) { null } ?: return
        val browserIntent = Intent(Intent.ACTION_VIEW, parsedUri).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            8801,
            browserIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("ChatWave Update v$versionName Ready")
            .setContentText(releaseNotes.ifBlank { "Tap to download the latest APK update" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(releaseNotes))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(8801, notification)
        } catch (_: SecurityException) {
        }
    }
}
