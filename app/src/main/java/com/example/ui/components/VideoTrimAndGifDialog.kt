package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.GifBox
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

@Composable
fun VideoTrimAndGifDialog(
    videoUri: Uri,
    onDismiss: () -> Unit,
    onSendTrimmed: (trimmedUri: Uri, isMutedOrGif: Boolean, durationSec: Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var durationMs by remember(videoUri) { mutableLongStateOf(0L) }
    var thumbnails by remember(videoUri) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var range by remember(videoUri) { mutableStateOf(0f..1f) }
    var muteAudio by remember { mutableStateOf(false) }
    var loopAsGif by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(videoUri) {
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, videoUri)
                val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 5_000L
                durationMs = dur.coerceAtLeast(1_000L)
                val frames = (0 until 5).mapNotNull { idx ->
                    val timeUs = (dur * 1000L * idx) / 5L
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let {
                        Bitmap.createScaledBitmap(it, 120, 120, true)
                    }
                }
                thumbnails = frames
            } catch (e: Exception) {
                Log.w("VideoTrim", "Failed extracting frames: ${e.message}")
                durationMs = 5_000L
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        }
    }

    val startMs = (range.start * durationMs).toLong()
    val endMs = (range.endInclusive * durationMs).toLong().coerceAtLeast(startMs + 500L)
    val selectedSec = ((endMs - startMs) / 1000L).toInt().coerceAtLeast(1)

    AlertDialog(
        onDismissRequest = { if (!isProcessing) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.ContentCut, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Trim, Mute & GIF Clip", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (thumbnails.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        thumbnails.forEach { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                }
                Text(
                    text = "Selected: ${startMs / 1000}s → ${endMs / 1000}s (${selectedSec}s clip)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                RangeSlider(
                    value = range,
                    onValueChange = { r ->
                        if (r.endInclusive - r.start >= 0.08f) range = r
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = muteAudio || loopAsGif,
                        onClick = { muteAudio = !muteAudio },
                        leadingIcon = {
                            Icon(
                                if (muteAudio || loopAsGif) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Mute Audio") }
                    )
                    FilterChip(
                        selected = loopAsGif,
                        onClick = {
                            loopAsGif = !loopAsGif
                            if (loopAsGif) muteAudio = true
                        },
                        leadingIcon = {
                            Icon(Icons.Default.GifBox, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Loop GIF") }
                    )
                }
                if (errorMsg != null) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (isProcessing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Processing clip...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isProcessing,
                onClick = {
                    scope.launch {
                        isProcessing = true
                        errorMsg = null
                        val outUri = withContext(Dispatchers.IO) {
                            trimMp4Locally(
                                context = context,
                                srcUri = videoUri,
                                startMs = startMs,
                                endMs = endMs,
                                muteAudio = muteAudio || loopAsGif
                            )
                        }
                        isProcessing = false
                        if (outUri != null) {
                            onSendTrimmed(outUri, muteAudio || loopAsGif, selectedSec)
                        } else {
                            // Fallback to original uri with loop/mute metadata if codec refuses remux
                            onSendTrimmed(videoUri, muteAudio || loopAsGif, selectedSec)
                        }
                    }
                }
            ) {
                Text(if (loopAsGif) "Send GIF Clip" else "Send Clip")
            }
        },
        dismissButton = {
            TextButton(enabled = !isProcessing, onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Lossless keyframe-aligned MP4 trim & optional audio-track stripping using native MediaExtractor + MediaMuxer.
 */
fun trimMp4Locally(
    context: Context,
    srcUri: Uri,
    startMs: Long,
    endMs: Long,
    muteAudio: Boolean
): Uri? {
    var extractor: MediaExtractor? = null
    var muxer: MediaMuxer? = null
    return try {
        val outFile = File(context.cacheDir, "trim_${System.currentTimeMillis()}.mp4")
        extractor = MediaExtractor().apply { setDataSource(context, srcUri, null) }
        muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        val indexMap = HashMap<Int, Int>()
        var maxBufferSize = 256 * 1024
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            val isVideo = mime.startsWith("video/")
            val isAudio = mime.startsWith("audio/") && !muteAudio
            if (!isVideo && !isAudio) continue
            extractor.selectTrack(i)
            indexMap[i] = muxer.addTrack(format)
            if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                val sz = format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
                if (sz > maxBufferSize) maxBufferSize = sz
            }
        }
        if (indexMap.isEmpty()) return null

        val buffer = ByteBuffer.allocate(maxBufferSize)
        val bufferInfo = MediaCodec.BufferInfo()
        val startUs = startMs * 1000L
        val endUs = endMs * 1000L

        muxer.start()
        if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        while (true) {
            bufferInfo.offset = 0
            bufferInfo.size = extractor.readSampleData(buffer, 0)
            if (bufferInfo.size < 0) break
            val sampleTimeUs = extractor.sampleTime
            if (sampleTimeUs > endUs) break
            val dstTrack = indexMap[extractor.sampleTrackIndex]
            if (dstTrack != null) {
                bufferInfo.presentationTimeUs = (sampleTimeUs - startUs).coerceAtLeast(0L)
                bufferInfo.flags = extractor.sampleFlags
                muxer.writeSampleData(dstTrack, buffer, bufferInfo)
            }
            extractor.advance()
        }
        muxer.stop()
        if (outFile.exists() && outFile.length() > 1024) Uri.fromFile(outFile) else null
    } catch (e: Exception) {
        Log.w("VideoTrim", "trimMp4Locally failed: ${e.message}")
        null
    } finally {
        try { extractor?.release() } catch (_: Exception) {}
        try { muxer?.release() } catch (_: Exception) {}
    }
}
