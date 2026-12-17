package com.example.ui.meeting

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.model.MeetingChatMessage
import com.example.model.MeetingSession
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalChatWaveColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    onLeaveMeeting: suspend () -> Unit,
    onEndMeeting: suspend () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chatColors = LocalChatWaveColors.current
    val isHost = meeting.hostId == currentUserId

    var micMuted by remember { mutableStateOf(false) }
    var videoOff by remember { mutableStateOf(false) }
    var showChatSheet by remember { mutableStateOf(false) }
    var chatInput by remember { mutableStateOf("") }
    var elapsedSec by remember { mutableLongStateOf(0L) }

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

    // Meeting duration timer
    LaunchedEffect(meeting.id) {
        while (true) {
            delay(1000)
            elapsedSec++
        }
    }

    // Auto-close if meeting ended by host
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

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF07131D),
                            Color(0xFF0F1E2A),
                            Color(0xFF060B11)
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Bar
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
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
                                    color = Color(0xFF34D399)
                                )
                                Text(
                                    text = "• Code: ${meeting.meetingCode}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.8f)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Copy Code button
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

                            // Share Invite button
                            IconButton(
                                onClick = {
                                    val sendIntent = Intent().apply {
                                        action = Intent.ACTION_SEND
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "Join my ChatWave Meeting '${meeting.title}'!\nMeeting Code: ${meeting.meetingCode}\nTap here or open ChatWave to join."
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

                Spacer(modifier = Modifier.height(10.dp))

                // Participants Video/Avatar Grid
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val participants = meeting.participants
                    if (participants.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color(0xFF10B981))
                        }
                    } else if (participants.size == 1) {
                        // Single participant (Solo/Waiting)
                        val uid = participants.first()
                        ParticipantTile(
                            userId = uid,
                            name = meeting.participantNames[uid] ?: if (uid == currentUserId) currentUserName else "Participant",
                            photoUrl = meeting.participantPhotos[uid] ?: if (uid == currentUserId) currentUserPhoto else "",
                            isLocal = uid == currentUserId,
                            isMuted = meeting.participantMuted[uid] ?: (uid == currentUserId && micMuted),
                            isVideoOff = meeting.participantVideoOff[uid] ?: (uid == currentUserId && videoOff),
                            snapshotBase64 = meeting.participantSnapshots[uid] ?: "",
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        // Multi-participant grid
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(if (participants.size <= 2) 1 else 2),
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(participants) { uid ->
                                val tileHeight = if (participants.size <= 2) 220.dp else 160.dp
                                ParticipantTile(
                                    userId = uid,
                                    name = meeting.participantNames[uid] ?: if (uid == currentUserId) currentUserName else "Participant",
                                    photoUrl = meeting.participantPhotos[uid] ?: if (uid == currentUserId) currentUserPhoto else "",
                                    isLocal = uid == currentUserId,
                                    isMuted = meeting.participantMuted[uid] ?: (uid == currentUserId && micMuted),
                                    isVideoOff = meeting.participantVideoOff[uid] ?: (uid == currentUserId && videoOff),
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
                    color = Color.Black.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Mic toggle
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

                        // Video toggle
                        ConferenceControlPill(
                            icon = if (videoOff) Icons.Default.VideocamOff else Icons.Default.Videocam,
                            label = if (videoOff) "Start Video" else "Stop Video",
                            active = !videoOff,
                            activeColor = Color(0xFF38BDF8),
                            onClick = {
                                videoOff = !videoOff
                                scope.launch { onToggleMedia(micMuted, videoOff) }
                            }
                        )

                        // In-Meeting Chat
                        ConferenceControlPill(
                            icon = Icons.Default.Chat,
                            label = "Chat",
                            active = inMeetingMessages.isNotEmpty(),
                            badgeCount = inMeetingMessages.size,
                            onClick = { showChatSheet = true }
                        )

                        // Leave / End Meeting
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
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(Icons.Default.CallEnd, contentDescription = "Leave Meeting", tint = Color.White)
                        }
                    }
                }
            }

            // In-Meeting Chat Bottom Sheet Drawer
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
                                text = "In-Meeting Messages (${inMeetingMessages.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { showChatSheet = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Close Chat")
                            }
                        }

                        Divider(modifier = Modifier.padding(vertical = 8.dp))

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
                                            "No messages yet. Send a message to everyone in the room!",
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
                                Icon(Icons.Default.Send, contentDescription = "Send", tint = Color.White)
                            }
                        }
                    }
                }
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
    isMuted: Boolean,
    isVideoOff: Boolean,
    snapshotBase64: String,
    modifier: Modifier = Modifier
) {
    val snapshotBitmap = remember(snapshotBase64) {
        if (snapshotBase64.isNotBlank()) {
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
        border = BorderStroke(1.5.dp, if (!isMuted) Color(0xFF10B981).copy(alpha = 0.6f) else Color.White.copy(alpha = 0.15f)),
        modifier = modifier.clip(RoundedCornerShape(18.dp))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Live Video snapshot stream or Avatar fallback
            if (!isVideoOff && snapshotBitmap != null) {
                Image(
                    bitmap = snapshotBitmap.asImageBitmap(),
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0F1A24)),
                    contentAlignment = Alignment.Center
                ) {
                    UserAvatar(name = name, photoUrl = photoUrl, size = 68.dp)
                }
            }

            // Gradient shadow on bottom for name pill
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)),
                            startY = 120f
                        )
                    )
            )

            // Name and Status Pill at bottom
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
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
                Icon(icon, contentDescription = label)
            }
            if (badgeCount > 0) {
                Badge(
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Text("$badgeCount", fontSize = 10.sp)
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
    }
}
