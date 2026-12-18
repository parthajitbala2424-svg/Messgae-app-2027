package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.AppUpdatePreferences
import com.example.data.AppUpdateSettings
import com.example.util.AppUpdateChecker
import com.example.util.InAppUpdateDownloader
import com.example.util.UpdateCheckResult
import com.example.util.UpdateDownloadState
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateSheet(
    settings: AppUpdateSettings,
    latestResult: UpdateCheckResult?,
    isChecking: Boolean,
    onUpdateSettings: (AppUpdateSettings) -> Unit,
    onCheckNow: suspend () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var repoInput by remember(settings.githubRepo) { mutableStateOf(settings.githubRepo) }
    val downloadState by InAppUpdateDownloader.state.collectAsState()

    val availableRelease = (latestResult as? UpdateCheckResult.UpdateAvailable)?.release
    LaunchedEffect(availableRelease?.versionName) {
        if (availableRelease != null) {
            InAppUpdateDownloader.checkAndSetExisting(context, availableRelease.versionName)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("App Updates & GitHub Sync", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Installed: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when (val res = latestResult) {
                is UpdateCheckResult.UpdateAvailable -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "New Update Ready • v${res.release.versionName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Text(
                                        text = "Build ${res.release.versionCode}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = res.release.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                            )

                            when (val curState = downloadState) {
                                is UpdateDownloadState.Downloading -> {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Downloading APK in-app...",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "${curState.percent}%",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            if (curState.totalBytes > 0) {
                                                LinearProgressIndicator(
                                                    progress = { curState.progress },
                                                    modifier = Modifier.fillMaxWidth().height(8.dp),
                                                )
                                            } else {
                                                LinearProgressIndicator(
                                                    modifier = Modifier.fillMaxWidth().height(8.dp),
                                                )
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                val mbDownloaded = String.format(Locale.getDefault(), "%.1f", curState.downloadedBytes / (1024.0 * 1024.0))
                                                val mbTotal = if (curState.totalBytes > 0) String.format(Locale.getDefault(), "%.1f MB", curState.totalBytes / (1024.0 * 1024.0)) else "..."
                                                Text(
                                                    text = "$mbDownloaded MB / $mbTotal • ${curState.speedKbps} KB/s",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                TextButton(
                                                    onClick = { InAppUpdateDownloader.cancelDownload() },
                                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Icon(Icons.Default.Cancel, contentDescription = "Cancel", modifier = Modifier.size(14.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Cancel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                                }
                                            }
                                        }
                                    }
                                }
                                is UpdateDownloadState.ReadyToInstall -> {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFF10B981).copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Download complete! Ready to update.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF065F46)
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = { InAppUpdateDownloader.installApk(context, curState.apkFile) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("install_now_button")
                                    ) {
                                        Icon(Icons.Default.SystemUpdateAlt, contentDescription = null, tint = Color.White)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Update Now (এখনই ইনস্টল করুন)", fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }
                                is UpdateDownloadState.Failed -> {
                                    Text(
                                        text = "Download Error: ${curState.error}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { InAppUpdateDownloader.startDownload(context, res.release.apkDownloadUrl, res.release.versionName) },
                                            modifier = Modifier.weight(1f).height(46.dp)
                                        ) {
                                            Text("Retry In-App")
                                        }
                                        OutlinedButton(
                                            onClick = { AppUpdateChecker.openUpdateInBrowser(context, res.release.apkDownloadUrl) },
                                            modifier = Modifier.weight(1f).height(46.dp)
                                        ) {
                                            Text("Open Browser")
                                        }
                                    }
                                }
                                UpdateDownloadState.Idle -> {
                                    Button(
                                        onClick = { InAppUpdateDownloader.startDownload(context, res.release.apkDownloadUrl, res.release.versionName) },
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("download_update_button")
                                    ) {
                                        Icon(Icons.Default.CloudDownload, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Download Update In-App", fontWeight = FontWeight.Bold)
                                    }
                                    TextButton(
                                        onClick = { AppUpdateChecker.openUpdateInBrowser(context, res.release.apkDownloadUrl) },
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                    ) {
                                        Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Or download via browser", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "You are on the latest version (v${res.latestVersion})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                is UpdateCheckResult.Error -> {
                    Text(
                        text = res.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                UpdateCheckResult.RepoNotConfigured, null -> {
                    Text(
                        text = "Every push to your GitHub repo publishes a new release automatically. Add owner/repo below (or push once to auto-link).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = repoInput,
                onValueChange = { repoInput = it },
                label = { Text("GitHub Repository (owner/repo)") },
                placeholder = { Text("username/ChatWave") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("github_repo_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Auto-Check on App Launch", fontWeight = FontWeight.Medium)
                    Text(
                        text = "Alert users inside the app when a new APK is pushed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.autoCheckEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateSettings(settings.copy(autoCheckEnabled = enabled))
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val slug = AppUpdatePreferences.normalizeRepoSlug(repoInput)
                        onUpdateSettings(settings.copy(githubRepo = slug))
                        scope.launch { onCheckNow() }
                    },
                    enabled = !isChecking && AppUpdatePreferences.normalizeRepoSlug(repoInput).isNotBlank(),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("check_updates_now_button")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isChecking) "Checking..." else "Check Now")
                }
                Button(
                    onClick = {
                        val slug = AppUpdatePreferences.normalizeRepoSlug(repoInput)
                        if (slug.isNotBlank()) {
                            AppUpdateChecker.openUpdateInBrowser(context, "https://github.com/$slug/releases")
                        }
                    },
                    enabled = AppUpdatePreferences.normalizeRepoSlug(repoInput).isNotBlank(),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("All Releases")
                }
            }
        }
    }
}
