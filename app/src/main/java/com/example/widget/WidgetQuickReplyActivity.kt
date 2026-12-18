package com.example.widget

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.lifecycleScope
import com.example.data.ChatRepository
import com.example.data.ThemePreferences
import com.example.ui.theme.MyApplicationTheme
import com.example.util.ChatNotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class WidgetQuickReplyActivity : ComponentActivity() {
    companion object {
        const val EXTRA_PREVIEW_TEXT = "extra_widget_preview_text"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val chatId = intent?.getStringExtra(ChatNotificationHelper.EXTRA_CHAT_ID).orEmpty()
        val chatTitle = intent?.getStringExtra(ChatNotificationHelper.EXTRA_CHAT_TITLE).orEmpty().ifBlank { "ChatWave" }
        val lastPreview = intent?.getStringExtra(EXTRA_PREVIEW_TEXT).orEmpty()

        val user = Firebase.auth.currentUser
        if (user == null || chatId.isBlank()) {
            Toast.makeText(this, "Open ChatWave and sign in to reply.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val chatRepository = ChatRepository(applicationContext)
        val appearance = ThemePreferences(applicationContext).load()
        val senderName = WidgetSnapshotPrefs.loadUserName(applicationContext)
            .ifBlank { user.displayName ?: user.email?.substringBefore("@") ?: "ChatWave User" }

        setContent {
            MyApplicationTheme(appearanceConfig = appearance) {
                var replyText by remember { mutableStateOf("") }
                var isSending by remember { mutableStateOf(false) }

                Dialog(onDismissRequest = { if (!isSending) finish() }) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        tonalElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Quick Reply • $chatTitle",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (lastPreview.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = lastPreview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = replyText,
                                onValueChange = { replyText = it },
                                label = { Text("Type quick reply...") },
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    enabled = !isSending,
                                    onClick = { finish() },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Cancel")
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    enabled = !isSending && replyText.isNotBlank(),
                                    onClick = {
                                        val clean = replyText.trim()
                                        if (clean.isBlank()) return@Button
                                        isSending = true
                                        lifecycleScope.launch {
                                            try {
                                                chatRepository.sendMessage(
                                                    chatId = chatId,
                                                    senderId = user.uid,
                                                    senderName = senderName,
                                                    text = clean,
                                                    fileData = "",
                                                    fileName = "",
                                                    fileType = "text",
                                                    fileSize = 0L,
                                                    audioDurationSec = 0,
                                                    replyTo = null,
                                                    forwarded = false
                                                )
                                                WidgetSnapshotPrefs.updateLatestOutgoingMessage(applicationContext, chatId, clean)
                                                ChatWaveWidgetProvider.refreshAll(applicationContext)
                                                Toast.makeText(this@WidgetQuickReplyActivity, "Reply sent!", Toast.LENGTH_SHORT).show()
                                                finish()
                                            } catch (t: Throwable) {
                                                isSending = false
                                                Toast.makeText(
                                                    this@WidgetQuickReplyActivity,
                                                    "Send failed: ${t.localizedMessage ?: "Error"}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    if (isSending) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Send")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
