package com.example.ui.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.ChatBackupManager
import com.example.data.ChatRepository
import com.example.model.ChatThread
import com.example.model.DeviceSession
import com.example.ui.components.AuroraGlassCard
import com.example.ui.components.FuturisticAvatarPresets
import com.example.ui.components.UserAvatar
import com.example.ui.theme.AppAppearanceConfig
import com.example.util.BitmapSafeUtils
import com.example.util.CrashGuard
import com.example.util.LocalAppStrings
import com.example.util.SocialBridge
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
internal fun SettingsSectionGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        AuroraGlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            tonalAlpha = 0.86f,
            shadowElevation = 3.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content
            )
        }
    }
}

@Composable
internal fun SettingsNavigationRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String? = null,
    badgeText: String? = null,
    testTagName: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val baseModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .clickable(onClick = onClick)
        .let { if (testTagName != null) it.testTag(testTagName) else it }
        .padding(horizontal = 16.dp, vertical = 12.dp)

    Row(
        modifier = baseModifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!badgeText.isNullOrBlank()) {
            Badge(containerColor = MaterialTheme.colorScheme.primary) {
                Text(badgeText, modifier = Modifier.padding(horizontal = 4.dp))
            }
            Spacer(modifier = Modifier.width(6.dp))
        }
        if (trailing != null) {
            trailing()
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditProfileSheet(
    displayName: String,
    username: String,
    phoneNumber: String,
    instagramHandle: String,
    bioStatus: String,
    isSaving: Boolean,
    saveMessage: Pair<Boolean, String>?,
    onSave: (name: String, username: String, phone: String, instagram: String, bio: String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var draftName by remember(displayName) { mutableStateOf(displayName) }
    var draftUsername by remember(username) { mutableStateOf(username) }
    var draftPhone by remember(phoneNumber) { mutableStateOf(phoneNumber) }
    var draftInstagram by remember(instagramHandle) { mutableStateOf(instagramHandle) }
    var draftBio by remember(bioStatus) { mutableStateOf(bioStatus) }
    var localError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = strings.editProfile,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            OutlinedTextField(
                value = draftName,
                onValueChange = {
                    draftName = it
                    localError = null
                },
                label = { Text("Display Name") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = draftUsername,
                onValueChange = { draftUsername = it },
                label = { Text("Username") },
                prefix = { Text("@") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = draftPhone,
                onValueChange = { draftPhone = it },
                label = { Text("Phone / WhatsApp (+880...)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = draftInstagram,
                onValueChange = { draftInstagram = it },
                label = { Text("Instagram Username") },
                prefix = { Text("@") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = draftBio,
                onValueChange = { draftBio = it },
                label = { Text("About / Bio") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 2
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Available ⚡", "At Work 💼", "In a Meeting 🎧", "Gaming 🎮", "Traveling ✈️").forEach { mood ->
                    AssistChip(
                        onClick = { draftBio = mood },
                        label = { Text(mood, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            localError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            saveMessage?.let { (ok, msg) ->
                Text(
                    text = msg,
                    color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
            }

            Button(
                onClick = {
                    if (draftName.isBlank()) {
                        localError = "Display Name cannot be empty."
                    } else {
                        onSave(draftName, draftUsername, draftPhone, draftInstagram, draftBio)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("save_profile_button"),
                enabled = !isSaving
            ) {
                Text(
                    text = if (isSaving) "..." else strings.saveChanges,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AvatarPickerSheet(
    displayName: String,
    photoUrl: String,
    googleDefaultPhoto: String,
    isUpdatingPhoto: Boolean,
    onPickGallery: () -> Unit,
    onPreviewFullDp: () -> Unit,
    onSelectPreset: (presetId: String, label: String) -> Unit,
    onRestoreGoogleDp: () -> Unit,
    onRemoveDp: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(
                    name = displayName.ifBlank { "User" },
                    photoUrl = photoUrl,
                    size = 56.dp,
                    isOnline = true
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Profile Picture", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Upload from gallery or pick an avatar badge",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (photoUrl.isNotBlank()) {
                    IconButton(onClick = onPreviewFullDp) {
                        Icon(Icons.Default.ZoomIn, contentDescription = "Preview Full DP")
                    }
                }
            }

            Button(
                onClick = onPickGallery,
                enabled = !isUpdatingPhoto,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("pick_gallery_dp_button")
            ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isUpdatingPhoto) "Uploading Photo..." else "Choose Photo from Gallery", fontWeight = FontWeight.Bold)
            }

            Text("Avatar Badges", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(FuturisticAvatarPresets) { preset ->
                    val selected = photoUrl == preset.id
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectPreset(preset.id, preset.label) }
                            .padding(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(preset.colors))
                                .then(
                                    if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                    else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(preset.icon, contentDescription = preset.label, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (googleDefaultPhoto.isNotBlank()) {
                    OutlinedButton(
                        onClick = onRestoreGoogleDp,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Google DP", maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = onRemoveDp,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Remove DP", maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun FullDpPreviewDialog(
    displayName: String,
    photoUrl: String,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val trimmed = photoUrl.trim()
            if (trimmed.startsWith("http", ignoreCase = true)) {
                AsyncImage(
                    model = trimmed,
                    contentDescription = "Profile picture",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().padding(24.dp)
                )
            } else if (!trimmed.startsWith("avatar_preset:") && trimmed.isNotBlank()) {
                val bmp = BitmapSafeUtils.rememberBase64ImageBitmap(trimmed, maxDim = 1080)
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = "Profile picture",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().padding(24.dp)
                    )
                }
            } else {
                UserAvatar(name = displayName, photoUrl = photoUrl, size = 200.dp)
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close DP", tint = Color.White)
            }
        }
    }
}

@Composable
internal fun QrDigitalPassDialog(
    displayName: String,
    idHandle: String,
    photoUrl: String,
    onCopyId: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val qrSeed = "chatwave://connect/$idHandle"
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                UserAvatar(
                    name = displayName.ifBlank { "ChatWave User" },
                    photoUrl = photoUrl,
                    size = 64.dp,
                    isOnline = true
                )
                Text(
                    text = displayName.ifBlank { "ChatWave User" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "@$idHandle",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White,
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.size(180.dp)
                ) {
                    val qrAccent = MaterialTheme.colorScheme.primary
                    Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                        val grid = 11
                        val cell = size.width / grid
                        val hash = qrSeed.hashCode()
                        for (r in 0 until grid) {
                            for (c in 0 until grid) {
                                val isFinder = (r < 3 && c < 3) || (r < 3 && c >= grid - 3) || (r >= grid - 3 && c < 3)
                                val bitOn = if (isFinder) {
                                    !((r == 1 && c == 1) || (r == 1 && c == grid - 2) || (r == grid - 2 && c == 1))
                                } else {
                                    (((hash xor (r * 31 + c * 17)) and 1) == 0) || ((r + c) % 3 == 0 && (r * c + hash) % 2 == 0)
                                }
                                if (bitOn) {
                                    drawRect(
                                        color = if (isFinder) qrAccent else Color(0xFF0F172A),
                                        topLeft = Offset(c * cell + 1f, r * cell + 1f),
                                        size = Size(cell - 2f, cell - 2f)
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Share your QR or @username so friends can connect instantly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("ChatWave Handle", "@$idHandle"))
                            onCopyId()
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy ID")
                    }
                    Button(
                        onClick = {
                            SocialBridge.shareTextEverywhere(
                                context,
                                "Connect with me on ChatWave! Search @$idHandle ($displayName)",
                                "My ChatWave ID"
                            )
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share")
                    }
                }

                FilledTonalButton(
                    onClick = onOpenQrScanner,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("profile_scan_qr_button")
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scan Friend's QR Code", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeviceSessionsSheet(
    deviceSessions: List<DeviceSession>,
    currentDeviceId: String,
    desktopWebState: com.example.util.DesktopWebServerState = com.example.util.DesktopWebServerState(),
    onStartDesktopWeb: () -> Unit = {},
    onStopDesktopWeb: () -> Unit = {},
    onRevokeSession: (String) -> Unit,
    onLinkByCode: suspend (String) -> Result<String> = { Result.failure(IllegalStateException("Unavailable")) },
    onOpenQrScanner: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fmt = remember { SimpleDateFormat("MMM dd, hh:mm a", Locale.getDefault()) }
    var codeInput by remember { mutableStateOf("") }
    var isLinking by remember { mutableStateOf(false) }
    var linkFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Linked Devices & Desktop Login", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = "Start the Instant Web Bridge below to use ChatWave in any laptop browser with zero setup, OR use Cloud QR / 8-char code.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Instant Zero-Setup Live Web Bridge (Built into phone — NO Hosting/Terminal needed!)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (desktopWebState.isRunning) Color(0xFF10B981).copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(
                    1.dp,
                    if (desktopWebState.isRunning) Color(0xFF10B981).copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Default.WifiTethering,
                            contentDescription = null,
                            tint = if (desktopWebState.isRunning) Color(0xFF10B981) else MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (desktopWebState.isRunning) "Live Web Bridge ON (${desktopWebState.connectedCount} linked)"
                                    else "Instant Web Link",
                                    fontWeight = FontWeight.ExtraBold,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (desktopWebState.isRunning) Color(0xFF10B981).copy(alpha = 0.2f)
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = if (desktopWebState.isRunning) "LIVE" else "FREE • NO SETUP",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (desktopWebState.isRunning) Color(0xFF059669) else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (desktopWebState.isRunning) "Open this URL on your PC/laptop browser (same Wi-Fi/Hotspot)"
                                else "Runs right from your phone — zero Cloud deploy or PC commands.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (desktopWebState.error != null) {
                        Text(
                            text = desktopWebState.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (desktopWebState.isRunning) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Browser URL:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(desktopWebState.url, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                                Text("6-Digit PIN: ${desktopWebState.pinCode}", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    com.example.util.DeveloperInfo.copyToClipboard(context, "Live Web URL", desktopWebState.url)
                                },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy URL")
                            }
                            FilledTonalButton(
                                onClick = {
                                    SocialBridge.shareTextEverywhere(
                                        context,
                                        "ChatWave Live Desktop Web\nOpen in browser: ${desktopWebState.directUrl}\n(Or open ${desktopWebState.url} with PIN: ${desktopWebState.pinCode})",
                                        "Open ChatWave on Desktop"
                                    )
                                },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Share Link")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                try {
                                    context.startActivity(
                                        android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse(desktopWebState.directUrl)
                                        )
                                    )
                                } catch (_: Throwable) {
                                    Toast.makeText(context, "Copy URL and open in any browser", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_live_web_button")
                        ) {
                            Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Live Web in Browser", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = onStopDesktopWeb,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("stop_desktop_web_button")
                        ) {
                            Icon(Icons.Default.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop Web Bridge", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = onStartDesktopWeb,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("start_desktop_web_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start Instant Web Link", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            HorizontalDivider()
            Text("Cloud Web Companion (Cross-Network)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)

            // Desktop URL banner with 1-tap Copy & Open
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Computer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Desktop Web URL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = com.example.util.WebPairingHelper.WEB_COMPANION_URL,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    IconButton(onClick = {
                        com.example.util.DeveloperInfo.copyToClipboard(
                            context,
                            "Desktop URL",
                            com.example.util.WebPairingHelper.WEB_COMPANION_URL
                        )
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy Desktop URL", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = {
                        try {
                            context.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(com.example.util.WebPairingHelper.WEB_COMPANION_URL)
                                )
                            )
                        } catch (_: Throwable) {}
                    }) {
                        Icon(Icons.Default.OpenInBrowser, contentDescription = "Open Desktop URL", modifier = Modifier.size(18.dp))
                    }
                }
            }

            Button(
                onClick = {
                    onDismiss()
                    onOpenQrScanner()
                },
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("link_desktop_qr_button")
            ) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Scan Desktop QR Code", fontWeight = FontWeight.Bold)
            }

            // Alternative: 8-Char Pairing Code (works even without camera!)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Or Link with 8-Char Pairing Code", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = { codeInput = it.uppercase().take(9) },
                            placeholder = { Text("ABCD-1234") },
                            singleLine = true,
                            enabled = !isLinking,
                            modifier = Modifier.weight(1f).testTag("desktop_pair_code_input")
                        )
                        Button(
                            enabled = !isLinking && com.example.util.WebPairingHelper.isValidPairCode(codeInput),
                            onClick = {
                                scope.launch {
                                    isLinking = true
                                    linkFeedback = null
                                    val res = onLinkByCode(codeInput)
                                    isLinking = false
                                    res.fold(
                                        onSuccess = { browser ->
                                            codeInput = ""
                                            linkFeedback = true to "Linked $browser successfully! Check your desktop."
                                        },
                                        onFailure = { err ->
                                            linkFeedback = false to (err.localizedMessage ?: "Failed to link device")
                                        }
                                    )
                                }
                            },
                            modifier = Modifier.height(48.dp).testTag("link_desktop_code_button")
                        ) {
                            if (isLinking) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                            } else {
                                Text("Link")
                            }
                        }
                    }
                    linkFeedback?.let { (ok, msg) ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            HorizontalDivider()
            val otherDevices = deviceSessions.filterNot { it.id == currentDeviceId || it.deviceId == currentDeviceId }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Active Sessions (${deviceSessions.size.coerceAtLeast(1)})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (otherDevices.size > 1) {
                    TextButton(onClick = { otherDevices.forEach { onRevokeSession(it.id) } }) {
                        Text("Log out all", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            if (deviceSessions.isEmpty()) {
                Text("This Android device is currently active.", style = MaterialTheme.typography.bodyMedium)
            } else {
                deviceSessions.forEach { sess ->
                    val isCurrent = sess.id == currentDeviceId || sess.deviceId == currentDeviceId
                    val isWeb = com.example.util.WebPairingHelper.isWebSessionDocId(sess.id) ||
                        sess.platform.contains("Web", ignoreCase = true)
                    val lastStr = sess.lastActive?.toDate()?.let { fmt.format(it) } ?: "Active now"
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isWeb) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isWeb) Icons.Default.Computer else Icons.Default.PhoneAndroid,
                                contentDescription = null,
                                tint = if (isWeb) Color(0xFF10B981) else MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isCurrent) "${sess.deviceName} (This device)" else sess.deviceName.ifBlank { if (isWeb) "Desktop Browser" else "Android Device" },
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "${sess.platform} • ${sess.appVersion} • $lastStr",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!isCurrent) {
                                TextButton(onClick = { onRevokeSession(sess.id) }) {
                                    Text(if (isWeb) "Log out" else "Revoke", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GmailBackupSheet(
    userUid: String,
    userName: String,
    backupManager: ChatBackupManager,
    initialGmail: String,
    initialSummary: String,
    appearanceConfig: AppAppearanceConfig,
    chatsForBackup: List<ChatThread>,
    chatRepository: ChatRepository?,
    onUpdateAppearance: (AppAppearanceConfig) -> Unit,
    onBackupUpdated: (newSummary: String, exportedFile: File?) -> Unit,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var backupGmail by remember(initialGmail) { mutableStateOf(initialGmail) }
    var backupSummary by remember(initialSummary) { mutableStateOf(initialSummary) }
    var lastExportedFile by remember { mutableStateOf<File?>(null) }
    var isBackingUp by remember { mutableStateOf(false) }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isBackingUp = true
                val res = backupManager.restoreFromBackupUri(
                    uri = uri,
                    currentAppearance = appearanceConfig,
                    onApplyAppearance = onUpdateAppearance
                )
                isBackingUp = false
                onFeedback(res.message)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Gmail & Cloud Backup", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = backupSummary,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedTextField(
                value = backupGmail,
                onValueChange = { backupGmail = it },
                label = { Text("Backup Gmail Address") },
                placeholder = { Text("yourname@gmail.com") },
                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                enabled = !isBackingUp && chatRepository != null,
                onClick = {
                    val repo = chatRepository ?: return@Button
                    scope.launch {
                        isBackingUp = true
                        val res = backupManager.createAndSyncBackup(
                            uid = userUid,
                            userName = userName.ifBlank { "ChatWave User" },
                            gmailEmail = backupGmail,
                            appearance = appearanceConfig,
                            chats = chatsForBackup,
                            chatRepository = repo
                        )
                        isBackingUp = false
                        if (res.success) {
                            lastExportedFile = res.backupFile
                            backupSummary = backupManager.getLastBackupSummary()
                            onBackupUpdated(backupSummary, res.backupFile)
                        }
                        onFeedback(res.message)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Default.CloudUpload, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isBackingUp) "Creating Backup..." else "Backup Now (Cloud + File)", fontWeight = FontWeight.Bold)
            }

            FilledTonalButton(
                enabled = !isBackingUp && chatRepository != null,
                onClick = {
                    val repo = chatRepository ?: return@FilledTonalButton
                    scope.launch {
                        val existing = lastExportedFile?.takeIf { it.exists() } ?: run {
                            isBackingUp = true
                            val res = backupManager.createAndSyncBackup(
                                uid = userUid,
                                userName = userName.ifBlank { "ChatWave User" },
                                gmailEmail = backupGmail,
                                appearance = appearanceConfig,
                                chats = chatsForBackup,
                                chatRepository = repo
                            )
                            isBackingUp = false
                            lastExportedFile = res.backupFile
                            backupSummary = backupManager.getLastBackupSummary()
                            onBackupUpdated(backupSummary, res.backupFile)
                            res.backupFile
                        }
                        if (existing != null && existing.exists()) {
                            val launched = backupManager.shareBackupViaGmail(existing, backupGmail)
                            if (!launched) {
                                Toast.makeText(context, "Could not launch Gmail / Email client", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Default.Email, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Send Backup Archive to Gmail", fontWeight = FontWeight.Bold)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    enabled = !isBackingUp,
                    onClick = {
                        scope.launch {
                            isBackingUp = true
                            val res = backupManager.restoreFromCloud(
                                uid = userUid,
                                currentAppearance = appearanceConfig,
                                onApplyAppearance = onUpdateAppearance
                            )
                            isBackingUp = false
                            onFeedback(res.message)
                        }
                    },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Restore Cloud", maxLines = 1)
                }

                OutlinedButton(
                    enabled = !isBackingUp,
                    onClick = { importBackupLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import File", maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun CrashDiagnosticsDialog(
    crashReport: String?,
    onCleared: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App Health & Diagnostics") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (crashReport.isNullOrBlank()) {
                        "CrashGuard is actively protecting background services, image decoders, Firestore streams, and calls. Zero crashes recorded."
                    } else {
                        crashReport
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState())
                )
            }
        },
        confirmButton = {
            if (!crashReport.isNullOrBlank()) {
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Crash Report", crashReport))
                    Toast.makeText(context, "Diagnostics copied", Toast.LENGTH_SHORT).show()
                }) { Text("Copy Log") }
            } else {
                TextButton(onClick = onDismiss) { Text("OK") }
            }
        },
        dismissButton = {
            if (!crashReport.isNullOrBlank()) {
                TextButton(onClick = {
                    CrashGuard.clearLastCrashReport(context)
                    onCleared()
                }) { Text("Clear Log") }
            }
        }
    )
}
