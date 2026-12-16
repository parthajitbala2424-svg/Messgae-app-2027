package com.example.ui.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AutoAwesomeMotion
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.ChatRepository
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.StatusStory
import com.example.model.UserProfile
import com.example.ui.chat.ChatListScreen
import com.example.ui.chat.ChatRoomScreen
import com.example.ui.contacts.ContactsScreen
import com.example.ui.profile.ProfileScreen
import com.example.ui.status.StatusScreen
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

sealed class Screen {
    object MainNav : Screen()
    data class Room(val chatId: String, val title: String) : Screen()
}

@Composable
fun MainAppScreen(
    user: FirebaseUser,
    chatRepository: ChatRepository,
    darkThemeEnabled: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSignOut: () -> Unit
) {
    var currentScreen by remember { mutableStateOf<Screen>(Screen.MainNav) }
    var selectedTab by remember { mutableStateOf(0) }
    var chats by remember { mutableStateOf<List<ChatThread>>(emptyList()) }
    var allUsers by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    var statuses by remember { mutableStateOf<List<StatusStory>>(emptyList()) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var activeChatThread by remember { mutableStateOf<ChatThread?>(null) }
    var userProfile by remember { mutableStateOf<UserProfile?>(null) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentUserId = user.uid
    val currentUserName = userProfile?.name?.ifBlank { user.displayName ?: "User" } ?: (user.displayName ?: "User")

    // Load or initialize profile & online presence
    LaunchedEffect(user.uid) {
        var profile = chatRepository.getUser(user.uid)
        if (profile == null) {
            profile = UserProfile(
                uid = user.uid,
                name = user.displayName ?: "User",
                email = user.email ?: "",
                username = user.email?.substringBefore("@")?.lowercase() ?: "user_${user.uid.take(5)}",
                phoneNumber = "",
                photoUrl = user.photoUrl?.toString() ?: "",
                online = true
            )
            chatRepository.saveOrUpdateUser(profile)
        } else {
            chatRepository.updatePresence(user.uid, true)
        }
        userProfile = profile
    }

    DisposableEffect(lifecycleOwner, currentUserId) {
        val observer = LifecycleEventObserver { _, event ->
            scope.launch {
                when (event) {
                    Lifecycle.Event.ON_RESUME -> chatRepository.updatePresence(currentUserId, true)
                    Lifecycle.Event.ON_PAUSE -> chatRepository.updatePresence(currentUserId, false)
                    else -> Unit
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(currentUserId) {
        chatRepository.observeChats(currentUserId).collectLatest { chats = it }
    }

    LaunchedEffect(currentUserId) {
        chatRepository.observeAllUsers(currentUserId).collectLatest { allUsers = it }
    }

    LaunchedEffect(currentUserId) {
        chatRepository.observeStatuses().collectLatest { statuses = it }
    }

    val activeRoom = currentScreen as? Screen.Room
    LaunchedEffect(activeRoom?.chatId) {
        if (activeRoom != null) {
            launch {
                chatRepository.observeChat(activeRoom.chatId).collectLatest { activeChatThread = it }
            }
            launch {
                chatRepository.observeMessages(activeRoom.chatId).collectLatest { list ->
                    messages = list
                    chatRepository.markChatAsRead(activeRoom.chatId, currentUserId, list)
                }
            }
        } else {
            activeChatThread = null
            messages = emptyList()
        }
    }

    val fallbackProfile = userProfile ?: UserProfile(
        uid = currentUserId,
        name = currentUserName,
        email = user.email ?: "",
        username = user.email?.substringBefore("@") ?: "user",
        photoUrl = user.photoUrl?.toString() ?: ""
    )

    when (val screen = currentScreen) {
        is Screen.Room -> {
            val otherUid = activeChatThread?.participants?.firstOrNull { it != currentUserId }
            val isOtherOnline = otherUid != null && allUsers.any { it.uid == otherUid && it.online }

            ChatRoomScreen(
                chatId = screen.chatId,
                chatTitle = screen.title,
                chatThread = activeChatThread,
                allChats = chats,
                currentUserId = currentUserId,
                currentUserName = currentUserName,
                isOtherOnline = isOtherOnline,
                messages = messages,
                onSendMessage = { text, fileData, fileName, fileType, fileSize, duration, replyTo, forwarded ->
                    chatRepository.sendMessage(
                        chatId = screen.chatId,
                        senderId = currentUserId,
                        senderName = currentUserName,
                        text = text,
                        fileData = fileData,
                        fileName = fileName,
                        fileType = fileType,
                        fileSize = fileSize,
                        audioDurationSec = duration,
                        replyTo = replyTo,
                        forwarded = forwarded
                    )
                },
                onTypingChanged = { typing -> chatRepository.setTypingStatus(screen.chatId, currentUserId, typing) },
                onToggleReaction = { msgId, emoji, current -> chatRepository.toggleReaction(screen.chatId, msgId, currentUserId, emoji, current) },
                onEditMessage = { msgId, newText -> chatRepository.editMessage(screen.chatId, msgId, newText) },
                onDeleteMessage = { msgId -> chatRepository.deleteMessage(screen.chatId, msgId) },
                onForwardMessage = { targetChatId, orig ->
                    chatRepository.sendMessage(
                        chatId = targetChatId,
                        senderId = currentUserId,
                        senderName = currentUserName,
                        text = orig.text,
                        fileData = orig.fileData,
                        fileName = orig.fileName,
                        fileType = orig.fileType,
                        fileSize = orig.fileSize,
                        audioDurationSec = orig.audioDurationSec,
                        replyTo = null,
                        forwarded = true
                    )
                },
                onTranslateMessage = { txt -> chatRepository.translateMessageWithAi(txt) },
                onGenerateSmartReplies = { txt -> chatRepository.generateSmartReplies(txt) },
                onBack = { currentScreen = Screen.MainNav },
                compressImage = { uri -> chatRepository.compressImageToBase64(context, uri) },
                readAttachment = { uri -> chatRepository.readFileWithMetadata(context, uri) },
                saveToDownloads = { b64, name, mime -> chatRepository.saveBase64ToDownloads(context, b64, name, mime) }
            )
        }
        is Screen.MainNav -> {
            val totalUnread = remember(chats, currentUserId) {
                chats.sumOf { it.unreadCounts[currentUserId] ?: 0 }
            }

            Scaffold(
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (totalUnread > 0) {
                                            Badge { Text(if (totalUnread > 99) "99+" else "$totalUnread") }
                                        }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Chats")
                                }
                            },
                            label = { Text("Chats") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(Icons.Default.AutoAwesomeMotion, contentDescription = "Status") },
                            label = { Text("Status") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(Icons.Default.Contacts, contentDescription = "People") },
                            label = { Text("People") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = { Icon(Icons.Default.Person, contentDescription = "Profile") },
                            label = { Text("Profile") }
                        )
                    }
                }
            ) { innerPadding ->
                Box(modifier = Modifier.padding(innerPadding)) {
                    when (selectedTab) {
                        0 -> ChatListScreen(
                            currentUserId = currentUserId,
                            chats = chats,
                            allUsers = allUsers,
                            onChatClick = { chat, title -> currentScreen = Screen.Room(chat.id, title) },
                            onStartAiChat = {
                                scope.launch {
                                    val aiChatId = chatRepository.getOrCreateAiChat(fallbackProfile)
                                    currentScreen = Screen.Room(aiChatId, "ChatWave AI")
                                }
                            },
                            onSearchUser = { q -> chatRepository.searchUsers(q, currentUserId) },
                            onStartDirectChat = { other ->
                                val chatId = chatRepository.getOrCreateChat(fallbackProfile, other)
                                currentScreen = Screen.Room(chatId, other.name.ifBlank { other.username })
                            },
                            onCreateGroupChat = { groupName, members ->
                                val chatId = chatRepository.createGroupChat(fallbackProfile, groupName, members)
                                currentScreen = Screen.Room(chatId, groupName)
                            },
                            onTogglePinChat = { chatId, pinned -> chatRepository.togglePinChat(chatId, currentUserId, pinned) }
                        )
                        1 -> StatusScreen(
                            currentUser = fallbackProfile,
                            statuses = statuses,
                            onPostStatus = { text, img, colorHex ->
                                chatRepository.postStatusStory(fallbackProfile, text, img, colorHex)
                            },
                            onMarkViewed = { statusId -> chatRepository.markStatusViewed(statusId, currentUserId) },
                            onDeleteStatus = { statusId -> chatRepository.deleteStatusStory(statusId) },
                            compressImage = { uri -> chatRepository.compressImageToBase64(context, uri) }
                        )
                        2 -> ContactsScreen(
                            allUsers = allUsers,
                            onSearchUser = { q -> chatRepository.searchUsers(q, currentUserId) },
                            onStartChat = { other ->
                                val chatId = chatRepository.getOrCreateChat(fallbackProfile, other)
                                currentScreen = Screen.Room(chatId, other.name.ifBlank { other.username })
                            }
                        )
                        else -> ProfileScreen(
                            user = user,
                            currentUserProfile = userProfile,
                            darkThemeEnabled = darkThemeEnabled,
                            onToggleDarkTheme = onToggleDarkTheme,
                            onUpdateProfile = { newName, newUsername, newPhone, newBio, online ->
                                val updated = fallbackProfile.copy(
                                    name = newName.trim().ifBlank { fallbackProfile.name },
                                    username = newUsername.lowercase().removePrefix("@").trim(),
                                    phoneNumber = newPhone.trim(),
                                    status = newBio.trim(),
                                    online = online
                                )
                                chatRepository.saveOrUpdateUser(updated)
                                userProfile = updated
                            },
                            onSignOut = {
                                scope.launch {
                                    chatRepository.updatePresence(currentUserId, false)
                                    onSignOut()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
