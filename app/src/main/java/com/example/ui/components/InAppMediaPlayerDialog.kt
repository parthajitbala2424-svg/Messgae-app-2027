package com.example.ui.components

import android.net.Uri
import android.util.Base64
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Full-screen Material 3 Media3 ExoPlayer dialog supporting streaming HTTP/Cloud Storage URLs
 * as well as Base64 inline video/audio clips with playback speed (1x / 1.5x / 2x), mute, and looping.
 */
@OptIn(UnstableApi::class)
@Composable
fun InAppMediaPlayerDialog(
    title: String,
    mediaUrl: String,
    base64Fallback: String,
    mimeHint: String = "video/mp4",
    initialMuted: Boolean = false,
    initialLoop: Boolean = false,
    onSaveClick: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var isMuted by remember(initialMuted) { mutableStateOf(initialMuted) }
    var isLooping by remember(initialLoop) { mutableStateOf(initialLoop) }
    var isBuffering by remember { mutableStateOf(true) }
    var resolvedUri by remember(mediaUrl, base64Fallback) { mutableStateOf<Uri?>(null) }

    LaunchedEffect(mediaUrl, base64Fallback) {
        resolvedUri = withContext(Dispatchers.IO) {
            if (mediaUrl.isNotBlank()) {
                Uri.parse(mediaUrl)
            } else if (base64Fallback.isNotBlank()) {
                runCatching {
                    val raw = base64Fallback.substringAfter("base64,", base64Fallback)
                    val bytes = Base64.decode(raw, Base64.DEFAULT)
                    val ext = if (mimeHint.contains("audio")) "m4a" else "mp4"
                    val tempFile = File(context.cacheDir, "exo_stream_${title.hashCode()}.$ext")
                    tempFile.writeBytes(bytes)
                    Uri.fromFile(tempFile)
                }.getOrNull()
            } else {
                null
            }
        }
    }

    val exoPlayer = remember(resolvedUri) {
        val uri = resolvedUri ?: return@remember null
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            volume = if (isMuted) 0f else 1f
            setPlaybackSpeed(playbackSpeed)
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering = playbackState == Player.STATE_BUFFERING
                }
            })
            prepare()
            playWhenReady = true
        }
    }

    LaunchedEffect(exoPlayer, playbackSpeed) {
        exoPlayer?.setPlaybackSpeed(playbackSpeed)
    }
    LaunchedEffect(exoPlayer, isMuted) {
        exoPlayer?.volume = if (isMuted) 0f else 1f
    }
    LaunchedEffect(exoPlayer, isLooping) {
        exoPlayer?.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer?.release()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFF050811),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("exo_close_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close Player", tint = Color.White)
                    }
                    Text(
                        text = title.ifBlank { "Media Player" },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (onSaveClick != null) {
                        IconButton(onClick = onSaveClick) {
                            Icon(Icons.Default.Download, contentDescription = "Save Media", tint = Color.White)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (exoPlayer != null) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = exoPlayer
                                    useController = true
                                    layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                }
                            },
                            update = { view ->
                                view.player = exoPlayer
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (isBuffering) {
                        CircularProgressIndicator(color = Color.White)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(1.0f, 1.5f, 2.0f).forEach { spd ->
                        FilterChip(
                            selected = playbackSpeed == spd,
                            onClick = { playbackSpeed = spd },
                            label = {
                                Text(
                                    text = if (spd == 1.0f) "1x" else "${spd}x",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            shape = RoundedCornerShape(14.dp)
                        )
                    }
                    IconButton(onClick = { isMuted = !isMuted }) {
                        Icon(
                            imageVector = if (isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = if (isMuted) "Unmute" else "Mute",
                            tint = if (isMuted) Color(0xFFF59E0B) else Color.White
                        )
                    }
                    IconButton(onClick = { isLooping = !isLooping }) {
                        Icon(
                            imageVector = Icons.Default.Repeat,
                            contentDescription = if (isLooping) "Disable Loop" else "Loop Clip",
                            tint = if (isLooping) Color(0xFF10B981) else Color.White.copy(alpha = 0.65f)
                        )
                    }
                }
            }
        }
    }
}
