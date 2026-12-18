package com.example.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class WebLinkPreview(
    val url: String,
    val domain: String,
    val title: String,
    val description: String
)

enum class LinkSafetyLevel(val label: String) {
    SAFE_HTTPS("Verified HTTPS"),
    UNENCRYPTED_HTTP("Unencrypted HTTP"),
    SUSPICIOUS_PHISHING("Potential Phishing Risk")
}

data class LinkSafetyReport(
    val level: LinkSafetyLevel,
    val reason: String
)

object LinkPreviewHelper {
    private val urlRegex = Regex("""(https?://[^\s<>"{}|\\^`\[\]]+|www\.[^\s<>"{}|\\^`\[\]]+)""", RegexOption.IGNORE_CASE)
    private val cache = ConcurrentHashMap<String, WebLinkPreview>()
    private val ipLiteralRegex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val riskyTlds = setOf("zip", "mov", "xyz", "top", "gq", "tk", "ml", "cf", "click", "work")

    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun extractUrls(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return urlRegex.findAll(text)
            .map { match ->
                val raw = match.value.trimEnd('.', ',', ')', ']', ';', '!', '?')
                if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
                    raw
                } else {
                    "https://$raw"
                }
            }
            .distinct()
            .toList()
    }

    fun extractFirstUrl(text: String): String? = extractUrls(text).firstOrNull()

    fun extractDomain(url: String): String {
        return try {
            URI(url).host?.removePrefix("www.") ?: url
        } catch (_: Exception) {
            url
        }
    }

    fun assessLinkSafety(rawUrl: String): LinkSafetyReport {
        val url = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) {
            rawUrl
        } else {
            "https://$rawUrl"
        }
        return try {
            val uri = URI(url)
            val host = (uri.host ?: "").lowercase()
            val tld = host.substringAfterLast('.', "")
            val subdomainCount = host.split('.').size
            val hasUserInfo = !uri.userInfo.isNullOrBlank() || url.contains('@')
            val hasPunycode = host.contains("xn--")
            val isIpHost = ipLiteralRegex.matches(host)
            when {
                hasUserInfo -> LinkSafetyReport(
                    LinkSafetyLevel.SUSPICIOUS_PHISHING,
                    "Contains '@' credential redirection which is a common phishing disguise."
                )
                hasPunycode -> LinkSafetyReport(
                    LinkSafetyLevel.SUSPICIOUS_PHISHING,
                    "Uses Punycode (xn--) characters that can mimic trusted domains."
                )
                isIpHost -> LinkSafetyReport(
                    LinkSafetyLevel.SUSPICIOUS_PHISHING,
                    "Points directly to a raw IP address instead of a verified domain."
                )
                subdomainCount >= 5 -> LinkSafetyReport(
                    LinkSafetyLevel.SUSPICIOUS_PHISHING,
                    "Excessive nested subdomains detected ($host)."
                )
                tld in riskyTlds -> LinkSafetyReport(
                    LinkSafetyLevel.SUSPICIOUS_PHISHING,
                    "Uses a high-risk top-level domain (.$tld). Verify sender before signing in."
                )
                uri.scheme.equals("http", ignoreCase = true) -> LinkSafetyReport(
                    LinkSafetyLevel.UNENCRYPTED_HTTP,
                    "Connection is unencrypted HTTP. Avoid entering passwords or OTPs."
                )
                else -> LinkSafetyReport(
                    LinkSafetyLevel.SAFE_HTTPS,
                    "Standard HTTPS domain ($host)."
                )
            }
        } catch (_: Exception) {
            LinkSafetyReport(LinkSafetyLevel.SUSPICIOUS_PHISHING, "Malformed URL syntax.")
        }
    }

    suspend fun fetchMetadata(rawUrl: String): WebLinkPreview = withContext(Dispatchers.IO) {
        val url = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) {
            rawUrl
        } else {
            "https://$rawUrl"
        }
        cache[url]?.let { return@withContext it }

        val domain = extractDomain(url)
        val fallback = WebLinkPreview(
            url = url,
            domain = domain,
            title = domain.replaceFirstChar { it.uppercase() },
            description = url
        )

        try {
            val uri = URI(url)
            val host = uri.host ?: return@withContext fallback
            val addr = InetAddress.getByName(host)
            if (addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isAnyLocalAddress || addr.isLinkLocalAddress) {
                return@withContext fallback
            }

            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) ChatWave/1.0")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    cache[url] = fallback
                    return@withContext fallback
                }
                val contentType = resp.header("Content-Type") ?: ""
                if (!contentType.contains("html", ignoreCase = true)) {
                    cache[url] = fallback
                    return@withContext fallback
                }
                val bodyBytes = resp.body?.byteStream()?.use { stream ->
                    val buf = ByteArray(48 * 1024)
                    var total = 0
                    while (total < buf.size) {
                        val read = stream.read(buf, total, buf.size - total)
                        if (read <= 0) break
                        total += read
                    }
                    String(buf, 0, total, Charsets.UTF_8)
                } ?: ""

                val ogTitle = extractMeta(bodyBytes, "og:title")
                    ?: extractHtmlTitle(bodyBytes)
                    ?: fallback.title
                val ogDesc = extractMeta(bodyBytes, "og:description")
                    ?: extractMeta(bodyBytes, "description")
                    ?: url

                val preview = WebLinkPreview(
                    url = url,
                    domain = domain,
                    title = decodeHtmlEntities(ogTitle).take(110),
                    description = decodeHtmlEntities(ogDesc).take(160)
                )
                cache[url] = preview
                preview
            }
        } catch (_: Exception) {
            cache[url] = fallback
            fallback
        }
    }

    private fun extractMeta(html: String, key: String): String? {
        val pattern1 = Regex(
            """<meta[^>]+(?:property|name)\s*=\s*["']${Regex.escape(key)}["'][^>]+content\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        val pattern2 = Regex(
            """<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["']${Regex.escape(key)}["']""",
            RegexOption.IGNORE_CASE
        )
        return pattern1.find(html)?.groupValues?.getOrNull(1)?.trim()
            ?: pattern2.find(html)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun extractHtmlTitle(html: String): String? {
        val titleRegex = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return titleRegex.find(html)?.groupValues?.getOrNull(1)?.replace(Regex("\\s+"), " ")?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    private fun decodeHtmlEntities(text: String): String {
        return text
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()
    }
}
