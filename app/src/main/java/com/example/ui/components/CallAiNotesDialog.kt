package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun CallAiNotesDialog(
    sessionTitle: String,
    durationSec: Long,
    savedRecordingName: String?,
    initialContextNotes: String,
    initialAiResult: String?,
    onGenerateAiNotes: suspend (notes: String) -> String,
    onSendTasksToChat: (suspend (title: String, items: List<String>, fullText: String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var contextNotes by remember { mutableStateOf(initialContextNotes) }
    var aiOutput by remember { mutableStateOf(initialAiResult.orEmpty()) }
    var isGenerating by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isGenerating) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("AI Notes & Task List")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!savedRecordingName.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Recording Saved",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    "Downloads/ChatWave/Recordings/$savedRecordingName",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = contextNotes,
                    onValueChange = { contextNotes = it },
                    label = { Text("Key discussion points (EN / বাংলা)") },
                    placeholder = { Text("e.g., Launch on Friday, Rahul to share APK...") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        scope.launch {
                            isGenerating = true
                            aiOutput = onGenerateAiNotes(contextNotes)
                            isGenerating = false
                        }
                    },
                    enabled = !isGenerating,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    if (isGenerating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Generating Bilingual Notes...")
                    } else {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (aiOutput.isBlank()) "Generate BN + EN Notes & Tasks" else "Regenerate AI Notes")
                    }
                }

                if (aiOutput.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = aiOutput,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (aiOutput.isNotBlank()) {
                    TextButton(onClick = {
                        try {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Call AI Notes", aiOutput))
                            Toast.makeText(context, "Notes copied", Toast.LENGTH_SHORT).show()
                        } catch (_: Throwable) {}
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy")
                    }
                    if (onSendTasksToChat != null) {
                        Button(onClick = {
                            val tasks = extractTasksFromAiOutput(aiOutput)
                            scope.launch {
                                onSendTasksToChat("📝 $sessionTitle Tasks", tasks, aiOutput)
                                Toast.makeText(context, "Task checklist sent to chat!", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }
                        }) {
                            Icon(Icons.Default.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Send Tasks")
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isGenerating, onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

fun extractTasksFromAiOutput(raw: String): List<String> {
    val lines = raw.lines().map { it.trim() }
    val afterTasksIdx = lines.indexOfFirst { it.startsWith("TASKS", ignoreCase = true) }
    val candidateLines = if (afterTasksIdx >= 0) lines.drop(afterTasksIdx + 1) else lines
    val parsed = candidateLines
        .filter { it.startsWith("-") || it.startsWith("•") || it.matches(Regex("^\\d+\\..*")) }
        .map { it.removePrefix("-").removePrefix("•").replace(Regex("^\\d+\\."), "").trim() }
        .filter { it.isNotBlank() }
        .take(8)
    return parsed.ifEmpty { listOf("Follow up on call notes / কল নোট ফলো-আপ করুন") }
}
