package com.example.util

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import android.util.Log
import java.io.File

class VoiceNoteManager(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startTimeMs: Long = 0L

    private var player: MediaPlayer? = null
    private var playingMessageId: String? = null
    private var activePlaybackFile: File? = null
    var playbackSpeed: Float = 1.0f
        private set

    fun startRecording(): Boolean {
        return try {
            stopRecording()
            val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            outputFile = file
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(32000)
            mr.setAudioSamplingRate(16000)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            startTimeMs = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            Log.e("VoiceNote", "Failed to start recording", e)
            false
        }
    }

    fun getMaxAmplitudeFraction(): Float {
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            (amp.toFloat() / 24000f).coerceIn(0.10f, 1.0f)
        } catch (_: Exception) {
            0.12f
        }
    }

    /** Returns Pair(base64Audio, durationSeconds) or null if failed/too short. */
    fun stopRecording(): Pair<String, Int>? {
        val mr = recorder ?: return null
        val file = outputFile
        recorder = null
        outputFile = null
        return try {
            mr.stop()
            mr.release()
            val durationSec = ((System.currentTimeMillis() - startTimeMs) / 1000L).toInt().coerceAtLeast(1)
            if (file != null && file.exists() && file.length() > 0) {
                val bytes = file.readBytes()
                file.delete()
                if (bytes.size <= 700_000) {
                    Pair(Base64.encodeToString(bytes, Base64.NO_WRAP), durationSec)
                } else {
                    null
                }
            } else null
        } catch (e: Exception) {
            Log.e("VoiceNote", "Failed to stop recording", e)
            try { mr.release() } catch (_: Exception) {}
            file?.delete()
            null
        }
    }

    fun cancelRecording() {
        try {
            recorder?.stop()
        } catch (_: Exception) {}
        try {
            recorder?.release()
        } catch (_: Exception) {}
        recorder = null
        outputFile?.delete()
        outputFile = null
    }

    fun cycleSpeed(): Float {
        val next = when {
            playbackSpeed < 1.25f -> 1.5f
            playbackSpeed < 1.75f -> 2.0f
            else -> 1.0f
        }
        playbackSpeed = next
        player?.let { mp ->
            try {
                if (mp.isPlaying) {
                    mp.playbackParams = mp.playbackParams.setSpeed(next)
                }
            } catch (_: Exception) {}
        }
        return next
    }

    fun getProgressFraction(): Float {
        val mp = player ?: return 0f
        return try {
            val dur = mp.duration
            if (dur > 0) (mp.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
        } catch (_: Exception) {
            0f
        }
    }

    fun getCurrentPositionSec(): Int {
        val mp = player ?: return 0
        return try {
            (mp.currentPosition / 1000).coerceAtLeast(0)
        } catch (_: Exception) {
            0
        }
    }

    fun seekToFraction(fraction: Float) {
        val mp = player ?: return
        try {
            val dur = mp.duration
            if (dur > 0) {
                mp.seekTo((dur * fraction.coerceIn(0f, 1f)).toInt())
            }
        } catch (_: Exception) {}
    }

    fun togglePlay(
        messageId: String,
        base64Audio: String,
        onStateChanged: (playingId: String?) -> Unit
    ) {
        if (playingMessageId == messageId && player != null) {
            stopPlayback()
            onStateChanged(null)
            return
        }
        stopPlayback()
        try {
            val bytes = Base64.decode(base64Audio, Base64.DEFAULT)
            val tempFile = File(context.cacheDir, "play_${messageId}.m4a")
            tempFile.writeBytes(bytes)
            activePlaybackFile = tempFile
            val mp = MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                prepare()
                try {
                    if (playbackSpeed != 1.0f) {
                        playbackParams = playbackParams.setSpeed(playbackSpeed)
                    }
                } catch (_: Exception) {}
                setOnCompletionListener {
                    stopPlayback()
                    onStateChanged(null)
                }
                start()
            }
            player = mp
            playingMessageId = messageId
            onStateChanged(messageId)
        } catch (e: Exception) {
            Log.e("VoiceNote", "Playback failed", e)
            stopPlayback()
            onStateChanged(null)
        }
    }

    fun stopPlayback() {
        try {
            player?.stop()
        } catch (_: Exception) {}
        try {
            player?.release()
        } catch (_: Exception) {}
        player = null
        playingMessageId = null
        try {
            activePlaybackFile?.delete()
        } catch (_: Exception) {}
        activePlaybackFile = null
    }
}

fun formatDurationSec(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val m = safe / 60
    val s = safe % 60
    return "$m:${s.toString().padStart(2, '0')}"
}
