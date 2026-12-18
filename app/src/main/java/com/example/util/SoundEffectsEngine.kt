package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.data.RingtonePreset
import com.example.data.SoundThemePreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object SoundEffectsEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var ringtoneJob: Job? = null

    private const val SAMPLE_RATE = 22050

    fun playMessageSent(enabled: Boolean) {
        if (!enabled) return
        scope.launch {
            playNotes(
                notes = listOf(
                    ToneNote(freqHz = 740.0, durationMs = 55, gain = 0.22),
                    ToneNote(freqHz = 1046.5, durationMs = 75, gain = 0.20)
                ),
                isRingtone = false
            )
        }
    }

    fun playNotificationChime(context: Context, preset: SoundThemePreset, vibrate: Boolean) {
        if (vibrate && preset != SoundThemePreset.SILENT) {
            vibratePattern(context, longArrayOf(0, 45, 55, 65))
        } else if (vibrate && preset == SoundThemePreset.SILENT) {
            vibratePattern(context, longArrayOf(0, 80))
        }
        if (preset == SoundThemePreset.SILENT) return

        scope.launch {
            val sequence = when (preset) {
                SoundThemePreset.CRYSTAL_DROP -> listOf(
                    ToneNote(880.0, 90, 0.28),
                    ToneNote(1318.5, 160, 0.26)
                )
                SoundThemePreset.COSMIC_PULSE -> listOf(
                    ToneNote(523.25, 80, 0.26),
                    ToneNote(659.25, 85, 0.26),
                    ToneNote(987.77, 170, 0.24)
                )
                SoundThemePreset.SOFT_KALIMBA -> listOf(
                    ToneNote(587.33, 110, 0.30),
                    ToneNote(783.99, 150, 0.26)
                )
                SoundThemePreset.GLASS_BELL -> listOf(
                    ToneNote(1174.66, 95, 0.24),
                    ToneNote(1567.98, 190, 0.22)
                )
                SoundThemePreset.CYBER_PING -> listOf(
                    ToneNote(698.46, 70, 0.26),
                    ToneNote(1046.50, 120, 0.28),
                    ToneNote(1396.91, 140, 0.20)
                )
                SoundThemePreset.SILENT -> emptyList()
            }
            if (sequence.isNotEmpty()) {
                playNotes(sequence, isRingtone = false)
            }
        }
    }

    fun startRingtone(context: Context, preset: RingtonePreset, vibrate: Boolean) {
        stopRingtone()
        ringtoneJob = scope.launch {
            while (isActive) {
                if (vibrate) {
                    vibratePattern(context, longArrayOf(0, 320, 180, 320))
                }
                val notes = when (preset) {
                    RingtonePreset.AURORA_WAVES -> listOf(
                        ToneNote(523.25, 150, 0.32),
                        ToneNote(659.25, 150, 0.32),
                        ToneNote(783.99, 160, 0.32),
                        ToneNote(1046.50, 260, 0.30)
                    )
                    RingtonePreset.DIGITAL_PULSE -> listOf(
                        ToneNote(880.0, 130, 0.30),
                        ToneNote(1174.66, 130, 0.30),
                        ToneNote(880.0, 130, 0.28),
                        ToneNote(1174.66, 200, 0.28)
                    )
                    RingtonePreset.MARIMBA_FLOW -> listOf(
                        ToneNote(440.0, 140, 0.32),
                        ToneNote(554.37, 140, 0.32),
                        ToneNote(659.25, 140, 0.32),
                        ToneNote(880.0, 240, 0.28)
                    )
                    RingtonePreset.VIBRATE_ONLY -> emptyList()
                }
                if (notes.isNotEmpty()) {
                    playNotes(notes, isRingtone = true)
                }
                delay(1150)
            }
        }
    }

    fun startRingbackTone() {
        stopRingtone()
        ringtoneJob = scope.launch {
            while (isActive) {
                playNotes(
                    notes = listOf(
                        ToneNote(440.0, 360, 0.14),
                        ToneNote(480.0, 360, 0.14)
                    ),
                    isRingtone = false
                )
                delay(1600)
            }
        }
    }

    fun stopRingtone() {
        ringtoneJob?.cancel()
        ringtoneJob = null
    }

    fun vibrateTap(context: Context) {
        vibratePattern(context, longArrayOf(0, 25))
    }

    @Suppress("DEPRECATION")
    fun vibratePattern(context: Context, timings: LongArray) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                vibrator.vibrate(timings, -1)
            }
        } catch (_: Exception) {
        }
    }

    private data class ToneNote(
        val freqHz: Double,
        val durationMs: Int,
        val gain: Double
    )

    private suspend fun playNotes(notes: List<ToneNote>, isRingtone: Boolean) {
        var track: AudioTrack? = null
        try {
            val totalSamples = notes.sumOf { (SAMPLE_RATE * it.durationMs) / 1000 }
            if (totalSamples <= 0) return

            val pcm = ShortArray(totalSamples)
            var offset = 0
            for (note in notes) {
                val count = (SAMPLE_RATE * note.durationMs) / 1000
                for (i in 0 until count) {
                    val t = i.toDouble() / SAMPLE_RATE
                    val progress = i.toDouble() / count
                    val attack = (progress / 0.08).coerceIn(0.0, 1.0)
                    val decay = exp(-3.2 * progress)
                    val env = attack * decay
                    val fundamental = sin(2.0 * PI * note.freqHz * t)
                    val harmonic = 0.25 * sin(2.0 * PI * (note.freqHz * 2.0) * t)
                    val sample = ((fundamental + harmonic) * note.gain * env * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    pcm[offset + i] = sample.toShort()
                }
                offset += count
            }

            val usage = if (isRingtone) AudioAttributes.USAGE_NOTIFICATION_RINGTONE else AudioAttributes.USAGE_NOTIFICATION
            val contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(contentType)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()
            val sleepMs = notes.sumOf { it.durationMs }.toLong() + 90L
            delay(sleepMs)
        } catch (_: Throwable) {
        } finally {
            try {
                track?.stop()
                track?.release()
            } catch (_: Throwable) {}
        }
    }
}
