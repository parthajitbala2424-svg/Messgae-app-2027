package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ChatWallpaperStyle
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.BitmapSafeUtils

@Composable
fun ChatWallpaperBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val chatColors = LocalChatWaveColors.current
    val baseColor = chatColors.chatWallpaper
    val accentColor = chatColors.chatWallpaperAccent
    val patternAlpha = if (chatColors.isDark) 0.10f else 0.08f
    val softGlowAlpha = if (chatColors.isDark) 0.16f else 0.12f

    val customBitmap = remember(chatColors.customWallpaperPath) {
        if (chatColors.customWallpaperPath.isNotBlank()) {
            BitmapSafeUtils.decodeFileSafe(chatColors.customWallpaperPath, maxDim = 1440)?.asImageBitmap()
        } else {
            null
        }
    }

    if (customBitmap != null) {
        Box(modifier = modifier.background(baseColor)) {
            Image(
                bitmap = customBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        if (chatColors.isDark) {
                            Color.Black.copy(alpha = chatColors.wallpaperDim.coerceIn(0.05f, 0.75f))
                        } else {
                            Color.Black.copy(alpha = (chatColors.wallpaperDim * 0.55f).coerceIn(0.02f, 0.45f))
                        }
                    )
            )
            content()
        }
        return
    }

    Box(
        modifier = modifier
            .background(baseColor)
            .drawBehind {
                when (chatColors.wallpaperStyle) {
                    ChatWallpaperStyle.AURORA -> {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = softGlowAlpha),
                                    baseColor.copy(alpha = 0f)
                                ),
                                center = Offset(size.width * 0.2f, size.height * 0.2f),
                                radius = size.maxDimension * 0.7f
                            )
                        )
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    chatColors.heroGradientEnd.copy(alpha = softGlowAlpha * 0.9f),
                                    baseColor.copy(alpha = 0f)
                                ),
                                center = Offset(size.width * 0.85f, size.height * 0.8f),
                                radius = size.maxDimension * 0.65f
                            )
                        )
                    }
                    ChatWallpaperStyle.DOODLE -> {
                        val step = 34.dp.toPx()
                        var row = 0
                        var y = step / 2f
                        while (y < size.height) {
                            var x = if (row % 2 == 0) step / 2f else step
                            while (x < size.width) {
                                drawCircle(
                                    color = accentColor.copy(alpha = patternAlpha),
                                    radius = if ((row + x.toInt()) % 3 == 0) 3.dp.toPx() else 1.8.dp.toPx(),
                                    center = Offset(x, y)
                                )
                                x += step
                            }
                            row++
                            y += step
                        }
                    }
                    ChatWallpaperStyle.WAVES -> {
                        val waveGap = 56.dp.toPx()
                        var y = waveGap
                        while (y < size.height + waveGap) {
                            val path = Path().apply {
                                moveTo(0f, y)
                                cubicTo(
                                    size.width * 0.3f, y - 24.dp.toPx(),
                                    size.width * 0.7f, y + 24.dp.toPx(),
                                    size.width, y
                                )
                            }
                            drawPath(
                                path = path,
                                color = accentColor.copy(alpha = patternAlpha * 1.1f),
                                style = Stroke(width = 2.dp.toPx())
                            )
                            y += waveGap
                        }
                    }
                    ChatWallpaperStyle.STARS -> {
                        val step = 48.dp.toPx()
                        var row = 0
                        var y = 20.dp.toPx()
                        while (y < size.height) {
                            var x = if (row % 2 == 0) 24.dp.toPx() else 48.dp.toPx()
                            while (x < size.width) {
                                val r = if (row % 2 == 0) 2.5.dp.toPx() else 1.5.dp.toPx()
                                drawCircle(
                                    color = accentColor.copy(alpha = patternAlpha * 1.3f),
                                    radius = r,
                                    center = Offset(x, y)
                                )
                                x += step
                            }
                            row++
                            y += step
                        }
                    }
                    ChatWallpaperStyle.STRIPES -> {
                        val step = 32.dp.toPx()
                        var x = -size.height
                        while (x < size.width) {
                            drawLine(
                                color = accentColor.copy(alpha = patternAlpha * 0.75f),
                                start = Offset(x, 0f),
                                end = Offset(x + size.height, size.height),
                                strokeWidth = 1.2.dp.toPx()
                            )
                            x += step
                        }
                    }
                    ChatWallpaperStyle.MINIMAL -> Unit
                }
            },
        content = content
    )
}
