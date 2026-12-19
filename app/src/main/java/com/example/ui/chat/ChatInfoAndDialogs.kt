package com.example.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.UserProfile
import com.example.ui.components.ExternalChannel
import com.example.ui.components.UserAvatar
import com.example.util.BitmapSafeUtils
import com.example.util.LinkPreviewHelper
import com.example.util.SocialBridge
import kotlinx.coroutines.launch

@Composable
fun CreatePollDialog(
    onDismiss: () -> Unit,
    onCreatePoll: suspend (question: String, options: List<String>) -> Unit
) {
    var question by remember { mutableStateOf("") }
    var option1 by remember { mutableStateOf("") }
    var option2 by remember { mutableStateOf("") }
    var option3 by remember { mutableStateOf("") }
    var option4 by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val validOptions = listOf(option1, option2, option3, option4).map { it.trim() }.filter { it.isNotBlank() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Live Poll") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("Ask a question") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = option1,
                    onValueChange = { option1 = it },
                    label = { Text("Option 1") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = option2,
                    onValueChange = { option2 = it },
                    label = { Text("Option 2") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = option3,
                    onValueChange = { option3 = it },
                    label = { Text("Option 3 (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = option4,
                    onValueChange = { option4 = it },
                    label = { Text("Option 4 (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    scope.launch {
                        onCreatePoll(question.trim(), validOptions)
                        onDismiss()
                    }
                },
                enabled = question.isNotBlank() && validOptions.size >= 2
            ) {
                Text("Send Poll")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AiToneRewriteDialog(
    originalDraft: String,
    onDismiss: () -> Unit,
    onRewriteWithTone: suspend (draft: String, tone: String) -> String,
    onApplyText: (String) -> Unit
) {
    val tones = listOf("Polite", "Professional", "Friendly & Casual", "Natural Bengali", "Natural English")
    var selectedTone by remember { mutableStateOf(tones.first()) }
    var rewritten by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    LaunchedEffect(selectedTone) {
        isLoading = true
        rewritten = onRewriteWithTone(originalDraft, selectedTone)
        isLoading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("AI Message Polisher")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Choose tone:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tones.forEach { tone ->
                        FilterChip(
                            selected = selectedTone == tone,
                            onClick = { selectedTone = tone },
                            label = { Text(tone, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                HorizontalDivider()
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = rewritten ?: originalDraft,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApplyText(rewritten ?: originalDraft)
                    onDismiss()
                },
                enabled = !isLoading && !rewritten.isNullOrBlank()
            ) {
                Text("Use This")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun QuickTemplatesDialog(
    templates: List<String>,
    onAddTemplate: (String) -> Unit,
    onRemoveTemplate: (String) -> Unit,
    onSelectTemplate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newTemplateInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick Reply Snippets") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newTemplateInput,
                        onValueChange = { newTemplateInput = it },
                        placeholder = { Text("Add quick phrase...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            if (newTemplateInput.isNotBlank()) {
                                onAddTemplate(newTemplateInput)
                                newTemplateInput = ""
                            }
                        }
                    ) {
                        Icon(Icons.Default.AddCircle, contentDescription = "Save Phrase", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(templates) { phrase ->
                        ListItem(
                            headlineContent = { Text(phrase, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            trailingContent = {
                                IconButton(onClick = { onRemoveTemplate(phrase) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                }
                            },
                            modifier = Modifier.clickable {
                                onSelectTemplate(phrase)
                                onDismiss()
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatVaultInfoSheet(
    chatTitle: String,
    chatThread: ChatThread?,
    currentUserId: String,
    messages: List<ChatMessage>,
    allUsers: List<UserProfile>,
    onDismiss: () -> Unit,
    onToggleMute: suspend (Boolean) -> Unit,
    onSetDisappearTimer: suspend (Long) -> Unit,
    onOpenThemeStudio: () -> Unit,
    onOpenSocialBridge: (channel: ExternalChannel, phone: String, instagram: String) -> Unit,
    onOpenImage: (ChatMessage) -> Unit,
    onOpenUrl: (String) -> Unit,
    onAddMember: suspend (UserProfile) -> Unit,
    onRenameGroup: suspend (String) -> Unit,
    blockedUserIds: List<String> = emptyList(),
    onToggleBlockUser: suspend (targetUid: String, currentlyBlocked: Boolean) -> Unit = { _, _ -> },
    onLeaveGroup: suspend () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableStateOf(0) }
    var showLeaveGroupConfirm by remember { mutableStateOf(false) }
    val tabs = listOf("Media", "Files", "Links", "Starred", "Info")

    val imageMsgs = remember(messages) { messages.filter { !it.deleted && it.fileType == "image" && it.fileData.isNotBlank() } }
    val docMsgs = remember(messages) { messages.filter { !it.deleted && (it.fileType == "document" || it.fileType == "audio") } }
    val linkItems = remember(messages) {
        messages.filter { !it.deleted && it.text.isNotBlank() }.flatMap { msg ->
            LinkPreviewHelper.extractUrls(msg.text).map { url -> Triple(url, msg.senderName, msg.id) }
        }.distinctBy { it.first }
    }
    val starredMsgs = remember(messages, currentUserId) { messages.filter { !it.deleted && currentUserId in it.starredBy } }

    val otherUid = chatThread?.participants?.firstOrNull { it != currentUserId }
    val otherUser = remember(otherUid, allUsers) { allUsers.firstOrNull { it.uid == otherUid } }

    val isMuted = chatThread != null && currentUserId in chatThread.mutedBy
    val isAdmin = chatThread?.group == true && chatThread.adminId == currentUserId
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var renameInput by remember(chatThread?.groupName) { mutableStateOf(chatThread?.groupName ?: "") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UserAvatar(
                    name = chatTitle,
                    photoUrl = otherUser?.photoUrl ?: "",
                    isGroup = chatThread?.group == true,
                    isAi = chatThread?.aiChat == true,
                    size = 48.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(chatTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${imageMsgs.size} photos • ${linkItems.size} links • ${starredMsgs.size} starred",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onOpenThemeStudio) {
                    Icon(Icons.Default.Palette, contentDescription = "Customize Theme")
                }
                IconButton(onClick = { scope.launch { onToggleMute(isMuted) } }) {
                    Icon(
                        if (isMuted) Icons.Default.NotificationsOff else Icons.Default.Notifications,
                        contentDescription = if (isMuted) "Unmute" else "Mute",
                        tint = if (isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (chatThread?.group == false && chatThread.aiChat == false && otherUser != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = {
                            onDismiss()
                            onOpenSocialBridge(ExternalChannel.WHATSAPP, otherUser.phoneNumber, otherUser.instagramHandle)
                        },
                        label = { Text("WhatsApp") },
                        leadingIcon = { Icon(Icons.Default.Forum, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.weight(1f)
                    )
                    AssistChip(
                        onClick = {
                            onDismiss()
                            onOpenSocialBridge(ExternalChannel.INSTAGRAM, otherUser.phoneNumber, otherUser.instagramHandle)
                        },
                        label = { Text("Instagram") },
                        leadingIcon = { Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.weight(1f)
                    )
                    AssistChip(
                        onClick = {
                            onDismiss()
                            onOpenSocialBridge(ExternalChannel.SMS, otherUser.phoneNumber, otherUser.instagramHandle)
                        },
                        label = { Text("SMS") },
                        leadingIcon = { Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.weight(0.8f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            TabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label, maxLines = 1) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            when (selectedTab) {
                0 -> {
                    if (imageMsgs.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                            Text("No photos shared yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.heightIn(max = 340.dp)
                        ) {
                            items(imageMsgs, key = { it.id }) { img ->
                                val bmp = BitmapSafeUtils.rememberBase64ImageBitmap(img.fileData, maxDim = 360)
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = "Shared photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onOpenImage(img) }
                                    )
                                }
                            }
                        }
                    }
                }
                1 -> {
                    if (docMsgs.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                            Text("No documents or voice notes yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 340.dp)) {
                            items(docMsgs, key = { it.id }) { doc ->
                                ListItem(
                                    leadingContent = {
                                        Icon(
                                            if (doc.fileType == "audio") Icons.Default.Mic else Icons.Default.Description,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    headlineContent = {
                                        Text(
                                            if (doc.fileType == "audio") "Voice note (${com.example.util.formatDurationSec(doc.audioDurationSec)})"
                                            else doc.fileName.ifBlank { "Document" },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = { Text("Sent by ${doc.senderName}") }
                                )
                            }
                        }
                    }
                }
                2 -> {
                    if (linkItems.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                            Text("No web links shared in this chat yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 340.dp)) {
                            items(linkItems, key = { "${it.third}_${it.first}" }) { (url, sender, _) ->
                                ListItem(
                                    leadingContent = {
                                        Icon(Icons.Default.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    },
                                    headlineContent = {
                                        Text(
                                            LinkPreviewHelper.extractDomain(url),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = {
                                        Text("$url • by $sender", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    trailingContent = {
                                        Icon(Icons.Default.OpenInBrowser, contentDescription = "Open Link")
                                    },
                                    modifier = Modifier.clickable {
                                        onDismiss()
                                        onOpenUrl(url)
                                    }
                                )
                            }
                        }
                    }
                }
                3 -> {
                    if (starredMsgs.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                            Text("Long-press any message to star it", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 340.dp)) {
                            items(starredMsgs, key = { it.id }) { starred ->
                                ListItem(
                                    leadingContent = { Icon(Icons.Default.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                    headlineContent = {
                                        Text(
                                            starred.text.ifBlank { starred.pollQuestion.ifBlank { starred.fileName.ifBlank { "Attachment" } } },
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = { Text(starred.senderName) }
                                )
                            }
                        }
                    }
                }
                else -> {
                    val activeMsgs = remember(messages) { messages.filter { !it.deleted } }
                    val voiceCount = remember(activeMsgs) { activeMsgs.count { it.fileType == "audio" } }
                    val mediaCount = remember(activeMsgs) { activeMsgs.count { it.fileType == "image" || it.fileType == "video" } }
                    val topContributor = remember(activeMsgs) {
                        activeMsgs.groupingBy { it.senderName.ifBlank { "Member" } }
                            .eachCount()
                            .maxByOrNull { it.value }
                    }
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Live Conversation Insights Card
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Insights, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Conversation Insights", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                            Text("${activeMsgs.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                                            Text("Messages", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                            Text("$mediaCount", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                                            Text("Media", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                            Text("$voiceCount", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                                            Text("Voice", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                            Text("${linkItems.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                                            Text("Links", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    if (topContributor != null) {
                                        Text(
                                            text = "Top contributor: ${topContributor.key} (${topContributor.value} msgs)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        // Disappearing Messages Timer
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Disappearing Messages", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                }
                                val timerOptions = listOf(0L to "Off", 3600L to "1h", 86400L to "24h", 604800L to "7d")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    timerOptions.forEach { (sec, label) ->
                                        FilterChip(
                                            selected = (chatThread?.disappearSeconds ?: 0L) == sec,
                                            onClick = { scope.launch { onSetDisappearTimer(sec) } },
                                            label = { Text(label) }
                                        )
                                    }
                                }
                            }
                        }

                        // Export Chat Transcript
                        item {
                            OutlinedButton(
                                onClick = {
                                    val transcript = messages.filter { !it.deleted && it.text.isNotBlank() }
                                        .takeLast(50)
                                        .joinToString("\n") { "${it.senderName}: ${it.text}" }
                                        .ifBlank { "No text messages in $chatTitle yet." }
                                    SocialBridge.shareTextEverywhere(context, "[$chatTitle]\n\n$transcript", "Export Chat")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.IosShare, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export / Share Chat Transcript")
                            }
                        }

                        if (isAdmin) {
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = renameInput,
                                        onValueChange = { renameInput = it },
                                        label = { Text("Group Name") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(onClick = { scope.launch { onRenameGroup(renameInput) } }) {
                                        Text("Save")
                                    }
                                }
                            }
                            item {
                                OutlinedButton(
                                    onClick = { showAddMemberDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.PersonAdd, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Add Member to Group")
                                }
                            }
                        }

                        if (chatThread?.group == true) {
                            item {
                                OutlinedButton(
                                    onClick = { showLeaveGroupConfirm = true },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Leave Group")
                                }
                            }
                        } else if (chatThread?.aiChat != true && chatThread?.savedVault != true && otherUid != null) {
                            val isBlocked = otherUid in blockedUserIds
                            item {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            onToggleBlockUser(otherUid, isBlocked)
                                        }
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = if (isBlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    ),
                                    border = BorderStroke(
                                        1.dp,
                                        (if (isBlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error).copy(alpha = 0.6f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(if (isBlocked) Icons.Default.CheckCircle else Icons.Default.Block, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (isBlocked) "Unblock $chatTitle" else "Block $chatTitle")
                                }
                            }
                        }

                        if (chatThread != null) {
                            items(chatThread.participants) { uid ->
                                val liveUser = allUsers.firstOrNull { it.uid == uid }
                                val memberName = liveUser?.name?.ifBlank { liveUser.username } ?: chatThread.participantNames[uid] ?: "Member"
                                val photo = liveUser?.photoUrl?.takeIf { it.isNotBlank() } ?: chatThread.participantPhotos[uid] ?: ""
                                ListItem(
                                    leadingContent = { UserAvatar(name = memberName, photoUrl = photo, size = 36.dp) },
                                    headlineContent = { Text(memberName) },
                                    supportingContent = { if (uid == chatThread.adminId) Text("Admin", color = MaterialTheme.colorScheme.primary) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLeaveGroupConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveGroupConfirm = false },
            title = { Text("Leave \"$chatTitle\"?") },
            text = { Text("You will stop receiving new messages from this group unless another member adds you back.") },
            confirmButton = {
                Button(
                    onClick = {
                        showLeaveGroupConfirm = false
                        scope.launch {
                            onDismiss()
                            onLeaveGroup()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Leave Group") }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveGroupConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddMemberDialog && chatThread != null) {
        val candidates = allUsers.filter { it.uid !in chatThread.participants }
        AlertDialog(
            onDismissRequest = { showAddMemberDialog = false },
            title = { Text("Add Member") },
            text = {
                if (candidates.isEmpty()) {
                    Text("All registered contacts are already in this group.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(candidates) { user ->
                            ListItem(
                                leadingContent = { UserAvatar(name = user.name.ifBlank { user.username }, photoUrl = user.photoUrl, size = 36.dp) },
                                headlineContent = { Text(user.name.ifBlank { user.username }) },
                                supportingContent = { Text("@${user.username}") },
                                modifier = Modifier.clickable {
                                    scope.launch {
                                        onAddMember(user)
                                        showAddMemberDialog = false
                                    }
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddMemberDialog = false }) { Text("Close") }
            }
        )
    }
}
