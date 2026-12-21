package com.example.ui.meeting

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.view.WindowManager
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
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.core.content.ContextCompat
import com.example.LocalIsInPipMode
import com.example.LocalPipTrigger
import com.example.LocalSetPipEligible
import com.example.call.CallAudioRoute
import com.example.call.CallAudioRouter
import com.example.call.CallMeetingRecorder
import com.example.call.MeetingMediaStreamer
import com.example.call.VirtualBackgroundMode
import com.example.model.MeetingChatMessage
import com.example.model.MeetingSession
import com.example.model.SketchStroke
import com.example.service.ScreenShareService
import com.example.ui.auth.findActivity
import com.example.ui.components.CallAiNotesDialog
import com.example.ui.components.CallSketchboardOverlay
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.AdaptiveNetworkMonitor
import com.example.util.BitmapSafeUtils
import com.example.util.NetworkOverrideMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
    onSendReaction: suspend (emoji: String) -> Unit = {},
    onSetScreenSharing: suspend (active: Boolean) -> Unit = {},
    strokes: List<SketchStroke> = emptyList(),
    onAddStroke: suspend (colorArgb: Long, strokeWidth: Float, points: List<String>) -> Unit = { _, _, _ -> },
    onClearStrokes: suspend () -> Unit = {},
    onToggleRaiseHand: suspend (currentlyRaised: Boolean) -> Unit = {},
    onLeaveMeeting: suspend () -> Unit,
    onEndMeeting: suspend () -> Unit,
    onGenerateBilingualNotes: (suspend (title: String, durationSec: Long, participants: List<String>, notes: String) -> String)? = null,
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
    var audioRoute by remember { mutableStateOf(CallAudioRoute.SPEAKER) }
    var showChatSheet by remember { mutableStateOf(false) }
    var showSketchboard by remember { mutableStateOf(false) }
    var showLeaveConfirmDialog by remember { mutableStateOf(false) }
    var spotlightUid by remember { mutableStateOf<String?>(null) }
    var chatInput by remember { mutableStateOf("") }
    var elapsedSec by remember { mutableLongStateOf(0L) }
    var aiRecapText by remember { mutableStateOf<String?>(null) }
    var isGeneratingRecap by remember { mutableStateOf(false) }
    var visibleReactionBanner by remember { mutableStateOf<Pair<String, String>?>(null) }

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

    val networkMonitor = remember(meeting.id) { AdaptiveNetworkMonitor(context) }
    val networkStatus by networkMonitor.status.collectAsState()
    val audioRouter = remember(meeting.id) { CallAudioRouter(context) }
    val meetingRecorder = remember(meeting.id) { CallMeetingRecorder(context) }
    var isRecordingMeeting by remember(meeting.id) { mutableStateOf(false) }
    var savedRecordingName by remember(meeting.id) { mutableStateOf<String?>(null) }
    var showAiNotesDialog by remember(meeting.id) { mutableStateOf(false) }

    val mediaStreamer = remember(meeting.id) {
        MeetingMediaStreamer(context = context) { base64 ->
            scope.launch { onUpdateSnapshot(base64) }
        }
    }

    val isScreenSharing by mediaStreamer.isScreenSharing.collectAsState()
    val isDataSaver by mediaStreamer.isDataSaver.collectAsState()
    val virtualBgMode by mediaStreamer.virtualBgMode.collectAsState()

    val screenShareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            scope.launch {
                ScreenShareService.start(context)
                val ready = withTimeoutOrNull(3500L) {
                    ScreenShareService.isForegroundReady.first { it }
                } == true
                if (ready) {
                    val ok = mediaStreamer.startScreenShare(data)
                    if (ok) {
                        videoOff = false
                        onToggleMedia(micMuted, false)
                        onSetScreenSharing(true)
                        spotlightUid = currentUserId
                        Toast.makeText(context, "Screen share streaming live", Toast.LENGTH_SHORT).show()
                    } else {
                        ScreenShareService.stop(context)
                        Toast.makeText(context, "Screen share unavailable on this device", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    ScreenShareService.stop(context)
                }
            }
        }
    }

    LaunchedEffect(meeting.id, meeting.status) {
        setPipEligible(meeting.status == "active")
    }

    LaunchedEffect(networkStatus.effectiveTier) {
        mediaStreamer.applyAdaptiveTier(networkStatus.effectiveTier)
    }

    // Auto-spotlight any active screen sharer
    LaunchedEffect(meeting.screenSharingUid) {
        if (meeting.screenSharingUid.isNotBlank()) {
            spotlightUid = meeting.screenSharingUid
        }
    }

    // Animate synced live reactions and auto-clear after 2.8s
    LaunchedEffect(meeting.activeReaction, meeting.reactionSenderName) {
        if (meeting.activeReaction.isNotBlank()) {
            visibleReactionBanner = meeting.reactionSenderName to meeting.activeReaction
            delay(2800L)
            visibleReactionBanner = null
        }
    }

    DisposableEffect(meeting.id) {
        val hostWindow = context.findActivity()?.window
        hostWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        networkMonitor.start()
        audioRouter.enterCallMode()
        onDispose {
            hostWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            setPipEligible(false)
            networkMonitor.stop()
            audioRouter.release()
            ScreenShareService.stop(context)
            if (meetingRecorder.isRecording()) {
                meetingRecorder.stopAndSave("Meeting_${meeting.meetingCode}")
            }
            meetingRecorder.release()
            mediaStreamer.dispose()
        }
    }

    LaunchedEffect(hasCameraPerm, videoOff, isScreenSharing) {
        if (hasCameraPerm && !isScreenSharing) {
            mediaStreamer.startCamera()
            mediaStreamer.setVideoEnabled(!videoOff)
        }
    }

    LaunchedEffect(audioRoute) {
        audioRouter.applyRoute(audioRoute)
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

    val shareMeetingInvite: () -> Unit = {
        try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Join my ChatWave Meeting '${meeting.title}'!\nRoom Code: ${meeting.meetingCode}"
                )
                type = "text/plain"
            }
            context.startActivity(Intent.createChooser(sendIntent, "Share Meeting Invite"))
        } catch (_: Throwable) {
            Toast.makeText(context, "No share app available", Toast.LENGTH_SHORT).show()
        }
    }

    val copyMeetingCode: () -> Unit = {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Meeting Code", meeting.meetingCode))
            Toast.makeText(context, "Copied code: ${meeting.meetingCode}", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {}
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
            val targetUid = spotlightUid?.takeIf { it in participants }
                ?: participants.firstOrNull { it != currentUserId }
                ?: participants.firstOrNull()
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
                        hasLocalCamera = hasCameraPerm || isScreenSharing,
                        mediaStreamer = mediaStreamer,
                        isMuted = meeting.participantMuted[targetUid] ?: micMuted,
                        isVideoOff = (meeting.participantVideoOff[targetUid] ?: videoOff) && meeting.screenSharingUid != targetUid,
                        isHandRaised = targetUid in meeting.raisedHands,
                        isScreenSharer = meeting.screenSharingUid == targetUid,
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
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Sleek Adaptive Top Conference Header (8:16 Safe)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.58f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF10B981))
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = meeting.title.ifBlank { "ChatWave Meeting" },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "$formatTimer • ${meeting.participants.size} in room • ${meeting.meetingCode}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF34D399),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (meeting.raisedHands.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color(0xFFF59E0B),
                                            modifier = Modifier.testTag("meeting_raised_hands_badge")
                                        ) {
                                            Text(
                                                text = "✋ ${meeting.raisedHands.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF0F172A),
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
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
                                if (hasCameraPerm && !videoOff && !isScreenSharing) {
                                    IconButton(
                                        onClick = { mediaStreamer.switchCamera() },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.Cameraswitch, contentDescription = "Flip Camera", tint = Color.White)
                                    }
                                }
                                IconButton(
                                    onClick = copyMeetingCode,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy Code", tint = Color.White)
                                }
                                IconButton(
                                    onClick = shareMeetingInvite,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = "Share Invite", tint = Color(0xFF38BDF8))
                                }
                            }
                        }

                        // Network / Adaptive Status + View Mode Toggle Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isDataSaver) Color(0xFFF59E0B).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.10f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isDataSaver) Color(0xFFF59E0B) else Color.White.copy(alpha = 0.16f)
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        val next = when (networkStatus.overrideMode) {
                                            NetworkOverrideMode.AUTO -> NetworkOverrideMode.DATA_SAVER
                                            NetworkOverrideMode.DATA_SAVER -> NetworkOverrideMode.ULTRA_HD
                                            NetworkOverrideMode.ULTRA_HD -> NetworkOverrideMode.AUTO
                                        }
                                        networkMonitor.setOverrideMode(next)
                                        Toast.makeText(context, "Quality: ${next.label}", Toast.LENGTH_SHORT).show()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isDataSaver) Icons.Default.DataSaverOn else Icons.Default.NetworkCheck,
                                        contentDescription = null,
                                        tint = if (isDataSaver) Color(0xFFFBBF24) else Color(0xFF34D399),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "${networkStatus.transportLabel} • ${networkStatus.effectiveTier.shortBadge}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (meeting.participants.size > 1) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (spotlightUid != null) Color(0xFF38BDF8).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.10f),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            spotlightUid = if (spotlightUid != null) null else meeting.participants.firstOrNull()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (spotlightUid != null) Icons.Default.GridView else Icons.Default.FeaturedVideo,
                                            contentDescription = "Switch View",
                                            tint = Color(0xFF38BDF8),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (spotlightUid != null) "Grid View" else "Spotlight",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Empty Room Invite Banner when alone
                if (meeting.participants.size <= 1) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF0EA5E9).copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    "Waiting for attendees...",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    "Share code ${meeting.meetingCode} to invite friends",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            FilledTonalButton(
                                onClick = shareMeetingInvite,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color(0xFF38BDF8),
                                    contentColor = Color(0xFF0F172A)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Invite", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (meeting.raisedHands.isNotEmpty()) {
                    val raisedNames = meeting.raisedHands.map { uid ->
                        if (uid == currentUserId) "You" else meeting.participantNames[uid] ?: "Participant"
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFF59E0B).copy(alpha = 0.90f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                    ) {
                        Text(
                            text = "✋ Hand Raised: ${raisedNames.joinToString(", ")}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                // Participants Stage: Spotlight Mode OR Responsive Grid
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val participants = meeting.participants
                    val activeSpotlight = spotlightUid?.takeIf { it in participants }
                    if (participants.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color(0xFF10B981))
                        }
                    } else if (participants.size == 1 || activeSpotlight != null) {
                        val mainUid = activeSpotlight ?: participants.first()
                        val others = participants.filter { it != mainUid }
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ParticipantTile(
                                userId = mainUid,
                                name = meeting.participantNames[mainUid] ?: if (mainUid == currentUserId) currentUserName else "Participant",
                                photoUrl = meeting.participantPhotos[mainUid] ?: if (mainUid == currentUserId) currentUserPhoto else "",
                                isLocal = mainUid == currentUserId,
                                hasLocalCamera = hasCameraPerm || isScreenSharing,
                                mediaStreamer = mediaStreamer,
                                isMuted = meeting.participantMuted[mainUid] ?: (mainUid == currentUserId && micMuted),
                                isVideoOff = (meeting.participantVideoOff[mainUid] ?: (mainUid == currentUserId && videoOff)) && meeting.screenSharingUid != mainUid,
                                isHandRaised = mainUid in meeting.raisedHands,
                                isScreenSharer = meeting.screenSharingUid == mainUid || (mainUid == currentUserId && isScreenSharing),
                                isSpotlighted = activeSpotlight != null && participants.size > 1,
                                snapshotBase64 = meeting.participantSnapshots[mainUid] ?: "",
                                onClick = {
                                    if (participants.size > 1) spotlightUid = null
                                },
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )

                            if (others.isNotEmpty()) {
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth().height(118.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(others, key = { it }) { uid ->
                                        ParticipantTile(
                                            userId = uid,
                                            name = meeting.participantNames[uid] ?: if (uid == currentUserId) currentUserName else "Participant",
                                            photoUrl = meeting.participantPhotos[uid] ?: if (uid == currentUserId) currentUserPhoto else "",
                                            isLocal = uid == currentUserId,
                                            hasLocalCamera = hasCameraPerm || isScreenSharing,
                                            mediaStreamer = mediaStreamer,
                                            isMuted = meeting.participantMuted[uid] ?: (uid == currentUserId && micMuted),
                                            isVideoOff = (meeting.participantVideoOff[uid] ?: (uid == currentUserId && videoOff)) && meeting.screenSharingUid != uid,
                                            isHandRaised = uid in meeting.raisedHands,
                                            isScreenSharer = meeting.screenSharingUid == uid || (uid == currentUserId && isScreenSharing),
                                            snapshotBase64 = meeting.participantSnapshots[uid] ?: "",
                                            onClick = { spotlightUid = uid },
                                            modifier = Modifier.width(104.dp).fillMaxHeight()
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(if (participants.size <= 2) 1 else 2),
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(participants, key = { it }) { uid ->
                                val tileHeight = if (participants.size <= 2) 240.dp else 176.dp
                                ParticipantTile(
                                    userId = uid,
                                    name = meeting.participantNames[uid] ?: if (uid == currentUserId) currentUserName else "Participant",
                                    photoUrl = meeting.participantPhotos[uid] ?: if (uid == currentUserId) currentUserPhoto else "",
                                    isLocal = uid == currentUserId,
                                    hasLocalCamera = hasCameraPerm || isScreenSharing,
                                    mediaStreamer = mediaStreamer,
                                    isMuted = meeting.participantMuted[uid] ?: (uid == currentUserId && micMuted),
                                    isVideoOff = (meeting.participantVideoOff[uid] ?: (uid == currentUserId && videoOff)) && meeting.screenSharingUid != uid,
                                    isHandRaised = uid in meeting.raisedHands,
                                    isScreenSharer = meeting.screenSharingUid == uid || (uid == currentUserId && isScreenSharing),
                                    snapshotBase64 = meeting.participantSnapshots[uid] ?: "",
                                    onClick = { spotlightUid = uid },
                                    modifier = Modifier.height(tileHeight)
                                )
                            }
                        }
                    }

                    // Live Floating Reaction Toast
                    this@Column.AnimatedVisibility(
                        visible = visibleReactionBanner != null,
                        enter = slideInVertically { it / 2 } + fadeIn(),
                        exit = slideOutVertically { -it / 2 } + fadeOut(),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
                    ) {
                        visibleReactionBanner?.let { (sender, emoji) ->
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = Color.Black.copy(alpha = 0.78f),
                                border = BorderStroke(1.5.dp, Color(0xFF34D399))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(emoji, fontSize = 24.sp)
                                    Text(
                                        text = sender.ifBlank { "Participant" },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Quick Live Emoji Reactions Bar
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.Black.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf("❤️", "👍", "👏", "😂", "🔥", "🎉").forEach { emoji ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable { scope.launch { onSendReaction(emoji) } }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(emoji, fontSize = 18.sp)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Bottom Conference Controls Dock
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color.Black.copy(alpha = 0.70f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                            icon = if (isScreenSharing) Icons.Default.StopScreenShare else Icons.Default.ScreenShare,
                            label = if (isScreenSharing) "Stop Share" else "Share",
                            active = isScreenSharing,
                            activeColor = Color(0xFF0EA5E9),
                            onClick = {
                                if (isScreenSharing) {
                                    mediaStreamer.stopScreenShare(resumeCamera = !videoOff && hasCameraPerm)
                                    ScreenShareService.stop(context)
                                    scope.launch { onSetScreenSharing(false) }
                                } else {
                                    val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                                    if (mgr != null) {
                                        screenShareLauncher.launch(mgr.createScreenCaptureIntent())
                                    }
                                }
                            }
                        )

                        if (hasCameraPerm && !videoOff && !isScreenSharing) {
                            val bgActive = virtualBgMode != VirtualBackgroundMode.NONE
                            ConferenceControlPill(
                                icon = Icons.Default.BlurOn,
                                label = if (bgActive) virtualBgMode.badge else "Blur BG",
                                active = bgActive,
                                activeColor = Color(0xFF38BDF8),
                                onClick = {
                                    val next = mediaStreamer.cycleVirtualBackgroundMode()
                                    Toast.makeText(context, "Virtual BG: ${next.label}", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }

                        ConferenceControlPill(
                            icon = if (isRecordingMeeting) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                            label = if (isRecordingMeeting) "Stop Rec" else "Record",
                            active = isRecordingMeeting,
                            activeColor = Color(0xFFEF4444),
                            onClick = {
                                if (!isRecordingMeeting) {
                                    if (!hasAudioPerm) {
                                        permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                        return@ConferenceControlPill
                                    }
                                    if (meetingRecorder.startMicFallbackCapture()) {
                                        isRecordingMeeting = true
                                        Toast.makeText(context, "Recording meeting audio...", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Unable to access mic on this device", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    isRecordingMeeting = false
                                    val saved = meetingRecorder.stopAndSave("Meeting_${meeting.meetingCode}")
                                    if (saved != null) {
                                        savedRecordingName = saved.displayName
                                    }
                                    showAiNotesDialog = true
                                }
                            }
                        )

                        ConferenceControlPill(
                            icon = Icons.Default.DataSaverOn,
                            label = "Saver",
                            active = isDataSaver,
                            activeColor = Color(0xFFF59E0B),
                            onClick = {
                                val next = if (isDataSaver) NetworkOverrideMode.AUTO else NetworkOverrideMode.DATA_SAVER
                                networkMonitor.setOverrideMode(next)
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
                            icon = when (audioRoute) {
                                CallAudioRoute.SPEAKER -> Icons.Default.VolumeUp
                                CallAudioRoute.BLUETOOTH -> Icons.Default.BluetoothAudio
                                CallAudioRoute.EARPIECE -> Icons.Default.PhoneInTalk
                            },
                            label = audioRoute.label,
                            active = audioRoute != CallAudioRoute.EARPIECE,
                            activeColor = Color(0xFFF59E0B),
                            onClick = { audioRoute = audioRouter.nextRoute(audioRoute) }
                        )

                        ConferenceControlPill(
                            icon = Icons.Default.Chat,
                            label = "Chat",
                            active = inMeetingMessages.isNotEmpty(),
                            badgeCount = inMeetingMessages.size,
                            onClick = { showChatSheet = true }
                        )

                        if (onGenerateBilingualNotes != null || onGenerateAiRecap != null) {
                            ConferenceControlPill(
                                icon = Icons.Default.AutoAwesome,
                                label = "AI Notes",
                                active = showAiNotesDialog || aiRecapText != null,
                                activeColor = Color(0xFFA855F7),
                                onClick = { showAiNotesDialog = true }
                            )
                        }

                        FilledIconButton(
                            onClick = {
                                if (isHost && meeting.participants.size > 1) {
                                    showLeaveConfirmDialog = true
                                } else {
                                    scope.launch {
                                        if (isHost) onEndMeeting() else onLeaveMeeting()
                                        onDismiss()
                                    }
                                }
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFEF4444)),
                            modifier = Modifier.size(50.dp).testTag("leave_meeting_button")
                        ) {
                            Icon(Icons.Default.CallEnd, contentDescription = "Leave Meeting", tint = Color.White)
                        }
                    }
                }
            }

            if (showLeaveConfirmDialog) {
                AlertDialog(
                    onDismissRequest = { showLeaveConfirmDialog = false },
                    title = { Text("Leave or End Meeting?") },
                    text = { Text("As the meeting host, you can leave the room open for others or end the call for everyone.") },
                    confirmButton = {
                        Button(
                            onClick = {
                                showLeaveConfirmDialog = false
                                scope.launch {
                                    onEndMeeting()
                                    onDismiss()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("End for Everyone")
                        }
                    },
                    dismissButton = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { showLeaveConfirmDialog = false }) { Text("Cancel") }
                            TextButton(onClick = {
                                showLeaveConfirmDialog = false
                                scope.launch {
                                    onLeaveMeeting()
                                    onDismiss()
                                }
                            }) { Text("Just Leave") }
                        }
                    }
                )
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
                            try {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Meeting Recap", recap))
                                Toast.makeText(context, "Recap copied to clipboard", Toast.LENGTH_SHORT).show()
                            } catch (_: Throwable) {}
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

            if (showAiNotesDialog) {
                val chatNotesSnippet = remember(inMeetingMessages) {
                    inMeetingMessages.joinToString("\n") { "${it.senderName}: ${it.text}" }
                }
                CallAiNotesDialog(
                    sessionTitle = meeting.title.ifBlank { "ChatWave Meeting" },
                    durationSec = elapsedSec,
                    savedRecordingName = savedRecordingName,
                    initialContextNotes = chatNotesSnippet,
                    initialAiResult = aiRecapText,
                    onGenerateAiNotes = { notes ->
                        val res = if (onGenerateBilingualNotes != null) {
                            onGenerateBilingualNotes(
                                meeting.title,
                                elapsedSec,
                                meeting.participantNames.values.toList(),
                                notes
                            )
                        } else if (onGenerateAiRecap != null) {
                            onGenerateAiRecap(
                                meeting.title,
                                meeting.participantNames.values.toList(),
                                inMeetingMessages
                            )
                        } else {
                            "Notes generated."
                        }
                        aiRecapText = res
                        res
                    },
                    onSendTasksToChat = { _, _, fullText ->
                        onSendMessage(fullText)
                    },
                    onDismiss = { showAiNotesDialog = false }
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
    isScreenSharer: Boolean = false,
    isSpotlighted: Boolean = false,
    snapshotBase64: String,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val snapshotBitmap = if (snapshotBase64.isNotBlank() && !isLocal) {
        BitmapSafeUtils.rememberBase64ImageBitmap(snapshotBase64, maxDim = 960)
    } else null

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF132230),
        border = BorderStroke(
            width = if (isScreenSharer || isHandRaised) 2.5.dp else 1.5.dp,
            color = when {
                isScreenSharer -> Color(0xFF38BDF8)
                isHandRaised -> Color(0xFFF59E0B)
                !isMuted -> Color(0xFF10B981).copy(alpha = 0.65f)
                else -> Color.White.copy(alpha = 0.15f)
            }
        ),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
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
                        bitmap = snapshotBitmap,
                        contentDescription = name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = if (isScreenSharer) ContentScale.Fit else ContentScale.Crop
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0F1A24)),
                        contentAlignment = Alignment.Center
                    ) {
                        UserAvatar(name = name, photoUrl = photoUrl, size = 60.dp)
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
                color = Color.Black.copy(alpha = 0.68f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = null,
                        tint = if (isMuted) Color(0xFFEF4444) else Color(0xFF10B981),
                        modifier = Modifier.size(13.dp)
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

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isScreenSharer) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF0284C7)
                    ) {
                        Text(
                            text = "Screen",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
                if (isSpotlighted) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Black.copy(alpha = 0.65f)
                    ) {
                        Icon(
                            Icons.Default.GridView,
                            contentDescription = "Back to grid",
                            tint = Color.White,
                            modifier = Modifier.padding(4.dp).size(14.dp)
                        )
                    }
                }
                if (isHandRaised) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF59E0B)
                    ) {
                        Text(
                            text = "✋",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF0F172A),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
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
