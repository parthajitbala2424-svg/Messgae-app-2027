package com.example.ui.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Build
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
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
import com.example.call.WebRtcCallManager
import com.example.call.WebRtcConnectionStage
import com.example.model.CallSession
import com.example.model.IceCandidateData
import com.example.model.SketchStroke
import com.example.ui.components.CallSketchboardOverlay
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.SoundEffectsEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.SurfaceViewRenderer

@Composable
fun CallOverlayDialog(
    callSession: CallSession,
    currentUserId: String,
    remoteIceCandidates: List<IceCandidateData>,
    onSendOffer: suspend (String) -> Unit,
    onSendAnswer: suspend (String) -> Unit,
    onSendIceCandidate: suspend (IceCandidateData) -> Unit,
    onAccept: suspend () -> Unit,
    onDecline: suspend () -> Unit,
    onEndCall: suspend (durationSec: Long) -> Unit,
    onToggleMediaState: suspend (isCaller: Boolean, micMuted: Boolean, videoOn: Boolean) -> Unit,
    onUpdateSnapshot: (suspend (String) -> Unit)? = null,
    onSendReaction: (suspend (String) -> Unit)? = null,
    strokes: List<SketchStroke> = emptyList(),
    onAddStroke: suspend (colorArgb: Long, strokeWidth: Float, points: List<String>) -> Unit = { _, _, _ -> },
    onClearStrokes: suspend () -> Unit = {},
    onToggleRaiseHand: suspend (currentlyRaised: Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chatColors = LocalChatWaveColors.current
    val isInPipMode = LocalIsInPipMode.current
    val triggerPip = LocalPipTrigger.current
    val setPipEligible = LocalSetPipEligible.current

    BackHandler(enabled = !isInPipMode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && callSession.status == "active") {
            triggerPip()
        }
    }

    val isCaller = callSession.callerId == currentUserId
    val peerUid = if (isCaller) callSession.calleeId else callSession.callerId
    val peerName = if (isCaller) callSession.calleeName else callSession.callerName
    val peerPhoto = if (isCaller) callSession.calleePhoto else callSession.callerPhoto
    val isVideoCall = callSession.callType == "video"
    val peerSnapshot = if (isCaller) callSession.calleeVideoSnapshot else callSession.callerVideoSnapshot
    val peerCandidates = if (isCaller) callSession.calleeCandidates else callSession.callerCandidates
    val isSelfHandRaised = currentUserId in callSession.raisedHands
    val isPeerHandRaised = peerUid in callSession.raisedHands

    var micMuted by remember(callSession.id) { mutableStateOf(false) }
    var videoEnabled by remember(callSession.id) { mutableStateOf(isVideoCall) }
    var speakerOn by remember(callSession.id) { mutableStateOf(isVideoCall) }
    var showSketchboard by remember(callSession.id) { mutableStateOf(false) }
    var elapsedSec by remember(callSession.id) { mutableStateOf(0L) }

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

    LaunchedEffect(callSession.id, isVideoCall) {
        val needed = mutableListOf<String>()
        if (!hasAudioPerm) needed.add(Manifest.permission.RECORD_AUDIO)
        if (isVideoCall && !hasCameraPerm) needed.add(Manifest.permission.CAMERA)
        if (needed.isNotEmpty()) {
            permLauncher.launch(needed.toTypedArray())
        }
    }

    val webrtcManager = remember(callSession.id) {
        WebRtcCallManager(
            context = context,
            isVideoCall = isVideoCall,
            currentUserId = currentUserId,
            onLocalOfferReady = { sdp ->
                scope.launch { onSendOffer(sdp) }
            },
            onLocalAnswerReady = { sdp ->
                scope.launch { onSendAnswer(sdp) }
            },
            onIceCandidateGenerated = { candidate ->
                scope.launch { onSendIceCandidate(candidate) }
            },
            onLocalSnapshotReady = { base64 ->
                if (onUpdateSnapshot != null) {
                    scope.launch { onUpdateSnapshot(base64) }
                }
            }
        )
    }

    val connectionStage by webrtcManager.stage.collectAsState()
    val hasRemoteVideo by webrtcManager.hasRemoteVideo.collectAsState()
    val networkModeLabel by webrtcManager.networkModeLabel.collectAsState()

    LaunchedEffect(callSession.status) {
        setPipEligible(callSession.status == "active" || callSession.status == "ringing")
    }

    DisposableEffect(callSession.id) {
        onDispose {
            setPipEligible(false)
            SoundEffectsEngine.stopRingtone()
            webrtcManager.dispose()
        }
    }

    // Start local media & SDP exchange when ready
    LaunchedEffect(callSession.id, callSession.status, callSession.offerSdp, hasAudioPerm, hasCameraPerm) {
        if (isCaller) {
            if (hasAudioPerm && (callSession.status == "ringing" || callSession.status == "active")) {
                webrtcManager.startLocalMedia(hasAudioPerm = true, hasCameraPerm = hasCameraPerm)
                webrtcManager.createAndSendOffer()
            }
        } else {
            if (callSession.status == "active" && callSession.offerSdp.isNotBlank() && hasAudioPerm) {
                webrtcManager.startLocalMedia(hasAudioPerm = true, hasCameraPerm = hasCameraPerm)
                webrtcManager.handleIncomingOfferAndCreateAnswer(callSession.offerSdp)
            }
        }
    }

    // Apply peer's answer SDP on Caller side
    LaunchedEffect(callSession.answerSdp, isCaller) {
        if (isCaller && callSession.answerSdp.isNotBlank()) {
            webrtcManager.handleRemoteAnswer(callSession.answerSdp)
        }
    }

    // Apply incoming ICE candidates from subcollection
    LaunchedEffect(remoteIceCandidates) {
        if (remoteIceCandidates.isNotEmpty()) {
            webrtcManager.addRemoteIceCandidates(remoteIceCandidates)
        }
    }

    // Apply incoming ICE candidates from CallSession document array (fail-safe sync)
    LaunchedEffect(peerCandidates) {
        peerCandidates.forEach { raw ->
            webrtcManager.addCandidateFromRaw(raw, if (isCaller) callSession.calleeId else callSession.callerId)
        }
    }

    // Caller ringback tone while ringing
    LaunchedEffect(isCaller, callSession.status) {
        if (isCaller && callSession.status == "ringing") {
            SoundEffectsEngine.startRingbackTone()
        } else if (isCaller) {
            SoundEffectsEngine.stopRingtone()
        }
    }

    // Android AudioManager call routing
    DisposableEffect(speakerOn) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val previousMode = audioManager?.mode ?: AudioManager.MODE_NORMAL
        val previousSpeaker = audioManager?.isSpeakerphoneOn ?: false
        try {
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager?.isSpeakerphoneOn = speakerOn
        } catch (_: Exception) {}
        onDispose {
            try {
                audioManager?.isSpeakerphoneOn = previousSpeaker
                audioManager?.mode = previousMode
            } catch (_: Exception) {}
        }
    }

    // Live call timer & auto-close on end
    LaunchedEffect(callSession.status) {
        if (callSession.status == "active") {
            while (true) {
                delay(1000)
                elapsedSec++
            }
        } else if (callSession.status == "ended" || callSession.status == "declined" || callSession.status == "missed") {
            SoundEffectsEngine.stopRingtone()
            delay(900)
            onDismiss()
        }
    }

    // Outgoing ring timeout after 45s
    LaunchedEffect(callSession.id, callSession.status, isCaller) {
        if (isCaller && callSession.status == "ringing") {
            delay(45_000)
            onEndCall(0L)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "call_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val statusText = when (callSession.status) {
        "ringing" -> if (isCaller) "Ringing..." else if (isVideoCall) "Incoming Video Call" else "Incoming Voice Call"
        "active" -> {
            val mins = elapsedSec / 60
            val secs = elapsedSec % 60
            val timerStr = "${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
            if (connectionStage == WebRtcConnectionStage.CONNECTED) timerStr else "$timerStr • ${connectionStage.label}"
        }
        "declined" -> "Call Declined"
        "missed" -> "No Answer"
        else -> "Call Ended"
    }

    val peerVideoOn = if (isCaller) callSession.calleeVideoOn else callSession.callerVideoOn
    val showLocalVideo = isVideoCall && videoEnabled && hasCameraPerm && (callSession.status == "active" || isCaller)
    val hasValidPeerSnapshot = peerSnapshot.isNotBlank() && peerVideoOn

    // Decode peer live video snapshot for fail-safe fallback
    val peerSnapshotBitmap = remember(peerSnapshot) {
        if (peerSnapshot.isNotBlank()) {
            try {
                val bytes = Base64.decode(peerSnapshot, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (_: Exception) {
                null
            }
        } else null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(enabled = false) {}
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF07141E),
                        chatColors.heroGradientStart.copy(alpha = 0.55f),
                        Color(0xFF040A10)
                    )
                )
            )
    ) {
            // Fullscreen Remote Video Track (always mounted for video calls so native surface stays active)
            if (isVideoCall) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceViewRenderer(ctx).also { webrtcManager.attachRemoteRenderer(it) }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Fail-Safe Video Layer: If WebRTC track hasn't rendered yet but peer sent live frame snapshots, display peer camera
                if (!hasRemoteVideo && peerSnapshotBitmap != null && callSession.status == "active") {
                    Image(
                        bitmap = peerSnapshotBitmap.asImageBitmap(),
                        contentDescription = "Peer live camera feed",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }

                // Semi-transparent gradient scrim over video for legibility of controls
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.55f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.72f)
                                )
                            )
                        )
                )
            }

            if (isInPipMode) {
                // Ultra-clean Picture-in-Picture floating window layout
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                ) {
                    if (!isVideoCall || (!hasRemoteVideo && !hasValidPeerSnapshot)) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            UserAvatar(
                                name = peerName.ifBlank { "ChatWave User" },
                                photoUrl = peerPhoto,
                                size = 54.dp,
                                isOnline = true
                            )
                            Text(
                                text = peerName.ifBlank { "Call" },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.60f),
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF34D399),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Header Row + Local Camera PiP Tile
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    // Call Status Pill
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Black.copy(alpha = 0.50f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isVideoCall) Icons.Default.Videocam else Icons.Default.Call,
                                contentDescription = null,
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    connectionStage == WebRtcConnectionStage.CONNECTED -> networkModeLabel
                                    hasValidPeerSnapshot -> "Fail-Safe Video • Live"
                                    else -> connectionStage.label
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Camera Controls & Local PiP Window
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && callSession.status == "active") {
                                IconButton(
                                    onClick = { triggerPip() },
                                    colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.50f)),
                                    modifier = Modifier.size(48.dp).testTag("call_pip_button")
                                ) {
                                    Icon(Icons.Default.PictureInPictureAlt, contentDescription = "Picture in Picture", tint = Color.White)
                                }
                            }
                            if (isVideoCall && hasCameraPerm && callSession.status != "ended") {
                                IconButton(
                                    onClick = { webrtcManager.switchCamera() },
                                    colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.50f)),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Cameraswitch, contentDescription = "Switch Camera", tint = Color.White)
                                }
                            }
                        }

                        // Local User Video PiP (stays mounted and never recycled improperly)
                        if (showLocalVideo) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.55f)),
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .width(108.dp)
                                    .height(148.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        SurfaceViewRenderer(ctx).also { webrtcManager.attachLocalRenderer(it) }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                // Center Stage: Caller Profile & Audio Details
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!hasRemoteVideo && !hasValidPeerSnapshot) {
                        Box(contentAlignment = Alignment.Center) {
                            if (callSession.status == "ringing" || callSession.status == "active") {
                                Box(
                                    modifier = Modifier
                                        .size(144.dp)
                                        .scale(pulseScale)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.10f))
                                )
                                Box(
                                    modifier = Modifier
                                        .size(126.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, Color(0xFF34D399).copy(alpha = 0.6f), CircleShape)
                                )
                            }
                            UserAvatar(
                                name = peerName.ifBlank { "ChatWave User" },
                                photoUrl = peerPhoto,
                                size = 112.dp
                            )
                        }
                    }

                    Text(
                        text = peerName.ifBlank { "ChatWave User" },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.45f)
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (callSession.status == "active") Color(0xFF34D399) else Color.White.copy(alpha = 0.92f),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }

                    // Raise Hand live alert pill
                    AnimatedVisibility(visible = isPeerHandRaised || isSelfHandRaised) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFFF59E0B).copy(alpha = 0.90f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = when {
                                    isPeerHandRaised && isSelfHandRaised -> "✋ Both hands raised"
                                    isPeerHandRaised -> "✋ $peerName raised hand"
                                    else -> "✋ Your hand is raised"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F172A),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // Floating Reaction Animation
                    AnimatedVisibility(
                        visible = callSession.activeReaction.isNotBlank(),
                        enter = scaleIn(tween(250)) + fadeIn(),
                        exit = scaleOut(tween(400)) + fadeOut()
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.70f),
                            border = BorderStroke(2.dp, Color(0xFF34D399))
                        ) {
                            Text(
                                text = callSession.activeReaction,
                                fontSize = 38.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    if (!hasAudioPerm || (isVideoCall && !hasCameraPerm)) {
                        Button(
                            onClick = {
                                val req = mutableListOf(Manifest.permission.RECORD_AUDIO)
                                if (isVideoCall) req.add(Manifest.permission.CAMERA)
                                permLauncher.launch(req.toTypedArray())
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Grant Call Permissions")
                        }
                    }
                }

                // In-Call Quick Reaction Bar & Bottom Call Controls Dock
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Quick In-Call Pro Tools (Raise Hand + Sketchboard) & Reactions Bar (only when active)
                    if (callSession.status == "active") {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = if (isSelfHandRaised) Color(0xFFF59E0B) else Color.Black.copy(alpha = 0.52f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable { scope.launch { onToggleRaiseHand(isSelfHandRaised) } }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.PanTool,
                                        contentDescription = "Raise Hand",
                                        tint = if (isSelfHandRaised) Color(0xFF0F172A) else Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (isSelfHandRaised) "Hand Up" else "Raise Hand",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelfHandRaised) Color(0xFF0F172A) else Color.White
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = if (showSketchboard || strokes.isNotEmpty()) Color(0xFF34D399) else Color.Black.copy(alpha = 0.52f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable { showSketchboard = !showSketchboard }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Brush,
                                        contentDescription = "Sketchboard",
                                        tint = if (showSketchboard || strokes.isNotEmpty()) Color(0xFF0F172A) else Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (strokes.isNotEmpty()) "Sketch (${strokes.size})" else "Sketch",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (showSketchboard || strokes.isNotEmpty()) Color(0xFF0F172A) else Color.White
                                    )
                                }
                            }
                        }

                        if (onSendReaction != null) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = Color.Black.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    listOf("❤️", "👍", "😂", "😮", "🔥", "👏").forEach { emoji ->
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(CircleShape)
                                                .clickable {
                                                    scope.launch { onSendReaction(emoji) }
                                                }
                                                .padding(6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(text = emoji, fontSize = 22.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Main Calling Action Buttons
                    if (!isCaller && callSession.status == "ringing") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                FloatingActionButton(
                                    onClick = { scope.launch { onDecline() } },
                                    containerColor = Color(0xFFEF4444),
                                    contentColor = Color.White,
                                    shape = CircleShape,
                                    modifier = Modifier.size(68.dp).testTag("decline_call_button")
                                ) {
                                    Icon(Icons.Default.CallEnd, contentDescription = "Decline Call", modifier = Modifier.size(30.dp))
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Decline", color = Color.White, style = MaterialTheme.typography.labelMedium)
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                FloatingActionButton(
                                    onClick = {
                                        if (!hasAudioPerm) {
                                            val req = mutableListOf(Manifest.permission.RECORD_AUDIO)
                                            if (isVideoCall) req.add(Manifest.permission.CAMERA)
                                            permLauncher.launch(req.toTypedArray())
                                        }
                                        scope.launch { onAccept() }
                                    },
                                    containerColor = Color(0xFF10B981),
                                    contentColor = Color.White,
                                    shape = CircleShape,
                                    modifier = Modifier.size(68.dp).testTag("accept_call_button")
                                ) {
                                    Icon(
                                        imageVector = if (isVideoCall) Icons.Default.Videocam else Icons.Default.Call,
                                        contentDescription = "Accept Call",
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Accept", color = Color.White, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(32.dp),
                            color = Color.Black.copy(alpha = 0.58f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CallControlPill(
                                    icon = if (speakerOn) Icons.Default.VolumeUp else Icons.Default.VolumeDown,
                                    label = "Speaker",
                                    active = speakerOn,
                                    onClick = { speakerOn = !speakerOn }
                                )
                                CallControlPill(
                                    icon = if (micMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                    label = if (micMuted) "Unmute" else "Mute",
                                    active = micMuted,
                                    onClick = {
                                        micMuted = !micMuted
                                        webrtcManager.setMicMuted(micMuted)
                                        scope.launch { onToggleMediaState(isCaller, micMuted, videoEnabled) }
                                    }
                                )
                                if (isVideoCall) {
                                    CallControlPill(
                                        icon = if (videoEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                        label = "Video",
                                        active = !videoEnabled,
                                        onClick = {
                                            videoEnabled = !videoEnabled
                                            webrtcManager.setVideoEnabled(videoEnabled)
                                            scope.launch { onToggleMediaState(isCaller, micMuted, videoEnabled) }
                                        }
                                    )
                                }
                                FloatingActionButton(
                                    onClick = { scope.launch { onEndCall(elapsedSec) } },
                                    containerColor = Color(0xFFEF4444),
                                    contentColor = Color.White,
                                    shape = CircleShape,
                                    modifier = Modifier.size(58.dp).testTag("end_call_button")
                                ) {
                                    Icon(Icons.Default.CallEnd, contentDescription = "End Call", modifier = Modifier.size(28.dp))
                                }
                            }
                        }
                    }
                }
            }

            if (!isInPipMode && showSketchboard && callSession.status == "active") {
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
private fun CallControlPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(
            onClick = onClick,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (active) Color.White else Color.White.copy(alpha = 0.18f),
                contentColor = if (active) Color(0xFF0F172A) else Color.White
            ),
            modifier = Modifier.size(50.dp)
        ) {
            Icon(icon, contentDescription = label)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.9f))
    }
}
