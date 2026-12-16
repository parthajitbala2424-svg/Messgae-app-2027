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
    val incomingBubble: Color,
    val chatWallpaper: Color,
    val readTick: Color,
    val onlineIndicator: Color
)

val LocalChatWaveColors = staticCompositionLocalOf {
    ChatWaveColors(
        outgoingBubble = OutgoingBubbleLight,
        incomingBubble = IncomingBubbleLight,
        chatWallpaper = ChatWallpaperLight,
        readTick = ReadTickBlue,
        onlineIndicator = OnlineGreen
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = DarkEmeraldPrimary,
    onPrimary = DarkOnEmeraldPrimary,
    primaryContainer = DarkEmeraldPrimaryContainer,
    onPrimaryContainer = DarkOnEmeraldPrimaryContainer,
    secondary = DarkSkySecondary,
    onSecondary = DarkOnSkySecondary,
    secondaryContainer = DarkSkySecondaryContainer,
    onSecondaryContainer = DarkOnSkySecondaryContainer,
    tertiary = IndigoTertiary,
    onTertiary = OnIndigoTertiary,
    background = DarkBackground,
    surface = DarkSurface,
    surfaceVariant = DarkSurfaceVariant,
    onBackground = DarkOnSurface,
    onSurface = DarkOnSurface,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    error = ErrorRed
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = OnEmeraldPrimary,
    primaryContainer = EmeraldPrimaryContainer,
    onPrimaryContainer = OnEmeraldPrimaryContainer,
    secondary = SkySecondary,
    onSecondary = OnSkySecondary,
    secondaryContainer = SkySecondaryContainer,
    onSecondaryContainer = OnSkySecondaryContainer,
    tertiary = IndigoTertiary,
    onTertiary = OnIndigoTertiary,
    tertiaryContainer = IndigoTertiaryContainer,
    onTertiaryContainer = OnIndigoTertiaryContainer,
    background = LightBackground,
    surface = LightSurface,
    surfaceVariant = LightSurfaceVariant,
    onBackground = LightOnSurface,
    onSurface = LightOnSurface,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    error = ErrorRed
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val chatColors = if (darkTheme) {
        ChatWaveColors(
            outgoingBubble = OutgoingBubbleDark,
            incomingBubble = IncomingBubbleDark,
            chatWallpaper = ChatWallpaperDark,
            readTick = ReadTickBlue,
            onlineIndicator = OnlineGreen
        )
    } else {
        ChatWaveColors(
            outgoingBubble = OutgoingBubbleLight,
            incomingBubble = IncomingBubbleLight,
            chatWallpaper = ChatWallpaperLight,
            readTick = ReadTickBlue,
            onlineIndicator = OnlineGreen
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
