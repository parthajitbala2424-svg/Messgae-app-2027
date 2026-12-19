package com.example.call

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import androidx.annotation.RequiresApi

/**
 * Self-managed Android Telecom ConnectionService enabling SIM call coexistence,
 * native Call-Waiting hold/unhold, and Bluetooth/headset call controls.
 */
@RequiresApi(Build.VERSION_CODES.O)
class ChatWaveConnectionService : ConnectionService() {

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection {
        val extras = request?.extras
        val callerName = extras?.getString(EXTRA_CALLER_NAME) ?: "ChatWave Call"
        val isVideo = extras?.getBoolean(EXTRA_IS_VIDEO, false) ?: false
        return ChatWaveConnection(callerName, isVideo).apply {
            setRinging()
            activeConnection = this
        }
    }

    override fun onCreateOutgoingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection {
        val extras = request?.extras
        val peerName = extras?.getString(EXTRA_CALLER_NAME) ?: "ChatWave Call"
        val isVideo = extras?.getBoolean(EXTRA_IS_VIDEO, false) ?: false
        return ChatWaveConnection(peerName, isVideo).apply {
            setDialing()
            activeConnection = this
        }
    }

    override fun onCreateIncomingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ) {
        Log.w(TAG, "Incoming Telecom connection declined by system (SIM call active or busy)")
    }

    class ChatWaveConnection(
        private val peerName: String,
        private val isVideo: Boolean
    ) : Connection() {
        init {
            connectionProperties = PROPERTY_SELF_MANAGED
            connectionCapabilities = CAPABILITY_HOLD or CAPABILITY_SUPPORT_HOLD or CAPABILITY_MUTE
            audioModeIsVoip = true
            setAddress(Uri.fromParts("tel", peerName.take(24), null), TelecomManager.PRESENTATION_ALLOWED)
            setCallerDisplayName(peerName, TelecomManager.PRESENTATION_ALLOWED)
            if (isVideo) {
                videoState = android.telecom.VideoProfile.STATE_BIDIRECTIONAL
            }
        }

        override fun onAnswer() {
            setActive()
            onAnswerCallback?.invoke()
        }

        override fun onReject() {
            setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
            destroy()
            activeConnection = null
            onRejectCallback?.invoke()
        }

        override fun onDisconnect() {
            setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
            destroy()
            activeConnection = null
            onHangupCallback?.invoke()
        }

        override fun onHold() {
            setOnHold()
            onHoldChangedCallback?.invoke(true)
        }

        override fun onUnhold() {
            setActive()
            onHoldChangedCallback?.invoke(false)
        }

        override fun onShowIncomingCallUi() {
            // In-app CallOverlayDialog / CallStyle notification handles UI rendering
        }
    }

    companion object {
        private const val TAG = "ChatWaveTelecom"
        private const val ACCOUNT_ID = "chatwave_voip_account"
        const val EXTRA_CALLER_NAME = "extra_caller_name"
        const val EXTRA_IS_VIDEO = "extra_is_video"

        @Volatile var activeConnection: ChatWaveConnection? = null
        @Volatile var onAnswerCallback: (() -> Unit)? = null
        @Volatile var onRejectCallback: (() -> Unit)? = null
        @Volatile var onHangupCallback: (() -> Unit)? = null
        @Volatile var onHoldChangedCallback: ((Boolean) -> Unit)? = null

        fun registerPhoneAccount(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            try {
                val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return
                val handle = accountHandle(context)
                val account = PhoneAccount.builder(handle, "ChatWave Calls")
                    .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                    .build()
                tm.registerPhoneAccount(account)
            } catch (t: Throwable) {
                Log.w(TAG, "registerPhoneAccount skipped: ${t.message}")
            }
        }

        fun reportIncomingCall(context: Context, callerName: String, isVideo: Boolean) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            try {
                registerPhoneAccount(context)
                val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return
                val extras = Bundle().apply {
                    putString(EXTRA_CALLER_NAME, callerName)
                    putBoolean(EXTRA_IS_VIDEO, isVideo)
                }
                tm.addNewIncomingCall(accountHandle(context), extras)
            } catch (t: Throwable) {
                Log.w(TAG, "reportIncomingCall fallback: ${t.message}")
            }
        }

        fun markCallHeld(held: Boolean) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            try {
                val conn = activeConnection ?: return
                if (held) conn.setOnHold() else conn.setActive()
            } catch (_: Throwable) {}
        }

        fun endActiveCall() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            try {
                activeConnection?.setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
                activeConnection?.destroy()
                activeConnection = null
            } catch (_: Throwable) {}
        }

        private fun accountHandle(context: Context): PhoneAccountHandle =
            PhoneAccountHandle(
                ComponentName(context, ChatWaveConnectionService::class.java),
                ACCOUNT_ID
            )
    }
}
