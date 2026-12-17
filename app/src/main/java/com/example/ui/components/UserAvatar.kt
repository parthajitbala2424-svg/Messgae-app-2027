package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ui.theme.LocalChatWaveColors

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
    Box(modifier = modifier.size(size)) {
        val bgBrush = when {
            isAi -> Brush.linearGradient(listOf(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.tertiary))
            isVault -> Brush.linearGradient(listOf(Color(0xFF0EA5E9), Color(0xFF6366F1)))
            isGroup -> Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary))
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
                photoUrl.isNotBlank() -> AsyncImage(
                    model = photoUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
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

        if (isOnline && !isGroup && !isAi && !isVault) {
            Box(
                modifier = Modifier
                    .size(size * 0.28f)
                    .align(Alignment.BottomEnd)
                    .offset(x = (-1).dp, y = (-1).dp)
                    .clip(CircleShape)
                    .background(chatColors.onlineIndicator)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
    }
}
