package com.example.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.NotificationSettingsConfig
import com.example.data.RingtonePreset
import com.example.data.SoundThemePreset
import com.example.data.TurnConfigPreferences
import com.example.data.TurnServerConfig
import com.example.util.ChatNotificationHelper
import com.example.util.SoundEffectsEngine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSoundStudioSheet(
    config: NotificationSettingsConfig,
    onUpdateConfig: (NotificationSettingsConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var hasNotifPerm by remember { mutableStateOf(ChatNotificationHelper.hasNotificationPermission(context)) }
    var previewingRingtone by remember { mutableStateOf<RingtonePreset?>(null) }
    val turnPrefs = remember { TurnConfigPreferences(context) }
    var turnConfig by remember { mutableStateOf(turnPrefs.load()) }
    var showCustomTurnFields by remember { mutableStateOf(turnConfig.customTurnUrl.isNotBlank()) }
    var turnSavedFeedback by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
    }

    DisposableEffect(Unit) {
        onDispose {
            SoundEffectsEngine.stopRingtone()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            SoundEffectsEngine.stopRingtone()
            onDismiss()
        },
        sheetState = sheetState
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Notifications & Sound Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                "Custom chimes, call ringtones & background live sync",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = {
                        SoundEffectsEngine.stopRingtone()
                        onDismiss()
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
            }

            if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.NotificationsOff, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("System Notifications Disabled", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                                Text(
                                    "Allow notification permission so calls & background chats alert you.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Button(onClick = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                                Text("Allow")
                            }
                        }
                    }
                }
            }

            item {
                Text("Message Alert Chimes (Tap to Preview)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(SoundThemePreset.entries) { preset ->
                        val selected = config.soundPreset == preset
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .width(154.dp)
                                .clickable {
                                    onUpdateConfig(config.copy(soundPreset = preset))
                                    SoundEffectsEngine.playNotificationChime(context, preset, config.vibrationEnabled)
                                }
                                .testTag("sound_preset_${preset.name.lowercase()}")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Icon(
                                        imageVector = if (preset == SoundThemePreset.SILENT) Icons.Default.VolumeOff else Icons.Default.MusicNote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    if (selected) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(preset.label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text(preset.tagline, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                            }
                        }
                    }
                }
            }

            item {
                Text("Voice & Video Call Ringtone", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(RingtonePreset.entries) { ring ->
                        val selected = config.ringtonePreset == ring
                        val playing = previewingRingtone == ring
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .width(156.dp)
                                .clickable {
                                    onUpdateConfig(config.copy(ringtonePreset = ring))
                                    if (playing) {
                                        previewingRingtone = null
                                        SoundEffectsEngine.stopRingtone()
                                    } else {
                                        previewingRingtone = ring
                                        SoundEffectsEngine.startRingtone(context, ring, config.vibrationEnabled)
                                    }
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Icon(
                                        imageVector = if (playing) Icons.Default.StopCircle else Icons.Default.RingVolume,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    if (selected) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(ring.label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text(if (playing) "Playing preview (tap to stop)" else ring.tagline, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingSwitchRow(
                            icon = Icons.Default.Sync,
                            title = "Background Live Monitor",
                            subtitle = "Keep catching incoming messages & calls when app is minimized",
                            checked = config.backgroundAlertsEnabled,
                            onCheckedChange = { onUpdateConfig(config.copy(backgroundAlertsEnabled = it)) }
                        )
                        HorizontalDivider()
                        SettingSwitchRow(
                            icon = Icons.Default.Notifications,
                            title = "Dynamic Floating Pop-Up Banner",
                            subtitle = "Show sleek top alert banner while using another chat",
                            checked = config.inAppBannerEnabled,
                            onCheckedChange = { onUpdateConfig(config.copy(inAppBannerEnabled = it)) }
                        )
                        HorizontalDivider()
                        SettingSwitchRow(
                            icon = Icons.Default.GraphicEq,
                            title = "Interactive Send & Receive SFX",
                            subtitle = "Play crisp acoustic pop when sending or receiving texts",
                            checked = config.sendReceiveSfxEnabled,
                            onCheckedChange = { onUpdateConfig(config.copy(sendReceiveSfxEnabled = it)) }
                        )
                        HorizontalDivider()
                        SettingSwitchRow(
                            icon = Icons.Default.Vibration,
                            title = "Custom Haptic Pulse",
                            subtitle = "Rhythmic vibration pattern on alerts & calls",
                            checked = config.vibrationEnabled,
                            onCheckedChange = { onUpdateConfig(config.copy(vibrationEnabled = it)) }
                        )
                        HorizontalDivider()
                        SettingSwitchRow(
                            icon = Icons.Default.Visibility,
                            title = "Show Message Content in Alerts",
                            subtitle = "Hide message text on lock screen if switched off",
                            checked = config.showMessagePreviewInNotif,
                            onCheckedChange = { onUpdateConfig(config.copy(showMessagePreviewInNotif = it)) }
                        )
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Router, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Call Network & TURN Relay", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Improves video/audio call connection across mobile data & strict firewalls",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        SettingSwitchRow(
                            icon = Icons.Default.Security,
                            title = "Strict TURN Relay Mode",
                            subtitle = "Force encrypted relay routing when P2P UDP is blocked",
                            checked = turnConfig.relayOnlyMode,
                            onCheckedChange = { enabled ->
                                val next = turnConfig.copy(relayOnlyMode = enabled)
                                turnConfig = next
                                turnPrefs.save(next)
                            }
                        )
                        SettingSwitchRow(
                            icon = Icons.Default.Dns,
                            title = "Use Custom TURN Server",
                            subtitle = "Add your own coturn / Metered / Twilio relay URL",
                            checked = showCustomTurnFields,
                            onCheckedChange = { expanded ->
                                showCustomTurnFields = expanded
                                if (!expanded) {
                                    val cleared = turnConfig.copy(customTurnUrl = "", username = "", password = "")
                                    turnConfig = cleared
                                    turnPrefs.save(cleared)
                                }
                            }
                        )
                        if (showCustomTurnFields) {
                            OutlinedTextField(
                                value = turnConfig.customTurnUrl,
                                onValueChange = {
                                    turnConfig = turnConfig.copy(customTurnUrl = it)
                                    turnSavedFeedback = false
                                },
                                label = { Text("TURN URI (e.g. turn:host:3478)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = turnConfig.username,
                                    onValueChange = {
                                        turnConfig = turnConfig.copy(username = it)
                                        turnSavedFeedback = false
                                    },
                                    label = { Text("Username") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = turnConfig.password,
                                    onValueChange = {
                                        turnConfig = turnConfig.copy(password = it)
                                        turnSavedFeedback = false
                                    },
                                    label = { Text("Password") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Button(
                                onClick = {
                                    turnPrefs.save(turnConfig)
                                    turnSavedFeedback = true
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (turnSavedFeedback) "TURN Relay Saved ✓" else "Save Custom TURN Server")
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
