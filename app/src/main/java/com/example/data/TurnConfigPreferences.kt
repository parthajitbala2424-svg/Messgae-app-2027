package com.example.data

import android.content.Context

data class TurnServerConfig(
    val customTurnUrl: String = "",
    val username: String = "",
    val password: String = "",
    val relayOnlyMode: Boolean = false
)

class TurnConfigPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("chatwave_turn_config", Context.MODE_PRIVATE)

    fun load(): TurnServerConfig {
        return TurnServerConfig(
            customTurnUrl = prefs.getString(KEY_TURN_URL, "") ?: "",
            username = prefs.getString(KEY_TURN_USER, "") ?: "",
            password = prefs.getString(KEY_TURN_PASS, "") ?: "",
            relayOnlyMode = prefs.getBoolean(KEY_RELAY_ONLY, false)
        )
    }

    fun save(config: TurnServerConfig) {
        prefs.edit()
            .putString(KEY_TURN_URL, config.customTurnUrl.trim())
            .putString(KEY_TURN_USER, config.username.trim())
            .putString(KEY_TURN_PASS, config.password)
            .putBoolean(KEY_RELAY_ONLY, config.relayOnlyMode)
            .apply()
    }

    companion object {
        private const val KEY_TURN_URL = "turn_url"
        private const val KEY_TURN_USER = "turn_user"
        private const val KEY_TURN_PASS = "turn_pass"
        private const val KEY_RELAY_ONLY = "relay_only"
    }
}
