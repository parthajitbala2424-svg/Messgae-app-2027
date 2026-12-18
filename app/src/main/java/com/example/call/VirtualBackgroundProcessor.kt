package com.example.call

import org.webrtc.CapturerObserver
import org.webrtc.JavaI420Buffer
import org.webrtc.VideoFrame
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

enum class VirtualBackgroundMode(val label: String, val badge: String) {
    NONE("Original", "Off"),
    PORTRAIT_BLUR("AI Bokeh Blur", "Blur"),
    STUDIO_NIGHT("Studio Dark", "Studio"),
    AURORA_GLOW("Aurora Glow", "Aurora")
}

/**
 * Real-time lightweight YUV420 CapturerObserver filter for 1-on-1 calls and Group Meetings.
 * Keeps portrait foreground crisp using an orientation-aware elliptical silhouette mask and
 * applies blurred bokeh or studio-tinted virtual backdrops outside the subject zone.
 * Zero per-frame heap bitmap allocation, safe on all Android hardware.
 */
class VirtualBackgroundCapturerObserver(
    private val downstream: CapturerObserver
) : CapturerObserver {

    private val modeRef = AtomicReference(VirtualBackgroundMode.NONE)

    fun setMode(mode: VirtualBackgroundMode) {
        modeRef.set(mode)
    }

    fun currentMode(): VirtualBackgroundMode = modeRef.get()

    override fun onCapturerStarted(success: Boolean) {
        try {
            downstream.onCapturerStarted(success)
        } catch (_: Throwable) {}
    }

    override fun onCapturerStopped() {
        try {
            downstream.onCapturerStopped()
        } catch (_: Throwable) {}
    }

    override fun onFrameCaptured(frame: VideoFrame) {
        val mode = modeRef.get()
        if (mode == VirtualBackgroundMode.NONE) {
            downstream.onFrameCaptured(frame)
            return
        }

        var i420: VideoFrame.I420Buffer? = null
        var outBuffer: JavaI420Buffer? = null
        var outFrame: VideoFrame? = null
        try {
            i420 = frame.buffer.toI420()
            if (i420 == null) {
                downstream.onFrameCaptured(frame)
                return
            }

            val width = i420.width
            val height = i420.height
            if (width < 16 || height < 16) {
                downstream.onFrameCaptured(frame)
                return
            }

            outBuffer = JavaI420Buffer.allocate(width, height)
            val srcY = i420.dataY
            val srcU = i420.dataU
            val srcV = i420.dataV
            val srcYStride = i420.strideY
            val srcUStride = i420.strideU
            val srcVStride = i420.strideV

            val dstY = outBuffer.dataY
            val dstU = outBuffer.dataU
            val dstV = outBuffer.dataV
            val dstYStride = outBuffer.strideY
            val dstUStride = outBuffer.strideU
            val dstVStride = outBuffer.strideV

            val invW = 1f / width.toFloat()
            val invH = 1f / height.toFloat()
            val rot = ((frame.rotation % 360) + 360) % 360

            // Center-focused portrait oval coordinates in upright frame space
            // Upright center is slightly lower to frame shoulders + face cleanly
            val radiusX = 0.34f
            val radiusY = 0.44f
            val step = maxOf(4, minOf(width, height) / 36)

            for (y in 0 until height) {
                val srcRowOffset = y * srcYStride
                val dstRowOffset = y * dstYStride
                val nyRaw = y * invH

                for (x in 0 until width) {
                    val nxRaw = x * invW
                    val (ux, uy) = when (rot) {
                        90 -> (1f - nyRaw) to nxRaw
                        180 -> (1f - nxRaw) to (1f - nyRaw)
                        270 -> nyRaw to (1f - nxRaw)
                        else -> nxRaw to nyRaw
                    }

                    val dx = (ux - 0.50f) / radiusX
                    val dy = (uy - 0.54f) / radiusY
                    val distSq = dx * dx + dy * dy

                    val origY = srcY.get(srcRowOffset + x).toInt() and 0xFF
                    if (distSq <= 0.78f) {
                        dstY.put(dstRowOffset + x, origY.toByte())
                    } else {
                        // Compute fast strided bokeh blur from neighbors
                        val x1 = (x - step).coerceAtLeast(0)
                        val x2 = (x + step).coerceAtMost(width - 1)
                        val y1 = (y - step).coerceAtLeast(0)
                        val y2 = (y + step).coerceAtMost(height - 1)
                        val x3 = (x - step * 2).coerceAtLeast(0)
                        val x4 = (x + step * 2).coerceAtMost(width - 1)

                        val blurredY = (
                            (srcY.get(y1 * srcYStride + x1).toInt() and 0xFF) +
                                (srcY.get(y1 * srcYStride + x2).toInt() and 0xFF) +
                                (srcY.get(y2 * srcYStride + x1).toInt() and 0xFF) +
                                (srcY.get(y2 * srcYStride + x2).toInt() and 0xFF) +
                                (srcY.get(srcRowOffset + x3).toInt() and 0xFF) +
                                (srcY.get(srcRowOffset + x4).toInt() and 0xFF)
                            ) / 6

                        val bgY = when (mode) {
                            VirtualBackgroundMode.PORTRAIT_BLUR -> blurredY
                            VirtualBackgroundMode.STUDIO_NIGHT -> (blurredY * 32 / 100).coerceIn(16, 120)
                            VirtualBackgroundMode.AURORA_GLOW -> ((blurredY * 55 / 100) + (26f * (1f - abs(ux - 0.5f))).toInt()).coerceIn(20, 210)
                            VirtualBackgroundMode.NONE -> origY
                        }

                        val alpha = ((distSq - 0.78f) / 0.36f).coerceIn(0f, 1f)
                        val outY = (origY * (1f - alpha) + bgY * alpha).toInt().coerceIn(0, 255)
                        dstY.put(dstRowOffset + x, outY.toByte())
                    }
                }
            }

            // Chroma planes (U/V)
            val cw = (width + 1) / 2
            val ch = (height + 1) / 2
            val cStep = maxOf(2, step / 2)
            for (cy in 0 until ch) {
                val srcUOff = cy * srcUStride
                val srcVOff = cy * srcVStride
                val dstUOff = cy * dstUStride
                val dstVOff = cy * dstVStride
                val nyRaw = cy.toFloat() / ch.toFloat()

                for (cx in 0 until cw) {
                    val nxRaw = cx.toFloat() / cw.toFloat()
                    val (ux, uy) = when (rot) {
                        90 -> (1f - nyRaw) to nxRaw
                        180 -> (1f - nxRaw) to (1f - nyRaw)
                        270 -> nyRaw to (1f - nxRaw)
                        else -> nxRaw to nyRaw
                    }
                    val dx = (ux - 0.50f) / radiusX
                    val dy = (uy - 0.54f) / radiusY
                    val distSq = dx * dx + dy * dy

                    val origU = srcU.get(srcUOff + cx).toInt() and 0xFF
                    val origV = srcV.get(srcVOff + cx).toInt() and 0xFF

                    if (distSq <= 0.78f) {
                        dstU.put(dstUOff + cx, origU.toByte())
                        dstV.put(dstVOff + cx, origV.toByte())
                    } else {
                        val x1 = (cx - cStep).coerceAtLeast(0)
                        val x2 = (cx + cStep).coerceAtMost(cw - 1)
                        val y1 = (cy - cStep).coerceAtLeast(0)
                        val y2 = (cy + cStep).coerceAtMost(ch - 1)

                        val blurU = (
                            (srcU.get(y1 * srcUStride + x1).toInt() and 0xFF) +
                                (srcU.get(y1 * srcUStride + x2).toInt() and 0xFF) +
                                (srcU.get(y2 * srcUStride + x1).toInt() and 0xFF) +
                                (srcU.get(y2 * srcUStride + x2).toInt() and 0xFF)
                            ) / 4
                        val blurV = (
                            (srcV.get(y1 * srcVStride + x1).toInt() and 0xFF) +
                                (srcV.get(y1 * srcVStride + x2).toInt() and 0xFF) +
                                (srcV.get(y2 * srcVStride + x1).toInt() and 0xFF) +
                                (srcV.get(y2 * srcVStride + x2).toInt() and 0xFF)
                            ) / 4

                        val (bgU, bgV) = when (mode) {
                            VirtualBackgroundMode.PORTRAIT_BLUR -> blurU to blurV
                            VirtualBackgroundMode.STUDIO_NIGHT -> {
                                // Subtle cool slate studio tint (neutral U slightly warm/cool)
                                (128 + (blurU - 128) / 3) to (126 + (blurV - 128) / 3)
                            }
                            VirtualBackgroundMode.AURORA_GLOW -> {
                                // Emerald-teal aurora tint (low V, slightly high U)
                                val targetU = if (uy < 0.5f) 144 else 132
                                val targetV = if (ux < 0.5f) 104 else 118
                                ((blurU + targetU) / 2) to ((blurV + targetV) / 2)
                            }
                            VirtualBackgroundMode.NONE -> origU to origV
                        }

                        val alpha = ((distSq - 0.78f) / 0.36f).coerceIn(0f, 1f)
                        val outU = (origU * (1f - alpha) + bgU * alpha).toInt().coerceIn(0, 255)
                        val outV = (origV * (1f - alpha) + bgV * alpha).toInt().coerceIn(0, 255)
                        dstU.put(dstUOff + cx, outU.toByte())
                        dstV.put(dstVOff + cx, outV.toByte())
                    }
                }
            }

            outFrame = VideoFrame(outBuffer, frame.rotation, frame.timestampNs)
            downstream.onFrameCaptured(outFrame)
        } catch (_: Throwable) {
            try {
                downstream.onFrameCaptured(frame)
            } catch (_: Throwable) {}
        } finally {
            try { outFrame?.release() } catch (_: Throwable) {
                try { outBuffer?.release() } catch (_: Throwable) {}
            }
            try { i420?.release() } catch (_: Throwable) {}
        }
    }
}
