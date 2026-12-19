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
    private var accumulatedDurationMs: Long = 0L
    private var isPaused: Boolean = false

    private var player: MediaPlayer? = null
    private var playingMessageId: String? = null
    private var activePlaybackFile: File? = null
    var playbackSpeed: Float = 1.0f
        private set

    fun startRecording(noiseSuppression: Boolean = true): Boolean {
        var createdMr: MediaRecorder? = null
        var createdFile: File? = null
        return try {
            cancelRecording()
            val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            createdFile = file
            outputFile = file
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            createdMr = mr
            val source = if (noiseSuppression) {
                MediaRecorder.AudioSource.VOICE_COMMUNICATION
            } else {
                MediaRecorder.AudioSource.MIC
            }
            try {
                mr.setAudioSource(source)
            } catch (_: Throwable) {
                mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            }
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(32000)
            mr.setAudioSamplingRate(16000)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            accumulatedDurationMs = 0L
            isPaused = false
            startTimeMs = System.currentTimeMillis()
            true
        } catch (t: Throwable) {
            Log.e("VoiceNote", "Failed to start recording", t)
            try { createdMr?.reset() } catch (_: Throwable) {}
            try { createdMr?.release() } catch (_: Throwable) {}
            try { createdFile?.delete() } catch (_: Throwable) {}
            recorder = null
            outputFile = null
            accumulatedDurationMs = 0L
            isPaused = false
            false
        }
    }

    fun pauseRecording(): Boolean {
        val mr = recorder ?: return false
        if (isPaused) return true
        return try {
            mr.pause()
            accumulatedDurationMs += (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
            isPaused = true
            true
        } catch (t: Throwable) {
            Log.w("VoiceNote", "pauseRecording failed: ${t.message}")
            false
        }
    }

    fun resumeRecording(): Boolean {
        val mr = recorder ?: return false
        if (!isPaused) return true
        return try {
            mr.resume()
            startTimeMs = System.currentTimeMillis()
            isPaused = false
            true
        } catch (t: Throwable) {
            Log.w("VoiceNote", "resumeRecording failed: ${t.message}")
            false
        }
    }

    fun isRecordingPaused(): Boolean = isPaused

    fun getRecordingElapsedSec(): Int {
        if (recorder == null) return 0
        val currentSlice = if (isPaused) 0L else (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        return ((accumulatedDurationMs + currentSlice) / 1000L).toInt().coerceAtLeast(0)
    }

    fun getMaxAmplitudeFraction(): Float {
        if (isPaused) return 0.10f
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            (amp.toFloat() / 24000f).coerceIn(0.10f, 1.0f)
        } catch (_: Throwable) {
            0.12f
        }
    }

    /** Returns Pair(base64Audio, durationSeconds) or null if failed/too short. */
    fun stopRecording(): Pair<String, Int>? {
        val mr = recorder ?: return null
        val file = outputFile
        val activeSlice = if (isPaused) 0L else (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        val totalMs = accumulatedDurationMs + activeSlice
        recorder = null
        outputFile = null
        accumulatedDurationMs = 0L
        isPaused = false
        return try {
            mr.stop()
            mr.release()
            val durationSec = (totalMs / 1000L).toInt().coerceAtLeast(1)
            if (file != null && file.exists() && file.length() > 0) {
                val bytes = file.readBytes()
                file.delete()
                if (bytes.size <= 700_000) {
                    Pair(Base64.encodeToString(bytes, Base64.NO_WRAP), durationSec)
                } else {
                    null
                }
            } else {
                file?.delete()
                null
            }
        } catch (t: Throwable) {
            Log.e("VoiceNote", "Failed to stop recording", t)
            try { mr.reset() } catch (_: Throwable) {}
            try { mr.release() } catch (_: Throwable) {}
            try { file?.delete() } catch (_: Throwable) {}
            null
        }
    }

    fun cancelRecording() {
        try {
            recorder?.stop()
        } catch (_: Throwable) {}
        try {
            recorder?.reset()
        } catch (_: Throwable) {}
        try {
            recorder?.release()
        } catch (_: Throwable) {}
        recorder = null
        accumulatedDurationMs = 0L
        isPaused = false
        try {
            outputFile?.delete()
        } catch (_: Throwable) {}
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
            } catch (_: Throwable) {}
        }
        return next
    }

    fun getProgressFraction(): Float {
        val mp = player ?: return 0f
        return try {
            val dur = mp.duration
            if (dur > 0) (mp.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
        } catch (_: Throwable) {
            0f
        }
    }

    fun getCurrentPositionSec(): Int {
        val mp = player ?: return 0
        return try {
            (mp.currentPosition / 1000).coerceAtLeast(0)
        } catch (_: Throwable) {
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
        } catch (_: Throwable) {}
    }

    fun togglePlay(
        messageId: String,
        base64Audio: String,
        onCompleted: (() -> Unit)? = null,
        onStateChanged: (playingId: String?) -> Unit
    ) {
        if (playingMessageId == messageId && player != null) {
            stopPlayback()
            onStateChanged(null)
            return
        }
        stopPlayback()
        if (base64Audio.isBlank()) {
            onStateChanged(null)
            return
        }
        try {
            val bytes = Base64.decode(base64Audio, Base64.DEFAULT)
            if (bytes.isEmpty()) {
                onStateChanged(null)
                return
            }
            val safeId = messageId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val tempFile = File(context.cacheDir, "play_${safeId}.m4a")
            tempFile.writeBytes(bytes)
            activePlaybackFile = tempFile
            val mp = MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                setOnErrorListener { _, _, _ ->
                    stopPlayback()
                    onStateChanged(null)
                    true
                }
                prepare()
                try {
                    if (playbackSpeed != 1.0f) {
                        playbackParams = playbackParams.setSpeed(playbackSpeed)
                    }
                } catch (_: Throwable) {}
                setOnCompletionListener {
                    stopPlayback()
                    onStateChanged(null)
                    onCompleted?.invoke()
                }
                start()
            }
            player = mp
            playingMessageId = messageId
            onStateChanged(messageId)
        } catch (t: Throwable) {
            Log.e("VoiceNote", "Playback failed", t)
            stopPlayback()
            onStateChanged(null)
        }
    }

    fun stopPlayback() {
        try {
            player?.stop()
        } catch (_: Throwable) {}
        try {
            player?.reset()
        } catch (_: Throwable) {}
        try {
            player?.release()
        } catch (_: Throwable) {}
        player = null
        playingMessageId = null
        try {
            activePlaybackFile?.delete()
        } catch (_: Throwable) {}
        activePlaybackFile = null
    }
}

fun formatDurationSec(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val m = safe / 60
    val s = safe % 60
    return "$m:${s.toString().padStart(2, '0')}"
}

/**
 * Hardware-backed voice DSP chain attaching NoiseSuppressor, AcousticEchoCanceler,
 * and AutomaticGainControl safely to any active audio recording session ID.
 */
object AudioDspEnhancer {
    data class DspHandle(
        val noiseSuppressor: android.media.audiofx.NoiseSuppressor?,
        val echoCanceler: android.media.audiofx.AcousticEchoCanceler?,
        val gainControl: android.media.audiofx.AutomaticGainControl?
    ) {
        fun release() {
            try { noiseSuppressor?.release() } catch (_: Throwable) {}
            try { echoCanceler?.release() } catch (_: Throwable) {}
            try { gainControl?.release() } catch (_: Throwable) {}
        }
    }

    fun attach(audioSessionId: Int, enableNoiseFilter: Boolean = true): DspHandle {
        val ns = if (enableNoiseFilter && android.media.audiofx.NoiseSuppressor.isAvailable()) {
            try {
                android.media.audiofx.NoiseSuppressor.create(audioSessionId)?.apply { enabled = true }
            } catch (_: Throwable) { null }
        } else null

        val aec = if (android.media.audiofx.AcousticEchoCanceler.isAvailable()) {
            try {
                android.media.audiofx.AcousticEchoCanceler.create(audioSessionId)?.apply { enabled = true }
            } catch (_: Throwable) { null }
        } else null

        val agc = if (android.media.audiofx.AutomaticGainControl.isAvailable()) {
            try {
                android.media.audiofx.AutomaticGainControl.create(audioSessionId)?.apply { enabled = true }
            } catch (_: Throwable) { null }
        } else null

        return DspHandle(ns, aec, agc)
    }
}
