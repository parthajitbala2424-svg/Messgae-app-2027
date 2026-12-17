package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.UserProfile
import com.example.util.SocialBridge
import kotlinx.coroutines.launch

enum class ExternalChannel(val label: String, val accent: Color, val accentEnd: Color) {
    WHATSAPP("WhatsApp", Color(0xFF128C7E), Color(0xFF25D366)),
    INSTAGRAM("Instagram", Color(0xFFC13584), Color(0xFFF56040)),
    SMS("SMS / Messages", Color(0xFF0284C7), Color(0xFF38BDF8))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrossAppBridgeSheet(
    initialChannel: ExternalChannel = ExternalChannel.WHATSAPP,
    initialMessage: String = "",
    initialPhone: String = "",
    initialInstagram: String = "",
    allUsers: List<UserProfile>,
    onGenerateDraft: suspend (channel: String, topic: String) -> String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedChannel by remember { mutableStateOf(initialChannel) }
    var targetInput by remember(initialChannel, initialPhone, initialInstagram) {
        mutableStateOf(
            when (initialChannel) {
                ExternalChannel.INSTAGRAM -> initialInstagram
                else -> initialPhone
            }
        )
    }
    var messageBody by remember { mutableStateOf(initialMessage) }
    var aiTopicInput by remember { mutableStateOf("") }
    var isGenerating by remember { mutableStateOf(false) }

    val matchingContacts = remember(allUsers, selectedChannel) {
        when (selectedChannel) {
            ExternalChannel.INSTAGRAM -> allUsers.filter { it.instagramHandle.isNotBlank() }
            else -> allUsers.filter { it.phoneNumber.isNotBlank() }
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(selectedChannel.accent, selectedChannel.accentEnd))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (selectedChannel) {
                            ExternalChannel.WHATSAPP -> Icons.Default.Forum
                            ExternalChannel.INSTAGRAM -> Icons.Default.PhotoCamera
                            ExternalChannel.SMS -> Icons.Default.Sms
                        },
                        contentDescription = null,
                        tint = Color.White
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text("Omni-Send Messaging Hub", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Message directly on WhatsApp, Instagram & SMS",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Channel Picker
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExternalChannel.entries.forEach { channel ->
                    val active = channel == selectedChannel
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) channel.accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                        border = if (active) androidx.compose.foundation.BorderStroke(1.5.dp, channel.accent) else null,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                selectedChannel = channel
                                targetInput = when (channel) {
                                    ExternalChannel.INSTAGRAM -> initialInstagram
                                    else -> initialPhone
                                }
                            }
                            .testTag("channel_${channel.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = when (channel) {
                                    ExternalChannel.WHATSAPP -> Icons.Default.Forum
                                    ExternalChannel.INSTAGRAM -> Icons.Default.PhotoCamera
                                    ExternalChannel.SMS -> Icons.Default.Sms
                                },
                                contentDescription = channel.label,
                                tint = if (active) channel.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = channel.label.substringBefore(" "),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) channel.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Quick Saved Contacts Strip
            if (matchingContacts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Quick Pick from Contacts",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(matchingContacts, key = { it.uid }) { contact ->
                            AssistChip(
                                onClick = {
                                    targetInput = if (selectedChannel == ExternalChannel.INSTAGRAM) {
                                        contact.instagramHandle
                                    } else {
                                        contact.phoneNumber
                                    }
                                },
                                label = {
                                    Text(
                                        contact.name.substringBefore(" ").ifBlank { contact.username },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    UserAvatar(name = contact.name, photoUrl = contact.photoUrl, size = 20.dp)
                                }
                            )
                        }
                    }
                }
            }

            // Target Input
            OutlinedTextField(
                value = targetInput,
                onValueChange = { targetInput = it },
                label = {
                    Text(
                        when (selectedChannel) {
                            ExternalChannel.INSTAGRAM -> "Instagram @username (optional to choose in app)"
                            ExternalChannel.WHATSAPP -> "Phone with country code, e.g. +8801... (optional)"
                            ExternalChannel.SMS -> "Recipient Phone Number"
                        }
                    )
                },
                leadingIcon = {
                    Icon(
                        if (selectedChannel == ExternalChannel.INSTAGRAM) Icons.Default.AlternateEmail else Icons.Default.Phone,
                        contentDescription = null
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("omni_recipient_input"),
                singleLine = true
            )

            // Message Body
            OutlinedTextField(
                value = messageBody,
                onValueChange = { messageBody = it },
                label = { Text("Message to send") },
                placeholder = { Text("Type your message or generate with AI below...") },
                modifier = Modifier.fillMaxWidth().testTag("omni_message_input"),
                minLines = 3,
                maxLines = 5
            )

            // AI Draft Generator Box
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = aiTopicInput,
                        onValueChange = { aiTopicInput = it },
                        placeholder = { Text("AI Draft topic (e.g. Birthday wish in Bangla)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (aiTopicInput.isNotBlank() && !isGenerating) {
                                scope.launch {
                                    isGenerating = true
                                    messageBody = onGenerateDraft(selectedChannel.label, aiTopicInput)
                                    isGenerating = false
                                }
                            }
                        },
                        enabled = aiTopicInput.isNotBlank() && !isGenerating
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = "Generate", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Send Buttons Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        when (selectedChannel) {
                            ExternalChannel.WHATSAPP -> SocialBridge.openWhatsApp(context, targetInput, messageBody)
                            ExternalChannel.INSTAGRAM -> SocialBridge.openInstagram(context, targetInput, messageBody)
                            ExternalChannel.SMS -> SocialBridge.openSms(context, targetInput, messageBody)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = selectedChannel.accent),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("omni_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Send via ${selectedChannel.label.substringBefore(" ")}", color = Color.White, fontWeight = FontWeight.Bold)
                }

                if (selectedChannel != ExternalChannel.INSTAGRAM && targetInput.isNotBlank()) {
                    FilledTonalIconButton(
                        onClick = { SocialBridge.openDialer(context, targetInput) },
                        modifier = Modifier.size(50.dp)
                    ) {
                        Icon(Icons.Default.Call, contentDescription = "Call")
                    }
                }

                FilledTonalIconButton(
                    onClick = { SocialBridge.shareTextEverywhere(context, messageBody) },
                    modifier = Modifier.size(50.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Share to other apps")
                }
            }
        }
    }
}
