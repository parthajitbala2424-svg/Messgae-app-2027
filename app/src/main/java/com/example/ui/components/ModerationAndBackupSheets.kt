package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.MediaAutoDownloadConfig
import com.example.util.LocalAppStrings

@Composable
fun ReportSpamDialog(
    targetName: String,
    onDismiss: () -> Unit,
    onSubmitReport: (reason: String, alsoBlock: Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    val reasons = listOf("Spam or scam", "Harassment / abuse", "Impersonation", "Inappropriate content", "Suspicious link")
    var selectedReason by remember { mutableStateOf(reasons.first()) }
    var extraNote by remember { mutableStateOf("") }
    var alsoBlock by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("${strings.reportLabel}: $targetName", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                reasons.forEach { reason ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedReason == reason, onClick = { selectedReason = reason })
                        Text(reason, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedTextField(
                    value = extraNote,
                    onValueChange = { extraNote = it.take(300) },
                    label = { Text("Details (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = alsoBlock, onCheckedChange = { alsoBlock = it })
                    Text("Also block this contact", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                onClick = {
                    val full = if (extraNote.isNotBlank()) "$selectedReason: ${extraNote.trim()}" else selectedReason
                    onSubmitReport(full, alsoBlock)
                    onDismiss()
                }
            ) {
                Text(strings.reportLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancelLabel) }
        }
    )
}

@Composable
fun EncryptedBackupDialog(
    onDismiss: () -> Unit,
    onCreateEncrypted: (passphrase: String) -> Unit,
    onPickEncryptedToRestore: (passphrase: String) -> Unit
) {
    val strings = LocalAppStrings.current
    var passphrase by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val validCreate = passphrase.length >= 6 && passphrase == confirm

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.EnhancedEncryption, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(strings.encryptedBackupTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Protects your backup archive with AES-256-GCM (PBKDF2). Keep this password safe — it cannot be recovered.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Backup Password (min 6 chars)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text("Confirm Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    enabled = passphrase.length >= 6,
                    onClick = {
                        onPickEncryptedToRestore(passphrase)
                        onDismiss()
                    }
                ) {
                    Text("Restore from .cwbackup.enc file")
                }
            }
        },
        confirmButton = {
            Button(
                enabled = validCreate,
                onClick = {
                    onCreateEncrypted(passphrase)
                    onDismiss()
                }
            ) {
                Text("Encrypt & Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancelLabel) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoDownloadSettingsSheet(
    current: MediaAutoDownloadConfig,
    onSave: (MediaAutoDownloadConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var cfg by remember(current) { mutableStateOf(current) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(strings.autoDownloadTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }

            Text("When connected on Wi-Fi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = cfg.wifiPhotos, onClick = { cfg = cfg.copy(wifiPhotos = !cfg.wifiPhotos) }, label = { Text("Photos") })
                FilterChip(selected = cfg.wifiAudio, onClick = { cfg = cfg.copy(wifiAudio = !cfg.wifiAudio) }, label = { Text("Audio") })
                FilterChip(selected = cfg.wifiVideos, onClick = { cfg = cfg.copy(wifiVideos = !cfg.wifiVideos) }, label = { Text("Videos") })
                FilterChip(selected = cfg.wifiDocuments, onClick = { cfg = cfg.copy(wifiDocuments = !cfg.wifiDocuments) }, label = { Text("Docs") })
            }

            Text("When using Mobile Data", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = cfg.mobilePhotos, onClick = { cfg = cfg.copy(mobilePhotos = !cfg.mobilePhotos) }, label = { Text("Photos") })
                FilterChip(selected = cfg.mobileAudio, onClick = { cfg = cfg.copy(mobileAudio = !cfg.mobileAudio) }, label = { Text("Audio") })
                FilterChip(selected = cfg.mobileVideos, onClick = { cfg = cfg.copy(mobileVideos = !cfg.mobileVideos) }, label = { Text("Videos") })
                FilterChip(selected = cfg.mobileDocuments, onClick = { cfg = cfg.copy(mobileDocuments = !cfg.mobileDocuments) }, label = { Text("Docs") })
            }

            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.noiseFilterTitle, fontWeight = FontWeight.SemiBold)
                    Text("Attach hardware NoiseSuppressor & EchoCanceler", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = cfg.noiseSuppressionEnabled,
                    onCheckedChange = { cfg = cfg.copy(noiseSuppressionEnabled = it) }
                )
            }

            Text("Smart Cache Auto-Limit: ${cfg.maxCacheMb} MB", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Slider(
                value = cfg.maxCacheMb.toFloat(),
                onValueChange = { cfg = cfg.copy(maxCacheMb = (it / 50f).toInt() * 50) },
                valueRange = 100f..1000f
            )

            Button(
                onClick = {
                    onSave(cfg)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text(strings.saveChanges, fontWeight = FontWeight.Bold)
            }
        }
    }
}
