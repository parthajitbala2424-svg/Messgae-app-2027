package com.example.data

import android.content.Context
import androidx.biometric.BiometricManager

class AppLockPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("chatwave_app_lock", Context.MODE_PRIVATE)

    fun isLockEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false) && getPin().length == 4

    fun isBiometricEnabled(): Boolean = prefs.getBoolean(KEY_BIOMETRIC, false) && isLockEnabled()

    fun getPin(): String = prefs.getString(KEY_PIN, "") ?: ""

    fun enablePin(pin: String, useBiometric: Boolean = isBiometricEnabled()) {
        if (pin.length == 4 && pin.all { it.isDigit() }) {
            prefs.edit()
                .putString(KEY_PIN, pin)
                .putBoolean(KEY_ENABLED, true)
                .putBoolean(KEY_BIOMETRIC, useBiometric)
                .apply()
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC, enabled).apply()
    }

    fun disableLock() {
        prefs.edit()
            .putBoolean(KEY_ENABLED, false)
            .putBoolean(KEY_BIOMETRIC, false)
            .remove(KEY_PIN)
            .apply()
    }

    fun verifyPin(input: String): Boolean = getPin() == input

    companion object {
        private const val KEY_ENABLED = "lock_enabled"
        private const val KEY_PIN = "lock_pin"
        private const val KEY_BIOMETRIC = "lock_biometric"

        fun isBiometricAvailable(context: Context): Boolean {
            return try {
                val mgr = BiometricManager.from(context)
                val status = mgr.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                status == BiometricManager.BIOMETRIC_SUCCESS
            } catch (_: Exception) {
                false
            }
        }
    }
}
