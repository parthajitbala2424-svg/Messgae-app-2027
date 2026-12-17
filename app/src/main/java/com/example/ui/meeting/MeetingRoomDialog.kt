package com.example.ui.meeting

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Build
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.LocalIsInPipMode
import com.example.LocalPipTrigger
import com.example.LocalSetPipEligible
import com.example.call.MeetingMediaStreamer
import com.example.model.MeetingChatMessage
import com.example.model.MeetingSession
import com.example.model.SketchStroke
import com.example.ui.components.CallSketchboardOverlay
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalChatWaveColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.SurfaceViewRenderer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeetingRoomDialog(
    meeting: MeetingSession,
    currentUserId: String,
    currentUserName: String,
    currentUserPhoto: String,
    inMeetingMessages: List<MeetingChatMessage>,
    onToggleMedia: suspend (micMuted: Boolean, videoOff: Boolean) -> Unit,
    onUpdateSnapshot: suspend (snapshotBase64: String) -> Unit,
    onSendMessage: suspend (text: String) -> Unit,
    onGenerateAiRecap: (suspend (title: String, participants: List<String>, messages: List<MeetingChatMessage>) -> String)? = null,
    strokes: List<SketchStroke> = emptyList(),
    onAddStroke: suspend (colorArgb: Long, strokeWidth: Float, points: List<String>) -> Unit = { _, _, _ -> },
    onClearStrokes: suspend () -> Unit = {},
    onToggleRaiseHand: suspend (currentlyRaised: Boolean) -> Unit = {},
    onLeaveMeeting: suspend () -> Unit,
    onEndMeeting: suspend () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chatColors = LocalChatWaveColors.current
    val isInPipMode = LocalIsInPipMode.current
    val triggerPip = LocalPipTrigger.current
    val setPipEligible = LocalSetPipEligible.current
    val isHost = meeting.hostId == currentUserId
    val isSelfHandRaised = currentUserId in meeting.raisedHands

    BackHandler(enabled = !isInPipMode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            triggerPip()
        }
    }

    var micMuted by remember { mutableStateOf(false) }
    var videoOff by remember { mutableStateOf(false) }
    var speakerOn by remember { mutableStateOf(true) }
    var showChatSheet by remember { mutableStateOf(false) }
    var showSketchboard by remember { mutableStateOf(false) }
    var chatInput by remember { mutableStateOf("") }
    var elapsedSec by remember { mutableLongStateOf(0L) }
    var aiRecapText by remember { mutableStateOf<String?>(null) }
    var isGeneratingRecap by remember { mutableStateOf(false) }

    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasAudioPerm = results[Manifest.permission.RECORD_AUDIO] ?: hasAudioPerm
        hasCameraPerm = results[Manifest.permission.CAMERA] ?: hasCameraPerm
    }

    LaunchedEffect(Unit) {
        val needed = mutableListOf<String>()
        if (!hasAudioPerm) needed.add(Manifest.permission.RECORD_AUDIO)
        if (!hasCameraPerm) needed.add(Manifest.permission.CAMERA)
        if (needed.isNotEmpty()) {
            permLauncher.launch(needed.toTypedArray())
        }
    }

    val mediaStreamer = remember(meeting.id) {
        MeetingMediaStreamer(context = context) { base64 ->
            scope.launch { onUpdateSnapshot(base64) }
        }
    }

    LaunchedEffect(meeting.id, meeting.status) {
        setPipEligible(meeting.status == "active")
    }

    DisposableEffect(meeting.id) {
        onDispose {
            setPipEligible(false)
            mediaStreamer.dispose()
        }
    }

    LaunchedEffect(hasCameraPerm, videoOff) {
        if (hasCameraPerm) {
            mediaStreamer.startCamera()
            mediaStreamer.setVideoEnabled(!videoOff)
        }
    }

    DisposableEffect(speakerOn) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val prevMode = audioManager?.mode ?: AudioManager.MODE_NORMAL
        val prevSpeaker = audioManager?.isSpeakerphoneOn ?: false
        try {
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager?.isSpeakerphoneOn = speakerOn
        } catch (_: Exception) {}
        onDispose {
            try {
                audioManager?.isSpeakerphoneOn = prevSpeaker
                audioManager?.mode = prevMode
            } catch (_: Exception) {}
        }
    }

    LaunchedEffect(meeting.id) {
        while (true) {
            delay(1000)
            elapsedSec++
        }
    }

    LaunchedEffect(meeting.status) {
        if (meeting.status == "ended") {
            Toast.makeText(context, "Meeting has ended", Toast.LENGTH_SHORT).show()
            delay(600)
            onDismiss()
        }
    }

    val formatTimer = remember(elapsedSec) {
        val m = elapsedSec / 60
        val s = elapsedSec % 60
        "${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(enabled = false) {}
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF07131D),
                        chatColors.heroGradientStart.copy(alpha = 0.42f),
                        Color(0xFF05090E)
                    )
                )
            )
    ) {
        if (isInPipMode) {
            val participants = meeting.participants
            val targetUid = participants.firstOrNull { it != currentUserId } ?: participants.firstOrNull()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp)
            ) {
                if (targetUid != null) {
                    ParticipantTile(
                        userId = targetUid,
                        name = meeting.participantNames[targetUid] ?: currentUserName,
                        photoUrl = meeting.participantPhotos[targetUid] ?: currentUserPhoto,
                        isLocal = targetUid == currentUserId,
                        hasLocalCamera = hasCameraPerm,
                        mediaStreamer = mediaStreamer,
                        isMuted = meeting.participantMuted[targetUid] ?: micMuted,
                        isVideoOff = meeting.participantVideoOff[targetUid] ?: videoOff,
                        isHandRaised = targetUid in meeting.raisedHands,
                        snapshotBase64 = meeting.participantSnapshots[targetUid] ?: "",
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                ) {
                    Text(
                        text = "$formatTimer • ${meeting.participants.size} in room",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF34D399),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Sleek Top Conference Header
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.Black.copy(alpha = 0.58f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981))
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = meeting.title.ifBlank { "ChatWave Meeting" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = formatTimer,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF34D399),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "• ${meeting.participants.size} in room • ${meeting.meetingCode}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                IconButton(
                                    onClick = { triggerPip() },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.PictureInPictureAlt, contentDescription = "Picture in Picture", tint = Color.White)
                                }
                            }
                            if (hasCameraPerm && !videoOff) {
                                IconButton(
                                    onClick = { mediaStreamer.switchCamera() },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Cameraswitch, contentDescription = "Flip Camera", tint = Color.White)
                                }
                            }
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Meeting Code", meeting.meetingCode))
                                    Toast.makeText(context, "Copied code: ${meeting.meetingCode}", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy Code", tint = Color.White)
                            }
                            IconButton(
                                onClick = {
                                    val sendIntent = Intent().apply {
                                        action = Intent.ACTION_SEND
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "Join my ChatWave Meeting '${meeting.title}'!\nCode: ${meeting.meetingCode}"
                                        )
                                        type = "text/plain"
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share Meeting Invite"))
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Share Invite", tint = Color(0xFF38BDF8))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (meeting.raisedHands.isNotEmpty()) {
                    val raisedNames = meeting.raisedHands.map { uid ->
                        if (uid == currentUserId) "You" else meeting.participantNames[uid] ?: "Participant"
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFFF59E0B).copy(alpha = 0.90f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Text(
                            text = "✋ Hand Raised: ${raisedNames.joinToString(", ")}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                // Participants Live Grid
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val participants = meeting.participants
                    if (participants.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color(0xFF10B981))
                        }
                    } else if (participants.size == 1) {
                        val uid = participants.first()
                        ParticipantTile(
                            userId = uid,
                            name = meeting.participantNames[uid] ?: currentUserName,
                            photoUrl = meeting.participantPhotos[uid] ?: currentUserPhoto,
                            isLocal = uid == currentUserId,
                            hasLocalCamera = hasCameraPerm,
                            mediaStreamer = mediaStreamer,
                            isMuted = meeting.participantMuted[uid] ?: micMuted,
                            isVideoOff = meeting.participantVideoOff[uid] ?: videoOff,
                            isHandRaised = uid in meeting.raisedHands,
                            snapshotBase64 = meeting.participantSnapshots[uid] ?: "",
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(if (participants.size <= 2) 1 else 2),
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(participants, key = { it }) { uid ->
                                val tileHeight = if (participants.size <= 2) 260.dp else 185.dp
                                ParticipantTile(
                                    userId = uid,
                                    name = meeting.participantNames[uid] ?: if (uid == currentUserId) currentUserName else "Participant",
                                    photoUrl = meeting.participantPhotos[uid] ?: if (uid == currentUserId) currentUserPhoto else "",
                                    isLocal = uid == currentUserId,
                                    hasLocalCamera = hasCameraPerm,
                                    mediaStreamer = mediaStreamer,
                                    isMuted = meeting.participantMuted[uid] ?: (uid == currentUserId && micMuted),
                                    isVideoOff = meeting.participantVideoOff[uid] ?: (uid == currentUserId && videoOff),
                                    isHandRaised = uid in meeting.raisedHands,
                                    snapshotBase64 = meeting.participantSnapshots[uid] ?: "",
                                    modifier = Modifier.height(tileHeight)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Bottom Conference Controls Dock
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ConferenceControlPill(
                            icon = if (micMuted) Icons.Default.MicOff else Icons.Default.Mic,
                            label = if (micMuted) "Unmute" else "Mute",
                            active = !micMuted,
                            activeColor = Color(0xFF10B981),
                            onClick = {
                                micMuted = !micMuted
                                scope.launch { onToggleMedia(micMuted, videoOff) }
                            }
                        )

                        ConferenceControlPill(
                            icon = if (videoOff) Icons.Default.VideocamOff else Icons.Default.Videocam,
                            label = if (videoOff) "Start Cam" else "Cam On",
                            active = !videoOff,
                            activeColor = Color(0xFF38BDF8),
                            onClick = {
                                videoOff = !videoOff
                                mediaStreamer.setVideoEnabled(!videoOff)
                                scope.launch { onToggleMedia(micMuted, videoOff) }
                            }
                        )

                        ConferenceControlPill(
                            icon = Icons.Default.PanTool,
                            label = if (isSelfHandRaised) "Lower" else "Hand",
                            active = isSelfHandRaised,
                            activeColor = Color(0xFFF59E0B),
                            onClick = { scope.launch { onToggleRaiseHand(isSelfHandRaised) } }
                        )

                        ConferenceControlPill(
                            icon = Icons.Default.Brush,
                            label = "Sketch",
                            active = showSketchboard || strokes.isNotEmpty(),
                            badgeCount = strokes.size,
                            activeColor = Color(0xFF34D399),
                            onClick = { showSketchboard = !showSketchboard }
                        )

                        ConferenceControlPill(
                            icon = if (speakerOn) Icons.Default.VolumeUp else Icons.Default.VolumeDown,
                            label = "Speaker",
                            active = speakerOn,
                            activeColor = Color(0xFFF59E0B),
                            onClick = { speakerOn = !speakerOn }
                        )

                        ConferenceControlPill(
                            icon = Icons.Default.Chat,
                            label = "Chat",
                            active = inMeetingMessages.isNotEmpty(),
                            badgeCount = inMeetingMessages.size,
                            onClick = { showChatSheet = true }
                        )

                        if (onGenerateAiRecap != null) {
                            ConferenceControlPill(
                                icon = Icons.Default.AutoAwesome,
                                label = if (isGeneratingRecap) "AI..." else "AI Recap",
                                active = aiRecapText != null,
                                activeColor = Color(0xFFA855F7),
                                onClick = {
                                    if (!isGeneratingRecap) {
                                        scope.launch {
                                            isGeneratingRecap = true
                                            aiRecapText = onGenerateAiRecap(
                                                meeting.title,
                                                meeting.participantNames.values.toList(),
                                                inMeetingMessages
                                            )
                                            isGeneratingRecap = false
                                        }
                                    }
                                }
                            )
                        }

                        FilledIconButton(
                            onClick = {
                                scope.launch {
                                    if (isHost && meeting.participants.size <= 1) {
                                        onEndMeeting()
                                    } else {
                                        onLeaveMeeting()
                                    }
                                    onDismiss()
                                }
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFEF4444)),
                            modifier = Modifier.size(52.dp).testTag("leave_meeting_button")
                        ) {
                            Icon(Icons.Default.CallEnd, contentDescription = "Leave Meeting", tint = Color.White)
                        }
                    }
                }
            }

            if (showChatSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showChatSheet = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                    dragHandle = { BottomSheetDefaults.DragHandle() }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 360.dp, max = 520.dp)
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 24.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "In-Meeting Chat (${inMeetingMessages.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { showChatSheet = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Close Chat")
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (inMeetingMessages.isEmpty()) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(32.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "No messages yet. Share links, notes, or action items with everyone in the room!",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            items(inMeetingMessages) { msg ->
                                val isMe = msg.senderId == currentUserId
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
                                ) {
                                    Text(
                                        text = if (isMe) "You" else msg.senderName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isMe) chatColors.heroGradientStart else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isMe) chatColors.heroGradientStart else MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = msg.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (isMe) Color.White else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = chatInput,
                                onValueChange = { chatInput = it },
                                placeholder = { Text("Message everyone...") },
                                modifier = Modifier.weight(1f),
                                maxLines = 3
                            )
                            IconButton(
                                onClick = {
                                    if (chatInput.isNotBlank()) {
                                        scope.launch {
                                            onSendMessage(chatInput.trim())
                                            chatInput = ""
                                        }
                                    }
                                },
                                colors = IconButtonDefaults.iconButtonColors(containerColor = chatColors.heroGradientStart)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White)
                            }
                        }
                    }
                }
            }

            aiRecapText?.let { recap ->
                AlertDialog(
                    onDismissRequest = { aiRecapText = null },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("AI Meeting Notes & Recap")
                        }
                    },
                    text = { Text(recap, style = MaterialTheme.typography.bodyMedium) },
                    confirmButton = {
                        TextButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Meeting Recap", recap))
                            Toast.makeText(context, "Recap copied to clipboard", Toast.LENGTH_SHORT).show()
                        }) { Text("Copy Notes") }
                    },
                    dismissButton = {
                        TextButton(onClick = { aiRecapText = null }) { Text("Close") }
                    }
                )
            }

            if (showSketchboard) {
                CallSketchboardOverlay(
                    strokes = strokes,
                    onStrokeCompleted = { colorArgb, strokeWidth, points ->
                        scope.launch { onAddStroke(colorArgb, strokeWidth, points) }
                    },
                    onClearAll = { scope.launch { onClearStrokes() } },
                    onClose = { showSketchboard = false }
                )
            }
        }
    }
}

@Composable
private fun ParticipantTile(
    userId: String,
    name: String,
    photoUrl: String,
    isLocal: Boolean,
    hasLocalCamera: Boolean,
    mediaStreamer: MeetingMediaStreamer,
    isMuted: Boolean,
    isVideoOff: Boolean,
    isHandRaised: Boolean = false,
    snapshotBase64: String,
    modifier: Modifier = Modifier
) {
    val snapshotBitmap = remember(snapshotBase64) {
        if (snapshotBase64.isNotBlank() && !isLocal) {
            try {
                val bytes = Base64.decode(snapshotBase64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (_: Exception) {
                null
            }
        } else null
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF132230),
        border = BorderStroke(
            width = if (isHandRaised) 2.5.dp else 1.5.dp,
            color = when {
                isHandRaised -> Color(0xFFF59E0B)
                !isMuted -> Color(0xFF10B981).copy(alpha = 0.65f)
                else -> Color.White.copy(alpha = 0.15f)
            }
        ),
        modifier = modifier.clip(RoundedCornerShape(18.dp))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                isLocal && hasLocalCamera && !isVideoOff -> {
                    AndroidView(
                        factory = { ctx ->
                            SurfaceViewRenderer(ctx).also { mediaStreamer.attachLocalRenderer(it) }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                !isLocal && !isVideoOff && snapshotBitmap != null -> {
                    Image(
                        bitmap = snapshotBitmap.asImageBitmap(),
                        contentDescription = name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0F1A24)),
                        contentAlignment = Alignment.Center
                    ) {
                        UserAvatar(name = name, photoUrl = photoUrl, size = 68.dp)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f)),
                            startY = 140f
                        )
                    )
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = null,
                        tint = if (isMuted) Color(0xFFEF4444) else Color(0xFF10B981),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isLocal) "$name (You)" else name,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isHandRaised) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFF59E0B),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "✋ Raised",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF0F172A),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConferenceControlPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color = Color.White,
    badgeCount: Int = 0,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            FilledIconButton(
                onClick = onClick,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (active) activeColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.12f),
                    contentColor = if (active) activeColor else Color.White
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
            }
            if (badgeCount > 0) {
                Badge(modifier = Modifier.align(Alignment.TopEnd)) {
                    Text("$badgeCount", fontSize = 10.sp)
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
    }
}
