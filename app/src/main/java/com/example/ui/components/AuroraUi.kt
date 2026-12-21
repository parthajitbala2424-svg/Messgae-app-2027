package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalChatWaveColors

/**
 * Cohesive ambient radial aurora backdrop drawn behind main app surfaces so
 * screens feel atmospheric and layered rather than flat white/gray.
 */
@Composable
fun AmbientAuroraBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val chatColors = LocalChatWaveColors.current
    val baseBg = MaterialTheme.colorScheme.background
    val topGlowAlpha = if (chatColors.isDark) 0.16f else 0.09f
    val bottomGlowAlpha = if (chatColors.isDark) 0.14f else 0.07f
    val midGlowAlpha = if (chatColors.isDark) 0.09f else 0.045f

    Box(
        modifier = modifier
            .background(baseBg)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            chatColors.heroGradientStart.copy(alpha = topGlowAlpha),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.12f, size.height * 0.08f),
                        radius = size.maxDimension * 0.58f
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            chatColors.heroGradientEnd.copy(alpha = bottomGlowAlpha),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.92f, size.height * 0.36f),
                        radius = size.maxDimension * 0.52f
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            chatColors.heroGradientStart.copy(alpha = midGlowAlpha),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.25f, size.height * 0.88f),
                        radius = size.maxDimension * 0.55f
                    )
                )
            },
        content = content
    )
}

/**
 * Signature translucent glass card with crisp hairline border and subtle depth.
 */
@Composable
fun AuroraGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    accentBorder: Color? = null,
    tonalAlpha: Float = 0.88f,
    shadowElevation: Dp = 2.dp,
    content: @Composable () -> Unit
) {
    val chatColors = LocalChatWaveColors.current
    val cardColor = if (chatColors.isDark) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = (tonalAlpha * 0.62f).coerceIn(0.38f, 0.92f))
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = tonalAlpha.coerceIn(0.76f, 0.98f))
    }
    val borderBrush = if (accentBorder != null) {
        Brush.linearGradient(
            listOf(
                accentBorder.copy(alpha = if (chatColors.isDark) 0.55f else 0.42f),
                accentBorder.copy(alpha = if (chatColors.isDark) 0.18f else 0.14f)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = if (chatColors.isDark) 0.16f else 0.95f),
                MaterialTheme.colorScheme.outline.copy(alpha = if (chatColors.isDark) 0.22f else 0.18f)
            )
        )
    }

    Surface(
        modifier = modifier,
        shape = shape,
        color = cardColor,
        shadowElevation = shadowElevation,
        border = BorderStroke(1.dp, borderBrush),
        content = content
    )
}

/**
 * Small glowing gradient orb badge for Bento quick-launch tiles and hub rows.
 */
@Composable
fun AuroraGradientIconOrb(
    icon: ImageVector,
    startColor: Color,
    endColor: Color,
    size: Dp = 38.dp,
    iconSize: Dp = 19.dp,
    contentDescription: String? = null
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.34f))
            .background(Brush.linearGradient(listOf(startColor, endColor)))
            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(size * 0.34f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Crisp breathing live presence dot.
 */
@Composable
fun LivePulseDot(
    color: Color = Color(0xFF22C55E),
    size: Dp = 8.dp
) {
    val transition = rememberInfiniteTransition(label = "live_pulse_dot")
    val scale by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_dot_scale"
    )
    val alpha by transition.animateFloat(
        initialValue = 0.65f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_dot_alpha"
    )
    Box(
        modifier = Modifier.size(size + 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .scale(scale)
                .alpha(alpha)
                .clip(CircleShape)
                .background(color)
        )
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color)
        )
    }
}
