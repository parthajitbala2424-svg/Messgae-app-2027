package com.example.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ChatDashboardMetrics
import com.example.data.CustomChatFolder
import com.example.model.ChatThread
import com.example.model.StatusStory
import com.example.model.UserProfile
import com.example.ui.components.AuroraGlassCard
import com.example.ui.components.AuroraGradientIconOrb
import com.example.ui.components.BentoGradientCard
import com.example.ui.components.BentoPalette
import com.example.ui.components.BentoRowTile
import com.example.ui.components.BentoStatTile
import com.example.ui.components.ChatWaveMainHeader
import com.example.ui.components.ExternalChannel
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.components.LivePulseDot
import com.example.ui.components.UserAvatar
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.AppReleaseInfo
import com.example.util.InAppUpdateDownloader
import com.example.util.LocalAppStrings
import com.example.util.UpdateDownloadState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

private enum class ChatFolder(val label: String) {
    ALL("All"),
    UNREAD("Unseen"),
    GROUPS("Groups"),
    PINNED("Pinned"),
    ARCHIVED("Archived")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatListScreen(
    currentUserId: String,
    chats: List<ChatThread>,
    allUsers: List<UserProfile>,
    statuses: List<StatusStory>,
    readReceiptsEnabled: Boolean,
    onChatClick: (ChatThread, String) -> Unit,
    onStartAiChat: () -> Unit,
    onSearchUser: suspend (String) -> List<UserProfile>,
    onStartDirectChat: suspend (UserProfile) -> Unit,
    onCreateGroupChat: suspend (String, List<UserProfile>) -> Unit,
    onTogglePinChat: suspend (String, Boolean) -> Unit,
    onToggleMuteChat: suspend (String, Boolean) -> Unit,
    onToggleArchiveChat: suspend (String, Boolean) -> Unit,
    onMarkChatUnread: suspend (String) -> Unit,
    onMarkChatRead: suspend (String) -> Unit,
    onStartCall: suspend (UserProfile, String) -> Unit,
    onOpenStatusTab: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    onOpenNotificationStudio: () -> Unit,
    onOpenSocialBridge: (ExternalChannel) -> Unit,
    onOpenWebLinks: () -> Unit,
    availableUpdate: AppReleaseInfo? = null,
    onOpenUpdateSheet: () -> Unit = {},
    onDownloadUpdate: (url: String, versionName: String) -> Unit = { _, _ -> },
    onToggleReadReceipts: () -> Unit = {},
    onOpenMeetings: () -> Unit = {},
    onOpenAiStudio: () -> Unit = {},
    onOpenSavedVault: () -> Unit = {},
    customFolders: List<CustomChatFolder> = emptyList(),
    onSaveCustomFolder: (id: String?, name: String, chatIds: List<String>) -> Unit = { _, _, _ -> },
    onDeleteCustomFolder: (String) -> Unit = {},
    onOpenChannels: () -> Unit = {},
    onOpenQrScanner: () -> Unit = {},
    onPinChatShortcut: (ChatThread, String) -> Unit = { _, _ -> },
    lockedChatIds: Set<String> = emptySet(),
    isDecoyMode: Boolean = false,
    onToggleChatLock: (String) -> Unit = {},
    draftsMap: Map<String, String> = emptyMap(),
    incognitoPreviewEnabled: Boolean = false,
    onToggleIncognitoPreview: () -> Unit = {},
    isFocusModeEnabled: Boolean = false,
    onToggleFocusMode: () -> Unit = {},
    onGenerateUnreadBriefing: suspend () -> String = { "" },
    onMarkAllRead: suspend () -> Unit = {}
) {
    var searchFilter by remember { mutableStateOf("") }
    var isSearchActive by remember { mutableStateOf(false) }
    var selectedFolder by remember { mutableStateOf(ChatFolder.ALL) }
    var selectedCustomFolderId by remember { mutableStateOf<String?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var newFolderChatIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedChatIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBriefingDialog by remember { mutableStateOf(false) }
    var briefingText by remember { mutableStateOf("") }
    var isLoadingBriefing by remember { mutableStateOf(false) }

    var showNewChatDialog by remember { mutableStateOf(false) }
    var showGroupDialog by remember { mutableStateOf(false) }
    var showHeaderHubMenu by remember { mutableStateOf(false) }
    var showPowerToolsFromHome by remember { mutableStateOf(false) }
    var showDeveloperFromHome by remember { mutableStateOf(false) }
    var isFabMenuOpen by remember { mutableStateOf(false) }
    var actionTargetChat by remember { mutableStateOf<Pair<ChatThread, String>?>(null) }

    if (selectedChatIds.isNotEmpty()) {
        BackHandler { selectedChatIds = emptySet() }
    }

    var dialogSearchQuery by remember { mutableStateOf("") }
    var dialogResults by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }

    var groupName by remember { mutableStateOf("") }
    var selectedGroupMembers by remember { mutableStateOf<Set<String>>(emptySet()) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val chatColors = LocalChatWaveColors.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val downloadState by InAppUpdateDownloader.state.collectAsState()

    LaunchedEffect(availableUpdate?.versionName) {
        availableUpdate?.versionName?.let { ver ->
            InAppUpdateDownloader.checkAndSetExisting(context, ver)
        }
    }

    val usersById = remember(allUsers) { allUsers.associateBy { it.uid } }
    val onlineMap = remember(allUsers) { allUsers.associate { it.uid to (it.online && it.showOnlineStatus) } }
    val dashboardStats = remember(chats, allUsers, statuses, currentUserId, isDecoyMode, lockedChatIds) {
        ChatDashboardMetrics.compute(
            chats = chats,
            allUsers = allUsers,
            statuses = statuses,
            currentUserId = currentUserId,
            isDecoyMode = isDecoyMode,
            lockedChatIds = lockedChatIds
        )
    }
    val archivedCount = dashboardStats.archivedCount
    val unseenCount = dashboardStats.unreadChats

    val activeCustomFolder = remember(customFolders, selectedCustomFolderId) {
        customFolders.firstOrNull { it.id == selectedCustomFolderId }
    }

    val strings = LocalAppStrings.current
    val chatTimeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val filteredChats = remember(chats, usersById, searchFilter, selectedFolder, activeCustomFolder, currentUserId, isDecoyMode, lockedChatIds) {
        chats.filter { chat ->
            if (isDecoyMode && (chat.savedVault || chat.id in lockedChatIds)) return@filter false
            val isArchived = currentUserId in chat.archivedBy
            val folderMatch = if (activeCustomFolder != null) {
                !isArchived && chat.id in activeCustomFolder.chatIds
            } else {
                when (selectedFolder) {
                    ChatFolder.ALL -> !isArchived
                    ChatFolder.UNREAD -> !isArchived && (chat.unreadCounts[currentUserId] ?: 0) > 0
                    ChatFolder.GROUPS -> !isArchived && chat.group
                    ChatFolder.PINNED -> !isArchived && currentUserId in chat.pinnedBy
                    ChatFolder.ARCHIVED -> isArchived
                }
            }
            if (!folderMatch) return@filter false

            if (searchFilter.isBlank()) true
            else {
                val q = searchFilter.trim().lowercase()
                val otherUid = chat.participants.firstOrNull { it != currentUserId }
                val livePeer = otherUid?.let { usersById[it] }
                val title = when {
                    chat.aiChat -> "ChatWave AI"
                    chat.savedVault -> "Saved Vault"
                    chat.group -> chat.groupName
                    else -> livePeer?.name?.ifBlank { livePeer.username }
                        ?: chat.participantNames.entries.firstOrNull { it.key != currentUserId }?.value
                        ?: "Chat"
                }
                title.lowercase().contains(q) || chat.lastMessage.lowercase().contains(q)
            }
        }
    }

    val storyUsers = remember(statuses, allUsers) {
        statuses.distinctBy { it.userId }.take(12)
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (selectedChatIds.isNotEmpty()) {
                val selectedChatsSnapshot = chats.filter { it.id in selectedChatIds }
                ChatWaveMainHeader(
                    title = "${selectedChatIds.size} selected",
                    subtitle = "Tap chats to toggle • Batch actions",
                    navigationIcon = {
                        HeaderFrostedIconButton(
                            onClick = { selectedChatIds = emptySet() },
                            contentDescription = "Exit multi-select"
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    },
                    actions = {
                        HeaderFrostedIconButton(
                            onClick = {
                                val targets = selectedChatsSnapshot
                                selectedChatIds = emptySet()
                                scope.launch {
                                    val allPinned = targets.all { currentUserId in it.pinnedBy }
                                    targets.forEach { onTogglePinChat(it.id, allPinned) }
                                    snackbarHostState.showSnackbar(if (allPinned) "Unpinned ${targets.size} chats" else "Pinned ${targets.size} chats")
                                }
                            },
                            contentDescription = "Pin or unpin selected"
                        ) {
                            Icon(Icons.Default.PushPin, contentDescription = "Pin selected")
                        }
                        HeaderFrostedIconButton(
                            onClick = {
                                val targets = selectedChatsSnapshot
                                selectedChatIds = emptySet()
                                scope.launch {
                                    targets.forEach { onMarkChatRead(it.id) }
                                    snackbarHostState.showSnackbar("Marked ${targets.size} chats read")
                                }
                            },
                            contentDescription = "Mark selected read"
                        ) {
                            Icon(Icons.Default.DoneAll, contentDescription = "Mark read")
                        }
                        HeaderFrostedIconButton(
                            onClick = {
                                val targets = selectedChatsSnapshot
                                selectedChatIds = emptySet()
                                scope.launch {
                                    val allMuted = targets.all { currentUserId in it.mutedBy }
                                    targets.forEach { onToggleMuteChat(it.id, allMuted) }
                                    snackbarHostState.showSnackbar(if (allMuted) "Unmuted ${targets.size} chats" else "Muted ${targets.size} chats")
                                }
                            },
                            contentDescription = "Mute or unmute selected"
                        ) {
                            Icon(Icons.Default.NotificationsOff, contentDescription = "Mute selected")
                        }
                        HeaderFrostedIconButton(
                            onClick = {
                                val targets = selectedChatsSnapshot
                                selectedChatIds = emptySet()
                                scope.launch {
                                    val allArchived = targets.all { currentUserId in it.archivedBy }
                                    targets.forEach { onToggleArchiveChat(it.id, allArchived) }
                                    snackbarHostState.showSnackbar(if (allArchived) "Unarchived ${targets.size} chats" else "Archived ${targets.size} chats")
                                }
                            },
                            contentDescription = "Archive or unarchive selected"
                        ) {
                            Icon(Icons.Default.Archive, contentDescription = "Archive selected")
                        }
                    }
                )
            } else if (isSearchActive) {
                ChatWaveMainHeader(
                    title = "Search Chats",
                    navigationIcon = {
                        HeaderFrostedIconButton(
                            onClick = {
                                isSearchActive = false
                                searchFilter = ""
                            },
                            contentDescription = "Close Search"
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close Search")
                        }
                    },
                    bottomContent = {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TextField(
                                value = searchFilter,
                                onValueChange = { searchFilter = it },
                                placeholder = { Text("Search chats or messages...", color = Color.White.copy(alpha = 0.72f)) },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    cursorColor = Color.White,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                )
            } else {
                val onlineCount = dashboardStats.onlineCount
                val headerBadge = when {
                    isFocusModeEnabled && !readReceiptsEnabled -> "Focus • Stealth"
                    isFocusModeEnabled -> "Focus"
                    !readReceiptsEnabled -> "Stealth"
                    else -> null
                }
                ChatWaveMainHeader(
                    title = strings.appTitle,
                    subtitle = ChatDashboardMetrics.formatPulseSubtitle(dashboardStats),
                    badgeText = headerBadge,
                    showLiveDot = onlineCount > 0,
                    actions = {
                        HeaderFrostedIconButton(
                            onClick = { isSearchActive = true },
                            contentDescription = "Search Chats",
                            modifier = Modifier.testTag("search_chats_button")
                        ) {
                            Icon(Icons.Default.Search, contentDescription = "Search Chats")
                        }
                        HeaderFrostedIconButton(
                            onClick = { showGroupDialog = true },
                            contentDescription = "Create Group",
                            modifier = Modifier.testTag("new_group_button")
                        ) {
                            Icon(Icons.Default.GroupAdd, contentDescription = "Create Group")
                        }
                        Box {
                            HeaderFrostedIconButton(
                                onClick = { showHeaderHubMenu = true },
                                contentDescription = "More Studio & Controls",
                                modifier = Modifier.testTag("chatlist_hub_menu_button")
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = "Studio & Controls")
                            }
                            DropdownMenu(
                                expanded = showHeaderHubMenu,
                                onDismissRequest = { showHeaderHubMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(strings.aiSuperStudioTitle) },
                                    leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                    onClick = { showHeaderHubMenu = false; onOpenAiStudio() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Theme Studio") },
                                    leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
                                    onClick = { showHeaderHubMenu = false; onOpenThemeStudio() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sounds & Alerts") },
                                    leadingIcon = { Icon(Icons.Default.NotificationsActive, contentDescription = null) },
                                    onClick = { showHeaderHubMenu = false; onOpenNotificationStudio() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Meetings & Video Rooms") },
                                    leadingIcon = { Icon(Icons.Default.Groups, contentDescription = null) },
                                    onClick = { showHeaderHubMenu = false; onOpenMeetings() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Scan QR Code ID") },
                                    leadingIcon = { Icon(Icons.Default.QrCodeScanner, contentDescription = null) },
                                    onClick = { showHeaderHubMenu = false; onOpenQrScanner() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Web Links Hub") },
                                    leadingIcon = { Icon(Icons.Default.Language, contentDescription = null) },
                                    onClick = { showHeaderHubMenu = false; onOpenWebLinks() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Power Tools Hub (23 Pro Tools)") },
                                    leadingIcon = { Icon(Icons.Default.AutoAwesomeMosaic, contentDescription = null) },
                                    onClick = { showHeaderHubMenu = false; showPowerToolsFromHome = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("About Developer (${com.example.util.DeveloperInfo.NAME})") },
                                    leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) },
                                    onClick = { showHeaderHubMenu = false; showDeveloperFromHome = true }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (incognitoPreviewEnabled) "Show Chat Previews" else strings.incognitoPreviewTitle) },
                                    leadingIcon = {
                                        Icon(
                                            if (incognitoPreviewEnabled) Icons.Default.Visibility else Icons.Default.PrivacyTip,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = { showHeaderHubMenu = false; onToggleIncognitoPreview() }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (readReceiptsEnabled) "Enable Stealth Unseen" else "Disable Stealth Mode") },
                                    leadingIcon = {
                                        Icon(
                                            if (readReceiptsEnabled) Icons.Default.VisibilityOff else Icons.Default.DoneAll,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = { showHeaderHubMenu = false; onToggleReadReceipts() }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isFocusModeEnabled) "Disable Focus Mode" else strings.focusModeTitle) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.DoNotDisturbOn,
                                            contentDescription = null,
                                            tint = if (isFocusModeEnabled) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = { showHeaderHubMenu = false; onToggleFocusMode() }
                                )
                                DropdownMenuItem(
                                    text = { Text("App Updates & Sync") },
                                    leadingIcon = { Icon(Icons.Default.SystemUpdate, contentDescription = null) },
                                    onClick = { showHeaderHubMenu = false; onOpenUpdateSheet() }
                                )
                            }
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isFabMenuOpen) {
                    SmallFloatingActionButton(
                        onClick = { isFabMenuOpen = false; onStartAiChat() },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.testTag("ai_assistant_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(strings.quickAiLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                    SmallFloatingActionButton(
                        onClick = { isFabMenuOpen = false; onOpenMeetings() },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(strings.quickMeetingLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                    SmallFloatingActionButton(
                        onClick = { isFabMenuOpen = false; showGroupDialog = true },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(strings.newGroup, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                    SmallFloatingActionButton(
                        onClick = { isFabMenuOpen = false; showNewChatDialog = true },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(strings.newChat, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallFloatingActionButton(
                        onClick = { isFabMenuOpen = !isFabMenuOpen },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Icon(
                            if (isFabMenuOpen) Icons.Default.Close else Icons.Default.Bolt,
                            contentDescription = "Quick Actions"
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        shadowElevation = 12.dp,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                        color = Color.Transparent,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd)
                                )
                            )
                            .clickable {
                                isFabMenuOpen = false
                                showNewChatDialog = true
                            }
                            .testTag("new_chat_fab")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.AddComment, contentDescription = strings.newChat, tint = Color.White)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
            // Spotlight Omni-Search Bar & People Match when Search is active
            if (isSearchActive && searchFilter.isNotBlank()) {
                item(key = "spotlight_ai_search") {
                    val qTrim = searchFilter.trim()
                    val peopleMatches = remember(qTrim, allUsers) {
                        val ql = qTrim.lowercase().removePrefix("@")
                        allUsers.filter {
                            it.name.lowercase().contains(ql) || it.username.lowercase().contains(ql)
                        }.take(5)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    isSearchActive = false
                                    onOpenAiStudio()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Open ${strings.aiSuperStudioTitle}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Translate, polish or generate AI art for \"$qTrim\"",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(Icons.Default.NorthEast, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }

                        if (peopleMatches.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(peopleMatches, key = { "spot_${it.uid}" }) { person ->
                                    AssistChip(
                                        onClick = {
                                            isSearchActive = false
                                            searchFilter = ""
                                            scope.launch { onStartDirectChat(person) }
                                        },
                                        leadingIcon = {
                                            UserAvatar(
                                                name = person.name.ifBlank { person.username },
                                                photoUrl = person.photoUrl,
                                                size = 24.dp,
                                                isOnline = person.online
                                            )
                                        },
                                        label = { Text(person.name.ifBlank { "@${person.username}" }) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Flagship Colorful Bento Grid Dashboard
            item(key = "quick_actions_strip") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Row 1: Asymmetric Hero Bento (AI Copilot wide card + stacked Meet & Tools)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        BentoGradientCard(
                            title = strings.aiSuperStudioTitle,
                            subtitle = "Smart replies, live translate & AI art studio",
                            badge = "AI",
                            icon = Icons.Default.AutoAwesome,
                            startColor = BentoPalette.VioletStart,
                            endColor = BentoPalette.VioletEnd,
                            solidVibrant = true,
                            minHeight = 128.dp,
                            onClick = onOpenAiStudio,
                            modifier = Modifier
                                .weight(1.22f)
                                .testTag("ai_assistant_quick_pill")
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            BentoRowTile(
                                title = strings.quickMeetingLabel,
                                subtitle = "HD rooms",
                                icon = Icons.Default.Groups,
                                startColor = BentoPalette.CyanStart,
                                endColor = BentoPalette.CyanEnd,
                                onClick = onOpenMeetings,
                                modifier = Modifier.testTag("quick_meetings_button")
                            )
                            BentoRowTile(
                                title = "23 Tools",
                                subtitle = "Pro suite",
                                icon = Icons.Default.AutoAwesomeMosaic,
                                startColor = BentoPalette.CoralStart,
                                endColor = BentoPalette.CoralEnd,
                                onClick = { showPowerToolsFromHome = true },
                                modifier = Modifier.testTag("quick_power_tools_button")
                            )
                        }
                    }

                    // Row 2: 3-Column Colorful Quick Hub
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BentoGradientCard(
                            title = strings.quickSavedLabel,
                            subtitle = "Cloud vault",
                            icon = Icons.Default.Bookmark,
                            startColor = BentoPalette.EmeraldStart,
                            endColor = BentoPalette.EmeraldEnd,
                            minHeight = 84.dp,
                            onClick = onOpenSavedVault,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_saved_vault_button")
                        )
                        BentoGradientCard(
                            title = "Themes",
                            subtitle = "Aurora look",
                            icon = Icons.Default.Palette,
                            startColor = BentoPalette.AmberStart,
                            endColor = BentoPalette.AmberEnd,
                            minHeight = 84.dp,
                            onClick = onOpenThemeStudio,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_theme_studio_button")
                        )
                        BentoGradientCard(
                            title = strings.quickQrScanLabel,
                            subtitle = "Fast add",
                            icon = Icons.Default.QrCodeScanner,
                            startColor = BentoPalette.TealStart,
                            endColor = BentoPalette.TealEnd,
                            minHeight = 84.dp,
                            onClick = onOpenQrScanner,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_qr_scan_button")
                        )
                    }

                    // Row 3: Interactive Colorful Live Metrics Bento Strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BentoStatTile(
                            count = dashboardStats.totalActiveChats,
                            label = "Chats",
                            accent = BentoPalette.EmeraldStart,
                            isActive = selectedCustomFolderId == null && selectedFolder == ChatFolder.ALL,
                            onClick = {
                                selectedCustomFolderId = null
                                selectedFolder = ChatFolder.ALL
                            },
                            modifier = Modifier.weight(1f).testTag("bento_stat_all")
                        )
                        BentoStatTile(
                            count = dashboardStats.unreadChats,
                            label = "Unseen",
                            accent = BentoPalette.CoralStart,
                            isActive = selectedCustomFolderId == null && selectedFolder == ChatFolder.UNREAD,
                            onClick = {
                                selectedCustomFolderId = null
                                selectedFolder = ChatFolder.UNREAD
                            },
                            modifier = Modifier.weight(1f).testTag("bento_stat_unseen")
                        )
                        BentoStatTile(
                            count = dashboardStats.groupCount,
                            label = "Groups",
                            accent = BentoPalette.IndigoStart,
                            isActive = selectedCustomFolderId == null && selectedFolder == ChatFolder.GROUPS,
                            onClick = {
                                selectedCustomFolderId = null
                                selectedFolder = ChatFolder.GROUPS
                            },
                            modifier = Modifier.weight(1f).testTag("bento_stat_groups")
                        )
                        BentoStatTile(
                            count = dashboardStats.pinnedCount,
                            label = "Pinned",
                            accent = BentoPalette.AmberStart,
                            isActive = selectedCustomFolderId == null && selectedFolder == ChatFolder.PINNED,
                            onClick = {
                                selectedCustomFolderId = null
                                selectedFolder = ChatFolder.PINNED
                            },
                            modifier = Modifier.weight(1f).testTag("bento_stat_pinned")
                        )
                    }
                }
            }
            if (availableUpdate != null) {
                item(key = "app_update_banner") {
                    val isReady = downloadState is UpdateDownloadState.ReadyToInstall
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isReady) Color(0xFF10B981).copy(alpha = 0.18f)
                            else MaterialTheme.colorScheme.tertiaryContainer
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .clickable { onOpenUpdateSheet() }
                            .testTag("in_app_update_banner")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isReady) Icons.Default.CheckCircle else Icons.Default.SystemUpdate,
                                    contentDescription = null,
                                    tint = if (isReady) Color(0xFF10B981) else MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isReady) "v${availableUpdate.versionName} Ready to Install"
                                        else "Update v${availableUpdate.versionName} Available",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = availableUpdate.releaseNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                when (val curState = downloadState) {
                                    is UpdateDownloadState.ReadyToInstall -> {
                                        Button(
                                            onClick = { InAppUpdateDownloader.installApk(context, curState.apkFile) },
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Update Now", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White)
                                        }
                                    }
                                    is UpdateDownloadState.Downloading -> {
                                        Text(
                                            text = "${curState.percent}%",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    else -> {
                                        Button(
                                            onClick = { onDownloadUpdate(availableUpdate.apkDownloadUrl, availableUpdate.versionName) },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Update", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                            if (downloadState is UpdateDownloadState.Downloading) {
                                val d = downloadState as UpdateDownloadState.Downloading
                                LinearProgressIndicator(
                                    progress = { d.progress },
                                    modifier = Modifier.fillMaxWidth().height(6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Framed Glass Stories & Live Presence Ribbon
            item(key = "stories_active_strip") {
                val activeCount = allUsers.count { it.online && it.showOnlineStatus }
                AuroraGlassCard(
                    shape = RoundedCornerShape(24.dp),
                    tonalAlpha = 0.82f,
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(top = 10.dp, bottom = 10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                LivePulseDot(color = Color(0xFF22C55E), size = 6.dp)
                                Text(
                                    text = "LIVE PRESENCE & STORIES",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (activeCount > 0) {
                                Text(
                                    text = "$activeCount active",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF10B981)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "my_status_shortcut") {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(64.dp)
                                        .clickable { onOpenStatusTab() }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(
                                                        chatColors.heroGradientStart.copy(alpha = 0.22f),
                                                        chatColors.heroGradientEnd.copy(alpha = 0.22f)
                                                    )
                                                )
                                            )
                                            .border(
                                                1.5.dp,
                                                Brush.linearGradient(
                                                    listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd)
                                                ),
                                                CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Add,
                                            contentDescription = strings.yourStatusLabel,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = strings.yourStatusLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            items(storyUsers, key = { "story_${it.id}" }) { story ->
                                val seen = currentUserId in story.viewedBy
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(64.dp)
                                        .clickable { onOpenStatusTab() }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .border(
                                                width = 2.5.dp,
                                                brush = if (seen) {
                                                    Brush.linearGradient(listOf(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)))
                                                } else {
                                                    Brush.sweepGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd, Color(0xFFEC4899), chatColors.heroGradientStart))
                                                },
                                                shape = CircleShape
                                            )
                                            .padding(3.dp)
                                    ) {
                                        val storyLivePhoto = usersById[story.userId]?.photoUrl?.takeIf { it.isNotBlank() } ?: story.userPhoto
                                        UserAvatar(
                                            name = story.userName,
                                            photoUrl = storyLivePhoto,
                                            size = 48.dp
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = story.userName.substringBefore(" "),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (seen) FontWeight.Normal else FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            items(allUsers.filter { u -> u.online && storyUsers.none { it.userId == u.uid } }.take(8), key = { "online_${it.uid}" }) { onlineUser ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(64.dp)
                                        .clickable { scope.launch { onStartDirectChat(onlineUser) } }
                                ) {
                                    UserAvatar(
                                        name = onlineUser.name.ifBlank { onlineUser.username },
                                        photoUrl = onlineUser.photoUrl,
                                        size = 54.dp,
                                        isOnline = true
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = onlineUser.name.substringBefore(" ").ifBlank { onlineUser.username },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (unseenCount > 0 && selectedChatIds.isEmpty()) {
                item(key = "unread_briefing_bar") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .testTag("unread_briefing_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "$unseenCount unread",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = {
                                    showBriefingDialog = true
                                    isLoadingBriefing = true
                                    briefingText = ""
                                    scope.launch {
                                        briefingText = onGenerateUnreadBriefing()
                                        isLoadingBriefing = false
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(strings.unreadBriefingTitle, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        onMarkAllRead()
                                        snackbarHostState.showSnackbar("All chats marked read")
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(strings.markAllReadLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Luminous Segmented Folder Filter Pills
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(ChatFolder.entries) { folder ->
                        if (folder == ChatFolder.ARCHIVED && archivedCount == 0 && selectedFolder != ChatFolder.ARCHIVED) {
                            return@items
                        }
                        val baseLabel = when (folder) {
                            ChatFolder.ALL -> strings.folderAll
                            ChatFolder.UNREAD -> strings.folderUnread
                            ChatFolder.GROUPS -> strings.folderGroups
                            ChatFolder.PINNED -> strings.folderPinned
                            ChatFolder.ARCHIVED -> strings.folderArchived
                        }
                        val label = when {
                            folder == ChatFolder.ARCHIVED && archivedCount > 0 -> "$baseLabel ($archivedCount)"
                            folder == ChatFolder.UNREAD && unseenCount > 0 -> "$baseLabel ($unseenCount)"
                            else -> baseLabel
                        }
                        val isSelected = selectedCustomFolderId == null && selectedFolder == folder
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.Transparent,
                            border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
                            shadowElevation = if (isSelected) 4.dp else 0.dp,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    if (isSelected) {
                                        Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd))
                                    } else {
                                        Brush.linearGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.surface.copy(alpha = if (chatColors.isDark) 0.55f else 0.85f),
                                                MaterialTheme.colorScheme.surface.copy(alpha = if (chatColors.isDark) 0.55f else 0.85f)
                                            )
                                        )
                                    }
                                )
                                .clickable {
                                    selectedCustomFolderId = null
                                    selectedFolder = folder
                                }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }
                    items(customFolders, key = { "folder_${it.id}" }) { cf ->
                        val isSelected = selectedCustomFolderId == cf.id
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.Transparent,
                            border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    if (isSelected) {
                                        Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd))
                                    } else {
                                        Brush.linearGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.surface.copy(alpha = if (chatColors.isDark) 0.55f else 0.85f),
                                                MaterialTheme.colorScheme.surface.copy(alpha = if (chatColors.isDark) 0.55f else 0.85f)
                                            )
                                        )
                                    }
                                )
                                .clickable { selectedCustomFolderId = cf.id }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = if (isSelected) Color.White else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${cf.name} (${cf.chatIds.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { showCreateFolderDialog = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Text("+", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            if (filteredChats.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = Color.Transparent,
                        border = BorderStroke(
                            1.dp,
                            Brush.linearGradient(
                                listOf(
                                    BentoPalette.VioletStart.copy(alpha = 0.42f),
                                    BentoPalette.CyanStart.copy(alpha = 0.30f)
                                )
                            )
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 20.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        BentoPalette.VioletStart.copy(alpha = if (chatColors.isDark) 0.22f else 0.10f),
                                        BentoPalette.CyanStart.copy(alpha = if (chatColors.isDark) 0.18f else 0.08f)
                                    )
                                )
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AuroraGradientIconOrb(
                                icon = Icons.Default.Forum,
                                startColor = BentoPalette.VioletStart,
                                endColor = BentoPalette.CyanStart,
                                size = 62.dp,
                                iconSize = 30.dp
                            )
                            Text(
                                text = if (searchFilter.isBlank()) strings.noChatsTitle else "No matching chats",
                                fontFamily = DisplayFontFamily,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = strings.noChatsSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (searchFilter.isBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { showNewChatDialog = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = BentoPalette.VioletStart),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Default.AddComment, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.newChat, fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                    Button(
                                        onClick = onStartAiChat,
                                        colors = ButtonDefaults.buttonColors(containerColor = BentoPalette.CyanStart),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Ask AI", fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                items(filteredChats, key = { it.id }) { chat ->
                    val otherUid = chat.participants.firstOrNull { it != currentUserId }
                    val livePeer = otherUid?.let { usersById[it] }
                    val displayName = when {
                        chat.aiChat -> "ChatWave AI"
                        chat.savedVault -> "Saved Vault"
                        chat.group -> chat.groupName.ifBlank { "Group Chat" }
                        else -> livePeer?.name?.ifBlank { livePeer.username }
                            ?: chat.participantNames.entries.firstOrNull { it.key != currentUserId }?.value
                            ?: "Chat"
                    }
                    val photoUrl = if (!chat.group && !chat.aiChat && !chat.savedVault && otherUid != null) {
                        livePeer?.photoUrl?.takeIf { it.isNotBlank() } ?: chat.participantPhotos[otherUid] ?: ""
                    } else ""
                    val isOtherOnline = otherUid != null && (onlineMap[otherUid] == true)
                    val isPinned = currentUserId in chat.pinnedBy
                    val isMuted = currentUserId in chat.mutedBy
                    val isChatLocked = chat.id in lockedChatIds
                    val unread = chat.unreadCounts[currentUserId] ?: 0
                    val anyoneTyping = chat.typingUsers.any { it.key != currentUserId && it.value }
                    val draftText = draftsMap[chat.id].orEmpty()
                    val timeStr = chat.updatedAt?.toDate()?.let {
                        chatTimeFmt.format(it)
                    } ?: ""

                    val isArchived = currentUserId in chat.archivedBy
                    val latestIsPinned by rememberUpdatedState(isPinned)
                    val latestIsArchived by rememberUpdatedState(isArchived)
                    val isBatchSelected = chat.id in selectedChatIds
                    val swipeState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { target ->
                            when (target) {
                                SwipeToDismissBoxValue.StartToEnd -> {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val pinnedNow = latestIsPinned
                                    scope.launch {
                                        onTogglePinChat(chat.id, pinnedNow)
                                        snackbarHostState.showSnackbar(if (pinnedNow) "Unpinned" else "Pinned to top")
                                    }
                                    false
                                }
                                SwipeToDismissBoxValue.EndToStart -> {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val archivedNow = latestIsArchived
                                    scope.launch {
                                        onToggleArchiveChat(chat.id, archivedNow)
                                        val res = snackbarHostState.showSnackbar(
                                            message = if (archivedNow) "Unarchived $displayName" else "Archived $displayName",
                                            actionLabel = "Undo",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            onToggleArchiveChat(chat.id, !archivedNow)
                                        }
                                    }
                                    false
                                }
                                SwipeToDismissBoxValue.Settled -> false
                            }
                        }
                    )

                    SwipeToDismissBox(
                        state = swipeState,
                        gesturesEnabled = selectedChatIds.isEmpty(),
                        backgroundContent = {
                            val dir = swipeState.dismissDirection
                            val bgColor = when (dir) {
                                SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.primaryContainer
                                SwipeToDismissBoxValue.EndToStart -> Color(0xFF0EA5E9).copy(alpha = 0.22f)
                                SwipeToDismissBoxValue.Settled -> Color.Transparent
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(bgColor)
                                    .padding(horizontal = 20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = if (dir == SwipeToDismissBoxValue.StartToEnd) Arrangement.Start else Arrangement.End
                            ) {
                                if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                    Icon(Icons.Default.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isPinned) "Unpin" else "Pin", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                                    Text(if (isArchived) "Unarchive" else "Archive", fontWeight = FontWeight.Bold, color = Color(0xFF0284C7))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(if (isArchived) Icons.Default.Unarchive else Icons.Default.Archive, contentDescription = null, tint = Color(0xFF0284C7))
                                }
                            }
                        }
                    ) {
                        val cardAccentBorder: Color? = when {
                            isBatchSelected -> MaterialTheme.colorScheme.primary
                            chat.aiChat -> Color(0xFF8B5CF6)
                            chat.savedVault -> Color(0xFF0EA5E9)
                            unread > 0 -> MaterialTheme.colorScheme.primary
                            else -> null
                        }
                        AuroraGlassCard(
                            shape = RoundedCornerShape(22.dp),
                            accentBorder = cardAccentBorder,
                            tonalAlpha = if (unread > 0 || isBatchSelected) 0.94f else 0.84f,
                            shadowElevation = if (unread > 0 || isBatchSelected) 5.dp else 1.5.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .combinedClickable(
                                    onClick = {
                                        if (selectedChatIds.isNotEmpty()) {
                                            selectedChatIds = if (isBatchSelected) selectedChatIds - chat.id else selectedChatIds + chat.id
                                        } else {
                                            onChatClick(chat, displayName)
                                        }
                                    },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (selectedChatIds.isNotEmpty()) {
                                            selectedChatIds = if (isBatchSelected) selectedChatIds - chat.id else selectedChatIds + chat.id
                                        } else {
                                            actionTargetChat = Pair(chat, displayName)
                                        }
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                            if (unread > 0 && !isBatchSelected) {
                                Box(
                                    modifier = Modifier
                                        .width(3.5.dp)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd)
                                            )
                                        )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Box(contentAlignment = Alignment.BottomEnd) {
                                UserAvatar(
                                    name = displayName,
                                    photoUrl = photoUrl,
                                    size = 52.dp,
                                    isOnline = isOtherOnline,
                                    isGroup = chat.group,
                                    isAi = chat.aiChat,
                                    isVault = chat.savedVault
                                )
                                if (isBatchSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = displayName,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (chat.aiChat) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color(0xFF8B5CF6).copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = "AI",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = Color(0xFF8B5CF6),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        } else if (chat.savedVault) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color(0xFF0EA5E9).copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = "VAULT",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = Color(0xFF0EA5E9),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        if (isChatLocked) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.Default.Lock,
                                                contentDescription = "Locked Chat",
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        if (isPinned) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.Default.PushPin,
                                                contentDescription = "Pinned",
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        if (isMuted) {
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(
                                                imageVector = Icons.Default.NotificationsOff,
                                                contentDescription = "Muted",
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(
                                        text = timeStr,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (unread > 0) FontWeight.Bold else FontWeight.Normal,
                                        color = if (unread > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        val hideSnippet = incognitoPreviewEnabled && !chat.aiChat
                                        if (!anyoneTyping && !isChatLocked && !hideSnippet && draftText.isBlank() && chat.lastSenderId == currentUserId && !chat.aiChat) {
                                            val isSeenByPeer = chat.lastMessageReadBy.any { it != currentUserId && it != "chatwave_ai" }
                                            Icon(
                                                imageVector = if (isSeenByPeer) Icons.Default.DoneAll else Icons.Default.Done,
                                                contentDescription = if (isSeenByPeer) "Seen" else "Sent / Unseen",
                                                modifier = Modifier.size(15.dp),
                                                tint = if (isSeenByPeer) chatColors.readTick else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                        }
                                        Text(
                                            text = when {
                                                isChatLocked -> "🔒 Locked Chat • Tap to unlock"
                                                anyoneTyping -> "typing..."
                                                hideSnippet -> "🕶️ ${strings.hiddenPreviewLabel}"
                                                draftText.isNotBlank() -> "📝 Draft: $draftText"
                                                chat.lastMessage.startsWith("e2ee:") -> "🔐 Encrypted Message"
                                                else -> chat.lastMessage
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = when {
                                                anyoneTyping -> MaterialTheme.colorScheme.primary
                                                !isChatLocked && !hideSnippet && draftText.isNotBlank() -> MaterialTheme.colorScheme.error
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            fontWeight = if (anyoneTyping || unread > 0 || (!isChatLocked && !hideSnippet && draftText.isNotBlank())) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (unread > 0) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(
                                                    if (isMuted) {
                                                        Brush.linearGradient(listOf(MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.outline))
                                                    } else {
                                                        Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd))
                                                    }
                                                )
                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (unread > 99) "99+" else unread.toString(),
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
        }
    }

    // Sleek Long-Press Chat Action BottomSheet
    actionTargetChat?.let { (targetChat, title) ->
        val pinned = currentUserId in targetChat.pinnedBy
        val muted = currentUserId in targetChat.mutedBy
        val archived = currentUserId in targetChat.archivedBy
        val isUnread = (targetChat.unreadCounts[currentUserId] ?: 0) > 0
        val peerUid = targetChat.participants.firstOrNull { it != currentUserId }
        val peerUser = if (!targetChat.group && !targetChat.aiChat && peerUid != null) {
            allUsers.firstOrNull { it.uid == peerUid } ?: UserProfile(
                uid = peerUid,
                name = targetChat.participantNames[peerUid] ?: title,
                photoUrl = targetChat.participantPhotos[peerUid] ?: ""
            )
        } else null
        val isLockedTarget = targetChat.id in lockedChatIds

        ModalBottomSheet(onDismissRequest = { actionTargetChat = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    UserAvatar(
                        name = title,
                        photoUrl = peerUser?.photoUrl ?: "",
                        size = 44.dp,
                        isGroup = targetChat.group,
                        isAi = targetChat.aiChat,
                        isVault = targetChat.savedVault
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (peerUser != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                actionTargetChat = null
                                scope.launch { onStartCall(peerUser, "audio") }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Voice Call")
                        }
                        FilledTonalButton(
                            onClick = {
                                actionTargetChat = null
                                scope.launch { onStartCall(peerUser, "video") }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Video Call")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                try {
                                    onTogglePinChat(targetChat.id, pinned)
                                    actionTargetChat = null
                                    snackbarHostState.showSnackbar(if (pinned) "Unpinned chat" else "Pinned to top")
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Failed: ${e.localizedMessage}")
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (pinned) "Unpin" else "Pin", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                try {
                                    onToggleMuteChat(targetChat.id, muted)
                                    actionTargetChat = null
                                    snackbarHostState.showSnackbar(if (muted) "Notifications unmuted" else "Chat muted")
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Failed: ${e.localizedMessage}")
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(if (muted) Icons.Default.Notifications else Icons.Default.NotificationsOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (muted) "Unmute" else "Mute", maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                try {
                                    if (isUnread) onMarkChatRead(targetChat.id) else onMarkChatUnread(targetChat.id)
                                    actionTargetChat = null
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Failed: ${e.localizedMessage}")
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(if (isUnread) Icons.Default.MarkChatRead else Icons.Default.MarkChatUnread, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isUnread) "Mark Read" else "Unread", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            actionTargetChat = null
                            onToggleChatLock(targetChat.id)
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(if (isLockedTarget) Icons.Default.LockOpen else Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isLockedTarget) "Unlock" else "Lock", maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            actionTargetChat = null
                            onPinChatShortcut(targetChat, title)
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.AddToHomeScreen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Shortcut", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                try {
                                    onToggleArchiveChat(targetChat.id, archived)
                                    actionTargetChat = null
                                    snackbarHostState.showSnackbar(if (archived) "Moved out of Archive" else "Chat archived")
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Failed: ${e.localizedMessage}")
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(if (archived) Icons.Default.Unarchive else Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (archived) "Unarchive" else "Archive", maxLines = 1)
                    }
                }

                FilledTonalButton(
                    onClick = {
                        selectedChatIds = setOf(targetChat.id)
                        actionTargetChat = null
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.Checklist, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Select Multiple Chats", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (showPowerToolsFromHome) {
        com.example.ui.components.PowerToolsSuiteSheet(
            onDismiss = { showPowerToolsFromHome = false },
            onFeedback = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
        )
    }

    if (showDeveloperFromHome) {
        com.example.ui.components.AboutDeveloperSheet(
            onDismiss = { showDeveloperFromHome = false }
        )
    }

    if (showBriefingDialog) {
        AlertDialog(
            onDismissRequest = { showBriefingDialog = false },
            icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(strings.unreadBriefingTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isLoadingBriefing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Text("Summarizing $unseenCount unread chats...", style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        FormattedChatMessageContent(
                            text = briefingText.ifBlank { "No unread messages found." },
                            fontSizeSp = 14.5f,
                            lineHeightSp = 21f
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isLoadingBriefing && unseenCount > 0,
                    onClick = {
                        showBriefingDialog = false
                        scope.launch {
                            onMarkAllRead()
                            snackbarHostState.showSnackbar("All chats marked read")
                        }
                    }
                ) {
                    Text(strings.markAllReadLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBriefingDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showNewChatDialog) {
        val localMatches = remember(dialogSearchQuery, allUsers) {
            val q = dialogSearchQuery.trim().lowercase().removePrefix("@")
            if (q.isBlank()) allUsers
            else allUsers.filter {
                it.name.lowercase().contains(q) ||
                    it.username.lowercase().contains(q) ||
                    it.phoneNumber.lowercase().contains(q) ||
                    it.email.lowercase().contains(q)
            }
        }
        AlertDialog(
            onDismissRequest = { showNewChatDialog = false },
            title = { Text("Start New Chat") },
            text = {
                Column {
                    OutlinedTextField(
                        value = dialogSearchQuery,
                        onValueChange = { dialogSearchQuery = it },
                        label = { Text("Name, @username, phone or email") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    isSearching = true
                                    try {
                                        dialogResults = onSearchUser(dialogSearchQuery)
                                    } catch (e: Exception) {
                                        snackbarHostState.showSnackbar("Search failed: ${e.localizedMessage}")
                                    } finally {
                                        isSearching = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text("Search")
                        }
                        FilledTonalButton(
                            onClick = {
                                showNewChatDialog = false
                                onOpenQrScanner()
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scan QR")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val displayList = if (dialogSearchQuery.isBlank()) allUsers else (localMatches + dialogResults).distinctBy { it.uid }
                    if (isSearching) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                    } else if (displayList.isEmpty()) {
                        Text("No users found", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                            items(displayList, key = { it.uid }) { user ->
                                ListItem(
                                    leadingContent = {
                                        UserAvatar(
                                            name = user.name.ifBlank { user.username },
                                            photoUrl = user.photoUrl,
                                            size = 40.dp,
                                            isOnline = user.online
                                        )
                                    },
                                    headlineContent = { Text(user.name.ifBlank { user.username }) },
                                    supportingContent = { Text("@${user.username} • ${user.phoneNumber.ifBlank { user.email }}") },
                                    modifier = Modifier.clickable {
                                        scope.launch {
                                            try {
                                                onStartDirectChat(user)
                                                showNewChatDialog = false
                                            } catch (e: Exception) {
                                                snackbarHostState.showSnackbar("Could not start chat: ${e.localizedMessage}")
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNewChatDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showGroupDialog) {
        AlertDialog(
            onDismissRequest = { showGroupDialog = false },
            title = { Text("Create Group Chat") },
            text = {
                Column {
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { groupName = it },
                        label = { Text("Group Name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Select members (${selectedGroupMembers.size} selected)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (allUsers.isEmpty()) {
                        Text("No other users registered yet.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                            items(allUsers) { user ->
                                val isChecked = user.uid in selectedGroupMembers
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedGroupMembers = if (isChecked) {
                                                selectedGroupMembers - user.uid
                                            } else {
                                                selectedGroupMembers + user.uid
                                            }
                                        }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            selectedGroupMembers = if (checked) {
                                                selectedGroupMembers + user.uid
                                            } else {
                                                selectedGroupMembers - user.uid
                                            }
                                        }
                                    )
                                    UserAvatar(
                                        name = user.name.ifBlank { user.username },
                                        photoUrl = user.photoUrl,
                                        size = 36.dp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(user.name.ifBlank { user.username }, fontWeight = FontWeight.Medium)
                                        Text("@${user.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (groupName.isNotBlank() && selectedGroupMembers.isNotEmpty()) {
                            val chosen = allUsers.filter { it.uid in selectedGroupMembers }
                            val nameSnapshot = groupName
                            scope.launch {
                                onCreateGroupChat(nameSnapshot, chosen)
                                groupName = ""
                                selectedGroupMembers = emptySet()
                                showGroupDialog = false
                            }
                        }
                    },
                    enabled = groupName.isNotBlank() && selectedGroupMembers.isNotEmpty()
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGroupDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("Custom Chat Folders") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it },
                        label = { Text("New Folder Name (e.g. Work, VIP)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Include Chats (${newFolderChatIds.size}):", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyColumn(modifier = Modifier.heightIn(max = 170.dp)) {
                        items(chats, key = { "cf_pick_${it.id}" }) { c ->
                            val label = when {
                                c.aiChat -> "ChatWave AI"
                                c.savedVault -> "Saved Vault"
                                c.group -> c.groupName.ifBlank { "Group Chat" }
                                else -> c.participantNames.entries.firstOrNull { it.key != currentUserId }?.value ?: "Chat"
                            }
                            val checked = c.id in newFolderChatIds
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        newFolderChatIds = if (checked) newFolderChatIds - c.id else newFolderChatIds + c.id
                                    }
                                    .padding(vertical = 4.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        newFolderChatIds = if (isChecked) newFolderChatIds + c.id else newFolderChatIds - c.id
                                    }
                                )
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (customFolders.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Your Saved Folders", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        customFolders.forEach { cf ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${cf.name} (${cf.chatIds.size})", style = MaterialTheme.typography.bodySmall)
                                IconButton(onClick = {
                                    if (selectedCustomFolderId == cf.id) selectedCustomFolderId = null
                                    onDeleteCustomFolder(cf.id)
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete Folder", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = newFolderName.trim().length >= 2 && newFolderChatIds.isNotEmpty(),
                    onClick = {
                        onSaveCustomFolder(null, newFolderName.trim(), newFolderChatIds.toList())
                        newFolderName = ""
                        newFolderChatIds = emptySet()
                        showCreateFolderDialog = false
                    }
                ) { Text("Save Folder") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun BentoMetricPill(
    icon: ImageVector,
    value: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AuroraGlassCard(
        shape = RoundedCornerShape(20.dp),
        accentBorder = accent,
        tonalAlpha = 0.88f,
        shadowElevation = 3.dp,
        modifier = modifier
            .widthIn(min = 76.dp)
            .heightIn(min = 74.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AuroraGradientIconOrb(
                icon = icon,
                startColor = accent,
                endColor = accent.copy(alpha = 0.72f),
                size = 36.dp,
                iconSize = 18.dp
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CommandDockTile(
    label: String,
    icon: ImageVector,
    tint: Color,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = tint.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.24f)),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = tint,
                maxLines = 1
            )
        }
    }
}

