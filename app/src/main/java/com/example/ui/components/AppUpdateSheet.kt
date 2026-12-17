package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.AppUpdatePreferences
import com.example.data.AppUpdateSettings
import com.example.util.AppUpdateChecker
import com.example.util.UpdateCheckResult
import kotlinx.coroutines.launch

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
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "New Update Ready • v${res.release.versionName}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = res.release.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                            )
                            Button(
                                onClick = { AppUpdateChecker.openUpdateInBrowser(context, res.release.apkDownloadUrl) },
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("download_update_button")
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Download & Update APK", fontWeight = FontWeight.Bold)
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
