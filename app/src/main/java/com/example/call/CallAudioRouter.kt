package com.example.call

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log

enum class CallAudioRoute(val label: String) {
    SPEAKER("Speaker"),
    EARPIECE("Phone"),
    BLUETOOTH("Bluetooth")
}

class CallAudioRouter(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var previousMode: Int = audioManager?.mode ?: AudioManager.MODE_NORMAL
    private var previousSpeaker: Boolean = audioManager?.isSpeakerphoneOn ?: false

    fun enterCallMode() {
        val am = audioManager ?: return
        try {
            previousMode = am.mode
            previousSpeaker = am.isSpeakerphoneOn
            am.mode = AudioManager.MODE_IN_COMMUNICATION
        } catch (t: Throwable) {
            Log.w("CallAudioRouter", "enterCallMode error: ${t.message}")
        }
    }

    fun hasBluetoothDevice(): Boolean {
        val am = audioManager ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.availableCommunicationDevices.any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                }
            } else {
                am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                }
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun applyRoute(route: CallAudioRoute) {
        val am = audioManager ?: return
        try {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val targetDevice = when (route) {
                    CallAudioRoute.SPEAKER -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    CallAudioRoute.EARPIECE -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                    CallAudioRoute.BLUETOOTH -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                    }
                }
                if (targetDevice != null) {
                    am.setCommunicationDevice(targetDevice)
                } else {
                    am.clearCommunicationDevice()
                    am.isSpeakerphoneOn = (route == CallAudioRoute.SPEAKER)
                }
            } else {
                @Suppress("DEPRECATION")
                when (route) {
                    CallAudioRoute.SPEAKER -> {
                        try { am.stopBluetoothSco() } catch (_: Throwable) {}
                        am.isBluetoothScoOn = false
                        am.isSpeakerphoneOn = true
                    }
                    CallAudioRoute.EARPIECE -> {
                        try { am.stopBluetoothSco() } catch (_: Throwable) {}
                        am.isBluetoothScoOn = false
                        am.isSpeakerphoneOn = false
                    }
                    CallAudioRoute.BLUETOOTH -> {
                        am.isSpeakerphoneOn = false
                        try { am.startBluetoothSco() } catch (_: Throwable) {}
                        am.isBluetoothScoOn = true
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w("CallAudioRouter", "applyRoute($route) failed: ${t.message}")
        }
    }

    fun nextRoute(current: CallAudioRoute): CallAudioRoute {
        val btAvailable = hasBluetoothDevice()
        return when (current) {
            CallAudioRoute.SPEAKER -> CallAudioRoute.EARPIECE
            CallAudioRoute.EARPIECE -> if (btAvailable) CallAudioRoute.BLUETOOTH else CallAudioRoute.SPEAKER
            CallAudioRoute.BLUETOOTH -> CallAudioRoute.SPEAKER
        }
    }

    fun release() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                run {
                    try { am.stopBluetoothSco() } catch (_: Throwable) {}
                    am.isBluetoothScoOn = false
                }
            }
            am.isSpeakerphoneOn = previousSpeaker
            am.mode = previousMode
        } catch (_: Throwable) {}
    }
}
