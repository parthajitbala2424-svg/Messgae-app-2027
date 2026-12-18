package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Foreground Service with foregroundServiceType="mediaProjection" required on Android 10-16
 * before invoking MediaProjectionManager.getMediaProjection() / ScreenCapturerAndroid.
 */
class ScreenShareService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            _isForegroundReady.value = true
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to enter mediaProjection foreground mode: ${t.message}", t)
            _isForegroundReady.value = false
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        _isForegroundReady.value = false
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Live Screen Sharing",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Active while sharing your screen in a ChatWave call or meeting"
            setShowBadge(false)
        }
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val tapIntent = PendingIntent.getActivity(
            this,
            901,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("ChatWave Screen Share Active")
            .setContentText("Your screen is being streamed live")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(tapIntent)
            .build()
    }

    companion object {
        private const val TAG = "ScreenShareService"
        private const val CHANNEL_ID = "chatwave_screen_share"
        private const val NOTIFICATION_ID = 9055

        private val _isForegroundReady = MutableStateFlow(false)
        val isForegroundReady: StateFlow<Boolean> = _isForegroundReady.asStateFlow()

        fun start(context: Context) {
            try {
                _isForegroundReady.value = false
                ContextCompat.startForegroundService(context, Intent(context, ScreenShareService::class.java))
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to start ScreenShareService: ${t.message}", t)
            }
        }

        fun stop(context: Context) {
            try {
                _isForegroundReady.value = false
                context.stopService(Intent(context, ScreenShareService::class.java))
            } catch (_: Throwable) {}
        }
    }
}
