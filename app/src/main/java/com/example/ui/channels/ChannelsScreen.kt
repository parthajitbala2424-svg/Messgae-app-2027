package com.example.ui.channels

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BroadcastChannel
import com.example.model.ChannelPost
import com.example.model.ChatThread
import com.example.model.CommunityHub
import com.example.model.UserProfile
import com.example.ui.components.ChatWaveMainHeader
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.BitmapSafeUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelsScreen(
    currentUser: UserProfile,
    channels: List<BroadcastChannel>,
    selectedChannel: BroadcastChannel?,
    channelPosts: List<ChannelPost>,
    onSelectChannel: (BroadcastChannel?) -> Unit,
    onCreateChannel: suspend (name: String, handle: String, desc: String, category: String) -> String,
    onToggleSubscribe: suspend (channelId: String, currentlySubscribed: Boolean) -> Unit,
    onPublishPost: suspend (channelId: String, text: String, imageData: String, pollQuestion: String, pollOptions: List<String>) -> Unit,
    onToggleReaction: suspend (channelId: String, postId: String, emoji: String, current: String?) -> Unit,
    onVotePoll: suspend (channelId: String, postId: String, optionIdx: Long) -> Unit,
    onMarkPostViewed: suspend (channelId: String, postId: String) -> Unit,
    onGenerateAiDraft: suspend (channelName: String, topic: String) -> String,
    compressImage: suspend (Uri) -> String?,
    communities: List<CommunityHub> = emptyList(),
    userGroups: List<ChatThread> = emptyList(),
    onCreateCommunity: suspend (name: String, desc: String) -> String = { _, _ -> "" },
    onJoinCommunity: suspend (communityId: String) -> Unit = {},
    onLinkChatToCommunity: suspend (communityId: String, chatId: String) -> Unit = { _, _ -> },
    onPostCommunityAnnouncement: suspend (communityId: String, text: String) -> Unit = { _, _ -> }
) {
    val scope = rememberCoroutineScope()
    val chatColors = LocalChatWaveColors.current

    if (selectedChannel != null) {
        BackHandler { onSelectChannel(null) }
        ChannelFeedView(
            currentUser = currentUser,
            channel = selectedChannel,
            posts = channelPosts,
            onBack = { onSelectChannel(null) },
            onToggleSubscribe = {
                val sub = currentUser.uid in selectedChannel.subscriberIds
                scope.launch { onToggleSubscribe(selectedChannel.id, sub) }
            },
            onPublishPost = { txt, img, q, opts ->
                scope.launch { onPublishPost(selectedChannel.id, txt, img, q, opts) }
            },
            onToggleReaction = { postId, emoji, curr ->
                scope.launch { onToggleReaction(selectedChannel.id, postId, emoji, curr) }
            },
            onVotePoll = { postId, idx ->
                scope.launch { onVotePoll(selectedChannel.id, postId, idx) }
            },
            onMarkPostViewed = { postId ->
                scope.launch { onMarkPostViewed(selectedChannel.id, postId) }
            },
            onGenerateAiDraft = { topic -> onGenerateAiDraft(selectedChannel.name, topic) },
            compressImage = compressImage
        )
        return
    }

    var filterTab by remember { mutableIntStateOf(0) } // 0 = Discover Channels, 1 = Subscribed, 2 = Communities Hub
    var searchQuery by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showCreateCommunityDialog by remember { mutableStateOf(false) }
    var selectedCommunityForManage by remember { mutableStateOf<CommunityHub?>(null) }

    val filtered = remember(channels, filterTab, searchQuery, currentUser.uid) {
        channels.filter { ch ->
            val subMatch = filterTab == 0 || currentUser.uid in ch.subscriberIds
            val searchMatch = searchQuery.isBlank() ||
                ch.name.contains(searchQuery, ignoreCase = true) ||
                ch.handle.contains(searchQuery, ignoreCase = true) ||
                ch.category.contains(searchQuery, ignoreCase = true)
            subMatch && searchMatch
        }
    }

    val filteredCommunities = remember(communities, searchQuery) {
        if (searchQuery.isBlank()) communities
        else communities.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
                it.description.contains(searchQuery, ignoreCase = true)
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ChatWaveMainHeader(
                title = if (filterTab == 2) "Communities" else "Channels",
                subtitle = if (filterTab == 2) {
                    "${communities.size} hubs • Group announcements"
                } else {
                    "${channels.count { currentUser.uid in it.subscriberIds }} joined • Broadcast Feeds"
                },
                actions = {
                    HeaderFrostedIconButton(
                        onClick = {
                            if (filterTab == 2) showCreateCommunityDialog = true else showCreateDialog = true
                        },
                        contentDescription = if (filterTab == 2) "Create Community" else "Create Channel",
                        modifier = Modifier.testTag("create_channel_topbar_btn")
                    ) {
                        Icon(
                            if (filterTab == 2) Icons.Default.Groups else Icons.Default.Campaign,
                            contentDescription = "Create"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (filterTab == 2) showCreateCommunityDialog = true else showCreateDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("create_channel_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create New", tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(modifier = Modifier.fillMaxSize().widthIn(max = 720.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search @channel, topic, or community...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = filterTab == 0,
                            onClick = { filterTab = 0 },
                            label = { Text("Discover (${channels.size})") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = filterTab == 1,
                            onClick = { filterTab = 1 },
                            label = { Text("Subscribed (${channels.count { currentUser.uid in it.subscriberIds }})") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = filterTab == 2,
                            onClick = { filterTab = 2 },
                            leadingIcon = { Icon(Icons.Default.Diversity3, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Communities (${communities.size})") },
                            modifier = Modifier.testTag("communities_hub_tab")
                        )
                    }
                }

                if (filterTab == 2) {
                    if (filteredCommunities.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.Diversity3,
                                    contentDescription = null,
                                    modifier = Modifier.size(52.dp),
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text("No Communities yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Organize related groups under one hub with broadcast announcements.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(onClick = { showCreateCommunityDialog = true }) {
                                    Text("Create Community")
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(filteredCommunities, key = { it.id }) { hub ->
                                val isMember = currentUser.uid in hub.memberIds
                                val isHubAdmin = currentUser.uid == hub.ownerId || currentUser.uid in hub.adminIds
                                Card(
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedCommunityForManage = hub }
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(46.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(
                                                        Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd))
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Default.Diversity3, contentDescription = null, tint = Color.White)
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(hub.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                                Text(
                                                    text = "${hub.memberIds.size} members • ${hub.linkedChatIds.size} groups",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            if (isMember) {
                                                FilledTonalButton(
                                                    onClick = { selectedCommunityForManage = hub },
                                                    modifier = Modifier.height(48.dp)
                                                ) {
                                                    Text(if (isHubAdmin) "Manage" else "View")
                                                }
                                            } else {
                                                Button(
                                                    onClick = { scope.launch { onJoinCommunity(hub.id) } },
                                                    modifier = Modifier.height(48.dp)
                                                ) {
                                                    Text("Join")
                                                }
                                            }
                                        }
                                        if (hub.announcementText.isNotBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "📢 ${hub.announcementText}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.Campaign,
                                contentDescription = null,
                                modifier = Modifier.size(52.dp),
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "No Broadcast Channels yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Launch your own Telegram-style channel for announcements, polls, or updates.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(onClick = { showCreateDialog = true }) {
                                Text("Create First Channel")
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filtered, key = { it.id }) { channel ->
                            val isSubscribed = currentUser.uid in channel.subscriberIds
                            val isAdmin = currentUser.uid in channel.adminIds
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSubscribed) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectChannel(channel) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd)
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Campaign, contentDescription = null, tint = Color.White)
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = channel.name,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = channel.category,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "@${channel.handle} • ${channel.subscriberIds.size} subscribers${if (isAdmin) " • Admin" else ""}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (channel.lastPostText.isNotBlank()) {
                                            Text(
                                                text = channel.lastPostText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    FilledTonalButton(
                                        onClick = { scope.launch { onToggleSubscribe(channel.id, isSubscribed) } },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(if (isSubscribed) "Joined" else "Join", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateCommunityDialog) {
        var hubName by remember { mutableStateOf("") }
        var hubDesc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateCommunityDialog = false },
            title = { Text("Create Community Hub") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hubName,
                        onValueChange = { hubName = it },
                        label = { Text("Community Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = hubDesc,
                        onValueChange = { hubDesc = it },
                        label = { Text("Purpose / Description") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = hubName.isNotBlank(),
                    onClick = {
                        scope.launch {
                            onCreateCommunity(hubName, hubDesc)
                            showCreateCommunityDialog = false
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateCommunityDialog = false }) { Text("Cancel") }
            }
        )
    }

    selectedCommunityForManage?.let { hub ->
        val isHubAdmin = currentUser.uid == hub.ownerId || currentUser.uid in hub.adminIds
        var announcementInput by remember(hub.id) { mutableStateOf(hub.announcementText) }
        AlertDialog(
            onDismissRequest = { selectedCommunityForManage = null },
            title = { Text(hub.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (hub.description.isNotBlank()) {
                        Text(hub.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = "Linked Groups (${hub.linkedChatIds.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    val linkedNames = userGroups.filter { it.id in hub.linkedChatIds }.map { it.groupName.ifBlank { "Group" } }
                    if (linkedNames.isNotEmpty()) {
                        Text(linkedNames.joinToString(" • "), style = MaterialTheme.typography.bodySmall)
                    }
                    if (isHubAdmin) {
                        val linkable = userGroups.filter { it.id !in hub.linkedChatIds }
                        if (linkable.isNotEmpty()) {
                            Text("Tap a group below to link it:", style = MaterialTheme.typography.labelSmall)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(linkable, key = { it.id }) { grp ->
                                    AssistChip(
                                        onClick = { scope.launch { onLinkChatToCommunity(hub.id, grp.id) } },
                                        label = { Text("+ ${grp.groupName.ifBlank { "Group" }}") }
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = announcementInput,
                            onValueChange = { announcementInput = it },
                            label = { Text("Community Announcement") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                if (isHubAdmin) {
                    Button(
                        enabled = announcementInput.isNotBlank(),
                        onClick = {
                            scope.launch {
                                onPostCommunityAnnouncement(hub.id, announcementInput)
                                selectedCommunityForManage = null
                            }
                        }
                    ) { Text("Broadcast") }
                } else {
                    TextButton(onClick = { selectedCommunityForManage = null }) { Text("Close") }
                }
            },
            dismissButton = {
                if (isHubAdmin) {
                    TextButton(onClick = { selectedCommunityForManage = null }) { Text("Close") }
                }
            }
        )
    }

    if (showCreateDialog) {
        CreateChannelDialog(
            onCreate = { name, handle, desc, cat ->
                scope.launch {
                    val createdId = onCreateChannel(name, handle, desc, cat)
                    showCreateDialog = false
                    channels.firstOrNull { it.id == createdId }?.let(onSelectChannel)
                }
            },
            onDismiss = { showCreateDialog = false }
        )
    }
}

@Composable
private fun ChannelFeedView(
    currentUser: UserProfile,
    channel: BroadcastChannel,
    posts: List<ChannelPost>,
    onBack: () -> Unit,
    onToggleSubscribe: () -> Unit,
    onPublishPost: (text: String, imageData: String, pollQuestion: String, pollOptions: List<String>) -> Unit,
    onToggleReaction: (postId: String, emoji: String, current: String?) -> Unit,
    onVotePoll: (postId: String, optionIdx: Long) -> Unit,
    onMarkPostViewed: (postId: String) -> Unit,
    onGenerateAiDraft: suspend (String) -> String,
    compressImage: suspend (Uri) -> String?
) {
    val isAdmin = currentUser.uid in channel.adminIds
    val isSubscribed = currentUser.uid in channel.subscriberIds
    val scope = rememberCoroutineScope()

    var composerText by remember { mutableStateOf("") }
    var pendingImageBase64 by remember { mutableStateOf("") }
    var showPollCreator by remember { mutableStateOf(false) }
    var showAiTopicDialog by remember { mutableStateOf(false) }
    var aiTopic by remember { mutableStateOf("") }
    var isGeneratingAi by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                compressImage(uri)?.let { pendingImageBase64 = it }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ChatWaveMainHeader(
                title = channel.name,
                subtitle = "@${channel.handle} • ${channel.subscriberIds.size} subscribers",
                navigationIcon = {
                    HeaderFrostedIconButton(
                        onClick = onBack,
                        contentDescription = "Back to Channels"
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isAdmin) {
                        HeaderFrostedIconButton(
                            onClick = { showPollCreator = true },
                            contentDescription = "Broadcast Poll"
                        ) {
                            Icon(Icons.Default.Poll, contentDescription = "Broadcast Poll")
                        }
                    }
                    FilledTonalButton(
                        onClick = onToggleSubscribe,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (isSubscribed) "Joined" else "Join")
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding()
            ) {
                if (isAdmin) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        if (pendingImageBase64.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(bottom = 6.dp)
                            ) {
                                Text("📷 Photo attached", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                TextButton(onClick = { pendingImageBase64 = "" }) { Text("Remove") }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(onClick = {
                                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }) {
                                Icon(Icons.Default.Image, contentDescription = "Attach Photo")
                            }
                            IconButton(onClick = { showAiTopicDialog = true }) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = "AI Broadcast Draft", tint = MaterialTheme.colorScheme.primary)
                            }
                            OutlinedTextField(
                                value = composerText,
                                onValueChange = { composerText = it },
                                placeholder = { Text("Broadcast announcement...") },
                                singleLine = false,
                                maxLines = 4,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.weight(1f)
                            )
                            FloatingActionButton(
                                onClick = {
                                    if (composerText.isNotBlank() || pendingImageBase64.isNotBlank()) {
                                        onPublishPost(composerText, pendingImageBase64, "", emptyList())
                                        composerText = ""
                                        pendingImageBase64 = ""
                                    }
                                },
                                containerColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Broadcast", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isSubscribed) "Subscribed • Only admins can post" else "Join this channel to follow updates",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onToggleSubscribe, modifier = Modifier.height(48.dp)) {
                            Text(if (isSubscribed) "Leave" else "Join Channel")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (posts.isEmpty()) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(channel.description.ifBlank { "No broadcasts posted yet." }, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(posts, key = { it.id }) { post ->
                        LaunchedEffect(post.id) {
                            if (currentUser.uid !in post.viewedBy) {
                                onMarkPostViewed(post.id)
                            }
                        }
                        ChannelPostCard(
                            post = post,
                            currentUserId = currentUser.uid,
                            onReact = { emoji -> onToggleReaction(post.id, emoji, post.reactions[currentUser.uid]) },
                            onVote = { idx -> onVotePoll(post.id, idx) }
                        )
                    }
                }
            }
        }
    }

    if (showPollCreator) {
        var pollQuestion by remember { mutableStateOf("") }
        var opt1 by remember { mutableStateOf("") }
        var opt2 by remember { mutableStateOf("") }
        var opt3 by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPollCreator = false },
            title = { Text("Create Channel Poll") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pollQuestion, onValueChange = { pollQuestion = it }, label = { Text("Question") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = opt1, onValueChange = { opt1 = it }, label = { Text("Option 1") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = opt2, onValueChange = { opt2 = it }, label = { Text("Option 2") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = opt3, onValueChange = { opt3 = it }, label = { Text("Option 3 (Optional)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val opts = listOf(opt1, opt2, opt3).map { it.trim() }.filter { it.isNotBlank() }
                        if (pollQuestion.isNotBlank() && opts.size >= 2) {
                            onPublishPost("", "", pollQuestion, opts)
                            showPollCreator = false
                        }
                    }
                ) { Text("Post Poll") }
            },
            dismissButton = { TextButton(onClick = { showPollCreator = false }) { Text("Cancel") } }
        )
    }

    if (showAiTopicDialog) {
        AlertDialog(
            onDismissRequest = { showAiTopicDialog = false },
            title = { Text("AI Broadcast Writer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Describe what you want to announce to your subscribers:", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = aiTopic,
                        onValueChange = { aiTopic = it },
                        label = { Text("Topic (Bengali or English)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = aiTopic.isNotBlank() && !isGeneratingAi,
                    onClick = {
                        scope.launch {
                            isGeneratingAi = true
                            composerText = onGenerateAiDraft(aiTopic)
                            isGeneratingAi = false
                            aiTopic = ""
                            showAiTopicDialog = false
                        }
                    }
                ) { Text(if (isGeneratingAi) "Drafting..." else "Draft Post") }
            },
            dismissButton = { TextButton(onClick = { showAiTopicDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ChannelPostCard(
    post: ChannelPost,
    currentUserId: String,
    onReact: (String) -> Unit,
    onVote: (Long) -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("MMM d • hh:mm a", Locale.getDefault()) }
    val timeStr = remember(post.timestamp) {
        post.timestamp?.toDate()?.let { timeFmt.format(it) } ?: "Just now"
    }
    val decodedBitmap = if (post.imageData.isNotBlank()) {
        BitmapSafeUtils.rememberBase64ImageBitmap(post.imageData, maxDim = 1024)
    } else null

    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(post.authorName.ifBlank { "Channel Admin" }, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("$timeStr • 👁 ${post.viewedBy.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (decodedBitmap != null) {
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = "Broadcast photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(14.dp))
                )
            }

            if (post.text.isNotBlank()) {
                Text(post.text, style = MaterialTheme.typography.bodyLarge)
            }

            if (post.pollQuestion.isNotBlank() && post.pollOptions.isNotEmpty()) {
                Text("📊 ${post.pollQuestion}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                val totalVotes = post.pollVotes.size
                val myVote = post.pollVotes[currentUserId]
                post.pollOptions.forEachIndexed { idx, opt ->
                    val count = post.pollVotes.values.count { it == idx.toLong() }
                    val pct = if (totalVotes > 0) ((count * 100f) / totalVotes).toInt() else 0
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (myVote == idx.toLong()) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().clickable { onVote(idx.toLong()) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(opt, fontWeight = FontWeight.Medium)
                            Text("$pct% ($count)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("👍", "❤️", "🔥", "🎉", "👏")) { emoji ->
                    val count = post.reactions.values.count { it == emoji }
                    val isMine = post.reactions[currentUserId] == emoji
                    FilterChip(
                        selected = isMine,
                        onClick = { onReact(emoji) },
                        label = { Text(if (count > 0) "$emoji $count" else emoji) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateChannelDialog(
    onCreate: (name: String, handle: String, desc: String, category: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var handle by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Community") }
    val categories = listOf("Community", "Tech", "News", "Study", "Business")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Broadcast Channel") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Channel Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = handle, onValueChange = { handle = it }, label = { Text("Public Handle") }, prefix = { Text("@") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.trim().length >= 2,
                onClick = { onCreate(name, handle, description, category) }
            ) { Text("Create Channel") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
