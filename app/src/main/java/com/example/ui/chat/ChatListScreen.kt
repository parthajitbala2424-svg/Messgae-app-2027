package com.example.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CustomChatFolder
import com.example.model.ChatThread
import com.example.model.StatusStory
import com.example.model.UserProfile
import com.example.ui.components.ChatWaveMainHeader
import com.example.ui.components.ExternalChannel
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.components.UserAvatar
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
    draftsMap: Map<String, String> = emptyMap()
) {
    var searchFilter by remember { mutableStateOf("") }
    var isSearchActive by remember { mutableStateOf(false) }
    var selectedFolder by remember { mutableStateOf(ChatFolder.ALL) }
    var selectedCustomFolderId by remember { mutableStateOf<String?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var newFolderChatIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var showNewChatDialog by remember { mutableStateOf(false) }
    var showGroupDialog by remember { mutableStateOf(false) }
    var showHeaderHubMenu by remember { mutableStateOf(false) }
    var actionTargetChat by remember { mutableStateOf<Pair<ChatThread, String>?>(null) }

    var dialogSearchQuery by remember { mutableStateOf("") }
    var dialogResults by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }

    var groupName by remember { mutableStateOf("") }
    var selectedGroupMembers by remember { mutableStateOf<Set<String>>(emptySet()) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val chatColors = LocalChatWaveColors.current
    val context = LocalContext.current
    val downloadState by InAppUpdateDownloader.state.collectAsState()

    LaunchedEffect(availableUpdate?.versionName) {
        availableUpdate?.versionName?.let { ver ->
            InAppUpdateDownloader.checkAndSetExisting(context, ver)
        }
    }

    val usersById = remember(allUsers) { allUsers.associateBy { it.uid } }
    val onlineMap = remember(allUsers) { allUsers.associate { it.uid to (it.online && it.showOnlineStatus) } }
    val archivedCount = remember(chats, currentUserId) { chats.count { currentUserId in it.archivedBy } }
    val unseenCount = remember(chats, currentUserId) {
        chats.count { currentUserId !in it.archivedBy && (it.unreadCounts[currentUserId] ?: 0) > 0 }
    }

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
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (isSearchActive) {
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
                val onlineCount = allUsers.count { it.online && it.showOnlineStatus }
                ChatWaveMainHeader(
                    title = strings.appTitle,
                    subtitle = "$onlineCount online • ${if (unseenCount > 0) "$unseenCount unseen" else "All caught up"}",
                    badgeText = if (!readReceiptsEnabled) "Stealth" else null,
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
            FloatingActionButton(
                onClick = { showNewChatDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("new_chat_fab")
            ) {
                Icon(Icons.Default.AddComment, contentDescription = "New Chat", tint = MaterialTheme.colorScheme.onPrimary)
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
            // Futuristic Bento Pulse Strip (8:16 Safe)
            item(key = "bento_pulse_strip") {
                val activeOnline = allUsers.count { it.online && it.showOnlineStatus }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BentoMetricPill(
                        icon = Icons.Default.Bolt,
                        value = "$activeOnline Online",
                        accent = Color(0xFF10B981),
                        onClick = { showNewChatDialog = true },
                        modifier = Modifier.weight(1f)
                    )
                    BentoMetricPill(
                        icon = if (readReceiptsEnabled) Icons.Default.DoneAll else Icons.Default.VisibilityOff,
                        value = if (readReceiptsEnabled) "Seen ON" else "Stealth",
                        accent = if (readReceiptsEnabled) MaterialTheme.colorScheme.primary else Color(0xFFA855F7),
                        onClick = onToggleReadReceipts,
                        modifier = Modifier.weight(1f)
                    )
                    BentoMetricPill(
                        icon = Icons.Default.Groups,
                        value = "Meetings",
                        accent = Color(0xFF6366F1),
                        onClick = onOpenMeetings,
                        modifier = Modifier.weight(1f)
                    )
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
                                            modifier = Modifier.minimumInteractiveComponentSize().height(38.dp)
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
                                            modifier = Modifier.minimumInteractiveComponentSize().height(38.dp)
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

            // Stories & Active People Strip
            if (storyUsers.isNotEmpty() || allUsers.any { it.online }) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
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
                                                Brush.linearGradient(listOf(MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.outline))
                                            } else {
                                                Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd))
                                            },
                                            shape = CircleShape
                                        )
                                        .padding(3.dp)
                                ) {
                                    val storyLivePhoto = usersById[story.userId]?.photoUrl?.takeIf { it.isNotBlank() } ?: story.userPhoto
                                    UserAvatar(
                                        name = story.userName,
                                        photoUrl = storyLivePhoto,
                                        size = 50.dp
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = story.userName.substringBefore(" "),
                                    style = MaterialTheme.typography.labelSmall,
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
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Chat Folder Filter Chips
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(ChatFolder.entries) { folder ->
                        if (folder == ChatFolder.ARCHIVED && archivedCount == 0 && selectedFolder != ChatFolder.ARCHIVED) {
                            return@items
                        }
                        val label = when {
                            folder == ChatFolder.ARCHIVED && archivedCount > 0 -> "Archived ($archivedCount)"
                            folder == ChatFolder.UNREAD && unseenCount > 0 -> "Unseen ($unseenCount)"
                            else -> folder.label
                        }
                        FilterChip(
                            selected = selectedCustomFolderId == null && selectedFolder == folder,
                            onClick = {
                                selectedCustomFolderId = null
                                selectedFolder = folder
                            },
                            label = { Text(label) }
                        )
                    }
                    items(customFolders, key = { "folder_${it.id}" }) { cf ->
                        FilterChip(
                            selected = selectedCustomFolderId == cf.id,
                            onClick = { selectedCustomFolderId = cf.id },
                            leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("${cf.name} (${cf.chatIds.size})") }
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { showCreateFolderDialog = true },
                            leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Folders") }
                        )
                    }
                }
            }

            // Flagship Command Dock (Channels, Meetings, AI Studio, Saved Vault, WhatsApp, Instagram, Web Hub, SMS)
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        CommandDockTile(
                            label = "Channels",
                            icon = Icons.Default.Campaign,
                            tint = Color(0xFF0EA5E9),
                            tag = "quick_channels_button",
                            onClick = onOpenChannels
                        )
                    }
                    item {
                        CommandDockTile(
                            label = "Meeting",
                            icon = Icons.Default.Groups,
                            tint = Color(0xFF6366F1),
                            tag = "quick_meetings_button",
                            onClick = onOpenMeetings
                        )
                    }
                    item {
                        CommandDockTile(
                            label = "AI Studio",
                            icon = Icons.Default.Translate,
                            tint = Color(0xFF8B5CF6),
                            tag = "quick_ai_studio_button",
                            onClick = onOpenAiStudio
                        )
                    }
                    item {
                        CommandDockTile(
                            label = "Saved Vault",
                            icon = Icons.Default.Bookmark,
                            tint = Color(0xFF0EA5E9),
                            tag = "quick_saved_vault_button",
                            onClick = onOpenSavedVault
                        )
                    }
                    item {
                        CommandDockTile(
                            label = "WhatsApp",
                            icon = Icons.Default.Forum,
                            tint = Color(0xFF128C7E),
                            tag = "quick_whatsapp_button",
                            onClick = { onOpenSocialBridge(ExternalChannel.WHATSAPP) }
                        )
                    }
                    item {
                        CommandDockTile(
                            label = "Instagram",
                            icon = Icons.Default.PhotoCamera,
                            tint = Color(0xFFC13584),
                            tag = "quick_instagram_button",
                            onClick = { onOpenSocialBridge(ExternalChannel.INSTAGRAM) }
                        )
                    }
                    item {
                        CommandDockTile(
                            label = "Web Hub",
                            icon = Icons.Default.Language,
                            tint = MaterialTheme.colorScheme.primary,
                            tag = "quick_weblink_button",
                            onClick = onOpenWebLinks
                        )
                    }
                    item {
                        CommandDockTile(
                            label = "SMS",
                            icon = Icons.Default.Sms,
                            tint = Color(0xFF0284C7),
                            tag = "quick_sms_button",
                            onClick = { onOpenSocialBridge(ExternalChannel.SMS) }
                        )
                    }
                }
            }

            // AI Copilot Gradient Banner
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    chatColors.heroGradientStart.copy(alpha = 0.92f),
                                    chatColors.heroGradientEnd.copy(alpha = 0.92f)
                                )
                            )
                        )
                        .clickable(onClick = onStartAiChat)
                        .padding(16.dp)
                        .testTag("ai_assistant_card")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(
                            name = "ChatWave AI",
                            isAi = true,
                            size = 48.dp
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "ChatWave AI Copilot",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White.copy(alpha = 0.22f)
                                ) {
                                    Text(
                                        text = "GEMINI",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Ask anything, draft messages, or translate BN ↔ EN",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White
                        )
                    }
                }
            }

            if (filteredChats.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 64.dp, start = 24.dp, end = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.Forum,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (searchFilter.isBlank()) "No conversations in ${selectedFolder.label}" else "No matching chats",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Tap the chat icon below to start a conversation or create a group.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (unread > 0) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
                        } else {
                            Color.Transparent
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .combinedClickable(
                                onClick = { onChatClick(chat, displayName) },
                                onLongClick = { actionTargetChat = Pair(chat, displayName) }
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                        UserAvatar(
                            name = displayName,
                            photoUrl = photoUrl,
                            size = 54.dp,
                            isOnline = isOtherOnline,
                            isGroup = chat.group,
                            isAi = chat.aiChat,
                            isVault = chat.savedVault
                        )
                        Spacer(modifier = Modifier.width(14.dp))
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
                                    if (!anyoneTyping && !isChatLocked && draftText.isBlank() && chat.lastSenderId == currentUserId && !chat.aiChat) {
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
                                            draftText.isNotBlank() -> "📝 Draft: $draftText"
                                            chat.lastMessage.startsWith("e2ee:") -> "🔐 Encrypted Message"
                                            else -> chat.lastMessage
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = when {
                                            anyoneTyping -> MaterialTheme.colorScheme.primary
                                            !isChatLocked && draftText.isNotBlank() -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        fontWeight = if (anyoneTyping || unread > 0 || (!isChatLocked && draftText.isNotBlank())) FontWeight.SemiBold else FontWeight.Normal,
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
                                                if (isMuted) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary
                                            )
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (unread > 99) "99+" else unread.toString(),
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 84.dp, end = 16.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
                    )
                }
            }
        }
        }
    }

    // Long-Press Chat Management Options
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

        AlertDialog(
            onDismissRequest = { actionTargetChat = null },
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    if (peerUser != null) {
                        ListItem(
                            leadingContent = { Icon(Icons.Default.Call, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                            headlineContent = { Text("Voice Call") },
                            modifier = Modifier.clickable {
                                actionTargetChat = null
                                scope.launch { onStartCall(peerUser, "audio") }
                            }
                        )
                        ListItem(
                            leadingContent = { Icon(Icons.Default.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                            headlineContent = { Text("Video Call") },
                            modifier = Modifier.clickable {
                                actionTargetChat = null
                                scope.launch { onStartCall(peerUser, "video") }
                            }
                        )
                    }
                    ListItem(
                        leadingContent = {
                            Icon(
                                if (readReceiptsEnabled) Icons.Default.VisibilityOff else Icons.Default.DoneAll,
                                contentDescription = null
                            )
                        },
                        headlineContent = {
                            Text(if (readReceiptsEnabled) "Turn On Stealth Unseen Mode" else "Turn Off Stealth Mode (Send Seen)")
                        },
                        modifier = Modifier.clickable {
                            actionTargetChat = null
                            onToggleReadReceipts()
                        }
                    )
                    ListItem(
                        leadingContent = {
                            Icon(
                                if (isUnread) Icons.Default.MarkChatRead else Icons.Default.MarkChatUnread,
                                contentDescription = null
                            )
                        },
                        headlineContent = { Text(if (isUnread) "Mark as Seen / Read" else "Mark as Unseen") },
                        modifier = Modifier.clickable {
                            scope.launch {
                                try {
                                    if (isUnread) onMarkChatRead(targetChat.id) else onMarkChatUnread(targetChat.id)
                                    actionTargetChat = null
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Failed: ${e.localizedMessage}")
                                }
                            }
                        }
                    )
                    ListItem(
                        leadingContent = { Icon(Icons.Default.PushPin, contentDescription = null) },
                        headlineContent = { Text(if (pinned) "Unpin Chat" else "Pin to Top") },
                        modifier = Modifier.clickable {
                            scope.launch {
                                try {
                                    onTogglePinChat(targetChat.id, pinned)
                                    actionTargetChat = null
                                    snackbarHostState.showSnackbar(if (pinned) "Unpinned chat" else "Pinned to top")
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Failed: ${e.localizedMessage}")
                                }
                            }
                        }
                    )
                    ListItem(
                        leadingContent = {
                            Icon(
                                if (muted) Icons.Default.Notifications else Icons.Default.NotificationsOff,
                                contentDescription = null
                            )
                        },
                        headlineContent = { Text(if (muted) "Unmute Notifications" else "Mute Notifications") },
                        modifier = Modifier.clickable {
                            scope.launch {
                                try {
                                    onToggleMuteChat(targetChat.id, muted)
                                    actionTargetChat = null
                                    snackbarHostState.showSnackbar(if (muted) "Notifications unmuted" else "Chat muted")
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Failed: ${e.localizedMessage}")
                                }
                            }
                        }
                    )
                    val isLockedTarget = targetChat.id in lockedChatIds
                    ListItem(
                        leadingContent = {
                            Icon(
                                if (isLockedTarget) Icons.Default.LockOpen else Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        headlineContent = { Text(if (isLockedTarget) "Unlock Chat" else "Lock Chat") },
                        modifier = Modifier.clickable {
                            actionTargetChat = null
                            onToggleChatLock(targetChat.id)
                        }
                    )
                    ListItem(
                        leadingContent = { Icon(Icons.Default.AddToHomeScreen, contentDescription = null) },
                        headlineContent = { Text("Pin to Home Screen") },
                        modifier = Modifier.clickable {
                            actionTargetChat = null
                            onPinChatShortcut(targetChat, title)
                        }
                    )
                    ListItem(
                        leadingContent = {
                            Icon(
                                if (archived) Icons.Default.Unarchive else Icons.Default.Archive,
                                contentDescription = null
                            )
                        },
                        headlineContent = { Text(if (archived) "Unarchive Chat" else "Archive Chat") },
                        modifier = Modifier.clickable {
                            scope.launch {
                                try {
                                    onToggleArchiveChat(targetChat.id, archived)
                                    actionTargetChat = null
                                    snackbarHostState.showSnackbar(if (archived) "Moved out of Archive" else "Chat archived")
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Failed: ${e.localizedMessage}")
                                }
                            }
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTargetChat = null }) { Text("Close") }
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
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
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

