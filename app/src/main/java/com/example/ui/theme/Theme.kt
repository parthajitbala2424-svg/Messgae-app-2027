package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class ChatWaveColors(
    val outgoingBubble: Color,
    val outgoingBubbleEnd: Color,
    val incomingBubble: Color,
    val chatWallpaper: Color,
    val chatWallpaperAccent: Color,
    val readTick: Color,
    val onlineIndicator: Color,
    val heroGradientStart: Color,
    val heroGradientEnd: Color,
    val wallpaperStyle: ChatWallpaperStyle,
    val bubbleStyle: BubbleCornerStyle,
    val messageFontScale: Float,
    val isDark: Boolean,
    val customWallpaperPath: String = "",
    val wallpaperDim: Float = 0.30f
)

val LocalChatWaveColors = staticCompositionLocalOf {
    val preset = ChatWaveThemePreset.EMERALD_PULSE
    ChatWaveColors(
        outgoingBubble = preset.lightOutgoingBubble,
        outgoingBubbleEnd = preset.lightOutgoingBubbleEnd,
        incomingBubble = Color.White,
        chatWallpaper = preset.lightWallpaper,
        chatWallpaperAccent = preset.lightPrimary,
        readTick = ReadTickBlue,
        onlineIndicator = OnlineGreen,
        heroGradientStart = preset.lightPrimary,
        heroGradientEnd = preset.lightSecondary,
        wallpaperStyle = ChatWallpaperStyle.AURORA,
        bubbleStyle = BubbleCornerStyle.TELEGRAM,
        messageFontScale = 1.0f,
        isDark = false,
        customWallpaperPath = "",
        wallpaperDim = 0.30f
    )
}

@Composable
fun MyApplicationTheme(
    appearanceConfig: AppAppearanceConfig = AppAppearanceConfig(),
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (appearanceConfig.darkMode) {
        DarkModeOption.SYSTEM -> systemDark
        DarkModeOption.LIGHT -> false
        DarkModeOption.DARK -> true
    }

    val preset = appearanceConfig.themePreset
    val colorScheme = if (useDark) {
        val bg = if (appearanceConfig.amoledBlack) Color(0xFF000000) else preset.darkBackground
        val surf = if (appearanceConfig.amoledBlack) Color(0xFF0A0A0C) else preset.darkSurface
        val surfVar = if (appearanceConfig.amoledBlack) Color(0xFF16181D) else preset.darkSurfaceVariant
        darkColorScheme(
            primary = preset.darkPrimary,
            onPrimary = preset.darkOnPrimary,
            primaryContainer = preset.darkPrimaryContainer,
            onPrimaryContainer = preset.darkOnPrimaryContainer,
            secondary = preset.darkSecondary,
            onSecondary = preset.darkOnPrimary,
            secondaryContainer = preset.darkSecondaryContainer,
            onSecondaryContainer = Color(0xFFF1F5F9),
            tertiary = preset.swatchSecondary,
            onTertiary = Color(0xFF0F172A),
            background = bg,
            surface = surf,
            surfaceVariant = surfVar,
            onBackground = Color(0xFFE9EDEF),
            onSurface = Color(0xFFE9EDEF),
            onSurfaceVariant = Color(0xFF94A3B8),
            outline = Color(0xFF334155),
            error = ErrorRed
        )
    } else {
        lightColorScheme(
            primary = preset.lightPrimary,
            onPrimary = preset.lightOnPrimary,
            primaryContainer = preset.lightPrimaryContainer,
            onPrimaryContainer = preset.lightOnPrimaryContainer,
            secondary = preset.lightSecondary,
            onSecondary = Color.White,
            secondaryContainer = preset.lightSecondaryContainer,
            onSecondaryContainer = Color(0xFF0F172A),
            tertiary = preset.swatchSecondary,
            onTertiary = Color.White,
            background = preset.lightBackground,
            surface = preset.lightSurface,
            surfaceVariant = preset.lightSurfaceVariant,
            onBackground = Color(0xFF0F172A),
            onSurface = Color(0xFF0F172A),
            onSurfaceVariant = Color(0xFF54656F),
            outline = Color(0xFFCBD5E1),
            error = ErrorRed
        )
    }

    val chatColors = if (useDark) {
        ChatWaveColors(
            outgoingBubble = preset.darkOutgoingBubble,
            outgoingBubbleEnd = preset.darkOutgoingBubbleEnd,
            incomingBubble = if (appearanceConfig.amoledBlack) Color(0xFF16181D) else preset.darkSurfaceVariant,
            chatWallpaper = if (appearanceConfig.amoledBlack) Color(0xFF000000) else preset.darkWallpaper,
            chatWallpaperAccent = preset.darkPrimary,
            readTick = ReadTickBlue,
            onlineIndicator = OnlineGreen,
            heroGradientStart = preset.darkPrimary,
            heroGradientEnd = preset.darkSecondary,
            wallpaperStyle = appearanceConfig.wallpaperStyle,
            bubbleStyle = appearanceConfig.bubbleStyle,
            messageFontScale = appearanceConfig.messageFontScale,
            isDark = true,
            customWallpaperPath = appearanceConfig.customWallpaperPath,
            wallpaperDim = appearanceConfig.wallpaperDim
        )
    } else {
        ChatWaveColors(
            outgoingBubble = preset.lightOutgoingBubble,
            outgoingBubbleEnd = preset.lightOutgoingBubbleEnd,
            incomingBubble = Color.White,
            chatWallpaper = preset.lightWallpaper,
            chatWallpaperAccent = preset.lightPrimary,
            readTick = ReadTickBlue,
            onlineIndicator = OnlineGreen,
            heroGradientStart = preset.lightPrimary,
            heroGradientEnd = preset.lightSecondary,
            wallpaperStyle = appearanceConfig.wallpaperStyle,
            bubbleStyle = appearanceConfig.bubbleStyle,
            messageFontScale = appearanceConfig.messageFontScale,
            isDark = false,
            customWallpaperPath = appearanceConfig.customWallpaperPath,
            wallpaperDim = appearanceConfig.wallpaperDim
        )
    }

    CompositionLocalProvider(LocalChatWaveColors provides chatColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
