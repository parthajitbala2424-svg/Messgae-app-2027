package com.example.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Visibility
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
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.NotificationSettingsConfig
import com.example.model.UserProfile
import com.example.ui.components.ChatWaveMainHeader
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.components.SetupAppLockDialog
import com.example.ui.components.UserAvatar
import com.example.ui.theme.AppAppearanceConfig
import com.example.ui.theme.DarkModeOption
import com.example.ui.theme.LocalChatWaveColors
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
    onEnableAppLock: (String) -> Unit = {},
    onDisableAppLock: () -> Unit = {},
    onOpenSavedVault: () -> Unit = {},
    onUpdateProfile: suspend (
        name: String,
        username: String,
        phone: String,
        instagram: String,
        bio: String,
        online: Boolean,
        showReadReceipts: Boolean,
        showOnlineStatus: Boolean
    ) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var displayName by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.name ?: user.displayName ?: "") }
    var username by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.username ?: "") }
    var phoneNumber by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.phoneNumber ?: "") }
    var instagramHandle by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.instagramHandle ?: "") }
    var bioStatus by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.status ?: "Hey there! I am using ChatWave.") }
    var showOnlineStatus by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.showOnlineStatus ?: true) }
    var showReadReceipts by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.showReadReceipts ?: true) }
    var isSaving by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf<String?>(null) }
    var showPinSetupDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val chatColors = LocalChatWaveColors.current

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ChatWaveMainHeader(
                title = "Profile & Studio",
                subtitle = "Privacy, Themes & Sound Engine",
                actions = {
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
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Gradient Profile Hero Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd))
                    )
                    .padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    UserAvatar(
                        name = displayName.ifBlank { "ChatWave User" },
                        photoUrl = user.photoUrl?.toString() ?: "",
                        size = 76.dp,
                        isOnline = showOnlineStatus
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName.ifBlank { "ChatWave User" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        if (username.isNotBlank()) {
                            Text(
                                text = "@$username",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        }
                        Text(
                            text = user.email ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                }
            }

            // Theme Studio Launcher Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenThemeStudio)
                    .testTag("open_theme_studio_card"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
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
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Theme Studio • ${appearanceConfig.themePreset.title}",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${appearanceConfig.wallpaperStyle.label} • ${appearanceConfig.bubbleStyle.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Customize")
                }
            }

            // Saved Vault, Web Links & Invite Quick Row
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSavedVault)
                    .testTag("open_saved_vault_card"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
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
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Personal Saved Cloud Vault",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Store private notes, voice memos, links & important files",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Open Saved Vault")
                }
            }

            // Web Links & Invite Card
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
                            "Hey! Add me on ChatWave (@$handle) for instant chats, polls, voice notes & AI tools!",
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

            // Notification & Sound Studio Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenNotificationStudio)
                    .testTag("open_notification_studio_card"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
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
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Notifications & Sound Studio",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Chime: ${notifSettings.soundPreset.label} • Ring: ${notifSettings.ringtonePreset.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Configure Sounds")
                }
            }

            // App Updates & GitHub Release Sync Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenUpdateSheet)
                    .testTag("open_app_updates_card"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (hasUpdateAvailable) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                )
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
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
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasUpdateAvailable) "New App Update Available!" else "App Updates & Version",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • Auto-sync from GitHub",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (hasUpdateAvailable) {
                        Badge { Text("NEW") }
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Check Updates")
                }
            }

            // Quick Display & Seen/Unseen Privacy Toggles Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp)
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
                            Text("Dark Theme", fontWeight = FontWeight.Medium)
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
                            Icon(Icons.Default.DoneAll, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("Read Receipts (Seen / Unseen)", fontWeight = FontWeight.Medium)
                                Text(
                                    text = if (showReadReceipts) "Others can see when you read messages" else "Stealth mode: read without sending Seen ticks",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = showReadReceipts,
                            onCheckedChange = { enabled ->
                                showReadReceipts = enabled
                                scope.launch {
                                    onUpdateProfile(displayName, username, phoneNumber, instagramHandle, bioStatus, showOnlineStatus, enabled, showOnlineStatus)
                                }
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
                                Text("Show Online & Last Seen", fontWeight = FontWeight.Medium)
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
                                scope.launch {
                                    onUpdateProfile(displayName, username, phoneNumber, instagramHandle, bioStatus, enabled, showReadReceipts, enabled)
                                }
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
                                Text("Privacy App Lock (4-Digit PIN)", fontWeight = FontWeight.Medium)
                                Text(
                                    text = if (isAppLockEnabled) "Enabled • Tap to change or disable PIN" else "Off • Tap to set a 4-digit security PIN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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

            // Account Details Editor
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp)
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
                    Button(
                        onClick = {
                            scope.launch {
                                isSaving = true
                                saveMessage = null
                                onUpdateProfile(displayName, username, phoneNumber, instagramHandle, bioStatus, showOnlineStatus, showReadReceipts, showOnlineStatus)
                                isSaving = false
                                saveMessage = "Profile updated!"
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
                    if (saveMessage != null) {
                        Text(saveMessage!!, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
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
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Sign Out")
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sign Out", fontWeight = FontWeight.Bold)
            }
        }
        }
    }

    if (showPinSetupDialog) {
        SetupAppLockDialog(
            currentlyEnabled = isAppLockEnabled,
            onEnablePin = onEnableAppLock,
            onDisablePin = onDisableAppLock,
            onDismiss = { showPinSetupDialog = false }
        )
    }
}
