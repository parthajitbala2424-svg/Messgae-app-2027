package com.example.ui.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ChatThread
import com.example.model.UserProfile
import com.example.ui.components.UserAvatar
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatListScreen(
    currentUserId: String,
    chats: List<ChatThread>,
    allUsers: List<UserProfile>,
    onChatClick: (ChatThread, String) -> Unit,
    onStartAiChat: () -> Unit,
    onSearchUser: suspend (String) -> List<UserProfile>,
    onStartDirectChat: suspend (UserProfile) -> Unit,
    onCreateGroupChat: suspend (String, List<UserProfile>) -> Unit,
    onTogglePinChat: suspend (String, Boolean) -> Unit
) {
    var searchFilter by remember { mutableStateOf("") }
    var isSearchActive by remember { mutableStateOf(false) }
    var showNewChatDialog by remember { mutableStateOf(false) }
    var showGroupDialog by remember { mutableStateOf(false) }

    var dialogSearchQuery by remember { mutableStateOf("") }
    var dialogResults by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }

    var groupName by remember { mutableStateOf("") }
    var selectedGroupMembers by remember { mutableStateOf<Set<String>>(emptySet()) }
    val scope = rememberCoroutineScope()

    val onlineMap = remember(allUsers) { allUsers.associate { it.uid to it.online } }
    val filteredChats = remember(chats, searchFilter, currentUserId) {
        if (searchFilter.isBlank()) chats
        else {
            val q = searchFilter.trim().lowercase()
            chats.filter { chat ->
                val title = when {
                    chat.aiChat -> "ChatWave AI"
                    chat.group -> chat.groupName
                    else -> chat.participantNames.entries.firstOrNull { it.key != currentUserId }?.value ?: "Chat"
                }
                title.lowercase().contains(q) || chat.lastMessage.lowercase().contains(q)
            }
        }
    }

    Scaffold(
        topBar = {
            if (isSearchActive) {
                TopAppBar(
                    title = {
                        TextField(
                            value = searchFilter,
                            onValueChange = { searchFilter = it },
                            placeholder = { Text("Search chats or messages...") },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                                focusedIndicatorColor = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                                unfocusedIndicatorColor = MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            isSearchActive = false
                            searchFilter = ""
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Close Search")
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text("ChatWave", fontWeight = FontWeight.Bold)
                            Text(
                                text = "${allUsers.count { it.online }} online now",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { isSearchActive = true },
                            modifier = Modifier.testTag("search_chats_button")
                        ) {
                            Icon(Icons.Default.Search, contentDescription = "Search Chats")
                        }
                        IconButton(
                            onClick = { showGroupDialog = true },
                            modifier = Modifier.testTag("new_group_button")
                        ) {
                            Icon(Icons.Default.GroupAdd, contentDescription = "Create Group")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 88.dp)
        ) {
            item {
                Card(
                    onClick = onStartAiChat,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("ai_assistant_card"),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UserAvatar(
                            name = "ChatWave AI",
                            isAi = true,
                            size = 48.dp
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "ChatWave AI Assistant",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondary
                                ) {
                                    Text(
                                        text = "AI",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Ask anything, translate, write or brainstorm instantly",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.SmartToy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            if (filteredChats.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 80.dp, start = 24.dp, end = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (searchFilter.isBlank()) "No conversations yet" else "No matching chats",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Tap the chat button below to find friends by @username or phone number, or create a group!",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filteredChats, key = { it.id }) { chat ->
                    val otherUid = chat.participants.firstOrNull { it != currentUserId }
                    val displayName = when {
                        chat.aiChat -> "ChatWave AI"
                        chat.group -> chat.groupName.ifBlank { "Group Chat" }
                        else -> chat.participantNames.entries.firstOrNull { it.key != currentUserId }?.value ?: "Chat"
                    }
                    val photoUrl = if (!chat.group && !chat.aiChat && otherUid != null) {
                        chat.participantPhotos[otherUid] ?: ""
                    } else ""
                    val isOtherOnline = otherUid != null && (onlineMap[otherUid] == true)
                    val isPinned = currentUserId in chat.pinnedBy
                    val unread = chat.unreadCounts[currentUserId] ?: 0
                    val anyoneTyping = chat.typingUsers.any { it.key != currentUserId && it.value }
                    val timeStr = chat.updatedAt?.toDate()?.let {
                        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(it)
                    } ?: ""

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { onChatClick(chat, displayName) },
                                onLongClick = {
                                    scope.launch { onTogglePinChat(chat.id, isPinned) }
                                }
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UserAvatar(
                            name = displayName,
                            photoUrl = photoUrl,
                            size = 52.dp,
                            isOnline = isOtherOnline,
                            isGroup = chat.group,
                            isAi = chat.aiChat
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
                                    if (isPinned) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.Default.PushPin,
                                            contentDescription = "Pinned",
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.primary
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
                                Text(
                                    text = if (anyoneTyping) "typing..." else chat.lastMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (anyoneTyping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (anyoneTyping || unread > 0) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (unread > 0) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (unread > 99) "99+" else unread.toString(),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 82.dp, end = 16.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    )
                }
            }
        }
    }

    if (showNewChatDialog) {
        AlertDialog(
            onDismissRequest = { showNewChatDialog = false },
            title = { Text("Start New Chat") },
            text = {
                Column {
                    OutlinedTextField(
                        value = dialogSearchQuery,
                        onValueChange = { dialogSearchQuery = it },
                        label = { Text("Username, phone or email") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                isSearching = true
                                dialogResults = onSearchUser(dialogSearchQuery)
                                isSearching = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Search")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val displayList = if (dialogSearchQuery.isBlank()) allUsers else dialogResults
                    if (isSearching) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                    } else if (displayList.isEmpty()) {
                        Text("No users found", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                            items(displayList) { user ->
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
                                            onStartDirectChat(user)
                                            showNewChatDialog = false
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
}
