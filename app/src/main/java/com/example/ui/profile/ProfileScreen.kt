package com.example.ui.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.material.icons.automirrored.filled.ExitToApp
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
import androidx.compose.ui.graphics.asImageBitmap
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
import com.example.BuildConfig
import com.example.data.ChatBackupManager
import com.example.data.ChatRepository
import com.example.data.NotificationSettingsConfig
import com.example.model.ChatThread
import com.example.model.DeviceSession
import com.example.model.UserProfile
import com.example.ui.components.ChatWaveMainHeader
import com.example.ui.components.FuturisticAvatarPresets
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.components.SetupAppLockDialog
import com.example.ui.components.StorageManagerSheet
import com.example.ui.components.UserAvatar
import com.example.ui.theme.AppAppearanceConfig
import com.example.ui.theme.DarkModeOption
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.AdaptiveNetworkMonitor
import com.example.util.BitmapSafeUtils
import com.example.util.CrashGuard
import com.example.util.LocalAppStrings
import com.example.util.NetworkOverrideMode
import com.example.util.SocialBridge
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    user: FirebaseUser,
    currentUserProfile: UserProfile?,
    appearanceConfig: AppAppearanceConfig,
    notifSettings: NotificationSettingsConfig,
    onUpdateAppearance: (AppAppearanceConfig) -> Unit,
    onOpenThemeStudio: () -> Unit,
    onOpenNotificationStudio: () -> Unit,
    onOpenWebLinks: () -> Unit,
    hasUpdateAvailable: Boolean = false,
    onOpenUpdateSheet: () -> Unit = {},
    isAppLockEnabled: Boolean = false,
    isBiometricEnabled: Boolean = false,
    autoLockTimeoutSec: Int = 30,
    hasDecoyPin: Boolean = false,
    onEnableAppLock: (String, String, Boolean, Int) -> Unit = { _, _, _, _ -> },
    onDisableAppLock: () -> Unit = {},
    onLockNow: () -> Unit = {},
    appLanguage: String = "en",
    onChangeLanguage: (String) -> Unit = {},
    deviceSessions: List<DeviceSession> = emptyList(),
    currentDeviceId: String = "",
    onRevokeSession: (String) -> Unit = {},
    onOpenQrScanner: () -> Unit = {},
    onOpenSavedVault: () -> Unit = {},
    chatsForBackup: List<ChatThread> = emptyList(),
    chatRepository: ChatRepository? = null,
    compressAvatar: suspend (Uri) -> String?,
    onUpdateProfile: suspend (
        name: String,
        username: String,
        phone: String,
        instagram: String,
        bio: String,
        photoUrl: String,
        online: Boolean,
        showReadReceipts: Boolean,
        showOnlineStatus: Boolean
    ) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chatColors = LocalChatWaveColors.current
    val strings = LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }

    val googleDefaultPhoto = user.photoUrl?.toString() ?: ""

    var displayName by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.name ?: user.displayName ?: "") }
    var username by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.username ?: "") }
    var phoneNumber by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.phoneNumber ?: "") }
    var instagramHandle by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.instagramHandle ?: "") }
    var bioStatus by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.status ?: "Hey there! I am using ChatWave.") }
    var photoUrl by remember(currentUserProfile) {
        mutableStateOf(
            currentUserProfile?.photoUrl?.takeIf { it.isNotBlank() } ?: googleDefaultPhoto
        )
    }
    var showOnlineStatus by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.showOnlineStatus ?: true) }
    var showReadReceipts by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.showReadReceipts ?: true) }

    var isSaving by remember { mutableStateOf(false) }
    var isUpdatingPhoto by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var showPinSetupDialog by remember { mutableStateOf(false) }
    var showAvatarSheet by remember { mutableStateOf(false) }
    var showDpPreview by remember { mutableStateOf(false) }
    var showQrPassDialog by remember { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf(false) }
    var showCrashDialog by remember { mutableStateOf(false) }
    var showStorageSheet by remember { mutableStateOf(false) }
    var showSessionsSheet by remember { mutableStateOf(false) }

    val backupManager = remember(context) { ChatBackupManager(context) }
    var backupGmail by remember(user.email) { mutableStateOf(backupManager.getBackupGmail(user.email ?: "")) }
    var backupSummary by remember { mutableStateOf(backupManager.getLastBackupSummary()) }
    var lastExportedFile by remember { mutableStateOf<java.io.File?>(null) }
    var isBackingUp by remember { mutableStateOf(false) }

    val networkMonitor = remember(context) { AdaptiveNetworkMonitor(context) }
    val networkStatus by networkMonitor.status.collectAsState()
    DisposableEffect(Unit) {
        networkMonitor.start()
        onDispose { networkMonitor.stop() }
    }
    var crashReport by remember { mutableStateOf(CrashGuard.getLastCrashReport(context)) }

    fun saveAllFields(
        newPhoto: String = photoUrl,
        newOnline: Boolean = showOnlineStatus,
        newReceipts: Boolean = showReadReceipts,
        feedbackMessage: String = "Profile updated!"
    ) {
        scope.launch {
            isSaving = true
            saveMessage = null
            try {
                onUpdateProfile(
                    displayName,
                    username,
                    phoneNumber,
                    instagramHandle,
                    bioStatus,
                    newPhoto,
                    newOnline,
                    newReceipts,
                    newOnline
                )
                saveMessage = true to feedbackMessage
                snackbarHostState.showSnackbar(feedbackMessage)
            } catch (e: Exception) {
                val err = e.localizedMessage ?: "Failed to save changes"
                saveMessage = false to err
                snackbarHostState.showSnackbar("Error: $err")
            } finally {
                isSaving = false
            }
        }
    }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                isUpdatingPhoto = true
                try {
                    val encoded = compressAvatar(it)
                    if (encoded != null) {
                        photoUrl = encoded
                        onUpdateProfile(
                            displayName,
                            username,
                            phoneNumber,
                            instagramHandle,
                            bioStatus,
                            encoded,
                            showOnlineStatus,
                            showReadReceipts,
                            showOnlineStatus
                        )
                        showAvatarSheet = false
                        snackbarHostState.showSnackbar("Profile picture (DP) updated!")
                    } else {
                        snackbarHostState.showSnackbar("Could not process image. Choose a smaller photo.")
                    }
                } catch (e: Exception) {
                    snackbarHostState.showSnackbar("DP upload failed: ${e.localizedMessage ?: "Network error"}")
                } finally {
                    isUpdatingPhoto = false
                }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ChatWaveMainHeader(
                title = "Profile & Studio",
                subtitle = "DP, Digital ID, Themes & Privacy",
                actions = {
                    HeaderFrostedIconButton(
                        onClick = { showQrPassDialog = true },
                        contentDescription = "My Digital ID Card",
                        modifier = Modifier.testTag("profile_qr_button")
                    ) {
                        Icon(Icons.Default.QrCode2, contentDescription = "My Digital ID Card")
                    }
                    HeaderFrostedIconButton(
                        onClick = onOpenNotificationStudio,
                        contentDescription = "Notifications & Sounds"
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = "Notifications & Sounds")
                    }
                    HeaderFrostedIconButton(
                        onClick = onOpenThemeStudio,
                        contentDescription = "Open Theme Studio"
                    ) {
                        Icon(Icons.Default.Palette, contentDescription = "Open Theme Studio")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .padding(bottom = 84.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Futuristic Profile Hero Card with Interactive DP Editor
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd))
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(84.dp)
                                    .testTag("profile_dp_container"),
                                contentAlignment = Alignment.Center
                            ) {
                                UserAvatar(
                                    name = displayName.ifBlank { "ChatWave User" },
                                    photoUrl = photoUrl,
                                    size = 80.dp,
                                    isOnline = showOnlineStatus,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .border(2.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                                        .clickable { showAvatarSheet = true }
                                )
                                if (isUpdatingPhoto) {
                                    Box(
                                        modifier = Modifier
                                            .size(80.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.5f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                // 48dp touch target Camera Edit Badge
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(48.dp)
                                        .clickable { showAvatarSheet = true }
                                        .testTag("edit_dp_button"),
                                    contentAlignment = Alignment.BottomEnd
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surface,
                                        shadowElevation = 4.dp,
                                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Default.PhotoCamera,
                                                contentDescription = "Change Profile Picture",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayName.ifBlank { "ChatWave User" },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (username.isNotBlank()) {
                                    Text(
                                        text = "@$username",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White.copy(alpha = 0.92f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = bioStatus.ifBlank { "Available on ChatWave" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.82f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { showAvatarSheet = true },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.22f),
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("change_dp_cta_button")
                            ) {
                                Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Change DP", maxLines = 1, fontWeight = FontWeight.Bold)
                            }
                            FilledTonalButton(
                                onClick = { showQrPassDialog = true },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.22f),
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("QR ID Pass", maxLines = 1, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Theme Studio Launcher Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenThemeStudio)
                        .testTag("open_theme_studio_card"),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            appearanceConfig.themePreset.swatchPrimary,
                                            appearanceConfig.themePreset.swatchSecondary
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Palette, contentDescription = null, tint = Color.White)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Theme Studio • ${appearanceConfig.themePreset.title}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${appearanceConfig.wallpaperStyle.label} • ${appearanceConfig.bubbleStyle.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Customize")
                    }
                }

                // Personal Saved Cloud Vault Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenSavedVault)
                        .testTag("open_saved_vault_card"),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0EA5E9).copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Bookmark, contentDescription = null, tint = Color(0xFF0EA5E9))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Personal Saved Cloud Vault",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Private notes, voice memos, links & important files",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Open Saved Vault")
                    }
                }

                // Web Links & Invite Quick Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenWebLinks,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Web Links", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            val handle = username.ifBlank { "me" }
                            SocialBridge.shareTextEverywhere(
                                context,
                                "Hey! Add me on ChatWave (@$handle) for HD video calls, channels, voice notes & AI tools!",
                                "Invite Friends to ChatWave"
                            )
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Invite", maxLines = 1)
                    }
                }

                // Notification & Sound Studio Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenNotificationStudio)
                        .testTag("open_notification_studio_card"),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Notifications & Sound Studio",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Chime: ${notifSettings.soundPreset.label} • Ring: ${notifSettings.ringtonePreset.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Configure Sounds")
                    }
                }

                // Gmail & Cloud Backup Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showBackupSheet = true }
                        .testTag("open_gmail_backup_card"),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEA4335).copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Backup, contentDescription = null, tint = Color(0xFFEA4335))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Gmail & Cloud Backup",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (backupGmail.isNotBlank()) "Gmail: $backupGmail • $backupSummary" else backupSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Open Backup")
                    }
                }

                // Adaptive Network & Data Saver Mode Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.DataSaverOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("Adaptive Network & Data Saver", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${networkStatus.transportLabel} • ${networkStatus.effectiveTier.shortBadge}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            NetworkOverrideMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = networkStatus.overrideMode == mode,
                                    onClick = { networkMonitor.setOverrideMode(mode) },
                                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }

                // App Updates Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenUpdateSheet)
                        .testTag("open_app_updates_card"),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (hasUpdateAvailable) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasUpdateAvailable) "New App Update Available!" else "App Updates & Version",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • In-App OTA",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hasUpdateAvailable) {
                            Badge { Text("NEW") }
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Check Updates")
                    }
                }

                // Storage & Cache Manager Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showStorageSheet = true }
                        .testTag("open_storage_manager_card"),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF8B5CF6).copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.SdStorage, contentDescription = null, tint = Color(0xFF8B5CF6))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.storageManager, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Manage Room offline DB, temp media & voice cache",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Open Storage Manager")
                    }
                }

                // Active Devices & Sessions Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showSessionsSheet = true }
                        .testTag("open_sessions_card"),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.activeDevices, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${deviceSessions.size.coerceAtLeast(1)} signed-in device(s) • Tap to manage",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Manage Devices")
                    }
                }

                // App Health & Crash Guard Diagnostics Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showCrashDialog = true },
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(
                        1.dp,
                        if (crashReport.isNullOrBlank()) Color(0xFF10B981).copy(alpha = 0.30f) else MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (crashReport.isNullOrBlank()) Color(0xFF10B981).copy(alpha = 0.15f)
                                    else MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (crashReport.isNullOrBlank()) Icons.Default.HealthAndSafety else Icons.Default.BugReport,
                                contentDescription = null,
                                tint = if (crashReport.isNullOrBlank()) Color(0xFF10B981) else MaterialTheme.colorScheme.error
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("App Health & Stability Guard", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (crashReport.isNullOrBlank()) "Healthy • CrashGuard active (0 crashes logged)" else "Previous crash report captured • Tap to inspect",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (crashReport.isNullOrBlank()) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Diagnostics")
                    }
                }

                // Privacy & Display Controls Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(strings.darkTheme, fontWeight = FontWeight.Medium)
                            }
                            Switch(
                                checked = appearanceConfig.darkMode == DarkModeOption.DARK ||
                                    (appearanceConfig.darkMode == DarkModeOption.SYSTEM && chatColors.isDark),
                                onCheckedChange = { enabled ->
                                    onUpdateAppearance(
                                        appearanceConfig.copy(darkMode = if (enabled) DarkModeOption.DARK else DarkModeOption.LIGHT)
                                    )
                                }
                            )
                        }
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Icon(Icons.Default.Translate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(strings.appLanguage, fontWeight = FontWeight.Medium)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = appLanguage == "en",
                                    onClick = { onChangeLanguage("en") },
                                    label = { Text("EN", style = MaterialTheme.typography.labelSmall) }
                                )
                                FilterChip(
                                    selected = appLanguage == "bn",
                                    onClick = { onChangeLanguage("bn") },
                                    label = { Text("বাংলা", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Icon(Icons.Default.DoneAll, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(strings.readReceipts, fontWeight = FontWeight.Medium)
                                    Text(
                                        text = if (showReadReceipts) "Others see when you read messages" else "Stealth mode: read without Seen ticks",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = showReadReceipts,
                                onCheckedChange = { enabled ->
                                    showReadReceipts = enabled
                                    saveAllFields(
                                        newReceipts = enabled,
                                        feedbackMessage = if (enabled) "Read Receipts enabled" else "Stealth Unseen Mode enabled"
                                    )
                                },
                                modifier = Modifier.testTag("read_receipts_switch")
                            )
                        }
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Icon(Icons.Default.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(strings.onlineStatus, fontWeight = FontWeight.Medium)
                                    Text(
                                        text = if (showOnlineStatus) "Online dot & last seen visible" else "Online & last seen hidden",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = showOnlineStatus,
                                onCheckedChange = { enabled ->
                                    showOnlineStatus = enabled
                                    saveAllFields(
                                        newOnline = enabled,
                                        feedbackMessage = if (enabled) "Online status visible" else "Online status hidden"
                                    )
                                }
                            )
                        }
                        HorizontalDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showPinSetupDialog = true }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(strings.privacyLock, fontWeight = FontWeight.Medium)
                                    Text(
                                        text = when {
                                            isAppLockEnabled && isBiometricEnabled -> "Enabled (PIN + Biometrics${if (hasDecoyPin) " + Decoy" else ""})"
                                            isAppLockEnabled -> "Enabled (4-Digit PIN${if (hasDecoyPin) " + Decoy" else ""})"
                                            else -> "Off • Tap to set PIN & Fingerprint/Face lock"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (isAppLockEnabled) {
                                    TextButton(onClick = onLockNow) {
                                        Text("Lock Now", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Badge(
                                    containerColor = if (isAppLockEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(if (isAppLockEnabled) "ON" else "OFF", modifier = Modifier.padding(horizontal = 4.dp))
                                }
                            }
                        }
                    }
                }

                // Account & Bio Quick Chips Editor
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Account & Social Handles", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Display Name") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("ChatWave Username") },
                            prefix = { Text("@") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = phoneNumber,
                            onValueChange = { phoneNumber = it },
                            label = { Text("WhatsApp / SMS Phone (+880...)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = instagramHandle,
                            onValueChange = { instagramHandle = it },
                            label = { Text("Instagram Username") },
                            prefix = { Text("@") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = bioStatus,
                            onValueChange = { bioStatus = it },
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
                                    onClick = { bioStatus = mood },
                                    label = { Text(mood, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        Button(
                            onClick = {
                                if (displayName.isBlank()) {
                                    saveMessage = false to "Display Name cannot be empty."
                                } else {
                                    saveAllFields(feedbackMessage = "Profile & handles saved!")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("save_profile_button"),
                            enabled = !isSaving
                        ) {
                            Text(if (isSaving) "Saving..." else "Save Profile Changes", fontWeight = FontWeight.SemiBold)
                        }
                        saveMessage?.let { (ok, msg) ->
                            Text(
                                text = msg,
                                color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Button(
                    onClick = onSignOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sign_out_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = strings.signOut)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.signOut, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // Interactive DP Picker & AI Avatar Presets Sheet
    if (showAvatarSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAvatarSheet = false },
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
                        Text("Profile Picture Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Upload from gallery or pick a cyber avatar",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (photoUrl.isNotBlank()) {
                        IconButton(onClick = {
                            showAvatarSheet = false
                            showDpPreview = true
                        }) {
                            Icon(Icons.Default.ZoomIn, contentDescription = "Preview Full DP")
                        }
                    }
                }

                Button(
                    onClick = {
                        avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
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

                Text("Futuristic Avatar Badges", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(FuturisticAvatarPresets) { preset ->
                        val selected = photoUrl == preset.id
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    photoUrl = preset.id
                                    showAvatarSheet = false
                                    saveAllFields(newPhoto = preset.id, feedbackMessage = "${preset.label} Avatar applied!")
                                }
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
                            onClick = {
                                photoUrl = googleDefaultPhoto
                                showAvatarSheet = false
                                saveAllFields(newPhoto = googleDefaultPhoto, feedbackMessage = "Restored Google Photo DP!")
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text("Google DP", maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            photoUrl = ""
                            showAvatarSheet = false
                            saveAllFields(newPhoto = "", feedbackMessage = "Switched to Monogram DP")
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Remove DP", maxLines = 1)
                    }
                }
            }
        }
    }

    // Full-Screen DP Viewer
    if (showDpPreview) {
        Dialog(
            onDismissRequest = { showDpPreview = false },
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
                    val bmp = remember(trimmed) {
                        BitmapSafeUtils.decodeBase64Safe(trimmed, maxDim = 1080)?.asImageBitmap()
                    }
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
                    onClick = { showDpPreview = false },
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

    // Futuristic Holographic QR Digital ID Pass
    if (showQrPassDialog) {
        val idHandle = username.ifBlank { user.email?.substringBefore("@") ?: user.uid.take(8) }
        val qrSeed = "chatwave://connect/$idHandle"
        Dialog(onDismissRequest = { showQrPassDialog = false }) {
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

                    // Deterministic Styled Identity Matrix Canvas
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
                        text = "Share your @username so friends can find & message you directly on ChatWave.",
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
                                scope.launch { snackbarHostState.showSnackbar("Copied @$idHandle") }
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
                        onClick = {
                            showQrPassDialog = false
                            onOpenQrScanner()
                        },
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

    if (showPinSetupDialog) {
        SetupAppLockDialog(
            currentlyEnabled = isAppLockEnabled,
            biometricEnabled = isBiometricEnabled,
            currentTimeoutSec = autoLockTimeoutSec,
            hasDecoyPin = hasDecoyPin,
            onEnablePin = onEnableAppLock,
            onDisablePin = onDisableAppLock,
            onDismiss = { showPinSetupDialog = false }
        )
    }

    if (showStorageSheet) {
        StorageManagerSheet(
            onFeedback = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onDismiss = { showStorageSheet = false }
        )
    }

    if (showSessionsSheet) {
        val fmt = remember { SimpleDateFormat("MMM dd, hh:mm a", Locale.getDefault()) }
        ModalBottomSheet(onDismissRequest = { showSessionsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Active Devices & Sessions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = "Devices recently signed in with your ChatWave account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (deviceSessions.isEmpty()) {
                    Text("Current Android device active.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    deviceSessions.forEach { sess ->
                        val isCurrent = sess.id == currentDeviceId || sess.deviceId == currentDeviceId
                        val lastStr = sess.lastActive?.toDate()?.let { fmt.format(it) } ?: "Active now"
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isCurrent) "${sess.deviceName} (This device)" else sess.deviceName.ifBlank { "Android Device" },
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
                                        Text("Revoke", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBackupSheet) {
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
                    snackbarHostState.showSnackbar(res.message)
                }
            }
        }

        ModalBottomSheet(
            onDismissRequest = { showBackupSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Gmail & Cloud Data Backup", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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
                                uid = user.uid,
                                userName = displayName.ifBlank { "ChatWave User" },
                                gmailEmail = backupGmail,
                                appearance = appearanceConfig,
                                chats = chatsForBackup,
                                chatRepository = repo
                            )
                            isBackingUp = false
                            if (res.success) {
                                lastExportedFile = res.backupFile
                                backupSummary = backupManager.getLastBackupSummary()
                            }
                            snackbarHostState.showSnackbar(res.message)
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
                                    uid = user.uid,
                                    userName = displayName.ifBlank { "ChatWave User" },
                                    gmailEmail = backupGmail,
                                    appearance = appearanceConfig,
                                    chats = chatsForBackup,
                                    chatRepository = repo
                                )
                                isBackingUp = false
                                lastExportedFile = res.backupFile
                                backupSummary = backupManager.getLastBackupSummary()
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
                                    uid = user.uid,
                                    currentAppearance = appearanceConfig,
                                    onApplyAppearance = onUpdateAppearance
                                )
                                isBackingUp = false
                                snackbarHostState.showSnackbar(res.message)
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

    if (showCrashDialog) {
        AlertDialog(
            onDismissRequest = { showCrashDialog = false },
            title = { Text("App Health & Diagnostics") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (crashReport.isNullOrBlank()) {
                            "CrashGuard is actively protecting background services, image decoders, Firestore streams, and WebRTC calls. Zero crashes recorded."
                        } else {
                            crashReport!!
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
                    TextButton(onClick = { showCrashDialog = false }) { Text("OK") }
                }
            },
            dismissButton = {
                if (!crashReport.isNullOrBlank()) {
                    TextButton(onClick = {
                        CrashGuard.clearLastCrashReport(context)
                        crashReport = null
                        showCrashDialog = false
                    }) { Text("Clear Log") }
                }
            }
        )
    }
}
