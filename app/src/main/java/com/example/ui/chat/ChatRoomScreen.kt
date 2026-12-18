package com.example.ui.chat

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.view.WindowManager
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import java.io.File
import com.example.call.P2pTransferUiState
import com.example.call.WebRtcP2pTransferManager
import com.example.data.FileAttachmentPayload
import com.example.data.ScheduledMessageItem
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.UserProfile
import com.example.ui.auth.findActivity
import com.example.ui.components.ChatWallpaperBackground
import com.example.ui.components.CreateTaskChecklistDialog
import com.example.ui.components.ExternalChannel
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.components.InAppPdfViewerDialog
import com.example.ui.components.PhotoMarkupEditorDialog
import com.example.ui.components.ScheduleMessageDialog
import com.example.ui.components.ShareLocationSheet
import com.example.ui.components.SharedMediaGallerySheet
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.BitmapSafeUtils
import com.example.util.E2eeCryptoHelper
import com.example.util.LinkPreviewHelper
import com.example.util.LinkSafetyLevel
import com.example.util.LinkSafetyReport
import com.example.util.LocalAppStrings
import com.example.util.LocationTrackerHelper
import com.example.util.SocialBridge
import com.example.util.SoundEffectsEngine
import com.example.util.VoiceNoteManager
import com.example.util.WebLinkPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatRoomScreen(
    chatId: String,
    chatTitle: String,
    chatThread: ChatThread?,
    allChats: List<ChatThread>,
    allUsers: List<UserProfile>,
    currentUserId: String,
    currentUserName: String,
    isOtherOnline: Boolean,
    messages: List<ChatMessage>,
    quickTemplates: List<String>,
    onAddQuickTemplate: (String) -> Unit,
    onRemoveQuickTemplate: (String) -> Unit,
    onSendMessage: suspend (
        text: String,
        fileData: String,
        fileName: String,
        fileType: String,
        fileSize: Long,
        audioDurationSec: Int,
        replyTo: ChatMessage?,
        forwarded: Boolean,
        spoiler: Boolean,
        silent: Boolean,
        viewOnce: Boolean,
        topicTag: String
    ) -> String,
    onMarkViewOnceOpened: suspend (messageId: String) -> Unit = {},
    onSendP2pFileOffer: suspend (fileName: String, fileSize: Long, mimeType: String, offerSdp: String, candidates: List<String>) -> String = { _, _, _, _, _ -> "" },
    onPublishP2pAnswer: suspend (messageId: String, signals: List<String>) -> Unit = { _, _ -> },
    onSendPoll: suspend (question: String, options: List<String>) -> Unit,
    onVotePoll: suspend (messageId: String, optionIndex: Long) -> Unit,
    onTypingChanged: suspend (Boolean) -> Unit,
    onToggleReaction: suspend (messageId: String, emoji: String, currentEmoji: String?) -> Unit,
    onToggleStarMessage: suspend (messageId: String, currentlyStarred: Boolean) -> Unit,
    onPinMessage: suspend (messageId: String, previewText: String) -> Unit,
    onUnpinMessage: suspend () -> Unit,
    onToggleMuteChat: suspend (Boolean) -> Unit,
    onSetDisappearTimer: suspend (Long) -> Unit,
    onAddGroupMember: suspend (UserProfile) -> Unit,
    onRenameGroup: suspend (String) -> Unit,
    onAddGroupTopic: suspend (String) -> Unit = {},
    onEditMessage: suspend (messageId: String, newText: String) -> Unit,
    onDeleteMessage: suspend (messageId: String) -> Unit,
    onForwardMessage: suspend (targetChatId: String, msg: ChatMessage) -> Unit,
    onTranslateMessage: suspend (String) -> String,
    onRewriteTone: suspend (String, String) -> String,
    onSummarizeChat: suspend (List<ChatMessage>) -> String,
    onGenerateSmartReplies: suspend (String) -> List<String>,
    onGenerateAiImage: suspend (String) -> String? = { null },
    readReceiptsEnabled: Boolean,
    onToggleReadReceipts: (Boolean) -> Unit = {},
    onOpenThemeStudio: () -> Unit,
    onOpenNotificationStudio: () -> Unit,
    onOpenSocialBridge: (channel: ExternalChannel, prefillText: String, phone: String, instagram: String) -> Unit,
    onStartCall: suspend (UserProfile, String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWebLinks: () -> Unit,
    onAnalyzeWebLink: suspend (url: String, title: String, description: String) -> String,
    scheduledMessages: List<ScheduledMessageItem> = emptyList(),
    onScheduleMessage: (text: String, deliverAtMs: Long, spoiler: Boolean, silent: Boolean) -> Unit = { _, _, _, _ -> },
    onCancelScheduled: (String) -> Unit = {},
    onSendNowScheduled: (ScheduledMessageItem) -> Unit = {},
    onSendTaskList: suspend (title: String, items: List<String>) -> Unit = { _, _ -> },
    onToggleTaskItem: suspend (msgId: String, itemId: String, currentlyDone: Boolean) -> Unit = { _, _, _ -> },
    onShareLocation: suspend (lat: Double, lng: Double, label: String, liveMinutes: Int) -> Unit = { _, _, _, _ -> },
    onStopLiveLocation: suspend (msgId: String) -> Unit = {},
    onTranscribeAudio: suspend (base64Audio: String) -> String = { "" },
    onPinToHomeScreen: () -> Unit = {},
    initialDraft: String = "",
    onDraftChanged: (String) -> Unit = {},
    blockedUserIds: List<String> = emptyList(),
    onToggleBlockUser: suspend (targetUid: String, currentlyBlocked: Boolean) -> Unit = { _, _ -> },
    onLeaveGroup: suspend () -> Unit = {},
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
    val strings = LocalAppStrings.current

    val voiceManager = remember { VoiceNoteManager(context) }
    val p2pManager = remember(chatId) { WebRtcP2pTransferManager(context) }
    val p2pState by p2pManager.state.collectAsState()
    DisposableEffect(Unit) {
        onDispose { voiceManager.stopPlayback(); voiceManager.cancelRecording() }
    }
    DisposableEffect(chatId) {
        onDispose { p2pManager.dispose() }
    }

    var textInput by remember(chatId) { mutableStateOf(initialDraft) }
    var replyToMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var contextMenuMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var forwardSourceMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var fullScreenImageMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var activePdfMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var pendingPhotoEditor by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var translatedResult by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showChatInfoSheet by remember { mutableStateOf(false) }
    var showMediaGallerySheet by remember { mutableStateOf(false) }
    var showTaskDialog by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showLocationSheet by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showCreatePollDialog by remember { mutableStateOf(false) }
    var showToneRewriteDialog by remember { mutableStateOf(false) }
    var showTemplatesDialog by remember { mutableStateOf(false) }
    var showAiImageGenDialog by remember { mutableStateOf(false) }
    var aiImagePrompt by remember { mutableStateOf("") }
    var isGeneratingAiImage by remember { mutableStateOf(false) }
    var generatedAiImageB64 by remember { mutableStateOf<String?>(null) }
    var seenByMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var aiSummaryResult by remember { mutableStateOf<String?>(null) }
    var isSummarizing by remember { mutableStateOf(false) }
    var linkAiInsightResult by remember { mutableStateOf<Pair<String, String>?>(null) }
    var isAnalyzingLink by remember { mutableStateOf(false) }
    var pendingSafetyConfirmUrl by remember { mutableStateOf<Pair<String, LinkSafetyReport>?>(null) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var isSpoilerMode by remember { mutableStateOf(false) }
    var isSilentMode by remember { mutableStateOf(false) }
    var isE2eeEnabled by remember(chatId) { mutableStateOf(false) }
    var showE2eeVerifyDialog by remember { mutableStateOf(false) }
    var selectedTopic by remember(chatId) { mutableStateOf("") }
    var showAddTopicDialog by remember { mutableStateOf(false) }
    var newTopicInput by remember { mutableStateOf("") }
    var revealedSpoilers by remember { mutableStateOf<Set<String>>(emptySet()) }

    val otherUid = chatThread?.participants?.firstOrNull { it != currentUserId }
    val otherUser = remember(otherUid, allUsers) { allUsers.firstOrNull { it.uid == otherUid } }
    val peerE2eeKey = otherUser?.e2eePublicKey.orEmpty()
    val myE2eeKey = remember(currentUserId) { E2eeCryptoHelper.getOrCreatePublicKeyBase64(context, currentUserId) }
    val canUseE2ee = chatThread?.group != true && chatThread?.aiChat != true && chatThread?.savedVault != true && peerE2eeKey.isNotBlank()
    val isPeerBlocked = otherUid != null && chatThread?.group != true && chatThread?.aiChat != true && chatThread?.savedVault != true && otherUid in blockedUserIds

    val safeOpenUrl: (String) -> Unit = { url ->
        val safety = LinkPreviewHelper.assessLinkSafety(url)
        if (safety.level == LinkSafetyLevel.SAFE_HTTPS) {
            onOpenUrl(url)
        } else {
            pendingSafetyConfirmUrl = url to safety
        }
    }

    val effectivePeer = remember(otherUser, chatThread, otherUid, chatTitle) {
        otherUser ?: if (otherUid != null && chatThread?.group != true && chatThread?.aiChat != true) {
            UserProfile(
                uid = otherUid,
                name = chatThread?.participantNames?.get(otherUid) ?: chatTitle,
                photoUrl = chatThread?.participantPhotos?.get(otherUid) ?: ""
            )
        } else null
    }

    var inChatSearchOpen by remember { mutableStateOf(false) }
    var inChatQuery by remember { mutableStateOf("") }
    var currentSearchMatchIdx by remember { mutableIntStateOf(0) }
    var sendNextPhotoViewOnce by remember { mutableStateOf(false) }
    var sendNextAudioViewOnce by remember { mutableStateOf(false) }
    var pendingUndoMessage by remember { mutableStateOf<Pair<String, String>?>(null) }

    var isRecordingAudio by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableStateOf(0) }
    var recordingWaveBars by remember { mutableStateOf(List(16) { 0.16f }) }
    var playingAudioMsgId by remember { mutableStateOf<String?>(null) }
    var audioPlaybackSpeed by remember { mutableFloatStateOf(voiceManager.playbackSpeed) }
    var audioProgress by remember { mutableFloatStateOf(0f) }
    var smartReplies by remember { mutableStateOf<List<String>>(emptyList()) }
    val audioTranscripts = remember { mutableStateMapOf<String, String>() }
    var transcribingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }
    var fullScreenVideoMessage by remember { mutableStateOf<ChatMessage?>(null) }

    LaunchedEffect(pendingUndoMessage) {
        if (pendingUndoMessage != null) {
            delay(4200L)
            pendingUndoMessage = null
        }
    }

    LaunchedEffect(playingAudioMsgId) {
        if (playingAudioMsgId == null) {
            audioProgress = 0f
        } else {
            while (playingAudioMsgId != null) {
                audioProgress = voiceManager.getProgressFraction()
                delay(120)
            }
        }
    }

    LaunchedEffect(isRecordingAudio) {
        if (isRecordingAudio) {
            recordingSeconds = 0
            recordingWaveBars = List(16) { 0.16f }
            var ticks = 0
            while (isRecordingAudio) {
                delay(100)
                ticks++
                val amp = voiceManager.getMaxAmplitudeFraction()
                recordingWaveBars = recordingWaveBars.drop(1) + amp
                if (ticks % 10 == 0) {
                    recordingSeconds++
                    if (recordingSeconds >= 60) {
                        isRecordingAudio = false
                        val markViewOnce = sendNextAudioViewOnce
                        sendNextAudioViewOnce = false
                        val result = voiceManager.stopRecording()
                        if (result != null) {
                            onSendMessage("", result.first, "voice_${System.currentTimeMillis()}.m4a", "audio", 0L, result.second, replyToMessage, false, false, isSilentMode, markViewOnce, selectedTopic)
                            replyToMessage = null
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(messages, p2pState) {
        val waiting = p2pState as? P2pTransferUiState.WaitingForPeer ?: return@LaunchedEffect
        val targetMsg = messages.firstOrNull { it.id == waiting.messageId } ?: return@LaunchedEffect
        val remoteSignals = targetMsg.taskDoneBy.entries
            .firstOrNull { it.key != currentUserId && it.value.isNotEmpty() }
            ?.value
        if (!remoteSignals.isNullOrEmpty()) {
            p2pManager.applyRemoteAnswerAndCandidates(remoteSignals)
        }
    }

    // Typing indicator + auto-saved draft debounce
    LaunchedEffect(chatId, textInput, editingMessage) {
        if (editingMessage == null) {
            delay(250)
            onDraftChanged(textInput)
        }
    }

    LaunchedEffect(textInput) {
        if (textInput.isNotBlank() && editingMessage == null && !isPeerBlocked) {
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
        val isViewOnce = sendNextPhotoViewOnce
        sendNextPhotoViewOnce = false
        uri?.let {
            scope.launch {
                val base64 = compressImage(it)
                if (base64 != null) {
                    pendingPhotoEditor = base64 to isViewOnce
                } else {
                    snackbarHostState.showSnackbar("Image is too large to send.")
                }
            }
        }
    }

    val launchP2pFileSend: (Uri) -> Unit = { uri ->
        scope.launch {
            var fileName = "LargeFile_${System.currentTimeMillis()}"
            var fileSize = 0L
            withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (cursor.moveToFirst()) {
                            if (nameIdx >= 0) fileName = cursor.getString(nameIdx) ?: fileName
                            if (sizeIdx >= 0) fileSize = cursor.getLong(sizeIdx)
                        }
                    }
                } catch (_: Throwable) {}
            }
            val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
            p2pManager.startSenderSession(
                uri = uri,
                fileName = fileName,
                fileSize = fileSize,
                mimeType = mimeType,
                onOfferAndCandidatesReady = { offerSdp, candidates ->
                    onSendP2pFileOffer(fileName, fileSize, mimeType, offerSdp, candidates)
                }
            )
            snackbarHostState.showSnackbar("P2P link ready for $fileName — keep chat open until peer connects.")
        }
    }

    val p2pFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let(launchP2pFileSend)
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val payload = readAttachment(it)
                if (payload != null) {
                    val clipName = payload.fileName.ifBlank { "Clip_${System.currentTimeMillis()}.mp4" }
                    onSendMessage("", payload.base64, clipName, "video", payload.fileSize, 0, replyToMessage, false, false, isSilentMode, false, selectedTopic)
                    replyToMessage = null
                } else {
                    launchP2pFileSend(it)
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
                    onSendMessage("", payload.base64, payload.fileName, "document", payload.fileSize, 0, replyToMessage, false, false, isSilentMode, false, selectedTopic)
                    replyToMessage = null
                } else {
                    launchP2pFileSend(it)
                }
            }
        }
    }

    val displayedMessages = remember(messages, chatThread?.disappearSeconds, selectedTopic) {
        val ttlMs = (chatThread?.disappearSeconds ?: 0L) * 1000L
        val now = System.currentTimeMillis()
        val timeFiltered = if (ttlMs <= 0L) messages else {
            messages.filter { msg ->
                val msgTime = msg.timestamp?.toDate()?.time ?: now
                (now - msgTime) <= ttlMs
            }
        }
        if (selectedTopic.isBlank()) timeFiltered
        else timeFiltered.filter { it.topicTag.equals(selectedTopic, ignoreCase = true) }
    }

    val searchMatchIndices = remember(displayedMessages, inChatQuery) {
        if (inChatQuery.isBlank()) emptyList()
        else {
            val q = inChatQuery.trim().lowercase()
            displayedMessages.mapIndexedNotNull { idx, msg ->
                if (!msg.deleted && (
                        msg.text.lowercase().contains(q) ||
                            msg.fileName.lowercase().contains(q) ||
                            msg.pollQuestion.lowercase().contains(q)
                        )
                ) idx else null
            }
        }
    }

    LaunchedEffect(inChatQuery, searchMatchIndices) {
        if (searchMatchIndices.isNotEmpty()) {
            val targetPos = searchMatchIndices.size - 1
            currentSearchMatchIdx = targetPos
            val msgIdx = searchMatchIndices[targetPos]
            highlightedMessageId = displayedMessages.getOrNull(msgIdx)?.id
            listState.animateScrollToItem(msgIdx)
        } else {
            currentSearchMatchIdx = 0
            if (inChatQuery.isBlank()) highlightedMessageId = null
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

    val disappearBadge = when (chatThread?.disappearSeconds ?: 0L) {
        3600L -> " • ⏱ 1h"
        86400L -> " • ⏱ 24h"
        604800L -> " • ⏱ 7d"
        else -> ""
    }

    val effectiveOnline = isOtherOnline && (otherUser?.showOnlineStatus != false)
    val lastSeenDateFmt = remember { SimpleDateFormat("MMM dd", Locale.getDefault()) }
    val lastSeenLabel = remember(otherUser, effectiveOnline) {
        when {
            otherUser == null -> null
            otherUser.showOnlineStatus == false -> "last seen hidden"
            effectiveOnline -> "online"
            otherUser.lastSeen != null -> {
                val mins = ((System.currentTimeMillis() - otherUser.lastSeen.toDate().time) / 60_000L).coerceAtLeast(0L)
                when {
                    mins < 1L -> "last seen just now"
                    mins < 60L -> "last seen ${mins}m ago"
                    mins < 1440L -> "last seen ${mins / 60L}h ago"
                    else -> "last seen ${lastSeenDateFmt.format(otherUser.lastSeen.toDate())}"
                }
            }
            else -> "offline"
        }
    }

    val subtitleText = when {
        typingLabel != null -> typingLabel
        chatThread?.savedVault == true -> "Personal Cloud Vault • Saved notes & files"
        chatThread?.aiChat == true -> "Gemini Copilot • Always online"
        chatThread?.group == true -> "${chatThread.participants.size} members$disappearBadge"
        lastSeenLabel != null -> "$lastSeenLabel$disappearBadge"
        else -> "tap for info & social$disappearBadge"
    }

    val otherPhoto = remember(otherUser, chatThread, currentUserId) {
        val otherUid = chatThread?.participants?.firstOrNull { it != currentUserId }
        if (otherUid != null && chatThread.group != true && chatThread.aiChat != true) {
            otherUser?.photoUrl?.takeIf { it.isNotBlank() } ?: chatThread.participantPhotos[otherUid] ?: ""
        } else ""
    }

    val bubbleRadius = chatColors.bubbleStyle.radiusDp.dp
    val effectiveTitle = when {
        chatThread?.group == true && chatThread.groupName.isNotBlank() -> chatThread.groupName
        otherUser != null && chatThread?.group != true && chatThread?.aiChat != true && chatThread?.savedVault != true ->
            otherUser.name.ifBlank { chatTitle }
        else -> chatTitle
    }
    val headerShape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(headerShape)
                        .background(
                            Brush.linearGradient(
                                listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd)
                            )
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                    ) {
                        if (inChatSearchOpen) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                HeaderFrostedIconButton(
                                    onClick = {
                                        inChatSearchOpen = false
                                        inChatQuery = ""
                                        highlightedMessageId = null
                                    },
                                    contentDescription = "Close Search"
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close Search")
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                TextField(
                                    value = inChatQuery,
                                    onValueChange = { inChatQuery = it },
                                    placeholder = { Text("Search in conversation...", color = Color.White.copy(alpha = 0.72f)) },
                                    singleLine = true,
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.White.copy(alpha = 0.14f),
                                        unfocusedContainerColor = Color.White.copy(alpha = 0.14f),
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        cursorColor = Color.White,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent
                                    ),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                if (inChatQuery.isNotBlank()) {
                                    Text(
                                        text = if (searchMatchIndices.isEmpty()) "0/0" else "${currentSearchMatchIdx + 1}/${searchMatchIndices.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp)
                                    )
                                    IconButton(
                                        enabled = searchMatchIndices.isNotEmpty(),
                                        onClick = {
                                            if (searchMatchIndices.isNotEmpty()) {
                                                val prev = if (currentSearchMatchIdx > 0) currentSearchMatchIdx - 1 else searchMatchIndices.size - 1
                                                currentSearchMatchIdx = prev
                                                val msgIdx = searchMatchIndices[prev]
                                                highlightedMessageId = displayedMessages.getOrNull(msgIdx)?.id
                                                scope.launch { listState.animateScrollToItem(msgIdx) }
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous Match", tint = Color.White)
                                    }
                                    IconButton(
                                        enabled = searchMatchIndices.isNotEmpty(),
                                        onClick = {
                                            if (searchMatchIndices.isNotEmpty()) {
                                                val next = (currentSearchMatchIdx + 1) % searchMatchIndices.size
                                                currentSearchMatchIdx = next
                                                val msgIdx = searchMatchIndices[next]
                                                highlightedMessageId = displayedMessages.getOrNull(msgIdx)?.id
                                                scope.launch { listState.animateScrollToItem(msgIdx) }
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next Match", tint = Color.White)
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = onBack) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { showChatInfoSheet = true }
                                        .padding(vertical = 4.dp, horizontal = 4.dp)
                                ) {
                                    UserAvatar(
                                        name = effectiveTitle,
                                        photoUrl = otherPhoto,
                                        size = 40.dp,
                                        isOnline = effectiveOnline,
                                        isGroup = chatThread?.group == true,
                                        isAi = chatThread?.aiChat == true
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = effectiveTitle,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = subtitleText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (someoneTyping) Color(0xFFA7F3D0) else Color.White.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (canUseE2ee) {
                                    HeaderFrostedIconButton(
                                        onClick = { showE2eeVerifyDialog = true },
                                        contentDescription = "Encryption Safety Verification"
                                    ) {
                                        Icon(
                                            if (isE2eeEnabled) Icons.Default.EnhancedEncryption else Icons.Default.VerifiedUser,
                                            contentDescription = "E2EE Security",
                                            tint = if (isE2eeEnabled) Color(0xFF34D399) else Color.White
                                        )
                                    }
                                }
                                if (effectivePeer != null && chatThread?.group != true && chatThread?.aiChat != true && !isPeerBlocked) {
                                    HeaderFrostedIconButton(
                                        onClick = { scope.launch { onStartCall(effectivePeer, "audio") } },
                                        contentDescription = "Voice Call",
                                        modifier = Modifier.testTag("voice_call_button")
                                    ) {
                                        Icon(Icons.Default.Call, contentDescription = "Voice Call")
                                    }
                                    HeaderFrostedIconButton(
                                        onClick = { scope.launch { onStartCall(effectivePeer, "video") } },
                                        contentDescription = "Video Call",
                                        modifier = Modifier.testTag("video_call_button")
                                    ) {
                                        Icon(Icons.Default.Videocam, contentDescription = "Video Call")
                                    }
                                }
                                Box {
                                    IconButton(onClick = { showMoreMenu = true }) {
                                        if (isSummarizing) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                        } else {
                                            Icon(Icons.Default.MoreVert, contentDescription = "More Options", tint = Color.White)
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = showMoreMenu,
                                        onDismissRequest = { showMoreMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("AI Catch-Up Summary") },
                                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                            onClick = {
                                                showMoreMenu = false
                                                if (!isSummarizing) {
                                                    scope.launch {
                                                        isSummarizing = true
                                                        try {
                                                            aiSummaryResult = onSummarizeChat(messages)
                                                        } catch (e: Exception) {
                                                            snackbarHostState.showSnackbar("Summary error: ${e.localizedMessage}")
                                                        } finally {
                                                            isSummarizing = false
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Search Messages") },
                                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                            onClick = {
                                                showMoreMenu = false
                                                inChatSearchOpen = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Shared Media & Links") },
                                            leadingIcon = { Icon(Icons.Default.Collections, contentDescription = null) },
                                            onClick = {
                                                showMoreMenu = false
                                                showMediaGallerySheet = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Chat Info & Vault") },
                                            leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                                            onClick = {
                                                showMoreMenu = false
                                                showChatInfoSheet = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Schedule Queue (${scheduledMessages.size})") },
                                            leadingIcon = { Icon(Icons.Default.Schedule, contentDescription = null) },
                                            onClick = {
                                                showMoreMenu = false
                                                showScheduleDialog = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Chat Wallpaper & Theme") },
                                            leadingIcon = { Icon(Icons.Default.Wallpaper, contentDescription = null) },
                                            onClick = {
                                                showMoreMenu = false
                                                onOpenThemeStudio()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Notifications & Sounds") },
                                            leadingIcon = { Icon(Icons.Default.NotificationsActive, contentDescription = null) },
                                            onClick = {
                                                showMoreMenu = false
                                                onOpenNotificationStudio()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (readReceiptsEnabled) "Enable Stealth Unseen" else "Disable Stealth (Send Seen)") },
                                            leadingIcon = {
                                                Icon(
                                                    if (readReceiptsEnabled) Icons.Default.VisibilityOff else Icons.Default.DoneAll,
                                                    contentDescription = null
                                                )
                                            },
                                            onClick = {
                                                showMoreMenu = false
                                                onToggleReadReceipts(!readReceiptsEnabled)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Web Links Hub") },
                                            leadingIcon = { Icon(Icons.Default.Language, contentDescription = null) },
                                            onClick = {
                                                showMoreMenu = false
                                                onOpenWebLinks()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Export Chat (.txt)") },
                                            leadingIcon = { Icon(Icons.Default.SaveAlt, contentDescription = null) },
                                            onClick = {
                                                showMoreMenu = false
                                                scope.launch {
                                                    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                                                    val transcript = buildString {
                                                        appendLine("ChatWave Transcript • $effectiveTitle")
                                                        appendLine("Exported: ${fmt.format(Date())}")
                                                        appendLine("----------------------------------------")
                                                        messages.filter { !it.deleted }.forEach { m ->
                                                            val ts = m.timestamp?.toDate()?.let { fmt.format(it) } ?: ""
                                                            val body = when {
                                                                m.text.isNotBlank() -> m.text
                                                                m.fileType == "image" -> "[Photo: ${m.fileName}]"
                                                                m.fileType == "video" -> "[Video Clip: ${m.fileName}]"
                                                                m.fileType == "audio" -> "[Voice Note (${m.audioDurationSec}s)]"
                                                                m.fileType == "poll" -> "[Poll: ${m.pollQuestion}]"
                                                                m.fileType == "task" -> "[Checklist: ${m.taskTitle}]"
                                                                m.fileType == "location" -> "[Location: ${m.locationLabel} (${m.latitude}, ${m.longitude})]"
                                                                else -> "[File: ${m.fileName}]"
                                                            }
                                                            appendLine("[$ts] ${m.senderName}: $body")
                                                        }
                                                    }
                                                    val b64 = Base64.encodeToString(transcript.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                                                    val safeTitle = effectiveTitle.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifBlank { "Chat" }
                                                    val saved = saveToDownloads(b64, "ChatWave_${safeTitle}.txt", "text/plain")
                                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                        type = "text/plain"
                                                        putExtra(Intent.EXTRA_SUBJECT, "ChatWave Transcript - $effectiveTitle")
                                                        putExtra(Intent.EXTRA_TEXT, transcript)
                                                    }
                                                    try {
                                                        context.startActivity(Intent.createChooser(shareIntent, "Export Chat Transcript"))
                                                    } catch (_: Exception) {}
                                                    snackbarHostState.showSnackbar(
                                                        if (saved) "Transcript saved to Downloads/ChatWave & ready to share"
                                                        else "Transcript ready to share"
                                                    )
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Pin to Home Screen") },
                                            leadingIcon = { Icon(Icons.Default.AddToHomeScreen, contentDescription = null) },
                                            onClick = {
                                                showMoreMenu = false
                                                onPinToHomeScreen()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!readReceiptsEnabled && chatThread?.aiChat != true) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Stealth Unseen Mode active • Your Seen ticks are hidden",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                if (scheduledMessages.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.86f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showScheduleDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${scheduledMessages.size} scheduled message(s) pending • Tap to manage",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                // Pinned Message Banner
                val pinnedId = chatThread?.pinnedMessageId ?: ""
                val pinnedText = chatThread?.pinnedMessageText ?: ""
                if (pinnedId.isNotBlank() && pinnedText.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 3.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val targetIndex = displayedMessages.indexOfFirst { it.id == pinnedId }
                                if (targetIndex >= 0) {
                                    scope.launch { listState.animateScrollToItem(targetIndex) }
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.PushPin,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Pinned Message",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    pinnedText,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { scope.launch { onUnpinMessage() } }) {
                                Icon(Icons.Default.Close, contentDescription = "Unpin", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Group Sub-Topics Bar (Telegram Topics style)
                if (chatThread?.group == true) {
                    val allTopics = remember(chatThread.topics) {
                        (listOf("General", "Announcements", "Media") + chatThread.topics).distinct()
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item {
                                FilterChip(
                                    selected = selectedTopic.isBlank(),
                                    onClick = { selectedTopic = "" },
                                    label = { Text("# All", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.height(34.dp)
                                )
                            }
                            items(allTopics) { topic ->
                                FilterChip(
                                    selected = selectedTopic.equals(topic, ignoreCase = true),
                                    onClick = { selectedTopic = if (selectedTopic.equals(topic, ignoreCase = true)) "" else topic },
                                    label = { Text("#$topic", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.height(34.dp)
                                )
                            }
                            item {
                                AssistChip(
                                    onClick = { showAddTopicDialog = true },
                                    label = { Text("+ Topic", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.height(34.dp)
                                )
                            }
                        }
                    }
                }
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
                // Live P2P Large-File Transfer Banner
                AnimatedVisibility(visible = p2pState !is P2pTransferUiState.Idle) {
                    val p2pCurrent = p2pState
                    Surface(
                        color = when (p2pCurrent) {
                            is P2pTransferUiState.Failed -> MaterialTheme.colorScheme.errorContainer
                            is P2pTransferUiState.Completed -> Color(0xFF064E3B)
                            else -> MaterialTheme.colorScheme.secondaryContainer
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = when (p2pCurrent) {
                                            is P2pTransferUiState.Completed -> Icons.Default.CheckCircle
                                            is P2pTransferUiState.Failed -> Icons.Default.ErrorOutline
                                            else -> Icons.Default.Bolt
                                        },
                                        contentDescription = "P2P Transfer Status",
                                        tint = when (p2pCurrent) {
                                            is P2pTransferUiState.Completed -> Color(0xFF34D399)
                                            is P2pTransferUiState.Failed -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    val statusText = when (p2pCurrent) {
                                        is P2pTransferUiState.PreparingOffer -> "Preparing P2P stream: ${p2pCurrent.fileName}"
                                        is P2pTransferUiState.WaitingForPeer -> "Waiting for peer to tap Receive (${p2pCurrent.fileName})"
                                        is P2pTransferUiState.Connecting -> "Connecting direct P2P DataChannel..."
                                        is P2pTransferUiState.Transferring -> {
                                            val pct = if (p2pCurrent.totalBytes > 0L) ((p2pCurrent.bytesTransferred * 100L) / p2pCurrent.totalBytes).toInt().coerceIn(0, 100) else 0
                                            val verb = if (p2pCurrent.isSending) "Sending" else "Receiving"
                                            "$verb ${p2pCurrent.fileName} • $pct%"
                                        }
                                        is P2pTransferUiState.Completed -> if (p2pCurrent.isSending) "Sent ${p2pCurrent.fileName} via P2P!" else "Saved ${p2pCurrent.fileName} to Downloads/ChatWave"
                                        is P2pTransferUiState.Failed -> p2pCurrent.reason
                                        P2pTransferUiState.Idle -> ""
                                    }
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (p2pCurrent is P2pTransferUiState.Completed) Color.White else MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = { p2pManager.resetSession() },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(
                                        text = if (p2pCurrent is P2pTransferUiState.Completed || p2pCurrent is P2pTransferUiState.Failed) "Dismiss" else "Cancel",
                                        color = if (p2pCurrent is P2pTransferUiState.Completed) Color(0xFF6EE7B7) else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (p2pCurrent is P2pTransferUiState.Transferring && p2pCurrent.totalBytes > 0L) {
                                Spacer(modifier = Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { (p2pCurrent.bytesTransferred.toFloat() / p2pCurrent.totalBytes.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            }
                        }
                    }
                }

                // Undo Send Safety Bar (4s)
                AnimatedVisibility(visible = pendingUndoMessage != null) {
                    val undoItem = pendingUndoMessage
                    Surface(
                        color = MaterialTheme.colorScheme.inverseSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Message sent",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.inverseOnSurface
                            )
                            TextButton(
                                onClick = {
                                    if (undoItem != null) {
                                        pendingUndoMessage = null
                                        textInput = undoItem.second
                                        scope.launch { onDeleteMessage(undoItem.first) }
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Undo", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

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
                                        val finalReply = if (isE2eeEnabled && canUseE2ee) {
                                            E2eeCryptoHelper.encryptMessage(context, currentUserId, peerE2eeKey, reply)
                                        } else reply
                                        val sentId = onSendMessage(finalReply, "", "", "text", 0L, 0, replyToMessage, false, false, isSilentMode, false, selectedTopic)
                                        replyToMessage = null
                                        if (sentId.isNotBlank()) pendingUndoMessage = sentId to reply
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
                        when (replyToMessage!!.fileType) {
                            "image" -> "📷 Photo"
                            "audio" -> "🎤 Voice message"
                            "poll" -> "📊 ${replyToMessage!!.pollQuestion}"
                            "task" -> "☑️ ${replyToMessage!!.taskTitle.ifBlank { "Shared Checklist" }}"
                            "location" -> "📍 ${replyToMessage!!.locationLabel.ifBlank { "Location" }}"
                            else -> "📎 ${replyToMessage!!.fileName}"
                        }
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

                if (isPeerBlocked && otherUid != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "You blocked this contact",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = { scope.launch { onToggleBlockUser(otherUid, true) } }) {
                                Text("Unblock")
                            }
                        }
                    }
                } else if (isRecordingAudio) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            isRecordingAudio = false
                            sendNextAudioViewOnce = false
                            voiceManager.cancelRecording()
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Cancel Recording", tint = MaterialTheme.colorScheme.error)
                        }
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "0:${recordingSeconds.toString().padStart(2, '0')}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (sendNextAudioViewOnce) Color(0xFFF43F5E) else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { sendNextAudioViewOnce = !sendNextAudioViewOnce }
                        ) {
                            Text(
                                text = if (sendNextAudioViewOnce) "🔥 1x" else "1x",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (sendNextAudioViewOnce) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            recordingWaveBars.forEach { frac ->
                                val barH = (6f + frac * 22f).dp
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(barH)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        FloatingActionButton(
                            onClick = {
                                isRecordingAudio = false
                                val markViewOnce = sendNextAudioViewOnce
                                sendNextAudioViewOnce = false
                                val recorded = voiceManager.stopRecording()
                                if (recorded != null) {
                                    scope.launch {
                                        onSendMessage("", recorded.first, "voice_${System.currentTimeMillis()}.m4a", "audio", 0L, recorded.second, replyToMessage, false, false, isSilentMode, markViewOnce, selectedTopic)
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
                    // Quick Send Modes Strip (E2EE Encryption, Secret Spoiler, Silent Send, AI Polish)
                    if ((textInput.isNotBlank() || canUseE2ee) && editingMessage == null && chatThread?.aiChat != true) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (canUseE2ee) {
                                item {
                                    FilterChip(
                                        selected = isE2eeEnabled,
                                        onClick = { isE2eeEnabled = !isE2eeEnabled },
                                        label = { Text(if (isE2eeEnabled) "🔐 E2EE Locked" else "🔐 Encrypt", style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.height(32.dp)
                                    )
                                }
                            }
                            if (textInput.isNotBlank()) {
                                item {
                                    FilterChip(
                                        selected = isSpoilerMode,
                                        onClick = { isSpoilerMode = !isSpoilerMode },
                                        label = { Text(if (isSpoilerMode) "🔒 Secret Spoiler ON" else "Spoiler", style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.height(32.dp)
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = isSilentMode,
                                        onClick = { isSilentMode = !isSilentMode },
                                        label = { Text(if (isSilentMode) "🔕 Silent Send ON" else "Silent", style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.height(32.dp)
                                    )
                                }
                                item {
                                    AssistChip(
                                        onClick = { showToneRewriteDialog = true },
                                        label = { Text("✨ AI Polish", style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.height(32.dp)
                                    )
                                }
                                item {
                                    AssistChip(
                                        onClick = { showScheduleDialog = true },
                                        label = { Text("⏰ Schedule", style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.height(32.dp)
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        IconButton(
                            onClick = { showAttachSheet = true },
                            modifier = Modifier.testTag("attach_menu_button")
                        ) {
                            Icon(Icons.Default.AddCircleOutline, contentDescription = "Attachments & Polls", tint = MaterialTheme.colorScheme.primary)
                        }
                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            placeholder = {
                                Text(
                                    when {
                                        isE2eeEnabled && canUseE2ee -> "🔐 E2EE encrypted message..."
                                        isSpoilerMode -> strings.secretSpoilerHint
                                        isSilentMode -> strings.silentHint
                                        selectedTopic.isNotBlank() -> "Message in #$selectedTopic..."
                                        else -> strings.messageHint
                                    }
                                )
                            },
                            trailingIcon = {
                                if (textInput.isNotBlank()) {
                                    IconButton(onClick = { showToneRewriteDialog = true }) {
                                        Icon(
                                            Icons.Default.AutoFixHigh,
                                            contentDescription = "AI Polish Draft",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            },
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
                                    val rawMsg = textInput.trim()
                                    val editTarget = editingMessage
                                    val replyTarget = replyToMessage
                                    val spoilerNow = isSpoilerMode
                                    val silentNow = isSilentMode
                                    val payloadText = if (editTarget == null && isE2eeEnabled && canUseE2ee) {
                                        E2eeCryptoHelper.encryptMessage(context, currentUserId, peerE2eeKey, rawMsg)
                                    } else rawMsg
                                    textInput = ""
                                    if (editTarget == null) onDraftChanged("")
                                    editingMessage = null
                                    replyToMessage = null
                                    isSpoilerMode = false
                                    scope.launch {
                                        try {
                                            if (editTarget != null) {
                                                onEditMessage(editTarget.id, rawMsg)
                                            } else {
                                                val sentId = onSendMessage(payloadText, "", "", "text", 0L, 0, replyTarget, false, spoilerNow, silentNow, false, selectedTopic)
                                                if (sentId.isNotBlank() && chatThread?.aiChat != true) {
                                                    pendingUndoMessage = sentId to rawMsg
                                                }
                                            }
                                        } catch (e: Exception) {
                                            snackbarHostState.showSnackbar("Send failed: ${e.localizedMessage ?: "Network error"}")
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
        ChatWallpaperBackground(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val msgTimeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(displayedMessages, key = { _, m -> m.id }) { index, msg ->
                    val currentDayLabel = msg.timestamp?.toDate()?.let { formatDayBadge(it) }
                    val prevDayLabel = if (index > 0) displayedMessages[index - 1].timestamp?.toDate()?.let { formatDayBadge(it) } else null

                    if (currentDayLabel != null && currentDayLabel != prevDayLabel) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                tonalElevation = 2.dp
                            ) {
                                Text(
                                    text = currentDayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    val isMe = msg.senderId == currentUserId
                    val timeStr = remember(msg.timestamp) {
                        msg.timestamp?.toDate()?.let { msgTimeFmt.format(it) } ?: ""
                    }
                    val isReadByOther = msg.readBy.any { it != currentUserId && it != "chatwave_ai" }
                    val isStarred = currentUserId in msg.starredBy
                    val bubbleShape = RoundedCornerShape(
                        topStart = bubbleRadius,
                        topEnd = bubbleRadius,
                        bottomStart = if (isMe) bubbleRadius else 4.dp,
                        bottomEnd = if (isMe) 4.dp else bubbleRadius
                    )

                    val swipeOffset = remember(msg.id) { Animatable(0f) }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(msg.id, msg.deleted) {
                                if (!msg.deleted) {
                                    detectHorizontalDragGestures(
                                        onHorizontalDrag = { _, dragAmount ->
                                            val next = (swipeOffset.value + dragAmount).coerceIn(0f, 180f)
                                            scope.launch { swipeOffset.snapTo(next) }
                                        },
                                        onDragEnd = {
                                            if (abs(swipeOffset.value) >= 110f) {
                                                SoundEffectsEngine.vibrateTap(context)
                                                replyToMessage = msg
                                            }
                                            scope.launch { swipeOffset.animateTo(0f) }
                                        },
                                        onDragCancel = {
                                            scope.launch { swipeOffset.animateTo(0f) }
                                        }
                                    )
                                }
                            }
                    ) {
                        val replyProgress = (swipeOffset.value / 110f).coerceIn(0f, 1f)
                        if (replyProgress > 0.05f) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = replyProgress),
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 6.dp)
                                    .size(36.dp)
                                    .alpha(replyProgress)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Reply,
                                        contentDescription = "Reply",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset { IntOffset(swipeOffset.value.roundToInt(), 0) },
                            horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
                        ) {
                            val isHighlighted = highlightedMessageId == msg.id
                            Box(
                                modifier = Modifier
                                    .widthIn(min = 104.dp, max = 304.dp)
                                    .clip(bubbleShape)
                                    .then(
                                        if (isHighlighted) {
                                            Modifier.border(2.dp, Color(0xFFFACC15), bubbleShape)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .then(
                                        if (isMe) {
                                            Modifier.background(
                                                Brush.horizontalGradient(
                                                    listOf(chatColors.outgoingBubble, chatColors.outgoingBubbleEnd)
                                                )
                                            )
                                        } else {
                                            Modifier.background(chatColors.incomingBubble)
                                        }
                                    )
                                    .combinedClickable(
                                        onClick = {
                                            if (msg.spoiler && msg.id !in revealedSpoilers) {
                                                revealedSpoilers = revealedSpoilers + msg.id
                                            } else if (!msg.deleted && msg.fileType == "image" && msg.fileData.isNotBlank() && !(msg.viewOnce && msg.viewOnceOpened)) {
                                                fullScreenImageMessage = msg
                                            } else if (!msg.deleted && msg.fileType == "video" && msg.fileData.isNotBlank()) {
                                                fullScreenVideoMessage = msg
                                            }
                                        },
                                        onDoubleClick = {
                                            if (!msg.deleted) {
                                                scope.launch {
                                                    onToggleReaction(msg.id, "❤️", msg.reactions[currentUserId])
                                                }
                                            }
                                        },
                                        onLongClick = { contextMenuMessage = msg }
                                    )
                            ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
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
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 6.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                val idx = displayedMessages.indexOfFirst { it.id == msg.replyToId }
                                                if (idx >= 0) {
                                                    scope.launch {
                                                        listState.animateScrollToItem(idx)
                                                        highlightedMessageId = msg.replyToId
                                                        delay(1600)
                                                        if (highlightedMessageId == msg.replyToId) {
                                                            highlightedMessageId = null
                                                        }
                                                    }
                                                } else {
                                                    scope.launch { snackbarHostState.showSnackbar("Original message not in current view") }
                                                }
                                            }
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
                                    when {
                                        msg.fileType == "call" -> {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable(enabled = effectivePeer != null) {
                                                        effectivePeer?.let { peer ->
                                                            val kind = if (msg.text.contains("Video", ignoreCase = true)) "video" else "audio"
                                                            scope.launch { onStartCall(peer, kind) }
                                                        }
                                                    }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = if (msg.text.contains("Video", ignoreCase = true)) Icons.Default.Videocam else Icons.Default.Call,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = msg.text.ifBlank { "Voice / Video Call" },
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        if (otherUser != null) {
                                                            Text(
                                                                text = "Tap to call back",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.primary
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        msg.fileType == "poll" && msg.pollOptions.isNotEmpty() -> {
                                            PollBubbleContent(
                                                msg = msg,
                                                currentUserId = currentUserId,
                                                onVote = { optionIdx ->
                                                    scope.launch { onVotePoll(msg.id, optionIdx.toLong()) }
                                                }
                                            )
                                        }
                                        msg.fileType == "image" && msg.viewOnce -> {
                                            Surface(
                                                color = if (msg.viewOnceOpened || msg.fileData.isBlank()) {
                                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                                } else {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                },
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable(enabled = !msg.viewOnceOpened && msg.fileData.isNotBlank()) {
                                                        fullScreenImageMessage = msg
                                                    }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = if (msg.viewOnceOpened || msg.fileData.isBlank()) Icons.Default.VisibilityOff else Icons.Default.LooksOne,
                                                        contentDescription = null,
                                                        tint = if (msg.viewOnceOpened || msg.fileData.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                    Column {
                                                        Text(
                                                            text = if (msg.viewOnceOpened || msg.fileData.isBlank()) "Opened View-Once Photo" else "View-Once Photo",
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                        if (!msg.viewOnceOpened && msg.fileData.isNotBlank()) {
                                                            Text(
                                                                text = "Tap to view securely once",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.primary
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                        }
                                        msg.fileType == "image" && msg.fileData.isNotBlank() -> {
                                            val bmp = BitmapSafeUtils.rememberBase64ImageBitmap(msg.fileData, maxDim = 960)
                                            if (bmp != null) {
                                                Image(
                                                    bitmap = bmp,
                                                    contentDescription = "Shared photo",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(195.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                            }
                                        }
                                        msg.fileType == "document" && msg.fileData.isNotBlank() -> {
                                            val isPdfDoc = msg.fileName.lowercase().endsWith(".pdf")
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable(enabled = isPdfDoc) { activePdfMessage = msg }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        if (isPdfDoc) Icons.Default.PictureAsPdf else Icons.Default.Description,
                                                        contentDescription = null,
                                                        tint = if (isPdfDoc) Color(0xFFEF4444) else MaterialTheme.colorScheme.primary
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = msg.fileName.ifBlank { "Document" },
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        val kbLabel = if (msg.fileSize > 0L) "${(msg.fileSize / 1024).coerceAtLeast(1)} KB" else ""
                                                        val pdfHint = if (isPdfDoc) (if (kbLabel.isNotBlank()) "$kbLabel • Tap to Read PDF" else "Tap to Read PDF") else kbLabel
                                                        if (pdfHint.isNotBlank()) {
                                                            Text(
                                                                text = pdfHint,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = if (isPdfDoc) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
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
                                        }
                                        msg.fileType == "video" && msg.fileData.isNotBlank() -> {
                                            Surface(
                                                color = Color(0xFF0F172A),
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { fullScreenVideoMessage = msg }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = Color(0xFF34D399).copy(alpha = 0.22f),
                                                        modifier = Modifier.size(44.dp)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(
                                                                Icons.Default.PlayArrow,
                                                                contentDescription = "Play Video Clip",
                                                                tint = Color(0xFF34D399),
                                                                modifier = Modifier.size(26.dp)
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = msg.fileName.ifBlank { "Video Clip.mp4" },
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color.White,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        val kbText = if (msg.fileSize > 0L) "${(msg.fileSize / 1024).coerceAtLeast(1)} KB • " else ""
                                                        Text(
                                                            text = "${kbText}Tap to play video",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color(0xFF34D399)
                                                        )
                                                    }
                                                    Icon(Icons.Default.Fullscreen, contentDescription = null, tint = Color.White.copy(alpha = 0.7f))
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                        }
                                        msg.fileType == "audio" && msg.viewOnce && (msg.viewOnceOpened || msg.fileData.isBlank()) -> {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Default.MicOff, contentDescription = "Disappearing Audio Played", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = "Disappearing Voice Note • Played",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                        }
                                        msg.fileType == "audio" && msg.fileData.isNotBlank() -> {
                                            val isPlaying = playingAudioMsgId == msg.id
                                            val transcript = audioTranscripts[msg.id]
                                            val isTranscribing = msg.id in transcribingIds
                                            Column(modifier = Modifier.widthIn(min = 215.dp)) {
                                                if (msg.viewOnce) {
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = Color(0xFFF43F5E).copy(alpha = 0.16f),
                                                        modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
                                                    ) {
                                                        Text(
                                                            text = "🔥 Disappearing 1x Audio",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color(0xFFF43F5E),
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    IconButton(
                                                        onClick = {
                                                            voiceManager.togglePlay(
                                                                messageId = msg.id,
                                                                base64Audio = msg.fileData,
                                                                onCompleted = {
                                                                    if (msg.viewOnce && msg.senderId != currentUserId) {
                                                                        scope.launch { onMarkViewOnceOpened(msg.id) }
                                                                    }
                                                                }
                                                            ) { playingId ->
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
                                                    VoiceWaveformBars(
                                                        isPlaying = isPlaying,
                                                        progressFraction = if (isPlaying) audioProgress else 0f,
                                                        onSeek = { frac ->
                                                            if (isPlaying) {
                                                                voiceManager.seekToFraction(frac)
                                                                audioProgress = frac
                                                            }
                                                        },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = com.example.util.formatDurationSec(msg.audioDurationSec),
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Box(
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                                            .clickable {
                                                                audioPlaybackSpeed = voiceManager.cycleSpeed()
                                                            }
                                                            .padding(horizontal = 7.dp, vertical = 4.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = "${audioPlaybackSpeed}x",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                }
                                                Row(
                                                    modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .clickable(enabled = !isTranscribing) {
                                                                scope.launch {
                                                                    transcribingIds = transcribingIds + msg.id
                                                                    val res = onTranscribeAudio(msg.fileData)
                                                                    if (res.isNotBlank()) {
                                                                        audioTranscripts[msg.id] = res
                                                                    }
                                                                    transcribingIds = transcribingIds - msg.id
                                                                }
                                                            }
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            if (isTranscribing) {
                                                                CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                                                                Spacer(modifier = Modifier.width(6.dp))
                                                                Text("Transcribing...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                                            } else {
                                                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
                                                                Spacer(modifier = Modifier.width(4.dp))
                                                                Text(
                                                                    text = if (transcript == null) "Transcribe AI" else "Re-transcribe",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = MaterialTheme.colorScheme.primary
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                if (!transcript.isNullOrBlank()) {
                                                    Surface(
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(top = 6.dp)
                                                    ) {
                                                        Text(
                                                            text = transcript,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            modifier = Modifier.padding(8.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        msg.fileType == "p2p_file" -> {
                                            val sizeMb = String.format(Locale.US, "%.2f MB", msg.fileSize / (1024.0 * 1024.0))
                                            val peerAnswered = msg.taskDoneBy.any { it.key != msg.senderId && it.value.isNotEmpty() }
                                            Surface(
                                                color = Color(0xFF0F172A),
                                                shape = RoundedCornerShape(14.dp),
                                                border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.45f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = Color(0xFF10B981).copy(alpha = 0.2f),
                                                            modifier = Modifier.size(40.dp)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(Icons.Default.Bolt, contentDescription = "P2P Direct File", tint = Color(0xFF34D399))
                                                            }
                                                        }
                                                        Spacer(modifier = Modifier.width(10.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = msg.fileName.ifBlank { "Large P2P File" },
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                fontWeight = FontWeight.Bold,
                                                                color = Color.White,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                text = "$sizeMb • Direct WebRTC DataChannel",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = Color(0xFF34D399)
                                                            )
                                                        }
                                                    }
                                                    if (isMe) {
                                                        Text(
                                                            text = if (peerAnswered) "⚡ Peer responded — keep chat open while streaming" else "⚡ Ready for direct P2P pickup — stay in chat",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color.White.copy(alpha = 0.78f)
                                                        )
                                                    } else {
                                                        Button(
                                                            onClick = {
                                                                p2pManager.startReceiverSession(
                                                                    fileName = msg.fileName,
                                                                    fileSize = msg.fileSize,
                                                                    offerSdp = msg.fileData,
                                                                    senderCandidates = msg.taskItems,
                                                                    onAnswerAndCandidatesReady = { signals ->
                                                                        onPublishP2pAnswer(msg.id, signals)
                                                                    }
                                                                )
                                                            },
                                                            colors = ButtonDefaults.buttonColors(
                                                                containerColor = Color(0xFF10B981),
                                                                contentColor = Color.White
                                                            ),
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .heightIn(min = 48.dp)
                                                        ) {
                                                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Text("Receive via P2P", fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                        }
                                        msg.fileType == "task" && msg.taskItems.isNotEmpty() -> {
                                            TaskChecklistBubbleContent(
                                                msg = msg,
                                                onToggleItem = { itemId, currentlyDone ->
                                                    scope.launch { onToggleTaskItem(msg.id, itemId, currentlyDone) }
                                                }
                                            )
                                        }
                                        msg.fileType == "location" -> {
                                            LocationBubbleContent(
                                                msg = msg,
                                                isMe = isMe,
                                                onOpenMaps = {
                                                    LocationTrackerHelper.openInMaps(
                                                        context,
                                                        msg.latitude,
                                                        msg.longitude,
                                                        msg.locationLabel
                                                    )
                                                },
                                                onStopLive = {
                                                    scope.launch { onStopLiveLocation(msg.id) }
                                                }
                                            )
                                        }
                                    }

                                    if (msg.text.isNotBlank() && msg.fileType != "call" && msg.fileType != "p2p_file") {
                                        val isE2eeMsg = remember(msg.text) { E2eeCryptoHelper.isEncryptedPayload(msg.text) }
                                        val resolvedText = remember(msg.text, peerE2eeKey, currentUserId) {
                                            if (isE2eeMsg) E2eeCryptoHelper.decryptMessage(context, currentUserId, peerE2eeKey, msg.text)
                                            else msg.text
                                        }
                                        val firstUrl = remember(resolvedText) {
                                            if (msg.deleted) null else LinkPreviewHelper.extractFirstUrl(resolvedText)
                                        }
                                        val linkSafety = remember(firstUrl) {
                                            firstUrl?.let { LinkPreviewHelper.assessLinkSafety(it) }
                                        }
                                        val displayText = remember(resolvedText, firstUrl) {
                                            if (firstUrl == null) {
                                                AnnotatedString(resolvedText)
                                            } else {
                                                val urls = LinkPreviewHelper.extractUrls(resolvedText)
                                                buildAnnotatedString {
                                                    var cursor = 0
                                                    val lower = resolvedText.lowercase()
                                                    val ranges = urls.mapNotNull { u ->
                                                        val raw = u.removePrefix("https://").removePrefix("http://")
                                                        val idxFull = lower.indexOf(u.lowercase(), cursor)
                                                        val idx = if (idxFull >= 0) idxFull else lower.indexOf(raw.lowercase(), cursor)
                                                        if (idx >= 0) {
                                                            val end = if (idxFull >= 0) idx + u.length else idx + raw.length
                                                            idx to end
                                                        } else null
                                                    }.sortedBy { it.first }

                                                    for ((start, end) in ranges) {
                                                        if (start > cursor) append(resolvedText.substring(cursor, start))
                                                        withStyle(
                                                            SpanStyle(
                                                                color = Color(0xFF0284C7),
                                                                textDecoration = TextDecoration.Underline,
                                                                fontWeight = FontWeight.Medium
                                                            )
                                                        ) {
                                                            append(resolvedText.substring(start, end))
                                                        }
                                                        cursor = end
                                                    }
                                                    if (cursor < resolvedText.length) {
                                                        append(resolvedText.substring(cursor))
                                                    }
                                                }
                                            }
                                        }
                                        if (isE2eeMsg || msg.topicTag.isNotBlank()) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.padding(bottom = 2.dp)
                                            ) {
                                                if (isE2eeMsg) {
                                                    Text(
                                                        text = "🔐 E2EE",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color(0xFF059669),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                if (msg.topicTag.isNotBlank()) {
                                                    Text(
                                                        text = "#${msg.topicTag}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    if (msg.spoiler && msg.id !in revealedSpoilers) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.padding(vertical = 2.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.VisibilityOff,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "Secret Spoiler • Tap to reveal",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = displayText,
                                            fontSize = (15f * chatColors.messageFontScale).sp,
                                            lineHeight = (21f * chatColors.messageFontScale).sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (firstUrl != null && (!msg.spoiler || msg.id in revealedSpoilers)) {
                                        if (linkSafety != null && linkSafety.level != LinkSafetyLevel.SAFE_HTTPS) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (linkSafety.level == LinkSafetyLevel.SUSPICIOUS_PHISHING) {
                                                    MaterialTheme.colorScheme.errorContainer
                                                } else {
                                                    Color(0xFFFEF3C7)
                                                }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        Icons.Default.Warning,
                                                        contentDescription = null,
                                                        tint = if (linkSafety.level == LinkSafetyLevel.SUSPICIOUS_PHISHING) {
                                                            MaterialTheme.colorScheme.error
                                                        } else Color(0xFFD97706),
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = linkSafety.level.label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (linkSafety.level == LinkSafetyLevel.SUSPICIOUS_PHISHING) {
                                                            MaterialTheme.colorScheme.onErrorContainer
                                                        } else Color(0xFF92400E)
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        WebLinkPreviewCard(
                                            url = firstUrl,
                                            onOpenUrl = { safeOpenUrl(firstUrl) },
                                            onCopyUrl = {
                                                clipboard.setText(AnnotatedString(firstUrl))
                                                scope.launch { snackbarHostState.showSnackbar("Link copied") }
                                            },
                                            onExplainWithAi = { preview ->
                                                scope.launch {
                                                    isAnalyzingLink = true
                                                    val explanation = onAnalyzeWebLink(
                                                        preview.url,
                                                        preview.title,
                                                        preview.description
                                                    )
                                                    isAnalyzingLink = false
                                                    linkAiInsightResult = preview.url to explanation
                                                }
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                modifier = Modifier.align(Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (msg.silent && !msg.deleted) {
                                    Icon(
                                        imageVector = Icons.Default.NotificationsOff,
                                        contentDescription = "Silent",
                                        modifier = Modifier.size(12.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                if (isStarred && !msg.deleted) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = "Starred",
                                        modifier = Modifier.size(12.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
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
                                            contentDescription = if (isReadByOther) "Seen" else "Sent (Unseen)",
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
            val showScrollToBottom by remember(displayedMessages.size) {
                derivedStateOf {
                    val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    displayedMessages.isNotEmpty() && lastVisible < displayedMessages.size - 3
                }
            }
            AnimatedVisibility(
                visible = showScrollToBottom,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            listState.animateScrollToItem((displayedMessages.size - 1).coerceAtLeast(0))
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Jump to latest")
                }
            }
            }
        }
    }

    // Attachment Action BottomSheet
    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Share & Quick Tools", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    AttachGridItem(Icons.Default.Image, "Photo", MaterialTheme.colorScheme.primary) {
                        showAttachSheet = false
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    AttachGridItem(Icons.Default.VideoLibrary, "Video Clip", Color(0xFFEC4899)) {
                        showAttachSheet = false
                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    }
                    AttachGridItem(Icons.Default.Description, "Document", MaterialTheme.colorScheme.secondary) {
                        showAttachSheet = false
                        docPicker.launch("*/*")
                    }
                    AttachGridItem(Icons.Default.Poll, "Live Poll", MaterialTheme.colorScheme.tertiary) {
                        showAttachSheet = false
                        showCreatePollDialog = true
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    AttachGridItem(Icons.Default.Bolt, "Snippets", Color(0xFFF59E0B)) {
                        showAttachSheet = false
                        showTemplatesDialog = true
                    }
                    AttachGridItem(Icons.Default.Checklist, "Checklist", Color(0xFF6366F1)) {
                        showAttachSheet = false
                        showTaskDialog = true
                    }
                    AttachGridItem(Icons.Default.LocationOn, "Location", Color(0xFF10B981)) {
                        showAttachSheet = false
                        showLocationSheet = true
                    }
                    AttachGridItem(Icons.Default.Schedule, "Schedule", Color(0xFF0EA5E9)) {
                        showAttachSheet = false
                        showScheduleDialog = true
                    }
                }
                HorizontalDivider()
                Text("Web & External Apps", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    AttachGridItem(Icons.Default.Language, "Web Link", MaterialTheme.colorScheme.primary) {
                        showAttachSheet = false
                        onOpenWebLinks()
                    }
                    AttachGridItem(Icons.Default.Forum, "WhatsApp", Color(0xFF128C7E)) {
                        showAttachSheet = false
                        onOpenSocialBridge(ExternalChannel.WHATSAPP, textInput, otherUser?.phoneNumber ?: "", otherUser?.instagramHandle ?: "")
                    }
                    AttachGridItem(Icons.Default.PhotoCamera, "Instagram", Color(0xFFC13584)) {
                        showAttachSheet = false
                        onOpenSocialBridge(ExternalChannel.INSTAGRAM, textInput, otherUser?.phoneNumber ?: "", otherUser?.instagramHandle ?: "")
                    }
                    AttachGridItem(Icons.Default.Sms, "SMS", Color(0xFF0284C7)) {
                        showAttachSheet = false
                        onOpenSocialBridge(ExternalChannel.SMS, textInput, otherUser?.phoneNumber ?: "", otherUser?.instagramHandle ?: "")
                    }
                }
                HorizontalDivider()
                Text("Media Vault, AI Art & Shortcuts", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    AttachGridItem(Icons.Default.AutoAwesome, "AI Image", Color(0xFFEC4899)) {
                        showAttachSheet = false
                        generatedAiImageB64 = null
                        aiImagePrompt = ""
                        showAiImageGenDialog = true
                    }
                    AttachGridItem(Icons.Default.Collections, "Gallery", Color(0xFFA855F7)) {
                        showAttachSheet = false
                        showMediaGallerySheet = true
                    }
                    AttachGridItem(Icons.Default.LooksOne, "View-Once", Color(0xFFF43F5E)) {
                        showAttachSheet = false
                        sendNextPhotoViewOnce = true
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    AttachGridItem(Icons.Default.Wallpaper, "Wallpaper", Color(0xFF3B82F6)) {
                        showAttachSheet = false
                        onOpenThemeStudio()
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start
                ) {
                    AttachGridItem(Icons.Default.Bolt, "P2P Big File", Color(0xFF10B981)) {
                        showAttachSheet = false
                        p2pFilePicker.launch(arrayOf("*/*"))
                    }
                }
            }
        }
    }

    if (showTemplatesDialog) {
        QuickTemplatesDialog(
            templates = quickTemplates,
            onAddTemplate = onAddQuickTemplate,
            onRemoveTemplate = onRemoveQuickTemplate,
            onSelectTemplate = { phrase ->
                textInput = if (textInput.isBlank()) phrase else "$textInput $phrase"
            },
            onDismiss = { showTemplatesDialog = false }
        )
    }

    if (showCreatePollDialog) {
        CreatePollDialog(
            onDismiss = { showCreatePollDialog = false },
            onCreatePoll = onSendPoll
        )
    }

    if (showToneRewriteDialog) {
        AiToneRewriteDialog(
            originalDraft = textInput,
            onDismiss = { showToneRewriteDialog = false },
            onRewriteWithTone = onRewriteTone,
            onApplyText = { polished -> textInput = polished }
        )
    }

    if (showMediaGallerySheet) {
        SharedMediaGallerySheet(
            chatTitle = effectiveTitle,
            messages = messages,
            playingAudioMsgId = playingAudioMsgId,
            onPlayVoiceNote = { msg ->
                if (!msg.viewOnce || !msg.viewOnceOpened) {
                    voiceManager.togglePlay(
                        messageId = msg.id,
                        base64Audio = msg.fileData,
                        onCompleted = {
                            if (msg.viewOnce && msg.senderId != currentUserId) {
                                scope.launch { onMarkViewOnceOpened(msg.id) }
                            }
                        }
                    ) { playingId ->
                        playingAudioMsgId = playingId
                    }
                }
            },
            onDownloadFile = { msg ->
                val ok = saveToDownloads(msg.fileData, msg.fileName.ifBlank { "chatwave_file" }, "application/octet-stream")
                snackbarHostState.showSnackbar(if (ok) "Saved to Downloads/ChatWave" else "Failed to save file")
            },
            onOpenUrl = { url ->
                showMediaGallerySheet = false
                onOpenUrl(url)
            },
            onDismiss = { showMediaGallerySheet = false }
        )
    }

    if (showTaskDialog) {
        CreateTaskChecklistDialog(
            onSendTaskList = { title, items ->
                scope.launch { onSendTaskList(title, items) }
            },
            onDismiss = { showTaskDialog = false }
        )
    }

    if (showScheduleDialog) {
        ScheduleMessageDialog(
            initialDraft = textInput,
            existingScheduled = scheduledMessages,
            onSchedule = { draft, deliverAtMs ->
                onScheduleMessage(draft, deliverAtMs, isSpoilerMode, isSilentMode)
                if (draft.trim() == textInput.trim()) textInput = ""
                scope.launch { snackbarHostState.showSnackbar("Message scheduled!") }
            },
            onCancelScheduled = onCancelScheduled,
            onSendNowScheduled = { item ->
                onSendNowScheduled(item)
                showScheduleDialog = false
            },
            onDismiss = { showScheduleDialog = false }
        )
    }

    if (showLocationSheet) {
        ShareLocationSheet(
            onSendLocation = { lat, lng, label, liveMinutes ->
                scope.launch { onShareLocation(lat, lng, label, liveMinutes) }
            },
            onDismiss = { showLocationSheet = false }
        )
    }

    aiSummaryResult?.let { summary ->
        AlertDialog(
            onDismissRequest = { aiSummaryResult = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI Chat Catch-Up")
                }
            },
            text = { Text(summary, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { aiSummaryResult = null }) { Text("Got it") }
            }
        )
    }

    if (isAnalyzingLink) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Analyzing Web Link...") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text("Generating AI insight for this link...")
                }
            },
            confirmButton = {}
        )
    }

    linkAiInsightResult?.let { (url, insight) ->
        AlertDialog(
            onDismissRequest = { linkAiInsightResult = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI Web Link Insight")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = LinkPreviewHelper.extractDomain(url),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(insight, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = url
                    linkAiInsightResult = null
                    onOpenUrl(target)
                }) { Text("Open Link") }
            },
            dismissButton = {
                TextButton(onClick = { linkAiInsightResult = null }) { Text("Close") }
            }
        )
    }

    if (showChatInfoSheet) {
        ChatVaultInfoSheet(
            chatTitle = effectiveTitle,
            chatThread = chatThread,
            currentUserId = currentUserId,
            messages = messages,
            allUsers = allUsers,
            onDismiss = { showChatInfoSheet = false },
            onToggleMute = onToggleMuteChat,
            onSetDisappearTimer = onSetDisappearTimer,
            onOpenThemeStudio = {
                showChatInfoSheet = false
                onOpenThemeStudio()
            },
            onOpenSocialBridge = { ch, ph, ig ->
                onOpenSocialBridge(ch, "", ph, ig)
            },
            onOpenImage = { img ->
                showChatInfoSheet = false
                fullScreenImageMessage = img
            },
            onOpenUrl = { url ->
                showChatInfoSheet = false
                onOpenUrl(url)
            },
            onAddMember = onAddGroupMember,
            onRenameGroup = onRenameGroup,
            blockedUserIds = blockedUserIds,
            onToggleBlockUser = onToggleBlockUser,
            onLeaveGroup = onLeaveGroup
        )
    }

    // Long-press Context Menu Dialog
    contextMenuMessage?.let { target ->
        val isStarred = currentUserId in target.starredBy
        val isPinnedMsg = chatThread?.pinnedMessageId == target.id
        val resolvedText = remember(target.text, currentUserId, peerE2eeKey) {
            E2eeCryptoHelper.decryptMessage(context, currentUserId, peerE2eeKey, target.text)
        }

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
                        ListItem(
                            leadingContent = {
                                Icon(
                                    if (isStarred) Icons.Default.StarOutline else Icons.Default.Star,
                                    contentDescription = null
                                )
                            },
                            headlineContent = { Text(if (isStarred) "Unstar Message" else "Star Message") },
                            modifier = Modifier.clickable {
                                scope.launch {
                                    onToggleStarMessage(target.id, isStarred)
                                    contextMenuMessage = null
                                }
                            }
                        )
                        ListItem(
                            leadingContent = { Icon(Icons.Default.PushPin, contentDescription = null) },
                            headlineContent = { Text(if (isPinnedMsg) "Unpin from Chat" else "Pin in Chat") },
                            modifier = Modifier.clickable {
                                val preview = resolvedText.ifBlank {
                                    target.pollQuestion.ifBlank { target.fileName.ifBlank { "Pinned message" } }
                                }
                                scope.launch {
                                    if (isPinnedMsg) onUnpinMessage() else onPinMessage(target.id, preview)
                                    contextMenuMessage = null
                                }
                            }
                        )
                        if (resolvedText.isNotBlank()) {
                            val targetUrl = LinkPreviewHelper.extractFirstUrl(resolvedText)
                            if (targetUrl != null) {
                                ListItem(
                                    leadingContent = { Icon(Icons.Default.OpenInBrowser, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                    headlineContent = { Text("Open Link in Browser") },
                                    modifier = Modifier.clickable {
                                        contextMenuMessage = null
                                        safeOpenUrl(targetUrl)
                                    }
                                )
                                ListItem(
                                    leadingContent = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                    headlineContent = { Text("AI Explain Web Link") },
                                    modifier = Modifier.clickable {
                                        contextMenuMessage = null
                                        scope.launch {
                                            isAnalyzingLink = true
                                            val preview = LinkPreviewHelper.fetchMetadata(targetUrl)
                                            val explanation = onAnalyzeWebLink(preview.url, preview.title, preview.description)
                                            isAnalyzingLink = false
                                            linkAiInsightResult = preview.url to explanation
                                        }
                                    }
                                )
                            }
                            ListItem(
                                leadingContent = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                headlineContent = { Text("Copy Text") },
                                modifier = Modifier.clickable {
                                    clipboard.setText(AnnotatedString(resolvedText))
                                    contextMenuMessage = null
                                    scope.launch { snackbarHostState.showSnackbar("Copied to clipboard") }
                                }
                            )
                            ListItem(
                                leadingContent = { Icon(Icons.Default.Translate, contentDescription = null) },
                                headlineContent = { Text("Translate with AI (BN ↔ EN)") },
                                modifier = Modifier.clickable {
                                    val src = resolvedText
                                    contextMenuMessage = null
                                    scope.launch {
                                        val translated = onTranslateMessage(src)
                                        translatedResult = Pair(src, translated)
                                    }
                                }
                            )
                            ListItem(
                                leadingContent = { Icon(Icons.Default.Share, contentDescription = null) },
                                headlineContent = { Text("Send to WhatsApp / IG / SMS") },
                                modifier = Modifier.clickable {
                                    val src = resolvedText
                                    contextMenuMessage = null
                                    onOpenSocialBridge(ExternalChannel.WHATSAPP, src, otherUser?.phoneNumber ?: "", otherUser?.instagramHandle ?: "")
                                }
                            )
                        }
                        val seenPeersCount = target.readBy.count { it != target.senderId && it != "chatwave_ai" }
                        ListItem(
                            leadingContent = {
                                Icon(
                                    if (seenPeersCount > 0) Icons.Default.DoneAll else Icons.Default.Done,
                                    contentDescription = null,
                                    tint = if (seenPeersCount > 0) chatColors.readTick else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            headlineContent = {
                                Text(if (seenPeersCount > 0) "Seen by $seenPeersCount" else "Unseen • Not read yet")
                            },
                            modifier = Modifier.clickable {
                                seenByMessage = target
                                contextMenuMessage = null
                            }
                        )
                        if (target.fileType != "poll") {
                            ListItem(
                                leadingContent = { Icon(Icons.AutoMirrored.Filled.Forward, contentDescription = null) },
                                headlineContent = { Text("Forward") },
                                modifier = Modifier.clickable {
                                    forwardSourceMessage = target
                                    contextMenuMessage = null
                                }
                            )
                        }
                        if (target.senderId == currentUserId && resolvedText.isNotBlank() && !E2eeCryptoHelper.isEncryptedPayload(target.text)) {
                            ListItem(
                                leadingContent = { Icon(Icons.Default.Edit, contentDescription = null) },
                                headlineContent = { Text("Edit") },
                                modifier = Modifier.clickable {
                                    editingMessage = target
                                    textInput = resolvedText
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

    seenByMessage?.let { msg ->
        val seenByPeers = msg.readBy.filter { it != msg.senderId && it != "chatwave_ai" }.distinct()
        val unseenList = chatThread?.participants
            ?.filter { it != msg.senderId && it != "chatwave_ai" && it !in seenByPeers }
            .orEmpty()

        AlertDialog(
            onDismissRequest = { seenByMessage = null },
            title = { Text("Seen & Unseen Status") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Seen by (${seenByPeers.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    if (seenByPeers.isEmpty()) {
                        Text(
                            text = "No one has seen this message yet",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        seenByPeers.forEach { uid ->
                            val readerName = if (uid == currentUserId) "You" else chatThread?.participantNames?.get(uid) ?: uid
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.DoneAll, contentDescription = null, tint = chatColors.readTick, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(readerName, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    if (unseenList.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            text = "Unseen (${unseenList.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold
                        )
                        unseenList.forEach { uid ->
                            val peerName = if (uid == currentUserId) "You" else chatThread?.participantNames?.get(uid) ?: uid
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Done, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(peerName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { seenByMessage = null }) { Text("Close") }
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

    // Full Screen Image Viewer (with Screenshot Protection + Wipe on View-Once)
    fullScreenImageMessage?.let { imgMsg ->
        DisposableEffect(imgMsg.id, imgMsg.viewOnce) {
            val activity = context.findActivity()
            if (imgMsg.viewOnce) {
                try {
                    activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } catch (_: Throwable) {}
            }
            onDispose {
                if (imgMsg.viewOnce) {
                    try {
                        activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } catch (_: Throwable) {}
                    if (imgMsg.senderId != currentUserId) {
                        scope.launch { onMarkViewOnceOpened(imgMsg.id) }
                    }
                }
            }
        }
        Dialog(
            onDismissRequest = { fullScreenImageMessage = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                val bmp = BitmapSafeUtils.rememberBase64ImageBitmap(imgMsg.fileData, maxDim = 1440)
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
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
                    if (imgMsg.viewOnce) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFFF43F5E).copy(alpha = 0.85f)
                        ) {
                            Text(
                                text = "View-Once • Protected",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    } else {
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

    // Full Screen Video Clip Player
    fullScreenVideoMessage?.let { videoMsg ->
        var videoDecodeFailed by remember(videoMsg.id) { mutableStateOf(false) }
        val tempFile by produceState<File?>(initialValue = null, key1 = videoMsg.id) {
            value = withContext(Dispatchers.IO) {
                try {
                    val bytes = Base64.decode(videoMsg.fileData, Base64.DEFAULT)
                    File(context.cacheDir, "clip_${videoMsg.id}.mp4").apply { writeBytes(bytes) }
                } catch (_: Exception) {
                    videoDecodeFailed = true
                    null
                }
            }
        }
        DisposableEffect(tempFile) {
            onDispose {
                try { tempFile?.delete() } catch (_: Exception) {}
            }
        }
        Dialog(
            onDismissRequest = { fullScreenVideoMessage = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                val readyFile = tempFile
                if (readyFile != null) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                val controller = MediaController(ctx)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoPath(readyFile.absolutePath)
                                setOnPreparedListener { mp ->
                                    mp.isLooping = true
                                    start()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (videoDecodeFailed) {
                    Text(
                        text = "Unable to decode video clip",
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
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
                    IconButton(
                        onClick = { fullScreenVideoMessage = null },
                        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close Video", tint = Color.White)
                    }
                    IconButton(
                        onClick = {
                            scope.launch {
                                val ok = saveToDownloads(
                                    videoMsg.fileData,
                                    videoMsg.fileName.ifBlank { "ChatWave_Clip_${System.currentTimeMillis()}.mp4" },
                                    "video/mp4"
                                )
                                snackbarHostState.showSnackbar(if (ok) "Saved to Downloads/ChatWave" else "Save failed")
                            }
                        },
                        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Default.Download, contentDescription = "Save Video", tint = Color.White)
                    }
                }
            }
        }
    }

    pendingPhotoEditor?.let { (b64, initialViewOnce) ->
        PhotoMarkupEditorDialog(
            initialBase64 = b64,
            initialViewOnce = initialViewOnce,
            onSendEdited = { finalB64, caption, isViewOnce ->
                pendingPhotoEditor = null
                scope.launch {
                    val fileName = if (isViewOnce) "ViewOnce_Photo.jpg" else "Edited_${System.currentTimeMillis()}.jpg"
                    onSendMessage(caption, finalB64, fileName, "image", 0L, 0, replyToMessage, false, false, isSilentMode, isViewOnce, selectedTopic)
                    replyToMessage = null
                }
            },
            onDismiss = { pendingPhotoEditor = null }
        )
    }

    activePdfMessage?.let { pdfMsg ->
        InAppPdfViewerDialog(
            fileName = pdfMsg.fileName.ifBlank { "Document.pdf" },
            base64Data = pdfMsg.fileData,
            onSaveToDownloads = {
                scope.launch {
                    val ok = saveToDownloads(pdfMsg.fileData, pdfMsg.fileName.ifBlank { "ChatWave.pdf" }, "application/pdf")
                    snackbarHostState.showSnackbar(if (ok) "PDF saved to Downloads/ChatWave" else "Failed to save PDF")
                }
            },
            onDismiss = { activePdfMessage = null }
        )
    }

    if (showAiImageGenDialog) {
        AlertDialog(
            onDismissRequest = { if (!isGeneratingAiImage) showAiImageGenDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI Image Studio")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Describe an image, sticker, or poster to generate and send straight into this chat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = aiImagePrompt,
                        onValueChange = { aiImagePrompt = it },
                        label = { Text("Image Prompt (EN / বাংলা)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isGeneratingAiImage) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Generating AI artwork...", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    val genBmp = generatedAiImageB64?.let {
                        BitmapSafeUtils.rememberBase64ImageBitmap(it, maxDim = 640)
                    }
                    if (genBmp != null) {
                        Image(
                            bitmap = genBmp,
                            contentDescription = "Generated AI artwork",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                }
            },
            confirmButton = {
                if (generatedAiImageB64 != null) {
                    Button(onClick = {
                        val imgB64 = generatedAiImageB64!!
                        val cap = aiImagePrompt.trim()
                        showAiImageGenDialog = false
                        generatedAiImageB64 = null
                        scope.launch {
                            onSendMessage(cap, imgB64, "AI_Art_${System.currentTimeMillis()}.jpg", "image", 0L, 0, replyToMessage, false, false, isSilentMode, false, selectedTopic)
                            replyToMessage = null
                        }
                    }) {
                        Text("Send to Chat")
                    }
                } else {
                    Button(
                        enabled = aiImagePrompt.isNotBlank() && !isGeneratingAiImage,
                        onClick = {
                            scope.launch {
                                isGeneratingAiImage = true
                                try {
                                    val b64 = onGenerateAiImage(aiImagePrompt)
                                    if (b64 != null) {
                                        generatedAiImageB64 = b64
                                    } else {
                                        snackbarHostState.showSnackbar("No image returned. Try a clearer prompt.")
                                    }
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("AI image failed: ${e.localizedMessage ?: "Error"}")
                                } finally {
                                    isGeneratingAiImage = false
                                }
                            }
                        }
                    ) {
                        Text("Generate")
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !isGeneratingAiImage, onClick = { showAiImageGenDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showE2eeVerifyDialog) {
        val code = remember(myE2eeKey, peerE2eeKey) {
            E2eeCryptoHelper.safetyFingerprint(myE2eeKey, peerE2eeKey)
        }
        AlertDialog(
            onDismissRequest = { showE2eeVerifyDialog = false },
            title = { Text("End-to-End Encryption") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Messages sent with E2EE enabled are encrypted with ECDH (P-256) + AES-256-GCM before leaving your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Safety Number", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(code, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Encrypt outgoing messages", fontWeight = FontWeight.SemiBold)
                        Switch(checked = isE2eeEnabled, onCheckedChange = { isE2eeEnabled = it })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showE2eeVerifyDialog = false }) { Text("Done") }
            }
        )
    }

    if (showAddTopicDialog) {
        AlertDialog(
            onDismissRequest = { showAddTopicDialog = false },
            title = { Text("Create Group Sub-Topic") },
            text = {
                OutlinedTextField(
                    value = newTopicInput,
                    onValueChange = { if (it.length <= 24) newTopicInput = it },
                    label = { Text("Topic name (e.g. Budget, Events)") },
                    prefix = { Text("#") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = newTopicInput.isNotBlank(),
                    onClick = {
                        val topic = newTopicInput.trim().removePrefix("#")
                        newTopicInput = ""
                        showAddTopicDialog = false
                        selectedTopic = topic
                        scope.launch { onAddGroupTopic(topic) }
                    }
                ) {
                    Text("Add Topic")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddTopicDialog = false }) { Text("Cancel") }
            }
        )
    }

    pendingSafetyConfirmUrl?.let { (url, report) ->
        AlertDialog(
            onDismissRequest = { pendingSafetyConfirmUrl = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (report.level == LinkSafetyLevel.SUSPICIOUS_PHISHING) MaterialTheme.colorScheme.error else Color(0xFFD97706)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(report.level.label)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(report.reason, style = MaterialTheme.typography.bodyMedium)
                    Text(url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = url
                    pendingSafetyConfirmUrl = null
                    onOpenUrl(target)
                }) {
                    Text("Open Anyway", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                Button(onClick = { pendingSafetyConfirmUrl = null }) { Text("Stay Safe") }
            }
        )
    }
}

@Composable
private fun PollBubbleContent(
    msg: ChatMessage,
    currentUserId: String,
    onVote: (Int) -> Unit
) {
    val totalVotes = msg.pollVotes.size
    val myVote = msg.pollVotes[currentUserId]?.toInt()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Poll, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("POLL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        Text(msg.pollQuestion, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

        msg.pollOptions.forEachIndexed { idx, optionText ->
            val votesForOpt = msg.pollVotes.values.count { it.toInt() == idx }
            val fraction = if (totalVotes > 0) votesForOpt.toFloat() / totalVotes.toFloat() else 0f
            val isChosen = myVote == idx

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .border(
                        width = 1.dp,
                        color = if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { onVote(idx) }
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .fillMaxWidth(fraction)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isChosen) 0.24f else 0.12f))
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        if (isChosen) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(optionText, style = MaterialTheme.typography.bodyMedium, fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal)
                    }
                    if (totalVotes > 0) {
                        Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Text(
            text = if (totalVotes == 1) "1 vote" else "$totalVotes votes",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun VoiceWaveformBars(
    isPlaying: Boolean,
    progressFraction: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val heights = remember { listOf(10, 18, 14, 22, 12, 20, 16, 24, 14, 18, 10, 16, 20, 13) }
    var rowWidthPx by remember { mutableIntStateOf(1) }
    val activeCount = if (isPlaying) {
        (progressFraction * heights.size).toInt().coerceIn(0, heights.size)
    } else 0

    Row(
        modifier = modifier
            .height(28.dp)
            .onSizeChanged { rowWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(isPlaying) {
                detectTapGestures { offset ->
                    if (isPlaying) {
                        onSeek((offset.x / rowWidthPx.toFloat()).coerceIn(0f, 1f))
                    }
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        heights.forEachIndexed { idx, base ->
            val active = isPlaying && idx <= activeCount
            val h = if (isPlaying && idx == activeCount) (base + 4).coerceAtMost(26) else base
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(h.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    )
            )
        }
    }
}

@Composable
private fun TaskChecklistBubbleContent(
    msg: ChatMessage,
    onToggleItem: (itemId: String, currentlyDone: Boolean) -> Unit
) {
    val parsedItems = remember(msg.taskItems) {
        msg.taskItems.mapIndexed { index, raw ->
            val id = raw.substringBefore("|", "t_$index")
            val label = raw.substringAfter("|", raw)
            id to label
        }
    }
    val completedCount = parsedItems.count { (id, _) -> (msg.taskDoneBy[id] ?: emptyList()).isNotEmpty() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Checklist, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("TASK LIST", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            Text("$completedCount/${parsedItems.size} done", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(msg.taskTitle.ifBlank { "Shared Tasks" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

        parsedItems.forEach { (itemId, label) ->
            val doneUsers = msg.taskDoneBy[itemId] ?: emptyList()
            val isDone = doneUsers.isNotEmpty()
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isDone) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onToggleItem(itemId, isDone) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isDone) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                        contentDescription = if (isDone) "Completed" else "Pending",
                        tint = if (isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                        color = if (isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LocationBubbleContent(
    msg: ChatMessage,
    isMe: Boolean,
    onOpenMaps: () -> Unit,
    onStopLive: () -> Unit
) {
    val isLiveActive = msg.liveLocationUntilMs > System.currentTimeMillis()
    val remMins = ((msg.liveLocationUntilMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF10B981).copy(alpha = 0.14f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF10B981).copy(alpha = 0.35f), RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isLiveActive) "LIVE LOCATION" else "SHARED LOCATION",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF10B981)
                    )
                }
                if (isLiveActive) {
                    Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFF10B981)) {
                        Text(
                            text = "${remMins}m left",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = msg.locationLabel.ifBlank { "Shared GPS Pin" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "%.5f, %.5f".format(msg.latitude, msg.longitude),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onOpenMaps,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Maps", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                if (isMe && isLiveActive) {
                    OutlinedButton(
                        onClick = onStopLive,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Stop", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachGridItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = tint.copy(alpha = 0.14f),
            modifier = Modifier.size(56.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(26.dp))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

private val DAY_BADGE_FMT: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
    SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
}

private fun formatDayBadge(date: Date): String {
    val cal = Calendar.getInstance().apply { time = date }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    return when {
        cal.get(Calendar.YEAR) == today.get(Calendar.YEAR) && cal.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) -> "Today"
        cal.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) && cal.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR) -> "Yesterday"
        else -> DAY_BADGE_FMT.get()?.format(date) ?: ""
    }
}

@Composable
private fun WebLinkPreviewCard(
    url: String,
    onOpenUrl: () -> Unit,
    onCopyUrl: () -> Unit,
    onExplainWithAi: (WebLinkPreview) -> Unit
) {
    val domain = remember(url) { LinkPreviewHelper.extractDomain(url) }
    var preview by remember(url) {
        mutableStateOf(
            WebLinkPreview(
                url = url,
                domain = domain,
                title = domain.replaceFirstChar { it.uppercase() },
                description = url
            )
        )
    }

    LaunchedEffect(url) {
        preview = LinkPreviewHelper.fetchMetadata(url)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onOpenUrl)
            .testTag("chat_link_preview_card")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = preview.domain,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onExplainWithAi(preview) }) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "AI Explain Link",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onCopyUrl) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy Link",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
            Text(
                text = preview.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (preview.description.isNotBlank() && preview.description != preview.title) {
                Text(
                    text = preview.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.OpenInBrowser,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Tap to open inside ChatWave",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
