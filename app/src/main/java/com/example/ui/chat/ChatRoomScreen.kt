package com.example.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.data.FileAttachmentPayload
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.VoiceNoteManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatRoomScreen(
    chatId: String,
    chatTitle: String,
    chatThread: ChatThread?,
    allChats: List<ChatThread>,
    currentUserId: String,
    currentUserName: String,
    isOtherOnline: Boolean,
    messages: List<ChatMessage>,
    onSendMessage: suspend (
        text: String,
        fileData: String,
        fileName: String,
        fileType: String,
        fileSize: Long,
        audioDurationSec: Int,
        replyTo: ChatMessage?,
        forwarded: Boolean
    ) -> Unit,
    onTypingChanged: suspend (Boolean) -> Unit,
    onToggleReaction: suspend (messageId: String, emoji: String, currentEmoji: String?) -> Unit,
    onEditMessage: suspend (messageId: String, newText: String) -> Unit,
    onDeleteMessage: suspend (messageId: String) -> Unit,
    onForwardMessage: suspend (targetChatId: String, msg: ChatMessage) -> Unit,
    onTranslateMessage: suspend (String) -> String,
    onGenerateSmartReplies: suspend (String) -> List<String>,
    onBack: () -> Unit,
    compressImage: suspend (Uri) -> String?,
    readAttachment: suspend (Uri) -> FileAttachmentPayload?,
    saveToDownloads: suspend (base64: String, fileName: String, mimeType: String) -> Boolean
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val chatColors = LocalChatWaveColors.current
    val snackbarHostState = remember { SnackbarHostState() }

    val voiceManager = remember { VoiceNoteManager(context) }
    DisposableEffect(Unit) {
        onDispose { voiceManager.stopPlayback(); voiceManager.cancelRecording() }
    }

    var textInput by remember { mutableStateOf("") }
    var replyToMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var contextMenuMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var forwardSourceMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var fullScreenImageMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var translatedResult by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showGroupInfoDialog by remember { mutableStateOf(false) }

    var inChatSearchOpen by remember { mutableStateOf(false) }
    var inChatQuery by remember { mutableStateOf("") }

    var isRecordingAudio by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableStateOf(0) }
    var playingAudioMsgId by remember { mutableStateOf<String?>(null) }
    var smartReplies by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(isRecordingAudio) {
        if (isRecordingAudio) {
            recordingSeconds = 0
            while (isRecordingAudio) {
                delay(1000)
                recordingSeconds++
                if (recordingSeconds >= 60) {
                    isRecordingAudio = false
                    val result = voiceManager.stopRecording()
                    if (result != null) {
                        onSendMessage("", result.first, "voice_${System.currentTimeMillis()}.m4a", "audio", 0L, result.second, replyToMessage, false)
                        replyToMessage = null
                    }
                }
            }
        }
    }

    // Typing indicator debounce
    LaunchedEffect(textInput) {
        if (textInput.isNotBlank() && editingMessage == null) {
            onTypingChanged(true)
            delay(2500)
            onTypingChanged(false)
        } else {
            onTypingChanged(false)
        }
    }

    // AI Smart Replies for last incoming text message
    val lastIncoming = remember(messages) {
        messages.lastOrNull { it.senderId != currentUserId && !it.deleted && it.text.isNotBlank() }
    }
    LaunchedEffect(lastIncoming?.id) {
        val msg = lastIncoming
        if (msg != null && chatThread?.aiChat == false) {
            smartReplies = onGenerateSmartReplies(msg.text)
        } else {
            smartReplies = emptyList()
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (voiceManager.startRecording()) {
                isRecordingAudio = true
            }
        } else {
            scope.launch { snackbarHostState.showSnackbar("Microphone permission is needed to record voice notes.") }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val base64 = compressImage(it)
                if (base64 != null) {
                    onSendMessage("", base64, "Photo_${System.currentTimeMillis()}.jpg", "image", 0L, 0, replyToMessage, false)
                    replyToMessage = null
                } else {
                    snackbarHostState.showSnackbar("Image is too large to send.")
                }
            }
        }
    }

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val payload = readAttachment(it)
                if (payload != null) {
                    onSendMessage("", payload.base64, payload.fileName, "document", payload.fileSize, 0, replyToMessage, false)
                    replyToMessage = null
                } else {
                    snackbarHostState.showSnackbar("File must be under 700 KB to share directly.")
                }
            }
        }
    }

    val displayedMessages = remember(messages, inChatQuery) {
        if (inChatQuery.isBlank()) messages
        else {
            val q = inChatQuery.trim().lowercase()
            messages.filter {
                !it.deleted && (it.text.lowercase().contains(q) || it.fileName.lowercase().contains(q))
            }
        }
    }

    LaunchedEffect(displayedMessages.size) {
        if (displayedMessages.isNotEmpty() && inChatQuery.isBlank()) {
            listState.animateScrollToItem(displayedMessages.size - 1)
        }
    }

    val someoneTyping = chatThread?.typingUsers?.any { it.key != currentUserId && it.value } == true
    val typingLabel = remember(chatThread, currentUserId) {
        val typingNames = chatThread?.typingUsers
            ?.filter { it.key != currentUserId && it.value }
            ?.keys
            ?.mapNotNull { chatThread.participantNames[it] }
            ?: emptyList()
        when {
            typingNames.isEmpty() -> null
            chatThread?.group == true -> "${typingNames.first()} is typing..."
            else -> "typing..."
        }
    }

    val subtitleText = when {
        typingLabel != null -> typingLabel
        chatThread?.aiChat == true -> "AI Powered Assistant • Always online"
        chatThread?.group == true -> "${chatThread.participants.size} members"
        isOtherOnline -> "online"
        else -> "tap to chat"
    }

    val otherPhoto = remember(chatThread, currentUserId) {
        val otherUid = chatThread?.participants?.firstOrNull { it != currentUserId }
        if (otherUid != null && chatThread.group != true && chatThread.aiChat != true) {
            chatThread.participantPhotos[otherUid] ?: ""
        } else ""
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (inChatSearchOpen) {
                TopAppBar(
                    title = {
                        TextField(
                            value = inChatQuery,
                            onValueChange = { inChatQuery = it },
                            placeholder = { Text("Search in conversation...") },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            inChatSearchOpen = false
                            inChatQuery = ""
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close Search")
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = chatThread?.group == true) { showGroupInfoDialog = true }
                        ) {
                            UserAvatar(
                                name = chatTitle,
                                photoUrl = otherPhoto,
                                size = 38.dp,
                                isOnline = isOtherOnline,
                                isGroup = chatThread?.group == true,
                                isAi = chatThread?.aiChat == true
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = chatTitle,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (someoneTyping) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(onClick = { inChatSearchOpen = true }) {
                            Icon(Icons.Default.Search, contentDescription = "Search Messages")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // Smart Replies Row
                AnimatedVisibility(visible = smartReplies.isNotEmpty() && !isRecordingAudio && editingMessage == null) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(smartReplies) { reply ->
                            SuggestionChip(
                                onClick = {
                                    smartReplies = emptyList()
                                    scope.launch {
                                        onSendMessage(reply, "", "", "text", 0L, 0, replyToMessage, false)
                                        replyToMessage = null
                                    }
                                },
                                label = { Text(reply, style = MaterialTheme.typography.bodySmall) }
                            )
                        }
                    }
                }

                // Reply or Edit preview banner
                val bannerTitle = when {
                    editingMessage != null -> "Editing message"
                    replyToMessage != null -> "Replying to ${replyToMessage!!.senderName}"
                    else -> null
                }
                val bannerBody = when {
                    editingMessage != null -> editingMessage!!.text
                    replyToMessage != null -> replyToMessage!!.text.ifBlank {
                        if (replyToMessage!!.fileType == "image") "📷 Photo"
                        else if (replyToMessage!!.fileType == "audio") "🎤 Voice message"
                        else "📎 ${replyToMessage!!.fileName}"
                    }
                    else -> ""
                }
                if (bannerTitle != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(34.dp)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bannerTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(bannerBody, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = {
                                replyToMessage = null
                                if (editingMessage != null) {
                                    editingMessage = null
                                    textInput = ""
                                }
                            }) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel")
                            }
                        }
                    }
                }

                if (isRecordingAudio) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            isRecordingAudio = false
                            voiceManager.cancelRecording()
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Cancel Recording", tint = MaterialTheme.colorScheme.error)
                        }
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Recording voice... 0:${recordingSeconds.toString().padStart(2, '0')}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        FloatingActionButton(
                            onClick = {
                                isRecordingAudio = false
                                val recorded = voiceManager.stopRecording()
                                if (recorded != null) {
                                    scope.launch {
                                        onSendMessage("", recorded.first, "voice_${System.currentTimeMillis()}.m4a", "audio", 0L, recorded.second, replyToMessage, false)
                                        replyToMessage = null
                                    }
                                } else {
                                    scope.launch { snackbarHostState.showSnackbar("Voice note failed or exceeded limit.") }
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send Voice Note", tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        IconButton(onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) {
                            Icon(Icons.Default.Image, contentDescription = "Send Image", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { docPicker.launch("*/*") }) {
                            Icon(Icons.Default.AttachFile, contentDescription = "Send Document", tint = MaterialTheme.colorScheme.primary)
                        }
                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            placeholder = { Text("Message...") },
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                                .testTag("message_input"),
                            shape = RoundedCornerShape(24.dp),
                            maxLines = 4
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        if (textInput.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    val msg = textInput.trim()
                                    val editTarget = editingMessage
                                    val replyTarget = replyToMessage
                                    textInput = ""
                                    editingMessage = null
                                    replyToMessage = null
                                    scope.launch {
                                        if (editTarget != null) {
                                            onEditMessage(editTarget.id, msg)
                                        } else {
                                            onSendMessage(msg, "", "", "text", 0L, 0, replyTarget, false)
                                        }
                                    }
                                },
                                colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("send_message_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val hasPerm = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasPerm) {
                                        if (voiceManager.startRecording()) isRecordingAudio = true
                                    } else {
                                        recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("voice_record_button")
                            ) {
                                Icon(Icons.Default.Mic, contentDescription = "Record Voice Note", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        val patternColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.035f)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(chatColors.chatWallpaper)
                .drawBehind {
                    val step = 36.dp.toPx()
                    var y = step / 2f
                    while (y < size.height) {
                        var x = step / 2f
                        while (x < size.width) {
                            drawCircle(color = patternColor, radius = 2.dp.toPx(), center = Offset(x, y))
                            x += step
                        }
                        y += step
                    }
                },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(displayedMessages, key = { it.id }) { msg ->
                val isMe = msg.senderId == currentUserId
                val timeStr = msg.timestamp?.toDate()?.let {
                    SimpleDateFormat("hh:mm a", Locale.getDefault()).format(it)
                } ?: ""
                val isReadByOther = msg.readBy.any { it != currentUserId }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (isMe) 16.dp else 4.dp,
                            bottomEnd = if (isMe) 4.dp else 16.dp
                        ),
                        color = if (isMe) chatColors.outgoingBubble else chatColors.incomingBubble,
                        tonalElevation = 1.dp,
                        shadowElevation = 0.5.dp,
                        modifier = Modifier
                            .widthIn(min = 96.dp, max = 296.dp)
                            .combinedClickable(
                                onClick = {
                                    if (!msg.deleted && msg.fileType == "image" && msg.fileData.isNotBlank()) {
                                        fullScreenImageMessage = msg
                                    }
                                },
                                onLongClick = { contextMenuMessage = msg }
                            )
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)) {
                            if (msg.forwarded && !msg.deleted) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Forward,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Forwarded",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontStyle = FontStyle.Italic,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                            }

                            if (!isMe && (chatThread?.group == true || chatThread?.aiChat == true)) {
                                Text(
                                    text = msg.senderName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                            }

                            if (!msg.deleted && msg.replyToId.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp)
                                ) {
                                    Row(modifier = Modifier.padding(6.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(28.dp)
                                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column {
                                            Text(
                                                text = msg.replyToSender,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = msg.replyToText,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            if (msg.deleted) {
                                Text(
                                    text = "🚫 This message was deleted",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontStyle = FontStyle.Italic,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                if (msg.fileType == "image" && msg.fileData.isNotBlank()) {
                                    val bytes = remember(msg.fileData) { Base64.decode(msg.fileData, Base64.DEFAULT) }
                                    val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Shared photo",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(190.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                    }
                                } else if (msg.fileType == "document" && msg.fileData.isNotBlank()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = msg.fileName.ifBlank { "Document" },
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (msg.fileSize > 0L) {
                                                    Text(
                                                        text = "${(msg.fileSize / 1024).coerceAtLeast(1)} KB",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            IconButton(onClick = {
                                                scope.launch {
                                                    val ok = saveToDownloads(msg.fileData, msg.fileName.ifBlank { "chatwave_file" }, "application/octet-stream")
                                                    snackbarHostState.showSnackbar(if (ok) "Saved to Downloads/ChatWave" else "Failed to save file")
                                                }
                                            }) {
                                                Icon(Icons.Default.Download, contentDescription = "Save File", tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                } else if (msg.fileType == "audio" && msg.fileData.isNotBlank()) {
                                    val isPlaying = playingAudioMsgId == msg.id
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.widthIn(min = 180.dp)
                                    ) {
                                        IconButton(
                                            onClick = {
                                                voiceManager.togglePlay(msg.id, msg.fileData) { playingId ->
                                                    playingAudioMsgId = playingId
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = if (isPlaying) "Pause" else "Play Voice Note",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { if (isPlaying) 0.65f else 0f },
                                            modifier = Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp))
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "0:${msg.audioDurationSec.toString().padStart(2, '0')}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }

                                if (msg.text.isNotBlank()) {
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                modifier = Modifier.align(Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (msg.edited && !msg.deleted) {
                                    Text(
                                        text = "edited • ",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontStyle = FontStyle.Italic,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = timeStr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (isMe && !msg.deleted) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = if (isReadByOther) Icons.Default.DoneAll else Icons.Default.Done,
                                        contentDescription = if (isReadByOther) "Read" else "Sent",
                                        modifier = Modifier.size(15.dp),
                                        tint = if (isReadByOther) chatColors.readTick else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Emoji Reactions Row
                    if (msg.reactions.isNotEmpty() && !msg.deleted) {
                        val grouped = msg.reactions.values.groupingBy { it }.eachCount()
                        Row(
                            modifier = Modifier.padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            grouped.forEach { (emoji, count) ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 2.dp,
                                    modifier = Modifier.clickable {
                                        scope.launch {
                                            onToggleReaction(msg.id, emoji, msg.reactions[currentUserId])
                                        }
                                    }
                                ) {
                                    Text(
                                        text = if (count > 1) "$emoji $count" else emoji,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Long-press Context Menu Dialog
    contextMenuMessage?.let { target ->
        AlertDialog(
            onDismissRequest = { contextMenuMessage = null },
            title = {
                if (!target.deleted) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        listOf("❤️", "👍", "😂", "😮", "😢", "🙏").forEach { emoji ->
                            Text(
                                text = emoji,
                                style = MaterialTheme.typography.headlineSmall,
                                modifier = Modifier
                                    .clickable {
                                        scope.launch {
                                            onToggleReaction(target.id, emoji, target.reactions[currentUserId])
                                            contextMenuMessage = null
                                        }
                                    }
                                    .padding(4.dp)
                            )
                        }
                    }
                } else {
                    Text("Message Options")
                }
            },
            text = {
                Column {
                    if (!target.deleted) {
                        ListItem(
                            leadingContent = { Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null) },
                            headlineContent = { Text("Reply") },
                            modifier = Modifier.clickable {
                                replyToMessage = target
                                contextMenuMessage = null
                            }
                        )
                        if (target.text.isNotBlank()) {
                            ListItem(
                                leadingContent = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                headlineContent = { Text("Copy Text") },
                                modifier = Modifier.clickable {
                                    clipboard.setText(AnnotatedString(target.text))
                                    contextMenuMessage = null
                                    scope.launch { snackbarHostState.showSnackbar("Copied to clipboard") }
                                }
                            )
                            ListItem(
                                leadingContent = { Icon(Icons.Default.Translate, contentDescription = null) },
                                headlineContent = { Text("Translate with AI (BN ↔ EN)") },
                                modifier = Modifier.clickable {
                                    val src = target.text
                                    contextMenuMessage = null
                                    scope.launch {
                                        val translated = onTranslateMessage(src)
                                        translatedResult = Pair(src, translated)
                                    }
                                }
                            )
                        }
                        ListItem(
                            leadingContent = { Icon(Icons.AutoMirrored.Filled.Forward, contentDescription = null) },
                            headlineContent = { Text("Forward") },
                            modifier = Modifier.clickable {
                                forwardSourceMessage = target
                                contextMenuMessage = null
                            }
                        )
                        if (target.senderId == currentUserId && target.text.isNotBlank()) {
                            ListItem(
                                leadingContent = { Icon(Icons.Default.Edit, contentDescription = null) },
                                headlineContent = { Text("Edit") },
                                modifier = Modifier.clickable {
                                    editingMessage = target
                                    textInput = target.text
                                    contextMenuMessage = null
                                }
                            )
                        }
                        if (target.senderId == currentUserId) {
                            ListItem(
                                leadingContent = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                headlineContent = { Text("Delete for everyone", color = MaterialTheme.colorScheme.error) },
                                modifier = Modifier.clickable {
                                    scope.launch {
                                        onDeleteMessage(target.id)
                                        contextMenuMessage = null
                                    }
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { contextMenuMessage = null }) { Text("Close") }
            }
        )
    }

    // Forward Message Dialog
    forwardSourceMessage?.let { msgToForward ->
        AlertDialog(
            onDismissRequest = { forwardSourceMessage = null },
            title = { Text("Forward to...") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(allChats.filter { it.id != chatId }) { dest ->
                        val title = when {
                            dest.aiChat -> "ChatWave AI"
                            dest.group -> dest.groupName
                            else -> dest.participantNames.entries.firstOrNull { it.key != currentUserId }?.value ?: "Chat"
                        }
                        ListItem(
                            leadingContent = { UserAvatar(name = title, isGroup = dest.group, isAi = dest.aiChat, size = 36.dp) },
                            headlineContent = { Text(title) },
                            modifier = Modifier.clickable {
                                scope.launch {
                                    onForwardMessage(dest.id, msgToForward)
                                    forwardSourceMessage = null
                                    snackbarHostState.showSnackbar("Forwarded to $title")
                                }
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { forwardSourceMessage = null }) { Text("Cancel") }
            }
        )
    }

    // AI Translation Dialog
    translatedResult?.let { (original, translated) ->
        AlertDialog(
            onDismissRequest = { translatedResult = null },
            title = { Text("AI Translation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Original:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(original, style = MaterialTheme.typography.bodyMedium)
                    HorizontalDivider()
                    Text("Translation:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(translated, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(translated))
                    translatedResult = null
                }) { Text("Copy") }
            },
            dismissButton = {
                TextButton(onClick = { translatedResult = null }) { Text("Close") }
            }
        )
    }

    // Group Members Info Dialog
    if (showGroupInfoDialog && chatThread != null) {
        AlertDialog(
            onDismissRequest = { showGroupInfoDialog = false },
            title = { Text(chatThread.groupName.ifBlank { "Group Info" }) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(chatThread.participants) { uid ->
                        val memberName = chatThread.participantNames[uid] ?: "Member"
                        val photo = chatThread.participantPhotos[uid] ?: ""
                        ListItem(
                            leadingContent = { UserAvatar(name = memberName, photoUrl = photo, size = 36.dp) },
                            headlineContent = { Text(memberName) },
                            supportingContent = { if (uid == chatThread.adminId) Text("Group Admin", color = MaterialTheme.colorScheme.primary) }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showGroupInfoDialog = false }) { Text("Close") }
            }
        )
    }

    // Full Screen Image Viewer
    fullScreenImageMessage?.let { imgMsg ->
        Dialog(
            onDismissRequest = { fullScreenImageMessage = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                val bytes = remember(imgMsg.fileData) { Base64.decode(imgMsg.fileData, Base64.DEFAULT) }
                val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Full image",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { fullScreenImageMessage = null }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                    IconButton(onClick = {
                        scope.launch {
                            val ok = saveToDownloads(
                                imgMsg.fileData,
                                imgMsg.fileName.ifBlank { "ChatWave_${System.currentTimeMillis()}.jpg" },
                                "image/jpeg"
                            )
                            snackbarHostState.showSnackbar(if (ok) "Saved to Downloads/ChatWave" else "Save failed")
                        }
                    }) {
                        Icon(Icons.Default.Download, contentDescription = "Save Photo", tint = Color.White)
                    }
                }
            }
        }
    }
}
