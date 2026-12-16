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

    /** Returns Pair(base64Audio, durationSeconds) or null if failed/too short. */
    fun stopRecording(): Pair<String, Int>? {
        val mr = recorder ?: return null
        val file = outputFile
        recorder = null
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
            val mp = MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                prepare()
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
    }
}
