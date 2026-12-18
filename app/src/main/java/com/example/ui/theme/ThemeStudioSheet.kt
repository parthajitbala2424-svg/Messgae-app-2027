package com.example.ui.theme

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ChatWallpaperBackground
import com.example.util.BitmapSafeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeStudioSheet(
    config: AppAppearanceConfig,
    onConfigChange: (AppAppearanceConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val galleryWallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    BitmapSafeUtils.saveWallpaperFromUri(context, uri)
                }
                if (!savedPath.isNullOrBlank()) {
                    // Add cache-busting refresh if same path by copying or toggling path cleanly
                    onConfigChange(config.copy(customWallpaperPath = savedPath))
                    Toast.makeText(context, "Gallery chat wallpaper applied!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Could not load selected image", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text("Theme Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Customize colors, wallpaper, bubbles & dark mode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Live Mini Chat Preview
            LiveThemePreviewCard()

            // 1. Color Theme Presets
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Color Theme (${config.themePreset.title})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(ChatWaveThemePreset.entries) { preset ->
                        val selected = preset == config.themePreset
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(76.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onConfigChange(config.copy(themePreset = preset)) }
                                .padding(vertical = 6.dp, horizontal = 4.dp)
                                .testTag("theme_preset_${preset.id}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(listOf(preset.swatchPrimary, preset.swatchSecondary))
                                    )
                                    .then(
                                        if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = preset.title.substringBefore(" "),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 2. Appearance Mode (System / Light / Dark + AMOLED Black)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Appearance Mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DarkModeOption.entries.forEach { option ->
                        val selected = config.darkMode == option
                        FilterChip(
                            selected = selected,
                            onClick = { onConfigChange(config.copy(darkMode = option)) },
                            label = { Text(option.label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onConfigChange(config.copy(amoledBlack = !config.amoledBlack)) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AMOLED True Black", fontWeight = FontWeight.Medium)
                        Text(
                            "Pure black dark mode for OLED displays",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.amoledBlack,
                        onCheckedChange = { onConfigChange(config.copy(amoledBlack = it)) }
                    )
                }
            }

            // 3. Chat Wallpaper Style + Gallery Custom Photo
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Chat Wallpaper", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ChatWallpaperStyle.entries) { style ->
                        FilterChip(
                            selected = config.customWallpaperPath.isBlank() && config.wallpaperStyle == style,
                            onClick = {
                                BitmapSafeUtils.clearSavedWallpaper(context)
                                onConfigChange(config.copy(wallpaperStyle = style, customWallpaperPath = ""))
                            },
                            label = { Text(style.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = {
                            galleryWallpaperPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (config.customWallpaperPath.isNotBlank()) "Change Gallery Photo" else "Set Photo from Gallery",
                            maxLines = 1
                        )
                    }

                    if (config.customWallpaperPath.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                BitmapSafeUtils.clearSavedWallpaper(context)
                                onConfigChange(config.copy(customWallpaperPath = ""))
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Reset Wallpaper", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }
                }

                if (config.customWallpaperPath.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Wallpaper Dimming", style = MaterialTheme.typography.labelMedium)
                            Text("${(config.wallpaperDim * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = config.wallpaperDim,
                            onValueChange = { onConfigChange(config.copy(wallpaperDim = it)) },
                            valueRange = 0.05f..0.75f
                        )
                    }
                }
            }

            // 4. Message Bubble Style
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Message Bubble Style", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BubbleCornerStyle.entries.forEach { style ->
                        FilterChip(
                            selected = config.bubbleStyle == style,
                            onClick = { onConfigChange(config.copy(bubbleStyle = style)) },
                            label = { Text(style.label, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 5. Message Font Size
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val sizeLabel = when {
                    config.messageFontScale < 0.95f -> "Compact"
                    config.messageFontScale > 1.08f -> "Large"
                    else -> "Standard"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Message Text Size", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(sizeLabel, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                Slider(
                    value = config.messageFontScale,
                    onValueChange = { onConfigChange(config.copy(messageFontScale = it)) },
                    valueRange = 0.85f..1.25f,
                    steps = 3
                )
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun LiveThemePreviewCard() {
    val chatColors = LocalChatWaveColors.current
    val radius = chatColors.bubbleStyle.radiusDp.dp

    Card(
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        ChatWallpaperBackground(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = radius, topEnd = radius, bottomEnd = radius, bottomStart = 4.dp),
                    color = chatColors.incomingBubble,
                    tonalElevation = 1.dp,
                    modifier = Modifier.align(Alignment.Start)
                ) {
                    Text(
                        text = "Hey! Love the new ChatWave look!",
                        fontSize = (14f * chatColors.messageFontScale).sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.End)
                        .clip(RoundedCornerShape(topStart = radius, topEnd = radius, bottomStart = radius, bottomEnd = 4.dp))
                        .background(
                            Brush.horizontalGradient(listOf(chatColors.outgoingBubble, chatColors.outgoingBubbleEnd))
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Customizable themes & live polls!",
                            fontSize = (14f * chatColors.messageFontScale).sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.DoneAll,
                            contentDescription = null,
                            tint = chatColors.readTick,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}
