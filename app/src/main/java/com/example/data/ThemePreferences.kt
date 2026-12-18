package com.example.data

import android.content.Context
import com.example.ui.theme.AppAppearanceConfig
import com.example.ui.theme.BubbleCornerStyle
import com.example.ui.theme.ChatWallpaperStyle
import com.example.ui.theme.ChatWaveThemePreset
import com.example.ui.theme.DarkModeOption

class ThemePreferences(context: Context) {
    private val prefs = context.getSharedPreferences("chatwave_appearance", Context.MODE_PRIVATE)

    fun load(): AppAppearanceConfig {
        val themeId = prefs.getString(KEY_THEME_ID, ChatWaveThemePreset.QUANTUM_AURORA.id) ?: ChatWaveThemePreset.QUANTUM_AURORA.id
        val darkModeId = prefs.getInt(KEY_DARK_MODE, DarkModeOption.SYSTEM.id)
        val amoled = prefs.getBoolean(KEY_AMOLED_BLACK, false)
        val wallpaperId = prefs.getString(KEY_WALLPAPER_ID, ChatWallpaperStyle.AURORA.id) ?: ChatWallpaperStyle.AURORA.id
        val bubbleId = prefs.getString(KEY_BUBBLE_ID, BubbleCornerStyle.TELEGRAM.id) ?: BubbleCornerStyle.TELEGRAM.id
        val fontScale = prefs.getFloat(KEY_FONT_SCALE, 1.0f).coerceIn(0.85f, 1.25f)
        val customPath = prefs.getString(KEY_CUSTOM_WALLPAPER_PATH, "") ?: ""
        val dim = prefs.getFloat(KEY_WALLPAPER_DIM, 0.30f).coerceIn(0.05f, 0.75f)

        return AppAppearanceConfig(
            themePreset = ChatWaveThemePreset.fromId(themeId),
            darkMode = DarkModeOption.fromId(darkModeId),
            amoledBlack = amoled,
            wallpaperStyle = ChatWallpaperStyle.fromId(wallpaperId),
            bubbleStyle = BubbleCornerStyle.fromId(bubbleId),
            messageFontScale = fontScale,
            customWallpaperPath = customPath,
            wallpaperDim = dim
        )
    }

    fun save(config: AppAppearanceConfig) {
        prefs.edit()
            .putString(KEY_THEME_ID, config.themePreset.id)
            .putInt(KEY_DARK_MODE, config.darkMode.id)
            .putBoolean(KEY_AMOLED_BLACK, config.amoledBlack)
            .putString(KEY_WALLPAPER_ID, config.wallpaperStyle.id)
            .putString(KEY_BUBBLE_ID, config.bubbleStyle.id)
            .putFloat(KEY_FONT_SCALE, config.messageFontScale)
            .putString(KEY_CUSTOM_WALLPAPER_PATH, config.customWallpaperPath)
            .putFloat(KEY_WALLPAPER_DIM, config.wallpaperDim)
            .apply()
    }

    companion object {
        private const val KEY_THEME_ID = "theme_id"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_AMOLED_BLACK = "amoled_black"
        private const val KEY_WALLPAPER_ID = "wallpaper_id"
        private const val KEY_BUBBLE_ID = "bubble_id"
        private const val KEY_FONT_SCALE = "font_scale"
        private const val KEY_CUSTOM_WALLPAPER_PATH = "custom_wallpaper_path"
        private const val KEY_WALLPAPER_DIM = "wallpaper_dim"
    }
}
