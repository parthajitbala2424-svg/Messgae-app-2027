package com.example.util

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign

/**
 * Pure-Kotlin BlurHash encoder & fast Compose/Android Bitmap decoder
 * for instant zero-latency media placeholders while images/videos load.
 */
object BlurHashUtils {
    private val CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#\$%*+,-.:;=?@[]^_{|}~"

    fun encode(bitmap: Bitmap, componentX: Int = 4, componentY: Int = 3): String {
        val scaled = Bitmap.createScaledBitmap(bitmap, 24, 24, true)
        val width = scaled.width
        val height = scaled.height
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        if (scaled !== bitmap) scaled.recycle()

        val factors = ArrayList<FloatArray>(componentX * componentY)
        for (y in 0 until componentY) {
            for (x in 0 until componentX) {
                val normalisation = if (x == 0 && y == 0) 1f else 2f
                var r = 0f
                var g = 0f
                var b = 0f
                for (i in 0 until width) {
                    val cosX = cos(PI * x * i / width).toFloat()
                    for (j in 0 until height) {
                        val basis = normalisation * cosX * cos(PI * y * j / height).toFloat()
                        val pixel = pixels[j * width + i]
                        r += basis * srgbToLinear((pixel shr 16) and 0xFF)
                        g += basis * srgbToLinear((pixel shr 8) and 0xFF)
                        b += basis * srgbToLinear(pixel and 0xFF)
                    }
                }
                val scale = 1f / (width * height)
                factors += floatArrayOf(r * scale, g * scale, b * scale)
            }
        }

        val sb = StringBuilder()
        val sizeFlag = (componentX - 1) + (componentY - 1) * 9
        encode83(sizeFlag, 1, sb)

        val maxVal = if (factors.size > 1) {
            var m = 0f
            for (i in 1 until factors.size) {
                for (c in 0..2) {
                    val av = kotlin.math.abs(factors[i][c])
                    if (av > m) m = av
                }
            }
            val quantMax = kotlin.math.floor((m * 166f - 0.5f).coerceIn(0f, 82f)).toInt()
            encode83(quantMax, 1, sb)
            (quantMax + 1) / 166f
        } else {
            encode83(0, 1, sb)
            1f
        }

        val dc = factors[0]
        val dcValue = (linearToSrgb(dc[0]) shl 16) + (linearToSrgb(dc[1]) shl 8) + linearToSrgb(dc[2])
        encode83(dcValue, 4, sb)

        for (i in 1 until factors.size) {
            val ac = factors[i]
            val qR = quantAc(ac[0] / maxVal)
            val qG = quantAc(ac[1] / maxVal)
            val qB = quantAc(ac[2] / maxVal)
            encode83(qR * 19 * 19 + qG * 19 + qB, 2, sb)
        }
        return sb.toString()
    }

    fun decodeToBitmap(blurHash: String, width: Int = 24, height: Int = 24): Bitmap? {
        if (blurHash.length < 6) return null
        val sizeFlag = decode83(blurHash.substring(0, 1)) ?: return null
        val numY = (sizeFlag / 9) + 1
        val numX = (sizeFlag % 9) + 1
        if (blurHash.length != 4 + 2 * numX * numY) return null

        val quantMax = decode83(blurHash.substring(1, 2)) ?: return null
        val maxVal = (quantMax + 1) / 166f

        val colors = Array(numX * numY) { FloatArray(3) }
        val dcVal = decode83(blurHash.substring(2, 6)) ?: return null
        colors[0][0] = srgbToLinear((dcVal shr 16) and 255)
        colors[0][1] = srgbToLinear((dcVal shr 8) and 255)
        colors[0][2] = srgbToLinear(dcVal and 255)

        for (i in 1 until colors.size) {
            val start = 4 + i * 2
            val v = decode83(blurHash.substring(start, start + 2)) ?: return null
            val qR = v / (19 * 19)
            val qG = (v / 19) % 19
            val qB = v % 19
            colors[i][0] = signPow((qR - 9f) / 9f, 2f) * maxVal
            colors[i][1] = signPow((qG - 9f) / 9f, 2f) * maxVal
            colors[i][2] = signPow((qB - 9f) / 9f, 2f) * maxVal
        }

        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var r = 0f
                var g = 0f
                var b = 0f
                for (j in 0 until numY) {
                    val cosY = cos(PI * y * j / height).toFloat()
                    for (i in 0 until numX) {
                        val basis = cos(PI * x * i / width).toFloat() * cosY
                        val c = colors[i + j * numX]
                        r += c[0] * basis
                        g += c[1] * basis
                        b += c[2] * basis
                    }
                }
                pixels[y * width + x] = AndroidColor.rgb(
                    linearToSrgb(r),
                    linearToSrgb(g),
                    linearToSrgb(b)
                )
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun srgbToLinear(value: Int): Float {
        val v = value / 255f
        return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
    }

    private fun linearToSrgb(value: Float): Int {
        val v = value.coerceIn(0f, 1f)
        val out = if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f
        return (out * 255f + 0.5f).toInt().coerceIn(0, 255)
    }

    private fun signPow(v: Float, exp: Float): Float = v.sign * kotlin.math.abs(v).pow(exp)

    private fun quantAc(v: Float): Int =
        kotlin.math.floor((signPow(v, 0.5f) * 9f + 9.5f).coerceIn(0f, 18f)).toInt()

    private fun encode83(value: Int, length: Int, out: StringBuilder) {
        var v = value.coerceAtLeast(0)
        val buf = CharArray(length)
        for (i in length - 1 downTo 0) {
            buf[i] = CHARS[v % 83]
            v /= 83
        }
        out.append(buf)
    }

    private fun decode83(str: String): Int? {
        var total = 0
        for (ch in str) {
            val idx = CHARS.indexOf(ch)
            if (idx < 0) return null
            total = total * 83 + idx
        }
        return total
    }
}
