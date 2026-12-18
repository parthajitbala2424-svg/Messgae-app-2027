package com.example.call

import android.content.ContentValues
import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dual-mode In-App Call & Meeting Audio Recorder:
 * - In WebRTC calls: directly taps local & remote PCM audio streams via JavaAudioDeviceModule
 *   callbacks (zero mic hardware contention) and writes a clean 16-bit WAV file.
 * - In Meetings without WebRTC audio track: uses MediaRecorder in VOICE_COMMUNICATION mode
 *   and safely exports recordings to Downloads/ChatWave/Recordings.
 */
class CallMeetingRecorder(private val context: Context) {
    companion object {
        private const val TAG = "CallMeetingRecorder"
    }

    private val recording = AtomicBoolean(false)
    private var activeFile: File? = null
    private var wavOut: FileOutputStream? = null
    private var totalAudioBytes: Long = 0L
    private var sampleRateHz: Int = 16000
    private var channelCount: Int = 1
    private var startTimeMs: Long = 0L
    private var isWavMode: Boolean = false

    private var fallbackRecorder: MediaRecorder? = null
    private val writeLock = Any()

    fun isRecording(): Boolean = recording.get()

    fun startPcmCapture(sampleRate: Int = 16000, channels: Int = 1): Boolean {
        if (!recording.compareAndSet(false, true)) return true
        return try {
            val file = File(context.cacheDir, "call_rec_${System.currentTimeMillis()}.wav")
            val fos = FileOutputStream(file)
            // Write 44-byte placeholder WAV header
            fos.write(ByteArray(44))
            synchronized(writeLock) {
                activeFile = file
                wavOut = fos
                totalAudioBytes = 0L
                sampleRateHz = sampleRate.coerceAtLeast(8000)
                channelCount = channels.coerceIn(1, 2)
                startTimeMs = System.currentTimeMillis()
                isWavMode = true
            }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "startPcmCapture failed: ${t.message}")
            recording.set(false)
            false
        }
    }

    fun onPcmAudioSamples(sampleRate: Int, channels: Int, data: ByteArray) {
        if (!recording.get() || !isWavMode || data.isEmpty()) return
        synchronized(writeLock) {
            val out = wavOut ?: return
            try {
                if (totalAudioBytes == 0L) {
                    sampleRateHz = sampleRate.coerceAtLeast(8000)
                    channelCount = channels.coerceIn(1, 2)
                }
                out.write(data)
                totalAudioBytes += data.size
            } catch (_: Throwable) {}
        }
    }

    fun startMicFallbackCapture(): Boolean {
        if (!recording.compareAndSet(false, true)) return true
        var mr: MediaRecorder? = null
        var file: File? = null
        return try {
            file = File(context.cacheDir, "meeting_rec_${System.currentTimeMillis()}.m4a")
            mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            try {
                mr.setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            } catch (_: Throwable) {
                mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            }
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(64000)
            mr.setAudioSamplingRate(22050)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()

            synchronized(writeLock) {
                fallbackRecorder = mr
                activeFile = file
                isWavMode = false
                startTimeMs = System.currentTimeMillis()
            }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "startMicFallbackCapture failed: ${t.message}")
            try { mr?.reset() } catch (_: Throwable) {}
            try { mr?.release() } catch (_: Throwable) {}
            try { file?.delete() } catch (_: Throwable) {}
            recording.set(false)
            false
        }
    }

    data class SavedRecording(
        val displayName: String,
        val durationSec: Long,
        val savedToDownloads: Boolean,
        val localTempFile: File?
    )

    fun stopAndSave(labelPrefix: String): SavedRecording? {
        if (!recording.compareAndSet(true, false)) return null
        val durationSec = ((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(1L)

        var file: File? = null
        var ext = "wav"
        var mime = "audio/wav"

        synchronized(writeLock) {
            if (isWavMode) {
                try {
                    wavOut?.flush()
                    wavOut?.close()
                } catch (_: Throwable) {}
                wavOut = null
                file = activeFile
                activeFile = null
                if (file != null && file!!.exists()) {
                    writeWavHeader(file!!, totalAudioBytes, sampleRateHz, channelCount)
                }
            } else {
                ext = "m4a"
                mime = "audio/mp4"
                val mr = fallbackRecorder
                fallbackRecorder = null
                file = activeFile
                activeFile = null
                try { mr?.stop() } catch (_: Throwable) {}
                try { mr?.reset() } catch (_: Throwable) {}
                try { mr?.release() } catch (_: Throwable) {}
            }
        }

        val readyFile = file?.takeIf { it.exists() && it.length() > 44L } ?: run {
            try { file?.delete() } catch (_: Throwable) {}
            return null
        }

        val cleanPrefix = labelPrefix.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "ChatWave" }
        val displayName = "${cleanPrefix}_${System.currentTimeMillis()}.$ext"
        val saved = saveFileToDownloads(readyFile, displayName, mime)
        return SavedRecording(
            displayName = displayName,
            durationSec = durationSec,
            savedToDownloads = saved,
            localTempFile = readyFile
        )
    }

    private fun saveFileToDownloads(src: File, displayName: String, mimeType: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ChatWave/Recordings")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
                resolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { it.copyTo(out) }
                }
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "ChatWave/Recordings")
                if (!dir.exists()) dir.mkdirs()
                val dst = File(dir, displayName)
                src.copyTo(dst, overwrite = true)
                true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed saving recording to Downloads: ${t.message}")
            false
        }
    }

    private fun writeWavHeader(file: File, totalAudioLen: Long, sampleRate: Int, channels: Int) {
        try {
            val totalDataLen = totalAudioLen + 36
            val byteRate = sampleRate.toLong() * channels * 2L
            val header = ByteArray(44)

            header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte()
            header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
            header[4] = (totalDataLen and 0xff).toByte()
            header[5] = ((totalDataLen shr 8) and 0xff).toByte()
            header[6] = ((totalDataLen shr 16) and 0xff).toByte()
            header[7] = ((totalDataLen shr 24) and 0xff).toByte()
            header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte()
            header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
            header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte()
            header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
            header[16] = 16; header[17] = 0; header[18] = 0; header[19] = 0
            header[20] = 1; header[21] = 0
            header[22] = channels.toByte(); header[23] = 0
            header[24] = (sampleRate and 0xff).toByte()
            header[25] = ((sampleRate shr 8) and 0xff).toByte()
            header[26] = ((sampleRate shr 16) and 0xff).toByte()
            header[27] = ((sampleRate shr 24) and 0xff).toByte()
            header[28] = (byteRate and 0xff).toByte()
            header[29] = ((byteRate shr 8) and 0xff).toByte()
            header[30] = ((byteRate shr 16) and 0xff).toByte()
            header[31] = ((byteRate shr 24) and 0xff).toByte()
            header[32] = (channels * 2).toByte(); header[33] = 0
            header[34] = 16; header[35] = 0
            header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte()
            header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
            header[40] = (totalAudioLen and 0xff).toByte()
            header[41] = ((totalAudioLen shr 8) and 0xff).toByte()
            header[42] = ((totalAudioLen shr 16) and 0xff).toByte()
            header[43] = ((totalAudioLen shr 24) and 0xff).toByte()

            RandomAccessFile(file, "rw").use { raf ->
                raf.seek(0)
                raf.write(header)
            }
        } catch (_: Throwable) {}
    }

    fun release() {
        recording.set(false)
        synchronized(writeLock) {
            try { wavOut?.close() } catch (_: Throwable) {}
            wavOut = null
            try { fallbackRecorder?.stop() } catch (_: Throwable) {}
            try { fallbackRecorder?.release() } catch (_: Throwable) {}
            fallbackRecorder = null
            try { activeFile?.delete() } catch (_: Throwable) {}
            activeFile = null
        }
    }
}
