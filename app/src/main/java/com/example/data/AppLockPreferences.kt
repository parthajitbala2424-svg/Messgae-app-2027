package com.example.data

import android.content.Context
import androidx.biometric.BiometricManager

enum class PinVerifyResult {
    NONE,
    PRIMARY,
    DECOY
}

class AppLockPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("chatwave_app_lock", Context.MODE_PRIVATE)

    fun isLockEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false) && getPin().length == 4

    fun isBiometricEnabled(): Boolean = prefs.getBoolean(KEY_BIOMETRIC, false) && isLockEnabled()

    fun getPin(): String = prefs.getString(KEY_PIN, "") ?: ""

    fun getDecoyPin(): String = prefs.getString(KEY_DECOY_PIN, "") ?: ""

    fun hasDecoyPin(): Boolean = getDecoyPin().length == 4

    fun getAutoLockTimeoutSec(): Int = prefs.getInt(KEY_AUTO_LOCK_SEC, 30)

    fun setAutoLockTimeoutSec(seconds: Int) {
        prefs.edit().putInt(KEY_AUTO_LOCK_SEC, seconds).apply()
    }

    fun enablePin(pin: String, useBiometric: Boolean = isBiometricEnabled(), decoyPin: String = getDecoyPin()) {
        if (pin.length == 4 && pin.all { it.isDigit() }) {
            val edit = prefs.edit()
                .putString(KEY_PIN, pin)
                .putBoolean(KEY_ENABLED, true)
                .putBoolean(KEY_BIOMETRIC, useBiometric)
            if (decoyPin.length == 4 && decoyPin.all { it.isDigit() } && decoyPin != pin) {
                edit.putString(KEY_DECOY_PIN, decoyPin)
            } else if (decoyPin.isBlank()) {
                edit.remove(KEY_DECOY_PIN)
            }
            edit.apply()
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
            .remove(KEY_DECOY_PIN)
            .apply()
    }

    fun verifyPin(input: String): Boolean = getPin() == input

    fun verifyPinMode(input: String): PinVerifyResult = when {
        input.length != 4 -> PinVerifyResult.NONE
        getPin() == input -> PinVerifyResult.PRIMARY
        getDecoyPin().length == 4 && getDecoyPin() == input -> PinVerifyResult.DECOY
        else -> PinVerifyResult.NONE
    }

    fun getLockedChatIds(): Set<String> =
        prefs.getStringSet(KEY_LOCKED_CHATS, emptySet())?.toSet() ?: emptySet()

    fun toggleChatLock(chatId: String): Set<String> {
        val current = getLockedChatIds().toMutableSet()
        if (chatId in current) current.remove(chatId) else current.add(chatId)
        prefs.edit().putStringSet(KEY_LOCKED_CHATS, current).apply()
        return current
    }

    fun getAppLanguage(): String = prefs.getString(KEY_LANGUAGE, "en") ?: "en"

    fun setAppLanguage(lang: String) {
        prefs.edit().putString(KEY_LANGUAGE, lang).apply()
    }

    fun isScreenSecurityEnabled(): Boolean = prefs.getBoolean(KEY_SCREEN_SECURITY, false)

    fun setScreenSecurityEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SCREEN_SECURITY, enabled).apply()
    }

    fun isIncognitoPreviewEnabled(): Boolean = prefs.getBoolean(KEY_INCOGNITO_PREVIEW, false)

    fun setIncognitoPreviewEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_INCOGNITO_PREVIEW, enabled).apply()
    }

    fun isFocusModeEnabled(): Boolean = prefs.getBoolean(KEY_FOCUS_MODE, false)

    fun setFocusModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FOCUS_MODE, enabled).apply()
    }

    fun isPeerSafetyVerified(peerUid: String, safetyCode: String): Boolean {
        if (peerUid.isBlank() || safetyCode.isBlank()) return false
        return prefs.getString("e2ee_verified_$peerUid", "") == safetyCode
    }

    fun setPeerSafetyVerified(peerUid: String, safetyCode: String, verified: Boolean) {
        if (peerUid.isBlank()) return
        prefs.edit().apply {
            if (verified && safetyCode.isNotBlank()) putString("e2ee_verified_$peerUid", safetyCode)
            else remove("e2ee_verified_$peerUid")
        }.apply()
    }

    companion object {
        private const val KEY_ENABLED = "lock_enabled"
        private const val KEY_PIN = "lock_pin"
        private const val KEY_DECOY_PIN = "lock_decoy_pin"
        private const val KEY_BIOMETRIC = "lock_biometric"
        private const val KEY_AUTO_LOCK_SEC = "auto_lock_sec"
        private const val KEY_LOCKED_CHATS = "locked_chat_ids"
        private const val KEY_LANGUAGE = "app_language"
        private const val KEY_SCREEN_SECURITY = "screen_security_flag_secure"
        private const val KEY_INCOGNITO_PREVIEW = "incognito_hidden_previews"
        private const val KEY_FOCUS_MODE = "focus_quiet_hours_mode"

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
