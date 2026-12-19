package com.example.util

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Pure-Kotlin helper for ChatWave Web / Desktop QR pairing codes, session validation,
 * and Firebase Console setup diagnostics.
 */
object WebPairingHelper {
    const val FIREBASE_PROJECT_ID = "gen-lang-client-0334424259"
    const val ANDROID_PACKAGE_NAME = "com.aistudio.chatwave.mxyz"
    const val DEBUG_SHA1_FINGERPRINT = "47:97:C6:33:67:3E:38:F1:E5:74:8A:69:FC:3A:EA:39:DB:FA:33:5F"
    const val WEB_COMPANION_URL = "https://gen-lang-client-0334424259.web.app"

    data class WebPairingPayload(
        val sessionId: String,
        val pairKey: String = "",
        val browserName: String = "Web / Desktop Browser"
    )

    /**
     * Parses a QR code URI (`chatwave://web?s=<id>&k=<key>&name=<browser>`) or
     * hosted link (`https://...?pair=<id>&k=<key>&name=<browser>`).
     */
    fun parsePairingUri(raw: String): WebPairingPayload? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase()
        if (!lower.startsWith("chatwave://web") && !lower.contains("pair=") && !lower.contains("?s=")) {
            return null
        }
        val query = text.substringAfter("?", missingDelimiterValue = "")
        if (query.isEmpty()) return null
        val params = mutableMapOf<String, String>()
        query.split("&").forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) {
                val key = part.substring(0, eq).trim().lowercase()
                val rawVal = part.substring(eq + 1).trim()
                val decoded = try {
                    URLDecoder.decode(rawVal, StandardCharsets.UTF_8.name())
                } catch (_: Exception) {
                    rawVal
                }
                params[key] = decoded
            }
        }
        val sessionId = (params["s"] ?: params["pair"] ?: params["session"] ?: "").trim()
        if (sessionId.length < 12) return null
        val pairKey = (params["k"] ?: params["key"] ?: "").trim()
        val browserName = (params["name"] ?: params["device"] ?: "").trim()
            .ifBlank { "Web / Desktop Browser" }
            .take(64)
        return WebPairingPayload(
            sessionId = sessionId,
            pairKey = pairKey,
            browserName = browserName
        )
    }

    /**
     * Normalizes an 8-character human-friendly pairing code (e.g. "ab12 cd34" -> "AB12CD34").
     */
    fun normalizePairCode(raw: String): String =
        raw.trim().uppercase().filter { it.isLetterOrDigit() }

    fun isValidPairCode(raw: String): Boolean = normalizePairCode(raw).length == 8

    fun formatPairCodeDisplay(raw: String): String {
        val clean = normalizePairCode(raw)
        return if (clean.length == 8) "${clean.substring(0, 4)}-${clean.substring(4, 8)}" else clean
    }

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun isWebSessionDocId(sessionId: String): Boolean = sessionId.startsWith("web_")

    fun extractRawWebSessionId(sessionId: String): String = sessionId.removePrefix("web_")
}
