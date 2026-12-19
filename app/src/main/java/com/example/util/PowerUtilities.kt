package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.speech.tts.TextToSpeech
import androidx.core.content.FileProvider
import com.example.model.ChatMessage
import java.io.File
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure-Kotlin recursive descent arithmetic evaluator (supports +, -, *, /, %, parentheses).
 */
object SafeCalculator {
    fun evaluate(expression: String): Double? {
        val clean = expression.replace("×", "*").replace("÷", "/").replace(" ", "")
        if (clean.isEmpty()) return null
        return try {
            Parser(clean).parse()
        } catch (_: Exception) {
            null
        }
    }

    fun formatResult(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "Error"
        return if (abs(value - value.toLong()) < 1e-9) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
        }
    }

    private class Parser(private val s: String) {
        private var pos = 0
        fun parse(): Double {
            val res = parseExpr()
            if (pos != s.length) throw IllegalArgumentException("Unexpected char")
            return res
        }

        private fun parseExpr(): Double {
            var v = parseTerm()
            while (pos < s.length && (s[pos] == '+' || s[pos] == '-')) {
                val op = s[pos++]
                val rhs = parseTerm()
                v = if (op == '+') v + rhs else v - rhs
            }
            return v
        }

        private fun parseTerm(): Double {
            var v = parseFactor()
            while (pos < s.length && (s[pos] == '*' || s[pos] == '/' || s[pos] == '%')) {
                val op = s[pos++]
                val rhs = parseFactor()
                v = when (op) {
                    '*' -> v * rhs
                    '/' -> if (rhs == 0.0) throw ArithmeticException("Div0") else v / rhs
                    else -> v % rhs
                }
            }
            return v
        }

        private fun parseFactor(): Double {
            if (pos < s.length && s[pos] == '+') { pos++; return parseFactor() }
            if (pos < s.length && s[pos] == '-') { pos++; return -parseFactor() }
            if (pos < s.length && s[pos] == '(') {
                pos++
                val v = parseExpr()
                if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("Missing )")
                pos++
                return v
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            if (start == pos) throw IllegalArgumentException("Expected number")
            return s.substring(start, pos).toDouble()
        }
    }
}

object UnitConverter {
    enum class Category(val label: String) {
        LENGTH("Length (km ↔ mi)"),
        WEIGHT("Weight (kg ↔ lb)"),
        TEMP("Temp (°C ↔ °F)"),
        CURRENCY_INR_USD("INR ↔ USD (est.)"),
        CURRENCY_INR_BDT("INR ↔ BDT (est.)")
    }

    fun convert(category: Category, value: Double, reverse: Boolean): Double {
        return when (category) {
            Category.LENGTH -> if (!reverse) value * 0.621371 else value / 0.621371
            Category.WEIGHT -> if (!reverse) value * 2.20462 else value / 2.20462
            Category.TEMP -> if (!reverse) (value * 9.0 / 5.0) + 32.0 else (value - 32.0) * 5.0 / 9.0
            Category.CURRENCY_INR_USD -> if (!reverse) value * 0.012 else value / 0.012
            Category.CURRENCY_INR_BDT -> if (!reverse) value * 1.43 else value / 1.43
        }
    }

    fun unitLabels(category: Category, reverse: Boolean): Pair<String, String> = when (category) {
        Category.LENGTH -> if (!reverse) "km" to "mi" else "mi" to "km"
        Category.WEIGHT -> if (!reverse) "kg" to "lb" else "lb" to "kg"
        Category.TEMP -> if (!reverse) "°C" to "°F" else "°F" to "°C"
        Category.CURRENCY_INR_USD -> if (!reverse) "INR (₹)" to "USD ($)" else "USD ($)" to "INR (₹)"
        Category.CURRENCY_INR_BDT -> if (!reverse) "INR (₹)" to "BDT (৳)" else "BDT (৳)" to "INR (₹)"
    }
}

object FancyTextFormatter {
    fun boldMarkdown(input: String): String = "**${input.trim()}**"
    fun italicMarkdown(input: String): String = "_${input.trim()}_"
    fun codeMarkdown(input: String): String = "`${input.trim()}`"
    fun strikeUnicode(input: String): String = input.map { if (it.isWhitespace()) it else "$it\u0336" }.joinToString("")
    fun monospaceUnicode(input: String): String = input.map { ch ->
        when (ch) {
            in 'A'..'Z' -> String(Character.toChars(0x1D670 + (ch - 'A')))
            in 'a'..'z' -> String(Character.toChars(0x1D68A + (ch - 'a')))
            in '0'..'9' -> String(Character.toChars(0x1D7F6 + (ch - '0')))
            else -> ch.toString()
        }
    }.joinToString("")

    fun bannerBox(input: String): String {
        val clean = input.trim().ifBlank { "ChatWave" }
        val border = "═".repeat(clean.length.coerceIn(4, 24) + 2)
        return "╔$border╗\n║ $clean ║\n╚$border╝"
    }
}

object PasswordGenerator {
    private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#$%&*?_-+="
    private val rng = SecureRandom()

    fun generate(length: Int = 14, includeSymbols: Boolean = true, digitsOnly: Boolean = false): String {
        val safeLen = length.coerceIn(4, 32)
        val alphabet = when {
            digitsOnly -> "0123456789"
            includeSymbols -> LOWER + UPPER + DIGITS + SYMBOLS
            else -> LOWER + UPPER + DIGITS
        }
        return buildString(safeLen) {
            repeat(safeLen) { append(alphabet[rng.nextInt(alphabet.length)]) }
        }
    }

    fun strengthLabel(password: String): Pair<String, Float> {
        if (password.length < 6) return "Weak" to 0.25f
        var classes = 0
        if (password.any { it.isLowerCase() }) classes++
        if (password.any { it.isUpperCase() }) classes++
        if (password.any { it.isDigit() }) classes++
        if (password.any { !it.isLetterOrDigit() }) classes++
        val score = ((password.length / 16f) * 0.5f + (classes / 4f) * 0.5f).coerceIn(0.15f, 1.0f)
        val label = when {
            score >= 0.8f -> "Very Strong"
            score >= 0.6f -> "Strong"
            score >= 0.4f -> "Medium"
            else -> "Weak"
        }
        return label to score
    }
}

data class ChatAnalyticsSummary(
    val totalMessages: Int,
    val sentByMe: Int,
    val receivedCount: Int,
    val mediaCount: Int,
    val voiceCount: Int,
    val totalWords: Int,
    val topSenderName: String
)

object ChatAnalyticsEngine {
    fun analyze(messages: List<ChatMessage>, currentUserId: String): ChatAnalyticsSummary {
        if (messages.isEmpty()) return ChatAnalyticsSummary(0, 0, 0, 0, 0, 0, "—")
        val valid = messages.filterNot { it.deleted }
        val sent = valid.count { it.senderId == currentUserId }
        val received = (valid.size - sent).coerceAtLeast(0)
        val media = valid.count { it.fileType in listOf("image", "video", "video_gif", "document") }
        val voice = valid.count { it.fileType == "audio" }
        val words = valid.sumOf { m ->
            if (m.text.startsWith("e2ee:") || m.text.isBlank()) 0
            else m.text.trim().split(Regex("\\s+")).size
        }
        val topSender = valid
            .groupingBy { it.senderName.ifBlank { "Member" } }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key ?: "—"
        return ChatAnalyticsSummary(valid.size, sent, received, media, voice, words, topSender)
    }
}

object WcagContrastChecker {
    fun parseHexColor(hex: String): Int? {
        return try {
            val clean = hex.trim().removePrefix("#")
            val full = if (clean.length == 6) "FF$clean" else clean
            if (full.length != 8) null else full.toLong(16).toInt()
        } catch (_: Exception) {
            null
        }
    }

    fun contrastRatio(fgArgb: Int, bgArgb: Int): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    fun ratingLabel(ratio: Double): String = when {
        ratio >= 7.0 -> "AAA (Excellent)"
        ratio >= 4.5 -> "AA (Pass)"
        ratio >= 3.0 -> "AA Large"
        else -> "Low Contrast"
    }

    private fun relativeLuminance(argb: Int): Double {
        fun ch(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return 0.2126 * ch(r) + 0.7152 * ch(g) + 0.0722 * ch(b)
    }
}

object ChatTranscriptExporter {
    fun buildPlainText(chatTitle: String, messages: List<ChatMessage>): String {
        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        return buildString {
            appendLine("=== ChatWave Transcript: $chatTitle ===")
            appendLine("Exported: ${fmt.format(Date())}")
            appendLine("Messages: ${messages.size}")
            appendLine("Developer: ${DeveloperInfo.NAME} (${DeveloperInfo.EMAIL})")
            appendLine()
            messages.filterNot { it.deleted }.forEach { m ->
                val ts = m.timestamp?.toDate()?.let { fmt.format(it) } ?: "--"
                val content = when {
                    m.text.startsWith("e2ee:") -> "[Encrypted message]"
                    m.fileType == "image" -> "[Photo] ${m.fileName}"
                    m.fileType == "video" || m.fileType == "video_gif" -> "[Video] ${m.fileName}"
                    m.fileType == "audio" -> "[Voice Note ${m.audioDurationSec}s]"
                    m.fileType == "document" -> "[Document] ${m.fileName}"
                    else -> m.text
                }
                appendLine("[$ts] ${m.senderName.ifBlank { "User" }}: $content")
            }
        }
    }

    fun exportAndShare(context: Context, chatTitle: String, messages: List<ChatMessage>, asHtml: Boolean): Boolean {
        return try {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = chatTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "chat" }
            val ext = if (asHtml) "html" else "txt"
            val file = File(dir, "ChatWave_${safeName}_${System.currentTimeMillis()}.$ext")
            val text = buildPlainText(chatTitle, messages)
            if (asHtml) {
                val escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                file.writeText("<!DOCTYPE html><html><head><meta charset='utf-8'><title>$safeName</title></head><body style='font-family:sans-serif;padding:20px;line-height:1.5;'><pre style='white-space:pre-wrap;'>$escaped</pre></body></html>")
            } else {
                file.writeText(text)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = if (asHtml) "text/html" else "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Export Chat Transcript")
            if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        } catch (_: Throwable) {
            false
        }
    }
}

object DeterministicQrMatrix {
    fun renderCardBitmap(payload: String, sizePx: Int = 360): Bitmap {
        val cells = 25
        val cellPx = sizePx / cells
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        val canvas = android.graphics.Canvas(bmp)
        val finderPaint = android.graphics.Paint().apply { color = Color.parseColor("#008069") }
        val darkPaint = android.graphics.Paint().apply { color = Color.parseColor("#111827") }

        fun drawFinder(ox: Int, oy: Int) {
            for (y in 0 until 7) for (x in 0 until 7) {
                val border = x == 0 || x == 6 || y == 0 || y == 6
                val core = x in 2..4 && y in 2..4
                if (border || core) {
                    canvas.drawRect(((ox + x) * cellPx).toFloat(), ((oy + y) * cellPx).toFloat(), ((ox + x + 1) * cellPx).toFloat(), ((oy + y + 1) * cellPx).toFloat(), finderPaint)
                }
            }
        }
        drawFinder(0, 0); drawFinder(cells - 7, 0); drawFinder(0, cells - 7)

        var seed = 0x811C9DC5.toInt()
        payload.forEach { ch -> seed = (seed xor ch.code) * 0x01000193 }
        for (y in 0 until cells) for (x in 0 until cells) {
            val inFinder = (x < 8 && y < 8) || (x >= cells - 8 && y < 8) || (x < 8 && y >= cells - 8)
            if (inFinder) continue
            seed = seed * 1664525 + 1013904223
            if ((seed and 1) == 1) {
                canvas.drawRect((x * cellPx).toFloat(), (y * cellPx).toFloat(), ((x + 1) * cellPx).toFloat(), ((y + 1) * cellPx).toFloat(), darkPaint)
            }
        }
        return bmp
    }

    fun shareQrBitmap(context: Context, payload: String, bitmap: Bitmap): Boolean {
        return try {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, "ChatWave_QR_${System.currentTimeMillis()}.png")
            file.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, payload)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share QR Card")
            if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        } catch (_: Throwable) {
            false
        }
    }
}

class VoiceTtsReader(context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false

    init {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                ready = status == TextToSpeech.SUCCESS
            }
        } catch (_: Throwable) {}
    }

    fun speak(text: String, bengali: Boolean = false) {
        val engine = tts ?: return
        if (!ready || text.isBlank()) return
        try {
            engine.language = if (bengali) Locale("bn", "BD") else Locale.getDefault()
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cw_tts_${System.currentTimeMillis()}")
        } catch (_: Throwable) {}
    }

    fun stop() {
        try { tts?.stop() } catch (_: Throwable) {}
    }

    fun shutdown() {
        try { tts?.stop(); tts?.shutdown() } catch (_: Throwable) {}
    }
}
