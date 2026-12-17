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
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Share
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
import com.example.model.UserProfile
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
    onUpdateAppearance: (AppAppearanceConfig) -> Unit,
    onOpenThemeStudio: () -> Unit,
    onOpenWebLinks: () -> Unit,
    onUpdateProfile: suspend (name: String, username: String, phone: String, instagram: String, bio: String, online: Boolean) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var displayName by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.name ?: user.displayName ?: "") }
    var username by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.username ?: "") }
    var phoneNumber by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.phoneNumber ?: "") }
    var instagramHandle by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.instagramHandle ?: "") }
    var bioStatus by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.status ?: "Hey there! I am using ChatWave.") }
    var onlineVisible by remember(currentUserProfile) { mutableStateOf(currentUserProfile?.online ?: true) }
    var isSaving by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val chatColors = LocalChatWaveColors.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Profile & Studio", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onOpenThemeStudio) {
                        Icon(Icons.Default.Palette, contentDescription = "Open Theme Studio")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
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
                        isOnline = onlineVisible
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

            // Quick Display Toggles Card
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Show Online Status", fontWeight = FontWeight.Medium)
                        }
                        Switch(
                            checked = onlineVisible,
                            onCheckedChange = { enabled ->
                                onlineVisible = enabled
                                scope.launch {
                                    onUpdateProfile(displayName, username, phoneNumber, instagramHandle, bioStatus, enabled)
                                }
                            }
                        )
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
                                onUpdateProfile(displayName, username, phoneNumber, instagramHandle, bioStatus, onlineVisible)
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
