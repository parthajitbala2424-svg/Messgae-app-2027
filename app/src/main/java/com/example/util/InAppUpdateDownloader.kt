package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

sealed class UpdateDownloadState {
    data object Idle : UpdateDownloadState()
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedKbps: Long,
        val percent: Int
    ) : UpdateDownloadState()
    data class ReadyToInstall(val apkFile: File, val versionName: String) : UpdateDownloadState()
    data class Failed(val error: String) : UpdateDownloadState()
}

object InAppUpdateDownloader {
    private const val TAG = "InAppUpdate"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null

    private val _state = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val state: StateFlow<UpdateDownloadState> = _state.asStateFlow()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun getApkFile(context: Context, versionName: String): File {
        val updatesDir = File(context.cacheDir, "updates")
        if (!updatesDir.exists()) updatesDir.mkdirs()
        val safeName = versionName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "latest" }
        return File(updatesDir, "ChatWave_${safeName}.apk")
    }

    fun isApkDownloaded(context: Context, versionName: String): Boolean {
        val file = getApkFile(context, versionName)
        return file.exists() && file.length() > 1024 * 50 // greater than 50 KB
    }

    fun checkAndSetExisting(context: Context, versionName: String): Boolean {
        val file = getApkFile(context, versionName)
        if (file.exists() && file.length() > 1024 * 50) {
            _state.value = UpdateDownloadState.ReadyToInstall(file, versionName)
            return true
        }
        return false
    }

    fun startDownload(context: Context, downloadUrl: String, versionName: String) {
        if (_state.value is UpdateDownloadState.Downloading) return

        downloadJob?.cancel()
        downloadJob = scope.launch {
            val targetFile = getApkFile(context, versionName)
            val tempFile = File(targetFile.parentFile, "${targetFile.name}.download")

            try {
                _state.value = UpdateDownloadState.Downloading(
                    progress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    speedKbps = 0L,
                    percent = 0
                )

                val request = Request.Builder()
                    .url(downloadUrl)
                    .header("User-Agent", "ChatWave-Android-Updater")
                    .build()

                val response = httpClient.newCall(request).execute()
                if (!response.isSuccessful) {
                    _state.value = UpdateDownloadState.Failed("Download failed: HTTP ${response.code}")
                    return@launch
                }

                val body = response.body ?: run {
                    _state.value = UpdateDownloadState.Failed("Empty response from server")
                    return@launch
                }

                val totalBytes = body.contentLength()
                val inputStream = body.byteStream()
                val outputStream = FileOutputStream(tempFile)

                val buffer = ByteArray(8192)
                var bytesRead: Int
                var downloadedBytes = 0L
                var lastProgressUpdateMs = System.currentTimeMillis()
                var bytesSinceLastUpdate = 0L
                var currentSpeedKbps = 0L

                outputStream.use { out ->
                    inputStream.use { input ->
                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            out.write(buffer, 0, bytesRead)
                            downloadedBytes += bytesRead
                            bytesSinceLastUpdate += bytesRead

                            val now = System.currentTimeMillis()
                            val elapsed = now - lastProgressUpdateMs
                            if (elapsed >= 250) {
                                currentSpeedKbps = (bytesSinceLastUpdate * 1000L / (elapsed * 1024L)).coerceAtLeast(0L)
                                lastProgressUpdateMs = now
                                bytesSinceLastUpdate = 0L

                                val prog = if (totalBytes > 0) {
                                    (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else 0f
                                val pct = (prog * 100).toInt()

                                _state.value = UpdateDownloadState.Downloading(
                                    progress = prog,
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes,
                                    speedKbps = currentSpeedKbps,
                                    percent = pct
                                )
                            }
                        }
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (tempFile.renameTo(targetFile)) {
                    _state.value = UpdateDownloadState.ReadyToInstall(targetFile, versionName)
                } else {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                    _state.value = UpdateDownloadState.ReadyToInstall(targetFile, versionName)
                }
            } catch (e: Exception) {
                if (tempFile.exists()) tempFile.delete()
                _state.value = UpdateDownloadState.Failed(e.localizedMessage ?: "Download failed")
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _state.value = UpdateDownloadState.Idle
    }

    fun installApk(context: Context, apkFile: File) {
        if (!apkFile.exists()) {
            _state.value = UpdateDownloadState.Failed("Update file not found. Please download again.")
            return
        }

        try {
            // Check Unknown Sources Permission for Android O (API 26) and above
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!context.packageManager.canRequestPackageInstalls()) {
                    val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(settingsIntent)
                    _state.value = UpdateDownloadState.ReadyToInstall(apkFile, apkFile.nameWithoutExtension.removePrefix("ChatWave_"))
                    return
                }
            }

            val authority = "${context.packageName}.fileprovider"
            val apkUri = FileProvider.getUriForFile(context, authority, apkFile)

            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed launching package installer", e)
            _state.value = UpdateDownloadState.Failed("Could not launch installer: ${e.localizedMessage}")
        }
    }
}
