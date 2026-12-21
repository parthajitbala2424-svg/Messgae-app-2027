package com.example.ui.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.ChatBackupManager
import com.example.data.ChatRepository
import com.example.data.NotificationSettingsConfig
import com.example.model.ChatThread
import com.example.model.DeviceSession
import com.example.model.UserProfile
import com.example.ui.components.ChatWaveMainHeader
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.components.SetupAppLockDialog
import com.example.ui.components.StorageManagerSheet
import com.example.ui.components.UserAvatar
import com.example.ui.theme.AppAppearanceConfig
import com.example.ui.theme.DarkModeOption
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.AdaptiveNetworkMonitor
import com.example.util.CrashGuard
import com.example.util.LocalAppStrings
import com.example.util.NetworkOverrideMode
import com.example.util.SocialBridge
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch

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
    isScreenSecurityEnabled: Boolean = false,
    onToggleScreenSecurity: (Boolean) -> Unit = {},
    isIncognitoPreviewEnabled: Boolean = false,
    onToggleIncognitoPreview: () -> Unit = {},
    isFocusModeEnabled: Boolean = false,
    onToggleFocusMode: () -> Unit = {},
    appLanguage: String = "en",
    onChangeLanguage: (String) -> Unit = {},
    deviceSessions: List<DeviceSession> = emptyList(),
    currentDeviceId: String = "",
    onRevokeSession: (String) -> Unit = {},
    desktopWebState: com.example.util.DesktopWebServerState = com.example.util.DesktopWebServerState(),
    onStartDesktopWeb: () -> Unit = {},
    onStopDesktopWeb: () -> Unit = {},
    onLinkWebByCode: suspend (String) -> Result<String> = { Result.failure(IllegalStateException("Unavailable")) },
    onOpenQrScanner: () -> Unit = {},
    onOpenSavedVault: () -> Unit = {},
    onOpenWifiDirect: () -> Unit = {},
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
    onUpdateExtendedProfile: suspend (UserProfile) -> Unit = {},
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
    var bioStatus by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.status ?: "Available on ChatWave") }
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

    var showEditProfileSheet by remember { mutableStateOf(false) }
    var showPinSetupDialog by remember { mutableStateOf(false) }
    var showAvatarSheet by remember { mutableStateOf(false) }
    var showDpPreview by remember { mutableStateOf(false) }
    var showQrPassDialog by remember { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf(false) }
    var showCrashDialog by remember { mutableStateOf(false) }
    var showStorageSheet by remember { mutableStateOf(false) }
    var showSessionsSheet by remember { mutableStateOf(false) }
    var showGranularPrivacySheet by remember { mutableStateOf(false) }
    var showBusinessStudioSheet by remember { mutableStateOf(false) }
    var showAutoDownloadSheet by remember { mutableStateOf(false) }
    var showEncryptedBackupDialog by remember { mutableStateOf(false) }
    var showPowerToolsSheet by remember { mutableStateOf(false) }
    var showDeveloperSheet by remember { mutableStateOf(false) }
    val streakState = remember(context) { com.example.data.PersonalProductivityPrefs.getStreak(context) }
    val backupManager = remember(context) { ChatBackupManager(context) }
    val backupGmail = remember(user.email) { backupManager.getBackupGmail(user.email ?: "") }
    var backupSummary by remember { mutableStateOf(backupManager.getLastBackupSummary()) }

    val mediaPrefs = remember(context) { com.example.data.MediaPreferences(context) }
    var mediaConfig by remember { mutableStateOf(mediaPrefs.load()) }
    var pendingEncryptedRestorePass by remember { mutableStateOf<String?>(null) }

    val encryptedRestorePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val pass = pendingEncryptedRestorePass
        pendingEncryptedRestorePass = null
        if (uri != null && !pass.isNullOrBlank()) {
            scope.launch {
                val res = backupManager.restoreEncryptedBackupFromUri(uri, pass, appearanceConfig, onUpdateAppearance)
                snackbarHostState.showSnackbar(res.message)
            }
        }
    }

    val networkMonitor = remember(context) { AdaptiveNetworkMonitor(context) }
    val networkStatus by networkMonitor.status.collectAsState()
    DisposableEffect(Unit) {
        networkMonitor.start()
        onDispose { networkMonitor.stop() }
    }
    var crashReport by remember { mutableStateOf(CrashGuard.getLastCrashReport(context)) }

    fun saveAllFields(
        newName: String = displayName,
        newUsername: String = username,
        newPhone: String = phoneNumber,
        newInstagram: String = instagramHandle,
        newBio: String = bioStatus,
        newPhoto: String = photoUrl,
        newOnline: Boolean = showOnlineStatus,
        newReceipts: Boolean = showReadReceipts,
        feedbackMessage: String = "Saved!",
        closeEditSheetOnSuccess: Boolean = false
    ) {
        scope.launch {
            isSaving = true
            saveMessage = null
            try {
                onUpdateProfile(
                    newName,
                    newUsername,
                    newPhone,
                    newInstagram,
                    newBio,
                    newPhoto,
                    newOnline,
                    newReceipts,
                    newOnline
                )
                displayName = newName
                username = newUsername
                phoneNumber = newPhone
                instagramHandle = newInstagram
                bioStatus = newBio
                photoUrl = newPhoto
                showOnlineStatus = newOnline
                showReadReceipts = newReceipts
                saveMessage = true to feedbackMessage
                if (closeEditSheetOnSuccess) {
                    showEditProfileSheet = false
                }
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
                        snackbarHostState.showSnackbar("Profile photo updated!")
                    } else {
                        snackbarHostState.showSnackbar("Could not process image. Choose a smaller photo.")
                    }
                } catch (e: Exception) {
                    snackbarHostState.showSnackbar("Photo upload failed: ${e.localizedMessage ?: "Network error"}")
                } finally {
                    isUpdatingPhoto = false
                }
            }
        }
    }

    val idHandle = username.ifBlank { user.email?.substringBefore("@") ?: user.uid.take(8) }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ChatWaveMainHeader(
                title = strings.profileTitle,
                subtitle = "@$idHandle",
                showLiveDot = showOnlineStatus,
                actions = {
                    HeaderFrostedIconButton(
                        onClick = { showQrPassDialog = true },
                        contentDescription = "My QR Code",
                        modifier = Modifier.testTag("profile_qr_button")
                    ) {
                        Icon(Icons.Default.QrCode2, contentDescription = "My QR Code")
                    }
                    HeaderFrostedIconButton(
                        onClick = { showEditProfileSheet = true },
                        contentDescription = strings.editProfile
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = strings.editProfile)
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
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Flagship Aurora Glass Hero Profile Card
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    shadowElevation = 14.dp,
                    border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.34f)),
                    color = Color.Transparent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        chatColors.heroGradientStart,
                                        chatColors.heroGradientEnd,
                                        Color(0xFF4F46E5)
                                    )
                                )
                            )
                            .padding(20.dp)
                    ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
                                                contentDescription = "Change Profile Photo",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = displayName.ifBlank { "ChatWave User" },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "@$idHandle",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.92f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = bioStatus.ifBlank { "Available on ChatWave" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.85f),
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
                                onClick = { showEditProfileSheet = true },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.24f),
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("open_edit_profile_button")
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.editProfile, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                            }
                            FilledTonalButton(
                                onClick = { showAvatarSheet = true },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.20f),
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("change_dp_cta_button")
                            ) {
                                Icon(Icons.Default.PhotoCamera, contentDescription = "Change DP", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("DP", maxLines = 1, fontWeight = FontWeight.Bold)
                            }
                            FilledTonalButton(
                                onClick = { showQrPassDialog = true },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.20f),
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = "QR Pass", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("QR", maxLines = 1, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    }
                }

                // Group 1: Appearance, Language & Sounds
                SettingsSectionGroup(title = strings.settingsAppearance) {
                    val isDarkEnabled = appearanceConfig.darkMode == DarkModeOption.DARK ||
                        (appearanceConfig.darkMode == DarkModeOption.SYSTEM && chatColors.isDark)

                    SettingsNavigationRow(
                        icon = Icons.Default.DarkMode,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = strings.darkTheme,
                        trailing = {
                            Switch(
                                checked = isDarkEnabled,
                                onCheckedChange = { enabled ->
                                    onUpdateAppearance(
                                        appearanceConfig.copy(darkMode = if (enabled) DarkModeOption.DARK else DarkModeOption.LIGHT)
                                    )
                                }
                            )
                        },
                        onClick = {
                            onUpdateAppearance(
                                appearanceConfig.copy(darkMode = if (!isDarkEnabled) DarkModeOption.DARK else DarkModeOption.LIGHT)
                            )
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Translate, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(strings.appLanguage, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = appLanguage == "en",
                                onClick = { onChangeLanguage("en") },
                                label = { Text("EN") }
                            )
                            FilterChip(
                                selected = appLanguage == "bn",
                                onClick = { onChangeLanguage("bn") },
                                label = { Text("বাংলা") }
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.Palette,
                        iconTint = Color(0xFF8B5CF6),
                        title = strings.themeWallpaper,
                        subtitle = "${appearanceConfig.themePreset.title} • ${appearanceConfig.wallpaperStyle.label}",
                        testTagName = "open_theme_studio_card",
                        onClick = onOpenThemeStudio
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.NotificationsActive,
                        iconTint = Color(0xFFEC4899),
                        title = strings.soundsNotifications,
                        subtitle = "${notifSettings.soundPreset.label} • ${notifSettings.ringtonePreset.label}",
                        testTagName = "open_notification_studio_card",
                        onClick = onOpenNotificationStudio
                    )
                }

                // Group 2: Privacy, Security & Vault
                SettingsSectionGroup(title = strings.settingsPrivacy) {
                    SettingsNavigationRow(
                        icon = Icons.Default.Lock,
                        iconTint = Color(0xFF10B981),
                        title = strings.privacyLock,
                        subtitle = when {
                            isAppLockEnabled && isBiometricEnabled -> "PIN + Fingerprint / Face"
                            isAppLockEnabled -> "4-Digit PIN active"
                            else -> "Off • Tap to set lock"
                        },
                        badgeText = if (isAppLockEnabled) "ON" else "OFF",
                        trailing = {
                            if (isAppLockEnabled) {
                                TextButton(onClick = onLockNow) {
                                    Text("Lock", fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Icon(Icons.Default.ChevronRight, contentDescription = strings.privacyLock, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        onClick = { showPinSetupDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.DoneAll,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = strings.readReceipts,
                        subtitle = if (showReadReceipts) "Others see blue read ticks" else "Hidden (Stealth reading)",
                        trailing = {
                            Switch(
                                checked = showReadReceipts,
                                onCheckedChange = { enabled ->
                                    saveAllFields(
                                        newReceipts = enabled,
                                        feedbackMessage = if (enabled) "Read Receipts enabled" else "Stealth Unseen Mode enabled"
                                    )
                                },
                                modifier = Modifier.testTag("read_receipts_switch")
                            )
                        },
                        onClick = {
                            val next = !showReadReceipts
                            saveAllFields(
                                newReceipts = next,
                                feedbackMessage = if (next) "Read Receipts enabled" else "Stealth Unseen Mode enabled"
                            )
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.Visibility,
                        iconTint = Color(0xFF0EA5E9),
                        title = strings.onlineStatus,
                        subtitle = if (showOnlineStatus) "Online dot & last seen visible" else "Online status hidden",
                        trailing = {
                            Switch(
                                checked = showOnlineStatus,
                                onCheckedChange = { enabled ->
                                    saveAllFields(
                                        newOnline = enabled,
                                        feedbackMessage = if (enabled) "Online status visible" else "Online status hidden"
                                    )
                                }
                            )
                        },
                        onClick = {
                            val next = !showOnlineStatus
                            saveAllFields(
                                newOnline = next,
                                feedbackMessage = if (next) "Online status visible" else "Online status hidden"
                            )
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.Bookmark,
                        iconTint = Color(0xFF0284C7),
                        title = strings.savedVaultTitle,
                        subtitle = "Private notes, voice memos & links",
                        testTagName = "open_saved_vault_card",
                        onClick = onOpenSavedVault
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.Devices,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = strings.activeDevices,
                        subtitle = "${deviceSessions.size.coerceAtLeast(1)} active • Link Web/Desktop via QR",
                        testTagName = "open_sessions_card",
                        onClick = { showSessionsSheet = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.Tune,
                        iconTint = Color(0xFF0EA5E9),
                        title = strings.granularPrivacyTitle,
                        subtitle = strings.granularPrivacySubtitle,
                        testTagName = "open_granular_privacy_card",
                        onClick = { showGranularPrivacySheet = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.Storefront,
                        iconTint = Color(0xFFF59E0B),
                        title = strings.businessStudioTitle,
                        subtitle = if (currentUserProfile?.businessAccount == true) {
                            "${currentUserProfile.catalogItems.size} catalog items • Auto-reply ready"
                        } else {
                            "Product Catalog, Orders & Away Auto-Reply"
                        },
                        testTagName = "open_business_studio_card",
                        onClick = { showBusinessStudioSheet = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.WifiTethering,
                        iconTint = Color(0xFF10B981),
                        title = strings.wifiDirectTitle,
                        subtitle = strings.wifiDirectSubtitle,
                        testTagName = "open_profile_wifi_direct_card",
                        onClick = onOpenWifiDirect
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.Security,
                        iconTint = Color(0xFF059669),
                        title = strings.screenShieldTitle,
                        subtitle = strings.screenShieldSubtitle,
                        testTagName = "screen_shield_row",
                        trailing = {
                            Switch(
                                checked = isScreenSecurityEnabled,
                                onCheckedChange = { onToggleScreenSecurity(it) },
                                modifier = Modifier.testTag("screen_shield_switch")
                            )
                        },
                        onClick = { onToggleScreenSecurity(!isScreenSecurityEnabled) }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.PrivacyTip,
                        iconTint = Color(0xFF6366F1),
                        title = strings.incognitoPreviewTitle,
                        subtitle = strings.incognitoPreviewSubtitle,
                        testTagName = "incognito_preview_row",
                        trailing = {
                            Switch(
                                checked = isIncognitoPreviewEnabled,
                                onCheckedChange = { onToggleIncognitoPreview() },
                                modifier = Modifier.testTag("incognito_preview_switch")
                            )
                        },
                        onClick = onToggleIncognitoPreview
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.DoNotDisturbOn,
                        iconTint = Color(0xFFF59E0B),
                        title = strings.focusModeTitle,
                        subtitle = strings.focusModeSubtitle,
                        testTagName = "focus_mode_row",
                        trailing = {
                            Switch(
                                checked = isFocusModeEnabled,
                                onCheckedChange = { onToggleFocusMode() },
                                modifier = Modifier.testTag("focus_mode_switch")
                            )
                        },
                        onClick = onToggleFocusMode
                    )
                }

                // Group 3: Data, Backup & App
                SettingsSectionGroup(title = strings.settingsDataBackup) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.DataSaverOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(strings.dataSaverTitle, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${networkStatus.transportLabel} • ${networkStatus.effectiveTier.shortBadge}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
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
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.CloudDownload,
                        iconTint = Color(0xFF0284C7),
                        title = strings.autoDownloadTitle,
                        subtitle = strings.autoDownloadSubtitle,
                        testTagName = "open_auto_download_card",
                        onClick = { showAutoDownloadSheet = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.EnhancedEncryption,
                        iconTint = Color(0xFF059669),
                        title = strings.encryptedBackupTitle,
                        subtitle = strings.encryptedBackupSubtitle,
                        testTagName = "open_encrypted_backup_card",
                        onClick = { showEncryptedBackupDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.Backup,
                        iconTint = Color(0xFFEA4335),
                        title = strings.gmailBackupTitle,
                        subtitle = if (backupGmail.isNotBlank()) "$backupGmail • $backupSummary" else backupSummary,
                        testTagName = "open_gmail_backup_card",
                        onClick = { showBackupSheet = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.SdStorage,
                        iconTint = Color(0xFF8B5CF6),
                        title = strings.storageManager,
                        subtitle = "Offline database, temp media & voice cache",
                        testTagName = "open_storage_manager_card",
                        onClick = { showStorageSheet = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.SystemUpdate,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = strings.appUpdatesTitle,
                        subtitle = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        badgeText = if (hasUpdateAvailable) "NEW" else null,
                        testTagName = "open_app_updates_card",
                        onClick = onOpenUpdateSheet
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = if (crashReport.isNullOrBlank()) Icons.Default.HealthAndSafety else Icons.Default.BugReport,
                        iconTint = if (crashReport.isNullOrBlank()) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                        title = strings.appHealthTitle,
                        subtitle = if (crashReport.isNullOrBlank()) "Healthy • No issues" else "Crash log captured • Tap to view",
                        onClick = { showCrashDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    SettingsNavigationRow(
                        icon = Icons.Default.AutoAwesomeMosaic,
                        iconTint = Color(0xFF6366F1),
                        title = "Power Tools Hub (23 Pro Tools)",
                        subtitle = "🔥 ${streakState.currentStreak}-day streak • Expense, Habits, BMI, GST, Focus, EMI, QR",
                        badgeText = "PRO",
                        testTagName = "open_power_tools_card",
                        onClick = { showPowerToolsSheet = true }
                    )
                }

                // Stylish Gradient Developer Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF008069), Color(0xFF0F766E), Color(0xFF1E3A8A))
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(22.dp))
                        .clickable { showDeveloperSheet = true }
                        .padding(16.dp)
                        .testTag("open_developer_card")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.22f),
                                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.55f)),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("PB", color = Color.White, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Developed by ${com.example.util.DeveloperInfo.NAME}", color = Color.White, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium)
                                Text(com.example.util.DeveloperInfo.EMAIL, color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(com.example.util.DeveloperInfo.PHONE_DISPLAY, color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { com.example.util.DeveloperInfo.dialDeveloper(context) },
                                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = 0.22f), contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp)); Text("Call", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = { com.example.util.DeveloperInfo.emailDeveloper(context) },
                                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = 0.22f), contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp)); Text("Email", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = { com.example.util.DeveloperInfo.shareDeveloperCard(context) },
                                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = 0.22f), contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp)); Text("Share", maxLines = 1)
                            }
                        }
                    }
                }

                // Quick Share & Web Tools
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
                            SocialBridge.shareTextEverywhere(
                                context,
                                "Hey! Add me on ChatWave (@$idHandle) for HD calls, voice notes & chats!",
                                "Invite Friends to ChatWave"
                            )
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Invite Friends", maxLines = 1)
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

    if (showEditProfileSheet) {
        EditProfileSheet(
            displayName = displayName,
            username = username,
            phoneNumber = phoneNumber,
            instagramHandle = instagramHandle,
            bioStatus = bioStatus,
            isSaving = isSaving,
            saveMessage = saveMessage,
            onSave = { name, handle, phone, ig, bio ->
                saveAllFields(
                    newName = name,
                    newUsername = handle,
                    newPhone = phone,
                    newInstagram = ig,
                    newBio = bio,
                    feedbackMessage = "Profile saved!",
                    closeEditSheetOnSuccess = true
                )
            },
            onDismiss = { showEditProfileSheet = false }
        )
    }

    if (showAvatarSheet) {
        AvatarPickerSheet(
            displayName = displayName,
            photoUrl = photoUrl,
            googleDefaultPhoto = googleDefaultPhoto,
            isUpdatingPhoto = isUpdatingPhoto,
            onPickGallery = {
                avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onPreviewFullDp = {
                showAvatarSheet = false
                showDpPreview = true
            },
            onSelectPreset = { presetId, label ->
                photoUrl = presetId
                showAvatarSheet = false
                saveAllFields(newPhoto = presetId, feedbackMessage = "$label Avatar applied!")
            },
            onRestoreGoogleDp = {
                photoUrl = googleDefaultPhoto
                showAvatarSheet = false
                saveAllFields(newPhoto = googleDefaultPhoto, feedbackMessage = "Restored Google Photo DP!")
            },
            onRemoveDp = {
                photoUrl = ""
                showAvatarSheet = false
                saveAllFields(newPhoto = "", feedbackMessage = "Switched to Monogram DP")
            },
            onDismiss = { showAvatarSheet = false }
        )
    }

    if (showDpPreview) {
        FullDpPreviewDialog(
            displayName = displayName,
            photoUrl = photoUrl,
            onDismiss = { showDpPreview = false }
        )
    }

    if (showQrPassDialog) {
        QrDigitalPassDialog(
            displayName = displayName,
            idHandle = idHandle,
            photoUrl = photoUrl,
            onCopyId = {
                scope.launch { snackbarHostState.showSnackbar("Copied @$idHandle") }
            },
            onOpenQrScanner = {
                showQrPassDialog = false
                onOpenQrScanner()
            },
            onDismiss = { showQrPassDialog = false }
        )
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
            onFeedback = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            onDismiss = { showStorageSheet = false }
        )
    }

    if (showSessionsSheet) {
        DeviceSessionsSheet(
            deviceSessions = deviceSessions,
            currentDeviceId = currentDeviceId,
            desktopWebState = desktopWebState,
            onStartDesktopWeb = onStartDesktopWeb,
            onStopDesktopWeb = onStopDesktopWeb,
            onRevokeSession = onRevokeSession,
            onLinkByCode = onLinkWebByCode,
            onOpenQrScanner = onOpenQrScanner,
            onDismiss = { showSessionsSheet = false }
        )
    }

    if (showGranularPrivacySheet) {
        val base = currentUserProfile ?: UserProfile(uid = user.uid, name = displayName)
        GranularPrivacySheet(
            currentProfile = base,
            onSavePrivacy = { lastSeen, photo, bio, statusVis ->
                scope.launch {
                    onUpdateExtendedProfile(
                        base.copy(
                            lastSeenVisibility = lastSeen,
                            photoVisibility = photo,
                            bioVisibility = bio,
                            statusVisibility = statusVis
                        )
                    )
                    snackbarHostState.showSnackbar("Privacy rules updated!")
                }
            },
            onDismiss = { showGranularPrivacySheet = false }
        )
    }

    if (showBusinessStudioSheet) {
        val base = currentUserProfile ?: UserProfile(uid = user.uid, name = displayName)
        BusinessStudioSheet(
            currentProfile = base,
            onSaveBusiness = { enabled, cat, greeting, awayMsg, awayEn, catalog ->
                scope.launch {
                    onUpdateExtendedProfile(
                        base.copy(
                            businessAccount = enabled,
                            businessCategory = cat,
                            businessGreeting = greeting,
                            businessAwayMessage = awayMsg,
                            awayReplyEnabled = awayEn,
                            catalogItems = catalog
                        )
                    )
                    snackbarHostState.showSnackbar("Business Studio saved!")
                }
            },
            onDismiss = { showBusinessStudioSheet = false }
        )
    }

    if (showBackupSheet) {
        GmailBackupSheet(
            userUid = user.uid,
            userName = displayName,
            backupManager = backupManager,
            initialGmail = backupGmail,
            initialSummary = backupSummary,
            appearanceConfig = appearanceConfig,
            chatsForBackup = chatsForBackup,
            chatRepository = chatRepository,
            onUpdateAppearance = onUpdateAppearance,
            onBackupUpdated = { summary, _ -> backupSummary = summary },
            onFeedback = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            onDismiss = { showBackupSheet = false }
        )
    }

    if (showAutoDownloadSheet) {
        com.example.ui.components.AutoDownloadSettingsSheet(
            current = mediaConfig,
            onSave = { updated ->
                mediaPrefs.save(updated)
                mediaConfig = updated
                scope.launch { snackbarHostState.showSnackbar("Auto-download & voice DSP saved!") }
            },
            onDismiss = { showAutoDownloadSheet = false }
        )
    }

    if (showEncryptedBackupDialog) {
        com.example.ui.components.EncryptedBackupDialog(
            onDismiss = { showEncryptedBackupDialog = false },
            onCreateEncrypted = { pass ->
                val repo = chatRepository
                if (repo == null) {
                    scope.launch { snackbarHostState.showSnackbar("Backup repository unavailable") }
                    return@EncryptedBackupDialog
                }
                scope.launch {
                    val res = backupManager.createEncryptedBackup(
                        uid = user.uid,
                        userName = displayName,
                        gmailEmail = backupGmail,
                        passphrase = pass,
                        appearance = appearanceConfig,
                        chats = chatsForBackup,
                        chatRepository = repo
                    )
                    if (res.success) {
                        backupSummary = backupManager.getLastBackupSummary()
                        res.backupFile?.let { backupManager.shareBackupViaGmail(it, backupGmail) }
                    }
                    snackbarHostState.showSnackbar(res.message)
                }
            },
            onPickEncryptedToRestore = { pass ->
                pendingEncryptedRestorePass = pass
                encryptedRestorePicker.launch(arrayOf("*/*"))
            }
        )
    }

    if (showPowerToolsSheet) {
        com.example.ui.components.PowerToolsSuiteSheet(
            onDismiss = { showPowerToolsSheet = false },
            onFeedback = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
        )
    }

    if (showDeveloperSheet) {
        com.example.ui.components.AboutDeveloperSheet(
            onDismiss = { showDeveloperSheet = false }
        )
    }

    if (showCrashDialog) {
        CrashDiagnosticsDialog(
            crashReport = crashReport,
            onCleared = {
                crashReport = null
                showCrashDialog = false
            },
            onDismiss = { showCrashDialog = false }
        )
    }
}
