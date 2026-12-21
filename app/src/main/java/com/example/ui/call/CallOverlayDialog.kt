package com.example.ui.call

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.view.WindowManager
import android.widget.Toast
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import com.example.LocalIsInPipMode
import com.example.LocalPipTrigger
import com.example.LocalSetPipEligible
import com.example.call.CallAudioRoute
import com.example.call.CallAudioRouter
import com.example.call.CallMeetingRecorder
import com.example.call.CallQualityHelper
import com.example.call.VirtualBackgroundMode
import com.example.call.WebRtcCallManager
import com.example.call.WebRtcConnectionStage
import com.example.model.CallSession
import com.example.model.IceCandidateData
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
import com.example.util.SoundEffectsEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
    onGenerateAiNotes: (suspend (title: String, durationSec: Long, participants: List<String>, notes: String) -> String)? = null,
    onSendNotesTasksToChat: (suspend (chatId: String, title: String, items: List<String>, fullText: String) -> Unit)? = null,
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
    var audioRoute by remember(callSession.id) {
        mutableStateOf(if (isVideoCall) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE)
    }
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

    val networkMonitor = remember(callSession.id) { AdaptiveNetworkMonitor(context) }
    val networkStatus by networkMonitor.status.collectAsState()

    val audioRouter = remember(callSession.id) { CallAudioRouter(context) }
    val callRecorder = remember(callSession.id) { CallMeetingRecorder(context) }
    var isRecordingCall by remember(callSession.id) { mutableStateOf(false) }
    var showAiNotesDialog by remember(callSession.id) { mutableStateOf(false) }
    var savedRecordingName by remember(callSession.id) { mutableStateOf<String?>(null) }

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
            },
            onAudioSamplesReady = { sr, ch, data ->
                callRecorder.onPcmAudioSamples(sr, ch, data)
            }
        )
    }

    val connectionStage by webrtcManager.stage.collectAsState()
    val hasRemoteVideo by webrtcManager.hasRemoteVideo.collectAsState()
    val networkModeLabel by webrtcManager.networkModeLabel.collectAsState()
    val isDataSaver by webrtcManager.isDataSaver.collectAsState()
    val isScreenSharing by webrtcManager.isScreenSharing.collectAsState()
    val isMirrorEnabled by webrtcManager.isMirrorEnabled.collectAsState()
    val aiNoiseEnabled by webrtcManager.aiNoiseSuppression.collectAsState()
    val virtualBgMode by webrtcManager.virtualBgMode.collectAsState()
    val qualityStats by webrtcManager.qualityStats.collectAsState()
    val micLevel by webrtcManager.micLevel.collectAsState()
    var showQualityCard by remember(callSession.id) { mutableStateOf(false) }
    var pipOffsetX by remember(callSession.id) { mutableFloatStateOf(0f) }
    var pipOffsetY by remember(callSession.id) { mutableFloatStateOf(0f) }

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
                    val ok = webrtcManager.startScreenShare(data)
                    if (ok) {
                        videoEnabled = true
                        onToggleMediaState(isCaller, micMuted, true)
                        Toast.makeText(context, "Live screen share started", Toast.LENGTH_SHORT).show()
                    } else {
                        ScreenShareService.stop(context)
                        Toast.makeText(context, "Could not start screen capture on this device", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    ScreenShareService.stop(context)
                    Toast.makeText(context, "Screen share service failed to initialize", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LaunchedEffect(callSession.status) {
        setPipEligible(callSession.status == "active" || callSession.status == "ringing")
    }

    LaunchedEffect(networkStatus.effectiveTier) {
        webrtcManager.applyAdaptiveTier(networkStatus.effectiveTier)
    }

    LaunchedEffect(callSession.id, callSession.status) {
        if (callSession.status == "active") {
            while (true) {
                webrtcManager.pollQualityStats()
                delay(2000L)
            }
        }
    }

    DisposableEffect(callSession.id) {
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
            SoundEffectsEngine.stopRingtone()
            if (callRecorder.isRecording()) {
                callRecorder.stopAndSave("Call_${peerName}")
            }
            callRecorder.release()
            webrtcManager.dispose()
        }
    }

    LaunchedEffect(audioRoute) {
        audioRouter.applyRoute(audioRoute)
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

    LaunchedEffect(callSession.answerSdp, isCaller) {
        if (isCaller && callSession.answerSdp.isNotBlank()) {
            webrtcManager.handleRemoteAnswer(callSession.answerSdp)
        }
    }

    LaunchedEffect(remoteIceCandidates) {
        if (remoteIceCandidates.isNotEmpty()) {
            webrtcManager.addRemoteIceCandidates(remoteIceCandidates)
        }
    }

    LaunchedEffect(peerCandidates) {
        peerCandidates.forEach { raw ->
            webrtcManager.addCandidateFromRaw(raw, if (isCaller) callSession.calleeId else callSession.callerId)
        }
    }

    LaunchedEffect(isCaller, callSession.status) {
        if (isCaller && callSession.status == "ringing") {
            SoundEffectsEngine.startRingbackTone()
        } else if (isCaller) {
            SoundEffectsEngine.stopRingtone()
        }
    }

    LaunchedEffect(callSession.status) {
        if (callSession.status == "active") {
            while (true) {
                delay(1000)
                elapsedSec++
            }
        } else if (callSession.status == "ended" || callSession.status == "declined" || callSession.status == "missed") {
            SoundEffectsEngine.stopRingtone()
            ScreenShareService.stop(context)
            delay(900)
            onDismiss()
        }
    }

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
    val showLocalVideo = (isVideoCall && videoEnabled && hasCameraPerm || isScreenSharing) && (callSession.status == "active" || isCaller)
    val hasValidPeerSnapshot = peerSnapshot.isNotBlank() && peerVideoOn

    val peerSnapshotBitmap = if (peerSnapshot.isNotBlank()) {
        BitmapSafeUtils.rememberBase64ImageBitmap(peerSnapshot, maxDim = 960)
    } else null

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
        if (isVideoCall || hasRemoteVideo || hasValidPeerSnapshot) {
            AndroidView(
                factory = { ctx ->
                    SurfaceViewRenderer(ctx).also { webrtcManager.attachRemoteRenderer(it) }
                },
                modifier = Modifier.fillMaxSize()
            )

            if (!hasRemoteVideo && peerSnapshotBitmap != null && callSession.status == "active") {
                Image(
                    bitmap = peerSnapshotBitmap,
                    contentDescription = "Peer live video",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }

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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
            ) {
                if ((!hasRemoteVideo && !hasValidPeerSnapshot)) {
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
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Header Row + Adaptive Network Pill + Local PiP
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        // Adaptive Network / Data Saver Pill (Tap to cycle Auto / Data Saver / Ultra HD)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (isDataSaver) Color(0xFFF59E0B).copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.55f),
                            border = BorderStroke(
                                1.dp,
                                if (isDataSaver) Color(0xFFF59E0B) else Color.White.copy(alpha = 0.20f)
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    val next = when (networkStatus.overrideMode) {
                                        NetworkOverrideMode.AUTO -> NetworkOverrideMode.DATA_SAVER
                                        NetworkOverrideMode.DATA_SAVER -> NetworkOverrideMode.ULTRA_HD
                                        NetworkOverrideMode.ULTRA_HD -> NetworkOverrideMode.AUTO
                                    }
                                    networkMonitor.setOverrideMode(next)
                                    Toast.makeText(context, "Network Mode: ${next.label}", Toast.LENGTH_SHORT).show()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when {
                                        isScreenSharing -> Icons.Default.ScreenShare
                                        isDataSaver -> Icons.Default.DataSaverOn
                                        isVideoCall -> Icons.Default.Videocam
                                        else -> Icons.Default.Call
                                    },
                                    contentDescription = null,
                                    tint = if (isDataSaver) Color(0xFFFBBF24) else Color(0xFF34D399),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${networkStatus.transportLabel} • $networkModeLabel",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Real-time WebRTC Quality HUD Pill (tap to expand telemetry)
                        if (callSession.status == "active") {
                            val signalColor = when (qualityStats.signalBars) {
                                4, 3 -> Color(0xFF34D399)
                                2 -> Color(0xFFFBBF24)
                                1 -> Color(0xFFF87171)
                                else -> Color.White.copy(alpha = 0.72f)
                            }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Color.Black.copy(alpha = 0.50f),
                                border = BorderStroke(1.dp, signalColor.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { showQualityCard = !showQualityCard }
                                    .testTag("call_quality_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SignalCellularAlt,
                                        contentDescription = "Call Quality",
                                        tint = signalColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (qualityStats.hasTelemetry) {
                                            qualityStats.shortBadge
                                        } else {
                                            "Opus HD • Measuring"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            AnimatedVisibility(visible = showQualityCard) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color(0xFF0B1220).copy(alpha = 0.88f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                    modifier = Modifier.widthIn(max = 220.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "Live Telemetry • ${qualityStats.codec}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = signalColor
                                        )
                                        Text(
                                            text = "Ping: ${if (qualityStats.rttMs >= 0) "${qualityStats.rttMs} ms" else "—"}  •  Loss: ${String.format(java.util.Locale.US, "%.1f%%", qualityStats.packetLossPercent)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.9f),
                                            fontSize = 10.sp
                                        )
                                        Text(
                                            text = "Rate: ${CallQualityHelper.formatBitrateLabel(qualityStats.bitrateKbps)}" +
                                                if (qualityStats.videoWidth > 0) "  •  ${qualityStats.videoWidth}x${qualityStats.videoHeight} @ ${qualityStats.fps}fps" else "  •  Audio Only",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.78f),
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Camera & PiP Controls + Local PiP Window
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && callSession.status == "active") {
                                IconButton(
                                    onClick = { triggerPip() },
                                    colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.55f)),
                                    modifier = Modifier.size(48.dp).testTag("call_pip_button")
                                ) {
                                    Icon(Icons.Default.PictureInPictureAlt, contentDescription = "Picture in Picture", tint = Color.White)
                                }
                            }
                            if (isVideoCall && hasCameraPerm && !isScreenSharing && callSession.status != "ended") {
                                IconButton(
                                    onClick = {
                                        val mirror = webrtcManager.toggleMirror()
                                        Toast.makeText(context, if (mirror) "Camera Mirror On" else "Camera Mirror Off", Toast.LENGTH_SHORT).show()
                                    },
                                    colors = IconButtonDefaults.iconButtonColors(
                                        containerColor = if (isMirrorEnabled) Color.Black.copy(alpha = 0.55f) else Color(0xFF38BDF8).copy(alpha = 0.55f)
                                    ),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Flip, contentDescription = "Toggle Mirror", tint = Color.White)
                                }
                                IconButton(
                                    onClick = { webrtcManager.switchCamera() },
                                    colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.55f)),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Cameraswitch, contentDescription = "Switch Camera", tint = Color.White)
                                }
                            }
                        }

                        if (showLocalVideo) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(
                                    1.5.dp,
                                    if (isScreenSharing) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.55f)
                                ),
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .offset { IntOffset(pipOffsetX.roundToInt(), pipOffsetY.roundToInt()) }
                                    .width(96.dp)
                                    .height(132.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .pointerInput(callSession.id) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            pipOffsetX = (pipOffsetX + dragAmount.x).coerceIn(-680f, 40f)
                                            pipOffsetY = (pipOffsetY + dragAmount.y).coerceIn(-40f, 880f)
                                        }
                                    }
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    AndroidView(
                                        factory = { ctx ->
                                            SurfaceViewRenderer(ctx).also { webrtcManager.attachLocalRenderer(it) }
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (isScreenSharing) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color(0xFF0284C7).copy(alpha = 0.9f),
                                            modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp)
                                        ) {
                                            Text(
                                                "SCREEN",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Center Stage: Caller Profile & Status
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!hasRemoteVideo && !hasValidPeerSnapshot) {
                        val voiceBoost by animateFloatAsState(
                            targetValue = if (!micMuted && callSession.status == "active") micLevel else 0f,
                            animationSpec = tween(durationMillis = 90),
                            label = "voice_energy_boost"
                        )
                        val activeRingScale = if (callSession.status == "active") {
                            (1f + voiceBoost * 0.34f).coerceAtLeast(1.02f)
                        } else {
                            pulseScale
                        }
                        Box(contentAlignment = Alignment.Center) {
                            if (callSession.status == "ringing" || callSession.status == "active") {
                                Box(
                                    modifier = Modifier
                                        .size(134.dp)
                                        .scale(activeRingScale)
                                        .clip(CircleShape)
                                        .background(
                                            Color(0xFF34D399).copy(
                                                alpha = (0.10f + voiceBoost * 0.25f).coerceAtMost(0.38f)
                                            )
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .size(118.dp)
                                        .scale(1f + voiceBoost * 0.12f)
                                        .clip(CircleShape)
                                        .border(
                                            width = (2f + voiceBoost * 2.5f).dp,
                                            color = Color(0xFF34D399).copy(alpha = 0.55f + voiceBoost * 0.45f),
                                            shape = CircleShape
                                        )
                                )
                            }
                            UserAvatar(
                                name = peerName.ifBlank { "ChatWave User" },
                                photoUrl = peerPhoto,
                                size = 104.dp
                            )
                        }
                    }

                    Text(
                        text = peerName.ifBlank { "ChatWave User" },
                        style = MaterialTheme.typography.headlineSmall,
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
                            style = MaterialTheme.typography.titleSmall,
                            color = if (callSession.status == "active") Color(0xFF34D399) else Color.White.copy(alpha = 0.92f),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = callSession.status == "active" &&
                            (connectionStage == WebRtcConnectionStage.RECONNECTING || connectionStage == WebRtcConnectionStage.DISCONNECTED)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                webrtcManager.manualReconnect()
                                Toast.makeText(context, "Reconnecting call stream...", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color(0xFFF59E0B),
                                contentColor = Color(0xFF0F172A)
                            ),
                            modifier = Modifier.testTag("call_reconnect_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reconnect Stream", fontWeight = FontWeight.Bold)
                        }
                    }

                    AnimatedVisibility(
                        visible = callSession.status == "active" && isVideoCall && videoEnabled && qualityStats.signalBars == 1
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFFEF4444).copy(alpha = 0.85f),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    videoEnabled = false
                                    webrtcManager.setVideoEnabled(false)
                                    networkMonitor.setOverrideMode(NetworkOverrideMode.DATA_SAVER)
                                    scope.launch { onToggleMediaState(isCaller, micMuted, false) }
                                    Toast.makeText(context, "Switched to Audio-Only for smooth voice", Toast.LENGTH_SHORT).show()
                                }
                                .testTag("call_audio_only_fallback")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.VideocamOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text("Weak Network • Switch to Audio Only", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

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
                                fontSize = 36.sp,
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

                // Bottom Pro Tools & Responsive Controls Dock
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (callSession.status == "active") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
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
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.PanTool,
                                        contentDescription = "Raise Hand",
                                        tint = if (isSelfHandRaised) Color(0xFF0F172A) else Color.White,
                                        modifier = Modifier.size(17.dp)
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
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Brush,
                                        contentDescription = "Sketchboard",
                                        tint = if (showSketchboard || strokes.isNotEmpty()) Color(0xFF0F172A) else Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = if (strokes.isNotEmpty()) "Sketch (${strokes.size})" else "Sketch",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (showSketchboard || strokes.isNotEmpty()) Color(0xFF0F172A) else Color.White
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = if (aiNoiseEnabled) Color(0xFF10B981) else Color.Black.copy(alpha = 0.52f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable {
                                        val enabled = webrtcManager.toggleAiNoiseSuppression()
                                        Toast.makeText(
                                            context,
                                            if (enabled) "AI Noise Filter ON" else "AI Noise Filter OFF",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.GraphicEq,
                                        contentDescription = "AI Voice Noise Suppression",
                                        tint = if (aiNoiseEnabled) Color(0xFF0F172A) else Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = if (aiNoiseEnabled) "AI Voice" else "Raw Mic",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (aiNoiseEnabled) Color(0xFF0F172A) else Color.White
                                    )
                                }
                            }

                            if (isVideoCall && hasCameraPerm && !isScreenSharing) {
                                val bgActive = virtualBgMode != VirtualBackgroundMode.NONE
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = if (bgActive) Color(0xFF38BDF8) else Color.Black.copy(alpha = 0.52f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(22.dp))
                                        .clickable {
                                            val next = webrtcManager.cycleVirtualBackgroundMode()
                                            Toast.makeText(context, "Virtual BG: ${next.label}", Toast.LENGTH_SHORT).show()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.BlurOn,
                                            contentDescription = "Virtual Background",
                                            tint = if (bgActive) Color(0xFF0F172A) else Color.White,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Text(
                                            text = if (bgActive) "BG: ${virtualBgMode.badge}" else "Blur BG",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (bgActive) Color(0xFF0F172A) else Color.White
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = if (isRecordingCall) Color(0xFFEF4444) else Color.Black.copy(alpha = 0.52f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable {
                                        if (!isRecordingCall) {
                                            if (callRecorder.startPcmCapture()) {
                                                isRecordingCall = true
                                                Toast.makeText(context, "Recording call audio...", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            isRecordingCall = false
                                            val saved = callRecorder.stopAndSave("Call_${peerName}")
                                            if (saved != null) {
                                                savedRecordingName = saved.displayName
                                                showAiNotesDialog = true
                                            } else {
                                                Toast.makeText(context, "Recording stopped (no audio captured)", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        if (isRecordingCall) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                                        contentDescription = "Record Call",
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = if (isRecordingCall) "Stop Rec" else "Record",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }

                            if (onGenerateAiNotes != null) {
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = Color(0xFFA855F7).copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(22.dp))
                                        .clickable { showAiNotesDialog = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.AutoAwesome,
                                            contentDescription = "AI Notes & Tasks",
                                            tint = Color.White,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Text(
                                            text = "AI Notes",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = if (isDataSaver) Color(0xFFF59E0B) else Color.Black.copy(alpha = 0.52f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable {
                                        val next = if (isDataSaver) NetworkOverrideMode.AUTO else NetworkOverrideMode.DATA_SAVER
                                        networkMonitor.setOverrideMode(next)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DataSaverOn,
                                        contentDescription = "Data Saver",
                                        tint = if (isDataSaver) Color(0xFF0F172A) else Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = if (isDataSaver) "Saver On" else "Data Saver",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDataSaver) Color(0xFF0F172A) else Color.White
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
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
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
                                            Text(text = emoji, fontSize = 20.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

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
                            color = Color.Black.copy(alpha = 0.62f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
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
                                CallControlPill(
                                    icon = when (audioRoute) {
                                        CallAudioRoute.SPEAKER -> Icons.Default.VolumeUp
                                        CallAudioRoute.BLUETOOTH -> Icons.Default.BluetoothAudio
                                        CallAudioRoute.EARPIECE -> Icons.Default.PhoneInTalk
                                    },
                                    label = audioRoute.label,
                                    active = audioRoute != CallAudioRoute.EARPIECE,
                                    onClick = { audioRoute = audioRouter.nextRoute(audioRoute) }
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

                                if (callSession.status == "active" && isVideoCall) {
                                    CallControlPill(
                                        icon = if (isScreenSharing) Icons.Default.StopScreenShare else Icons.Default.ScreenShare,
                                        label = if (isScreenSharing) "Stop" else "Screen",
                                        active = isScreenSharing,
                                        onClick = {
                                            if (isScreenSharing) {
                                                webrtcManager.stopScreenShare(resumeCamera = hasCameraPerm && videoEnabled)
                                                ScreenShareService.stop(context)
                                            } else {
                                                val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                                                if (mgr != null) {
                                                    screenShareLauncher.launch(mgr.createScreenCaptureIntent())
                                                }
                                            }
                                        }
                                    )
                                }

                                FloatingActionButton(
                                    onClick = { scope.launch { onEndCall(elapsedSec) } },
                                    containerColor = Color(0xFFEF4444),
                                    contentColor = Color.White,
                                    shape = CircleShape,
                                    modifier = Modifier.size(56.dp).testTag("end_call_button")
                                ) {
                                    Icon(Icons.Default.CallEnd, contentDescription = "End Call", modifier = Modifier.size(26.dp))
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

            if (showAiNotesDialog && onGenerateAiNotes != null) {
                CallAiNotesDialog(
                    sessionTitle = "Call with ${peerName.ifBlank { "Contact" }}",
                    durationSec = elapsedSec,
                    savedRecordingName = savedRecordingName,
                    initialContextNotes = "",
                    initialAiResult = null,
                    onGenerateAiNotes = { notes ->
                        onGenerateAiNotes(
                            "Call with ${peerName.ifBlank { "Contact" }}",
                            elapsedSec,
                            listOf("You", peerName.ifBlank { "Contact" }),
                            notes
                        )
                    },
                    onSendTasksToChat = if (onSendNotesTasksToChat != null && callSession.chatId.isNotBlank()) {
                        { title, items, fullText ->
                            onSendNotesTasksToChat(callSession.chatId, title, items, fullText)
                        }
                    } else null,
                    onDismiss = { showAiNotesDialog = false }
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
            modifier = Modifier.size(48.dp)
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(21.dp))
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.9f), fontSize = 10.sp)
    }
}
