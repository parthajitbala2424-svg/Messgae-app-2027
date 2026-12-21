package com.example.call

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

data class CallQualityStats(
    val rttMs: Int = -1,
    val packetLossPercent: Double = 0.0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val fps: Int = 0,
    val bitrateKbps: Int = 0,
    val signalBars: Int = 0,
    val codec: String = "Opus",
    val qualityLabel: String = "Measuring..."
) {
    val hasTelemetry: Boolean
        get() = rttMs >= 0 || bitrateKbps > 0 || videoWidth > 0

    val shortBadge: String
        get() = when {
            rttMs >= 0 && videoHeight > 0 -> "${videoHeight}p • ${rttMs}ms"
            rttMs >= 0 -> "$qualityLabel • ${rttMs}ms"
            else -> qualityLabel
        }
}

/**
 * Pure-Kotlin helpers for ultra-smooth WebRTC calls:
 * - Opus voice SDP tuning (DTX + In-Band FEC + mono voice bitrate cap)
 * - Signal bar & quality label classification from live RTCStatsReport values
 * - Real-time PCM 16-bit mic energy computation for speaking avatar rings
 */
object CallQualityHelper {

    fun classifySignalBars(rttMs: Int, packetLossPercent: Double): Int {
        if (rttMs < 0) return 0
        return when {
            rttMs <= 80 && packetLossPercent < 1.5 -> 4
            rttMs <= 160 && packetLossPercent < 4.0 -> 3
            rttMs <= 300 && packetLossPercent < 8.0 -> 2
            else -> 1
        }
    }

    fun classifyQualityLabel(bars: Int): String = when (bars) {
        4 -> "Ultra HD"
        3 -> "Smooth"
        2 -> "Fair"
        1 -> "Weak Net"
        else -> "Connecting"
    }

    /**
     * Enables Opus Discontinuous Transmission (DTX) and In-Band Forward Error Correction (FEC)
     * plus a clean mono voice bitrate target so calls stay crisp with minimal stutter on 3G/4G.
     */
    fun tuneOpusSdpForSmoothVoice(sdp: String, maxAverageBitrateBps: Int = 32_000): String {
        if (sdp.isBlank()) return sdp
        val lines = sdp.replace("\r\n", "\n").split("\n").toMutableList()
        val opusRegex = Regex("""^a=rtpmap:(\d+)\s+opus/48000/2""", RegexOption.IGNORE_CASE)
        val opusPayload = lines.firstNotNullOfOrNull { line ->
            opusRegex.find(line)?.groupValues?.getOrNull(1)
        } ?: return sdp

        val targetParams = mapOf(
            "useinbandfec" to "1",
            "usedtx" to "1",
            "stereo" to "0",
            "maxaveragebitrate" to maxAverageBitrateBps.toString(),
            "ptime" to "20"
        )

        val fmtpPrefix = "a=fmtp:$opusPayload "
        val fmtpIndex = lines.indexOfFirst { it.startsWith(fmtpPrefix) }
        if (fmtpIndex >= 0) {
            val existingRaw = lines[fmtpIndex].removePrefix(fmtpPrefix).trim()
            val merged = linkedMapOf<String, String>()
            existingRaw.split(";").forEach { token ->
                val part = token.trim()
                if (part.contains("=")) {
                    val k = part.substringBefore("=").trim().lowercase()
                    val v = part.substringAfter("=").trim()
                    if (k.isNotEmpty()) merged[k] = v
                }
            }
            targetParams.forEach { (k, v) -> merged[k] = v }
            lines[fmtpIndex] = fmtpPrefix + merged.entries.joinToString(";") { "${it.key}=${it.value}" }
        } else {
            val rtpmapIndex = lines.indexOfFirst { it.startsWith("a=rtpmap:$opusPayload ") }
            if (rtpmapIndex >= 0) {
                val rendered = targetParams.entries.joinToString(";") { "${it.key}=${it.value}" }
                lines.add(rtpmapIndex + 1, "$fmtpPrefix$rendered")
            }
        }
        return lines.joinToString("\r\n")
    }

    /**
     * Computes normalized speaking energy [0f..1f] from signed 16-bit little-endian PCM bytes.
     */
    fun computePcmMicLevel(pcmBytes: ByteArray): Float {
        if (pcmBytes.size < 2) return 0f
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i + 1 < pcmBytes.size) {
            val lo = pcmBytes[i].toInt() and 0xFF
            val hi = pcmBytes[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort().toDouble() / 32768.0
            sumSq += sample * sample
            count++
            i += 2
        }
        if (count == 0) return 0f
        val rms = sqrt(sumSq / count)
        // Boost typical speech RMS (~0.02..0.25) into a responsive visual range [0..1]
        val normalized = abs(rms * 4.5).toFloat()
        return min(1f, if (normalized < 0.04f) 0f else normalized)
    }

    fun formatBitrateLabel(kbps: Int): String = when {
        kbps <= 0 -> "—"
        kbps >= 1000 -> String.format(java.util.Locale.US, "%.1f Mbps", kbps / 1000.0)
        else -> "$kbps kbps"
    }
}
