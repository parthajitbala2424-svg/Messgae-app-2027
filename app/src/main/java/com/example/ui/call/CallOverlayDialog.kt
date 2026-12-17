package com.example.ui.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.CallSession
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalChatWaveColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CallOverlayDialog(
    callSession: CallSession,
    currentUserId: String,
    onAccept: suspend () -> Unit,
    onDecline: suspend () -> Unit,
    onEndCall: suspend (durationSec: Long) -> Unit,
    onToggleMediaState: suspend (isCaller: Boolean, micMuted: Boolean, videoOn: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val chatColors = LocalChatWaveColors.current

    val isCaller = callSession.callerId == currentUserId
    val peerName = if (isCaller) callSession.calleeName else callSession.callerName
    val peerPhoto = if (isCaller) callSession.calleePhoto else callSession.callerPhoto
    val isVideoCall = callSession.callType == "video"

    var micMuted by remember { mutableStateOf(false) }
    var videoEnabled by remember(callSession.id) { mutableStateOf(isVideoCall) }
    var speakerOn by remember(callSession.id) { mutableStateOf(isVideoCall) }
    var useFrontCamera by remember { mutableStateOf(true) }
    var elapsedSec by remember { mutableStateOf(0L) }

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

    // Audio routing for call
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

    // Live call timer once active
    LaunchedEffect(callSession.status) {
        if (callSession.status == "active") {
            while (true) {
                delay(1000)
                elapsedSec++
            }
        } else if (callSession.status == "ended" || callSession.status == "declined" || callSession.status == "missed") {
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
            "${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
        }
        "declined" -> "Call Declined"
        "missed" -> "No Answer"
        else -> "Call Ended"
    }

    val showLiveCamera = isVideoCall && videoEnabled && hasCameraPerm &&
        (callSession.status == "active" || isCaller)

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
                            Color(0xFF07141E),
                            chatColors.heroGradientStart.copy(alpha = 0.55f),
                            Color(0xFF040A10)
                        )
                    )
                )
        ) {
            if (showLiveCamera) {
                CameraXLivePreview(
                    useFrontCamera = useFrontCamera,
                    lifecycleOwner = lifecycleOwner,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.52f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.68f)
                                )
                            )
                        )
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Call Header Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.14f)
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
                                text = if (isVideoCall) "HD Video • Encrypted" else "HD Audio • Encrypted",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                    }

                    if (isVideoCall && hasCameraPerm && callSession.status != "ended") {
                        IconButton(
                            onClick = { useFrontCamera = !useFrontCamera },
                            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White.copy(alpha = 0.16f))
                        ) {
                            Icon(Icons.Default.Cameraswitch, contentDescription = "Switch Camera", tint = Color.White)
                        }
                    }
                }

                // Center Caller Profile Stage
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!showLiveCamera || callSession.status == "ringing") {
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
                    } else if (callSession.status == "active") {
                        // Connected Video Call Remote Participant PiP Card
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color.Black.copy(alpha = 0.45f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatar(
                                    name = peerName.ifBlank { "ChatWave User" },
                                    photoUrl = peerPhoto,
                                    size = 44.dp,
                                    isOnline = true
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = peerName.ifBlank { "ChatWave User" },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    val peerMuted = if (isCaller) callSession.calleeMicMuted else callSession.callerMicMuted
                                    Text(
                                        text = if (peerMuted) "Muted • Live Feed" else "Connected • Live",
                                        color = Color(0xFF34D399),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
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
                        color = Color.Black.copy(alpha = 0.35f)
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (callSession.status == "active") Color(0xFF34D399) else Color.White.copy(alpha = 0.9f),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }

                    if (!hasCameraPerm && isVideoCall) {
                        TextButton(
                            onClick = { permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }
                        ) {
                            Icon(Icons.Default.Videocam, contentDescription = null, tint = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Enable Camera Permission", color = Color.White)
                        }
                    }
                }

                // Bottom Call Controls Dock
                if (!isCaller && callSession.status == "ringing") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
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
                                onClick = { scope.launch { onAccept() } },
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
                        shape = RoundedCornerShape(30.dp),
                        color = Color.Black.copy(alpha = 0.56f),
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

@Composable
private fun CameraXLivePreview(
    useFrontCamera: Boolean,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    LaunchedEffect(useFrontCamera) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val preferred = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                val selector = if (cameraProvider.hasCamera(preferred)) preferred else CameraSelector.DEFAULT_BACK_CAMERA
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
            } catch (_: Exception) {
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            } catch (_: Exception) {}
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}
