package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.ChatCacheRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class StorageBreakdown(
    val tempCacheBytes: Long = 0L,
    val offlineDbBytes: Long = 0L,
    val backupFilesBytes: Long = 0L,
    val wallpaperBytes: Long = 0L
) {
    val totalBytes: Long get() = tempCacheBytes + offlineDbBytes + backupFilesBytes + wallpaperBytes
}

private fun formatBytesReadable(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    return if (kb < 1024.0) {
        "${kb.toInt().coerceAtLeast(1)} KB"
    } else {
        "%.2f MB".format(kb / 1024.0)
    }
}

private fun folderSize(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    if (dir.isFile) return dir.length()
    return dir.listFiles()?.sumOf { folderSize(it) } ?: 0L
}

private suspend fun scanStorage(context: Context): StorageBreakdown = withContext(Dispatchers.IO) {
    val cacheRepo = ChatCacheRepository(context)
    val tempBytes = folderSize(context.cacheDir)
    val offlineBytes = cacheRepo.getDatabaseSizeBytes()
    val filesDir = context.filesDir
    val backupBytes = filesDir.listFiles()
        ?.filter { it.name.contains("backup", ignoreCase = true) || it.name.endsWith(".json") }
        ?.sumOf { folderSize(it) } ?: 0L
    val wallpaperFile = File(filesDir, "chat_custom_wallpaper.jpg")
    val wallpaperBytes = if (wallpaperFile.exists()) wallpaperFile.length() else 0L
    StorageBreakdown(
        tempCacheBytes = tempBytes,
        offlineDbBytes = offlineBytes,
        backupFilesBytes = backupBytes,
        wallpaperBytes = wallpaperBytes
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageManagerSheet(
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var breakdown by remember { mutableStateOf(StorageBreakdown()) }
    var isScanning by remember { mutableStateOf(true) }

    suspend fun refresh() {
        isScanning = true
        breakdown = scanStorage(context)
        isScanning = false
    }

    LaunchedEffect(Unit) {
        refresh()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SdStorage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Storage & Cache Manager", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (isScanning) "Calculating usage..." else "Total App Storage: ${formatBytesReadable(breakdown.totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StorageRow("Temp Media, PDF & Voice Cache", formatBytesReadable(breakdown.tempCacheBytes))
                    HorizontalDivider()
                    StorageRow("Offline Message Room DB", formatBytesReadable(breakdown.offlineDbBytes))
                    HorizontalDivider()
                    StorageRow("Local Backups & Wallpapers", formatBytesReadable(breakdown.backupFilesBytes + breakdown.wallpaperBytes))
                }
            }

            Button(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            context.cacheDir?.listFiles()?.forEach { it.deleteRecursively() }
                        }
                        refresh()
                        onFeedback("Temporary media & voice cache cleared!")
                    }
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Clear Temp Cache (${formatBytesReadable(breakdown.tempCacheBytes)})", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        ChatCacheRepository(context).clearAllCache()
                        refresh()
                        onFeedback("Offline Room message cache cleared!")
                    }
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Clear Offline Message DB (${formatBytesReadable(breakdown.offlineDbBytes)})")
            }
        }
    }
}

@Composable
private fun StorageRow(label: String, sizeText: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(sizeText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
}
