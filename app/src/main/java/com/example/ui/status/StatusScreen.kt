package com.example.ui.status

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.model.StatusStory
import com.example.util.BitmapSafeUtils
import com.example.model.UserProfile
import com.example.ui.components.AuroraGlassCard
import com.example.ui.components.ChatWaveMainHeader
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.LocalAppStrings
import com.example.util.VoiceNoteManager
import com.example.util.formatDurationSec
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusScreen(
    currentUser: UserProfile,
    allUsers: List<UserProfile> = emptyList(),
    statuses: List<StatusStory>,
    onPostStatus: suspend (text: String, imageBase64: String, bgColorHex: Long) -> Unit,
    onPostVoiceStatus: suspend (caption: String, audioBase64: String, durationSec: Int, bgColorHex: Long) -> Unit = { _, _, _, _ -> },
    onMarkViewed: suspend (String) -> Unit,
    onDeleteStatus: suspend (String) -> Unit,
    onReplyToStory: suspend (targetUserId: String, targetUserName: String, storySummary: String, replyText: String) -> Unit = { _, _, _, _ -> },
    compressImage: suspend (Uri) -> String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val chatColors = LocalChatWaveColors.current
    val strings = LocalAppStrings.current
    val voiceManager = remember(context) { VoiceNoteManager(context) }
    DisposableEffect(voiceManager) {
        onDispose {
            voiceManager.cancelRecording()
            voiceManager.stopPlayback()
        }
    }

    var showTextStatusDialog by remember { mutableStateOf(false) }
    var showVoiceStatusDialog by remember { mutableStateOf(false) }
    var isRecordingVoiceStatus by remember { mutableStateOf(false) }
    var recordedVoiceElapsed by remember { mutableIntStateOf(0) }
    var recordedVoicePayload by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var voiceCaption by remember { mutableStateOf("") }
    var playingStoryAudioId by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf("") }
    var pendingPhotoBase64 by remember { mutableStateOf<String?>(null) }
    var pendingPhotoCaption by remember { mutableStateOf("") }
    var isPosting by remember { mutableStateOf(false) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            recordedVoicePayload = null
            if (voiceManager.startRecording(noiseSuppression = true)) {
                isRecordingVoiceStatus = true
                recordedVoiceElapsed = 0
            }
        } else {
            scope.launch { snackbarHostState.showSnackbar("Microphone permission is needed for Voice Status") }
        }
    }

    LaunchedEffect(isRecordingVoiceStatus) {
        while (isRecordingVoiceStatus) {
            delay(400L)
            recordedVoiceElapsed = voiceManager.getRecordingElapsedSec()
        }
    }

    val bgColors = listOf(0xFF008069L, 0xFF0284C7L, 0xFF6366F1L, 0xFFD946EFL, 0xFFEA580CL)
    var selectedColorIndex by remember { mutableIntStateOf(0) }

    // Story deck viewer: list of stories for a user + active index
    var activeStoryDeck by remember { mutableStateOf<Pair<List<StatusStory>, Int>?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                isPosting = true
                val base64 = compressImage(it)
                isPosting = false
                if (base64 != null) {
                    pendingPhotoCaption = ""
                    pendingPhotoBase64 = base64
                } else {
                    snackbarHostState.showSnackbar("Image is too large. Pick a smaller photo.")
                }
            }
        }
    }

    val myStatuses = remember(statuses, currentUser.uid) {
        statuses.filter { it.userId == currentUser.uid }
    }
    val groupedOthers = remember(statuses, currentUser.uid) {
        statuses.filter { it.userId != currentUser.uid }.groupBy { it.userId }.values.toList()
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ChatWaveMainHeader(
                title = "Updates & Status",
                subtitle = "${groupedOthers.size} people active • 24h stories",
                badgeText = "24H",
                showLiveDot = groupedOthers.isNotEmpty(),
                actions = {
                    HeaderFrostedIconButton(
                        onClick = { showTextStatusDialog = true },
                        contentDescription = "New Text Status"
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Text Status")
                    }
                    HeaderFrostedIconButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        contentDescription = "New Photo Status"
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = "Photo Status")
                    }
                }
            )
        },
        floatingActionButton = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.End,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = { showVoiceStatusDialog = true },
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.testTag("add_voice_status_fab")
                ) {
                    Icon(Icons.Default.Mic, contentDescription = "Voice Status")
                }
                SmallFloatingActionButton(
                    onClick = { showTextStatusDialog = true },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.testTag("add_text_status_fab")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Text Status")
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    shadowElevation = 12.dp,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                    color = Color.Transparent,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd))
                        )
                        .clickable {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        .testTag("add_photo_status_fab")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isPosting) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.PhotoCamera, contentDescription = "Photo Status", tint = Color.White)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = "My Status",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                item {
                    AuroraGlassCard(
                        shape = RoundedCornerShape(22.dp),
                        accentBorder = if (myStatuses.isNotEmpty()) MaterialTheme.colorScheme.primary else null,
                        tonalAlpha = 0.90f,
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .clickable {
                                if (myStatuses.isNotEmpty()) {
                                    activeStoryDeck = myStatuses to 0
                                } else {
                                    showTextStatusDialog = true
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                UserAvatar(
                                    name = currentUser.name,
                                    photoUrl = currentUser.photoUrl,
                                    size = 56.dp,
                                    modifier = if (myStatuses.isNotEmpty()) {
                                        Modifier.border(
                                            2.5.dp,
                                            Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd)),
                                            CircleShape
                                        ).padding(3.dp)
                                    } else Modifier
                                )
                                if (myStatuses.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (myStatuses.isEmpty()) "Add a status update" else "My Status (${myStatuses.size} active)",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (myStatuses.isEmpty()) {
                                        "Share photos or styled notes for 24h"
                                    } else {
                                        val totalViews = (myStatuses.first().viewedBy.size - 1).coerceAtLeast(0)
                                        "Tap to view all • $totalViews views"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (myStatuses.isNotEmpty()) {
                                FilledTonalIconButton(onClick = { showTextStatusDialog = true }) {
                                    Icon(Icons.Default.Add, contentDescription = "Add another story")
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Recent Updates",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (groupedOthers.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.PhotoCamera,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                    modifier = Modifier.size(38.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "No updates from contacts yet",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Stories from your friends will appear here for 24 hours.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    items(groupedOthers, key = { it.first().userId }) { userStories ->
                        val latest = userStories.first()
                        val livePhoto = allUsers.firstOrNull { it.uid == latest.userId }?.photoUrl?.takeIf { it.isNotBlank() } ?: latest.userPhoto
                        val allViewed = userStories.all { currentUser.uid in it.viewedBy }
                        val ringColor = if (allViewed) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary
                        val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
                        val timeStr = remember(latest.createdAt) {
                            latest.createdAt?.toDate()?.let { timeFmt.format(it) } ?: "Just now"
                        }

                        Card(
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    activeStoryDeck = userStories to 0
                                    scope.launch { onMarkViewed(userStories.first().id) }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .border(2.5.dp, ringColor, CircleShape)
                                        .padding(3.dp)
                                ) {
                                    UserAvatar(
                                        name = latest.userName,
                                        photoUrl = livePhoto,
                                        size = 50.dp
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${latest.userName}${if (userStories.size > 1) " (${userStories.size})" else ""}",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (latest.imageData.isNotBlank()) "📷 Photo • $timeStr" else "${latest.text.take(36)} • $timeStr",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Photo Story Caption & Preview Dialog
    pendingPhotoBase64?.let { imgB64 ->
        AlertDialog(
            onDismissRequest = { if (!isPosting) pendingPhotoBase64 = null },
            title = { Text("Share Photo Story") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val bmp = BitmapSafeUtils.rememberBase64ImageBitmap(imgB64, maxDim = 720)
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "Story preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                    OutlinedTextField(
                        value = pendingPhotoCaption,
                        onValueChange = { pendingPhotoCaption = it },
                        label = { Text("Add a caption (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isPosting,
                    onClick = {
                        val cap = pendingPhotoCaption
                        val data = imgB64
                        scope.launch {
                            isPosting = true
                            try {
                                onPostStatus(cap, data, 0xFF0B141A)
                                pendingPhotoBase64 = null
                                snackbarHostState.showSnackbar("Photo story posted!")
                            } catch (e: Exception) {
                                snackbarHostState.showSnackbar("Failed to post story: ${e.localizedMessage}")
                            } finally {
                                isPosting = false
                            }
                        }
                    }
                ) {
                    Text(if (isPosting) "Posting..." else "Post Story")
                }
            },
            dismissButton = {
                TextButton(enabled = !isPosting, onClick = { pendingPhotoBase64 = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showTextStatusDialog) {
        AlertDialog(
            onDismissRequest = { if (!isPosting) showTextStatusDialog = false },
            title = { Text("Post Text Status") },
            text = {
                Column {
                    OutlinedTextField(
                        value = statusText,
                        onValueChange = { statusText = it },
                        label = { Text("What's on your mind?") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 5
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        bgColors.forEachIndexed { idx, hex ->
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { selectedColorIndex = idx },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .then(
                                            if (idx == selectedColorIndex) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            else Modifier
                                        )
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (statusText.isNotBlank()) {
                            val txt = statusText
                            val color = bgColors[selectedColorIndex]
                            scope.launch {
                                isPosting = true
                                try {
                                    onPostStatus(txt, "", color)
                                    statusText = ""
                                    showTextStatusDialog = false
                                    snackbarHostState.showSnackbar("Status posted!")
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Failed to post status: ${e.localizedMessage}")
                                } finally {
                                    isPosting = false
                                }
                            }
                        }
                    },
                    enabled = statusText.isNotBlank() && !isPosting
                ) {
                    Text(if (isPosting) "Posting..." else "Post")
                }
            },
            dismissButton = {
                TextButton(enabled = !isPosting, onClick = { showTextStatusDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showVoiceStatusDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isPosting) {
                    voiceManager.cancelRecording()
                    isRecordingVoiceStatus = false
                    recordedVoicePayload = null
                    showVoiceStatusDialog = false
                }
            },
            title = { Text("Post Voice Status") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = voiceCaption,
                        onValueChange = { voiceCaption = it },
                        label = { Text("Caption (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = when {
                                        isRecordingVoiceStatus -> "Recording ${formatDurationSec(recordedVoiceElapsed)}"
                                        recordedVoicePayload != null -> "Recorded ${formatDurationSec(recordedVoicePayload!!.second)}"
                                        else -> "Tap Mic to record voice status"
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (isRecordingVoiceStatus) {
                                        recordedVoicePayload = voiceManager.stopRecording()
                                        isRecordingVoiceStatus = false
                                    } else {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            recordedVoicePayload = null
                                            if (voiceManager.startRecording(noiseSuppression = true)) {
                                                isRecordingVoiceStatus = true
                                                recordedVoiceElapsed = 0
                                            }
                                        } else {
                                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (isRecordingVoiceStatus) Icons.Default.Stop else Icons.Default.Mic,
                                    contentDescription = if (isRecordingVoiceStatus) "Stop Recording" else "Record Voice Status",
                                    tint = if (isRecordingVoiceStatus) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = recordedVoicePayload != null && !isRecordingVoiceStatus && !isPosting,
                    onClick = {
                        val payload = recordedVoicePayload ?: return@Button
                        val color = bgColors[selectedColorIndex]
                        scope.launch {
                            isPosting = true
                            try {
                                onPostVoiceStatus(voiceCaption.trim().ifBlank { "🎤 Voice Status" }, payload.first, payload.second, color)
                                voiceCaption = ""
                                recordedVoicePayload = null
                                showVoiceStatusDialog = false
                                snackbarHostState.showSnackbar("Voice status posted!")
                            } catch (e: Exception) {
                                snackbarHostState.showSnackbar("Failed: ${e.localizedMessage}")
                            } finally {
                                isPosting = false
                            }
                        }
                    }
                ) { Text(if (isPosting) "Posting..." else "Post Voice") }
            },
            dismissButton = {
                TextButton(
                    enabled = !isPosting,
                    onClick = {
                        voiceManager.cancelRecording()
                        isRecordingVoiceStatus = false
                        recordedVoicePayload = null
                        showVoiceStatusDialog = false
                    }
                ) { Text("Cancel") }
            }
        )
    }

    // Multi-Story Interactive Deck Viewer
    activeStoryDeck?.let { (stories, idx) ->
        val story = stories.getOrNull(idx) ?: return@let
        val livePhoto = if (story.userId == currentUser.uid) {
            currentUser.photoUrl
        } else {
            allUsers.firstOrNull { it.uid == story.userId }?.photoUrl?.takeIf { it.isNotBlank() } ?: story.userPhoto
        }
        var viewerWidthPx by remember { mutableIntStateOf(1) }
        var storyReplyText by remember(story.id) { mutableStateOf("") }
        var storyProgress by remember(story.id) { mutableFloatStateOf(0f) }
        var isStoryPaused by remember(story.id) { mutableStateOf(false) }
        var isSendingStoryReply by remember(story.id) { mutableStateOf(false) }

        LaunchedEffect(story.id, storyReplyText, isStoryPaused, isSendingStoryReply) {
            while (!isStoryPaused && storyReplyText.isBlank() && !isSendingStoryReply && storyProgress < 1f) {
                delay(50L)
                storyProgress = (storyProgress + 0.01f).coerceAtMost(1f)
            }
            if (storyProgress >= 1f && !isStoryPaused && storyReplyText.isBlank() && !isSendingStoryReply) {
                if (idx + 1 < stories.size) {
                    val nextIdx = idx + 1
                    activeStoryDeck = stories to nextIdx
                    if (stories[nextIdx].userId != currentUser.uid) {
                        onMarkViewed(stories[nextIdx].id)
                    }
                } else {
                    activeStoryDeck = null
                }
            }
        }

        Dialog(
            onDismissRequest = { activeStoryDeck = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(story.bgColorHex))
                    .onSizeChanged { viewerWidthPx = it.width.coerceAtLeast(1) }
                    .pointerInput(stories, idx) {
                        detectTapGestures { offset ->
                            if (offset.x < viewerWidthPx * 0.35f) {
                                if (idx > 0) {
                                    activeStoryDeck = stories to (idx - 1)
                                }
                            } else {
                                if (idx + 1 < stories.size) {
                                    val nextIdx = idx + 1
                                    activeStoryDeck = stories to nextIdx
                                    if (stories[nextIdx].userId != currentUser.uid) {
                                        scope.launch { onMarkViewed(stories[nextIdx].id) }
                                    }
                                } else {
                                    activeStoryDeck = null
                                }
                            }
                        }
                    }
            ) {
                if (story.imageData.isNotBlank()) {
                    val bmp = BitmapSafeUtils.rememberBase64ImageBitmap(story.imageData, maxDim = 1280)
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "Status photo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                if (story.audioData.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = Color.Black.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val isPlayingThis = playingStoryAudioId == story.id
                                IconButton(
                                    onClick = {
                                        voiceManager.togglePlay(
                                            messageId = story.id,
                                            base64Audio = story.audioData,
                                            onStateChanged = { playingStoryAudioId = it }
                                        )
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isPlayingThis) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (isPlayingThis) "Pause voice status" else "Play voice status",
                                        tint = Color.White
                                    )
                                }
                                Column {
                                    Text(
                                        text = story.text.ifBlank { "Voice Note Status" },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = formatDurationSec(story.audioDurationSec),
                                        color = Color.White.copy(alpha = 0.78f),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                } else if (story.text.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = if (story.imageData.isNotBlank()) Alignment.BottomCenter else Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (story.imageData.isNotBlank()) Color.Black.copy(alpha = 0.58f) else Color.Transparent,
                            modifier = if (story.imageData.isNotBlank()) Modifier.padding(bottom = 124.dp) else Modifier
                        ) {
                            Text(
                                text = story.text,
                                color = Color.White,
                                style = if (story.imageData.isNotBlank()) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    // Animated Segmented Story Progress Bars
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        stories.forEachIndexed { barIdx, _ ->
                            val fraction = when {
                                barIdx < idx -> 1f
                                barIdx == idx -> storyProgress.coerceIn(0f, 1f)
                                else -> 0f
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(3.5.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = 0.32f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(fraction)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UserAvatar(name = story.userName, photoUrl = livePhoto, size = 40.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(story.userName, color = Color.White, fontWeight = FontWeight.Bold)
                            val deckTimeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
                            val timeStr = remember(story.createdAt) {
                                story.createdAt?.toDate()?.let { deckTimeFmt.format(it) } ?: ""
                            }
                            Text(
                                text = "$timeStr • ${idx + 1}/${stories.size}",
                                color = Color.White.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        IconButton(onClick = { isStoryPaused = !isStoryPaused }) {
                            Icon(
                                imageVector = if (isStoryPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = if (isStoryPaused) "Resume story" else "Pause story",
                                tint = Color.White
                            )
                        }
                        if (story.userId == currentUser.uid) {
                            IconButton(onClick = {
                                scope.launch {
                                    onDeleteStatus(story.id)
                                    val remaining = stories.filterNot { it.id == story.id }
                                    activeStoryDeck = if (remaining.isEmpty()) null else remaining to idx.coerceAtMost(remaining.lastIndex)
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Status", tint = Color.White)
                            }
                        }
                        IconButton(onClick = { activeStoryDeck = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }
                }

                // Bottom Viewer Bar: Own views vs Interactive Reactions + Direct DM Reply
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (story.userId != currentUser.uid) {
                        val storySummary = story.text.ifBlank { "Photo Story" }.take(40)
                        val sendReplyAction: (String) -> Unit = { payload ->
                            if (payload.isNotBlank() && !isSendingStoryReply) {
                                scope.launch {
                                    isSendingStoryReply = true
                                    try {
                                        onReplyToStory(story.userId, story.userName, storySummary, payload.trim())
                                        storyReplyText = ""
                                        snackbarHostState.showSnackbar("Sent reply to ${story.userName}")
                                    } catch (e: Exception) {
                                        snackbarHostState.showSnackbar("Reply failed: ${e.localizedMessage}")
                                    } finally {
                                        isSendingStoryReply = false
                                    }
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf("❤️", "🔥", "😂", "👏", "😍").forEach { emoji ->
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable { sendReplyAction(emoji) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(emoji, style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(26.dp),
                            color = Color.Black.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.30f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextField(
                                    value = storyReplyText,
                                    onValueChange = { storyReplyText = it },
                                    placeholder = {
                                        Text(strings.storyReplyHint, color = Color.White.copy(alpha = 0.72f))
                                    },
                                    singleLine = true,
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        cursorColor = Color.White,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    enabled = storyReplyText.isNotBlank() && !isSendingStoryReply,
                                    onClick = { sendReplyAction(storyReplyText) }
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Send story reply",
                                        tint = if (storyReplyText.isNotBlank()) Color.White else Color.White.copy(alpha = 0.45f)
                                    )
                                }
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Visibility, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("${(story.viewedBy.size - 1).coerceAtLeast(0)} views • Tap sides to navigate", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
