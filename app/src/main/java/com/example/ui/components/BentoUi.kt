package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.HeadingFontFamily
import com.example.ui.theme.LocalChatWaveColors
import com.example.ui.theme.MonoFontFamily

/**
 * Curated vibrant color pairs for ChatWave's Colorful Bento Grid system.
 */
object BentoPalette {
    val VioletStart = Color(0xFF7C3AED)
    val VioletEnd = Color(0xFF4F46E5)

    val CyanStart = Color(0xFF06B6D4)
    val CyanEnd = Color(0xFF2563EB)

    val CoralStart = Color(0xFFF43F5E)
    val CoralEnd = Color(0xFFEC4899)

    val EmeraldStart = Color(0xFF10B981)
    val EmeraldEnd = Color(0xFF0D9488)

    val AmberStart = Color(0xFFF59E0B)
    val AmberEnd = Color(0xFFEA580C)

    val IndigoStart = Color(0xFF6366F1)
    val IndigoEnd = Color(0xFF8B5CF6)

    val TealStart = Color(0xFF14B8A6)
    val TealEnd = Color(0xFF0284C7)

    val RoseStart = Color(0xFFE11D48)
    val RoseEnd = Color(0xFFF97316)
}

/**
 * Signature colorful Bento card with soft gradient surface, glowing corner orb,
 * crisp luminous border, and strong typography.
 */
@Composable
fun BentoGradientCard(
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    icon: ImageVector,
    startColor: Color,
    endColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = 96.dp,
    solidVibrant: Boolean = false
) {
    val chatColors = LocalChatWaveColors.current
    val shape = RoundedCornerShape(24.dp)

    val bgBrush = if (solidVibrant) {
        Brush.linearGradient(listOf(startColor, endColor))
    } else if (chatColors.isDark) {
        Brush.linearGradient(
            listOf(
                startColor.copy(alpha = 0.30f),
                endColor.copy(alpha = 0.16f)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                startColor.copy(alpha = 0.18f),
                endColor.copy(alpha = 0.08f)
            )
        )
    }

    val borderBrush = Brush.linearGradient(
        listOf(
            if (solidVibrant) Color.White.copy(alpha = 0.38f) else startColor.copy(alpha = if (chatColors.isDark) 0.55f else 0.38f),
            if (solidVibrant) Color.White.copy(alpha = 0.12f) else endColor.copy(alpha = if (chatColors.isDark) 0.28f else 0.18f)
        )
    )

    val primaryText = if (solidVibrant) Color.White else MaterialTheme.colorScheme.onSurface
    val secondaryText = if (solidVibrant) Color.White.copy(alpha = 0.88f) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = shape,
        color = Color.Transparent,
        shadowElevation = if (solidVibrant) 6.dp else 2.dp,
        border = BorderStroke(1.dp, borderBrush),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(bgBrush)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            (if (solidVibrant) Color.White else startColor).copy(alpha = if (solidVibrant) 0.22f else 0.18f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.90f, size.height * 0.14f),
                        radius = size.maxDimension * 0.65f
                    )
                )
            }
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            if (solidVibrant) {
                                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.14f)))
                            } else {
                                Brush.linearGradient(listOf(startColor, endColor))
                            }
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (!badge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (solidVibrant) Color.White.copy(alpha = 0.22f) else startColor.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = badge,
                            fontFamily = MonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (solidVibrant) Color.White else startColor,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (minHeight > 110.dp) 18.dp else 10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontFamily = DisplayFontFamily,
                    fontSize = if (solidVibrant) 16.sp else 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp,
                        color = secondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Compact colorful Bento metric tile for live Home stats (Active / Unseen / Groups / Pinned).
 */
@Composable
fun BentoStatTile(
    count: Int,
    label: String,
    accent: Color,
    isActive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chatColors = LocalChatWaveColors.current
    val shape = RoundedCornerShape(18.dp)
    val bgColor = when {
        isActive -> accent
        chatColors.isDark -> accent.copy(alpha = 0.18f)
        else -> accent.copy(alpha = 0.12f)
    }
    Surface(
        shape = shape,
        color = bgColor,
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) Color.White.copy(alpha = 0.45f) else accent.copy(alpha = 0.32f)
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = count.toString(),
                fontFamily = MonoFontFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = if (isActive) Color.White else accent,
                maxLines = 1
            )
            Text(
                text = label,
                fontFamily = HeadingFontFamily,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isActive) Color.White.copy(alpha = 0.92f) else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Compact horizontal Bento tool card used in the Chat Box Bento Attachment Deck.
 */
@Composable
fun BentoCompactTile(
    label: String,
    icon: ImageVector,
    startColor: Color,
    endColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null
) {
    val chatColors = LocalChatWaveColors.current
    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, startColor.copy(alpha = if (chatColors.isDark) 0.44f else 0.28f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        startColor.copy(alpha = if (chatColors.isDark) 0.24f else 0.14f),
                        endColor.copy(alpha = if (chatColors.isDark) 0.14f else 0.06f)
                    )
                )
            )
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(startColor, endColor)))
                    .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = label,
                fontFamily = HeadingFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!caption.isNullOrBlank()) {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Slim colorful pill row tile used for stacked Bento right-hand slots.
 */
@Composable
fun BentoRowTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    startColor: Color,
    endColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chatColors = LocalChatWaveColors.current
    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, startColor.copy(alpha = if (chatColors.isDark) 0.48f else 0.30f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        startColor.copy(alpha = if (chatColors.isDark) 0.28f else 0.16f),
                        endColor.copy(alpha = if (chatColors.isDark) 0.15f else 0.08f)
                    )
                )
            )
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AuroraGradientIconOrb(
                icon = icon,
                startColor = startColor,
                endColor = endColor,
                size = 34.dp,
                iconSize = 18.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = DisplayFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
