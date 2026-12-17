package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val releasePageUrl: String,
    val publishedAt: String
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val latestVersion: String) : UpdateCheckResult()
    data object RepoNotConfigured : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

object AppUpdateChecker {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdates(repoSlug: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        val cleanRepo = repoSlug.trim()
        if (!cleanRepo.contains("/")) return@withContext UpdateCheckResult.RepoNotConfigured

        try {
            val latestJson = fetchJson("https://api.github.com/repos/$cleanRepo/releases/latest")
                ?: fetchFirstReleaseJson("https://api.github.com/repos/$cleanRepo/releases?per_page=1")
                ?: return@withContext UpdateCheckResult.Error("No GitHub releases found yet for $cleanRepo")

            val tagName = latestJson.optString("tag_name", "").trim()
            val cleanVersion = tagName.removePrefix("v").removePrefix("V").ifBlank {
                latestJson.optString("name", "").removePrefix("ChatWave ").trim()
            }
            val htmlUrl = latestJson.optString("html_url", "https://github.com/$cleanRepo/releases")
            val bodyNotes = latestJson.optString("body", "").trim().ifBlank {
                "New ChatWave build published from GitHub."
            }
            val publishedAt = latestJson.optString("published_at", "")

            var apkUrl = ""
            var updateJsonUrl = ""
            val assets = latestJson.optJSONArray("assets") ?: JSONArray()
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val assetName = asset.optString("name", "")
                val downloadUrl = asset.optString("browser_download_url", "")
                if (assetName.endsWith(".apk", ignoreCase = true) && apkUrl.isBlank()) {
                    apkUrl = downloadUrl
                } else if (assetName.equals("update.json", ignoreCase = true)) {
                    updateJsonUrl = downloadUrl
                }
            }

            var remoteCode = deriveVersionCodeFromName(cleanVersion)
            var resolvedVersionName = cleanVersion
            if (updateJsonUrl.isNotBlank()) {
                fetchJson(updateJsonUrl)?.let { meta ->
                    val metaCode = meta.optInt("versionCode", 0)
                    val metaVer = meta.optString("versionName", "").trim()
                    if (metaCode > 0) remoteCode = metaCode
                    if (metaVer.isNotBlank()) resolvedVersionName = metaVer
                }
            }

            val releaseInfo = AppReleaseInfo(
                versionCode = remoteCode,
                versionName = resolvedVersionName.ifBlank { tagName },
                tagName = tagName,
                releaseNotes = bodyNotes,
                apkDownloadUrl = apkUrl.ifBlank { htmlUrl },
                releasePageUrl = htmlUrl,
                publishedAt = publishedAt
            )

            val hasNewer = isNewerVersion(
                remoteCode = releaseInfo.versionCode,
                remoteName = releaseInfo.versionName,
                localCode = BuildConfig.VERSION_CODE,
                localName = BuildConfig.VERSION_NAME
            )

            if (hasNewer) {
                UpdateCheckResult.UpdateAvailable(releaseInfo)
            } else {
                UpdateCheckResult.UpToDate(releaseInfo.versionName)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.localizedMessage ?: "Failed to check GitHub updates")
        }
    }

    fun openUpdateInBrowser(context: Context, url: String) {
        if (url.isBlank()) return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun fetchJson(url: String): JSONObject? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "ChatWave-Android-Updater")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val raw = resp.body?.string() ?: return null
            return JSONObject(raw)
        }
    }

    private fun fetchFirstReleaseJson(url: String): JSONObject? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "ChatWave-Android-Updater")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val raw = resp.body?.string() ?: return null
            val arr = JSONArray(raw)
            return if (arr.length() > 0) arr.optJSONObject(0) else null
        }
    }

    private fun deriveVersionCodeFromName(versionName: String): Int {
        val parts = versionName.split(".").mapNotNull { it.filter { ch -> ch.isDigit() }.toIntOrNull() }
        if (parts.isEmpty()) return 0
        return when (parts.size) {
            1 -> parts[0]
            2 -> parts[0] * 100 + parts[1]
            else -> parts[0] * 10000 + parts[1] * 100 + parts[2]
        }
    }

    private fun isNewerVersion(
        remoteCode: Int,
        remoteName: String,
        localCode: Int,
        localName: String
    ): Boolean {
        if (remoteCode > 0 && localCode > 0 && remoteCode != localCode) {
            return remoteCode > localCode
        }
        val rParts = remoteName.split(".").mapNotNull { it.filter { ch -> ch.isDigit() }.toIntOrNull() }
        val lParts = localName.split(".").mapNotNull { it.filter { ch -> ch.isDigit() }.toIntOrNull() }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }
}
