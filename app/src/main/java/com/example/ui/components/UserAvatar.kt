package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.BitmapSafeUtils

data class AvatarPresetStyle(
    val id: String,
    val label: String,
    val colors: List<Color>,
    val icon: ImageVector
)

val FuturisticAvatarPresets = listOf(
    AvatarPresetStyle(
        id = "avatar_preset:cyber_bolt",
        label = "Cyber",
        colors = listOf(Color(0xFF06B6D4), Color(0xFF6366F1)),
        icon = Icons.Default.Bolt
    ),
    AvatarPresetStyle(
        id = "avatar_preset:aurora_star",
        label = "Aurora",
        colors = listOf(Color(0xFF10B981), Color(0xFF0EA5E9)),
        icon = Icons.Default.AutoAwesome
    ),
    AvatarPresetStyle(
        id = "avatar_preset:royal_prism",
        label = "Prism",
        colors = listOf(Color(0xFF8B5CF6), Color(0xFFEC4899)),
        icon = Icons.Default.Diamond
    ),
    AvatarPresetStyle(
        id = "avatar_preset:orbit_rocket",
        label = "Orbit",
        colors = listOf(Color(0xFFF59E0B), Color(0xFFEF4444)),
        icon = Icons.Default.RocketLaunch
    ),
    AvatarPresetStyle(
        id = "avatar_preset:matrix_shield",
        label = "Shield",
        colors = listOf(Color(0xFF14B8A6), Color(0xFF047857)),
        icon = Icons.Default.Shield
    ),
    AvatarPresetStyle(
        id = "avatar_preset:neon_wave",
        label = "Wave",
        colors = listOf(Color(0xFF3B82F6), Color(0xFFA855F7)),
        icon = Icons.Default.Waves
    )
)

@Composable
fun UserAvatar(
    name: String,
    photoUrl: String = "",
    size: Dp = 48.dp,
    isOnline: Boolean = false,
    isGroup: Boolean = false,
    isAi: Boolean = false,
    isVault: Boolean = false,
    modifier: Modifier = Modifier
) {
    val chatColors = LocalChatWaveColors.current
    val trimmedUrl = photoUrl.trim()
    val preset = remember(trimmedUrl) {
        if (trimmedUrl.startsWith("avatar_preset:")) {
            FuturisticAvatarPresets.firstOrNull { it.id == trimmedUrl }
        } else null
    }

    val isRemoteUrl = remember(trimmedUrl) {
        trimmedUrl.startsWith("http://", ignoreCase = true) ||
            trimmedUrl.startsWith("https://", ignoreCase = true) ||
            trimmedUrl.startsWith("content://", ignoreCase = true) ||
            trimmedUrl.startsWith("file://", ignoreCase = true)
    }

    val decodedBase64Bitmap = if (trimmedUrl.isBlank() || isRemoteUrl || preset != null) {
        null
    } else {
        BitmapSafeUtils.rememberBase64ImageBitmap(trimmedUrl, maxDim = 256)
    }

    var remoteFailed by remember(trimmedUrl) { mutableStateOf(false) }

    Box(modifier = modifier.size(size)) {
        val bgBrush = when {
            isAi -> Brush.linearGradient(listOf(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.tertiary))
            isVault -> Brush.linearGradient(listOf(Color(0xFF0EA5E9), Color(0xFF6366F1)))
            isGroup -> Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary))
            preset != null -> Brush.linearGradient(preset.colors)
            else -> Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer))
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(bgBrush),
            contentAlignment = Alignment.Center
        ) {
            when {
                isAi -> Icon(
                    imageVector = Icons.Default.SmartToy,
                    contentDescription = "ChatWave AI",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.55f)
                )
                isVault -> Icon(
                    imageVector = Icons.Default.Bookmark,
                    contentDescription = "Saved Vault",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.52f)
                )
                isGroup -> Icon(
                    imageVector = Icons.Default.Groups,
                    contentDescription = "Group Chat",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.55f)
                )
                preset != null -> Icon(
                    imageVector = preset.icon,
                    contentDescription = preset.label,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.54f)
                )
                decodedBase64Bitmap != null -> Image(
                    bitmap = decodedBase64Bitmap,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                isRemoteUrl && !remoteFailed -> AsyncImage(
                    model = trimmedUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    onError = { remoteFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
                else -> {
                    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "C"
                    Text(
                        text = initial,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = if (size >= 64.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium
                    )
                }
            }
        }

        if (isAi) {
            val aiPulse by rememberInfiniteTransition(label = "ai_ring").animateFloat(
                initialValue = 0.96f,
                targetValue = 1.06f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1600, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "ai_scale"
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .scale(aiPulse)
                    .border(
                        width = 1.8.dp,
                        brush = Brush.sweepGradient(
                            listOf(
                                Color(0xFF38BDF8),
                                Color(0xFFA855F7),
                                Color(0xFF22D3EE),
                                Color(0xFF38BDF8)
                            )
                        ),
                        shape = CircleShape
                    )
            )
        }

        if (isOnline && !isGroup && !isAi && !isVault) {
            val pulseTransition = rememberInfiniteTransition(label = "online_pulse")
            val pulseScale by pulseTransition.animateFloat(
                initialValue = 1.0f,
                targetValue = 1.55f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1400, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "online_scale"
            )
            val pulseAlpha by pulseTransition.animateFloat(
                initialValue = 0.65f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1400, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "online_alpha"
            )
            val dotSize = (size * 0.28f).coerceAtLeast(10.dp)
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .align(Alignment.BottomEnd)
                    .offset(x = (-1).dp, y = (-1).dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .scale(pulseScale)
                        .alpha(pulseAlpha)
                        .clip(CircleShape)
                        .background(chatColors.onlineIndicator)
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(CircleShape)
                        .background(chatColors.onlineIndicator)
                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                )
            }
        }
    }
}
