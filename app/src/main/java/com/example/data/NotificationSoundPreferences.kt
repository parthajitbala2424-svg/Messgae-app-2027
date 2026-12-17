package com.example.data

import android.content.Context

enum class SoundThemePreset(val label: String, val tagline: String) {
    CRYSTAL_DROP("Crystal Drop", "Bright glass harmonic chime"),
    COSMIC_PULSE("Cosmic Pulse", "Sci-fi dual synth shimmer"),
    SOFT_KALIMBA("Soft Kalimba", "Warm acoustic pluck"),
    GLASS_BELL("Glass Bell", "Crisp double bell sparkle"),
    CYBER_PING("Cyber Ping", "Futuristic emerald sonar"),
    SILENT("Silent", "No notification sound")
}

enum class RingtonePreset(val label: String, val tagline: String) {
    AURORA_WAVES("Aurora Waves", "Dreamy rising arpeggio"),
    DIGITAL_PULSE("Digital Pulse", "Clean modern ring cadence"),
    MARIMBA_FLOW("Marimba Flow", "Warm melodic cascade"),
    VIBRATE_ONLY("Vibrate Only", "Silent rhythmic pulses")
}

data class NotificationSettingsConfig(
    val soundPreset: SoundThemePreset = SoundThemePreset.CRYSTAL_DROP,
    val ringtonePreset: RingtonePreset = RingtonePreset.AURORA_WAVES,
    val vibrationEnabled: Boolean = true,
    val sendReceiveSfxEnabled: Boolean = true,
    val inAppBannerEnabled: Boolean = true,
    val backgroundAlertsEnabled: Boolean = true,
    val showMessagePreviewInNotif: Boolean = true
)

class NotificationSoundPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("chatwave_notif_sound", Context.MODE_PRIVATE)

    fun load(): NotificationSettingsConfig {
        val soundName = prefs.getString(KEY_SOUND_PRESET, SoundThemePreset.CRYSTAL_DROP.name)
        val ringName = prefs.getString(KEY_RINGTONE_PRESET, RingtonePreset.AURORA_WAVES.name)
        val soundPreset = SoundThemePreset.entries.firstOrNull { it.name == soundName } ?: SoundThemePreset.CRYSTAL_DROP
        val ringtonePreset = RingtonePreset.entries.firstOrNull { it.name == ringName } ?: RingtonePreset.AURORA_WAVES
        return NotificationSettingsConfig(
            soundPreset = soundPreset,
            ringtonePreset = ringtonePreset,
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION, true),
            sendReceiveSfxEnabled = prefs.getBoolean(KEY_SFX, true),
            inAppBannerEnabled = prefs.getBoolean(KEY_IN_APP_BANNER, true),
            backgroundAlertsEnabled = prefs.getBoolean(KEY_BACKGROUND_ALERTS, true),
            showMessagePreviewInNotif = prefs.getBoolean(KEY_SHOW_PREVIEW, true)
        )
    }

    fun save(config: NotificationSettingsConfig) {
        prefs.edit()
            .putString(KEY_SOUND_PRESET, config.soundPreset.name)
            .putString(KEY_RINGTONE_PRESET, config.ringtonePreset.name)
            .putBoolean(KEY_VIBRATION, config.vibrationEnabled)
            .putBoolean(KEY_SFX, config.sendReceiveSfxEnabled)
            .putBoolean(KEY_IN_APP_BANNER, config.inAppBannerEnabled)
            .putBoolean(KEY_BACKGROUND_ALERTS, config.backgroundAlertsEnabled)
            .putBoolean(KEY_SHOW_PREVIEW, config.showMessagePreviewInNotif)
            .apply()
    }

    companion object {
        private const val KEY_SOUND_PRESET = "sound_preset"
        private const val KEY_RINGTONE_PRESET = "ringtone_preset"
        private const val KEY_VIBRATION = "vibration_enabled"
        private const val KEY_SFX = "sfx_enabled"
        private const val KEY_IN_APP_BANNER = "in_app_banner_enabled"
        private const val KEY_BACKGROUND_ALERTS = "background_alerts_enabled"
        private const val KEY_SHOW_PREVIEW = "show_preview_enabled"
    }
}
