package com.example.data

import android.content.Context

class AppLockPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("chatwave_app_lock", Context.MODE_PRIVATE)

    fun isLockEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false) && getPin().length == 4

    fun getPin(): String = prefs.getString(KEY_PIN, "") ?: ""

    fun enablePin(pin: String) {
        if (pin.length == 4 && pin.all { it.isDigit() }) {
            prefs.edit()
                .putString(KEY_PIN, pin)
                .putBoolean(KEY_ENABLED, true)
                .apply()
        }
    }

    fun disableLock() {
        prefs.edit()
            .putBoolean(KEY_ENABLED, false)
            .remove(KEY_PIN)
            .apply()
    }

    fun verifyPin(input: String): Boolean = getPin() == input

    companion object {
        private const val KEY_ENABLED = "lock_enabled"
        private const val KEY_PIN = "lock_pin"
    }
}
