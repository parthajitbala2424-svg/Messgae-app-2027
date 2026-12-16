package com.example.ui.main

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.example.data.ChatRepository
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.UserProfile
import com.example.ui.chat.ChatListScreen
import com.example.ui.chat.ChatRoomScreen
import com.example.ui.profile.ProfileScreen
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
    onSignOut: () -> Unit
) {
    var currentScreen by remember { mutableStateOf<Screen>(Screen.MainNav) }
    var selectedTab by remember { mutableStateOf(0) }
    var chats by remember { mutableStateOf<List<ChatThread>>(emptyList()) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var userProfile by remember { mutableStateOf<UserProfile?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val currentUserId = user.uid
    val currentUserName = user.displayName ?: "User"

    LaunchedEffect(user) {
        var profile = chatRepository.getUser(user.uid)
        if (profile == null) {
            profile = UserProfile(
                uid = user.uid,
                name = user.displayName ?: "User",
                email = user.email ?: "",
                username = user.email?.substringBefore("@") ?: "user_${user.uid.take(5)}",
                phoneNumber = "",
                photoUrl = user.photoUrl?.toString() ?: ""
            )
            chatRepository.saveOrUpdateUser(profile)
        }
        userProfile = profile
    }

    LaunchedEffect(currentUserId) {
        chatRepository.observeChats(currentUserId).collectLatest {
            chats = it
        }
    }

    val activeRoom = (currentScreen as? Screen.Room)
    LaunchedEffect(activeRoom?.chatId) {
        if (activeRoom != null) {
            chatRepository.observeMessages(activeRoom.chatId).collectLatest {
                messages = it
            }
        } else {
            messages = emptyList()
        }
    }

    when (val screen = currentScreen) {
        is Screen.Room -> {
            ChatRoomScreen(
                chatId = screen.chatId,
                chatTitle = screen.title,
                currentUserId = currentUserId,
                currentUserName = currentUserName,
                messages = messages,
                onSendMessage = { text, fileData, fileName, fileType ->
                    chatRepository.sendMessage(screen.chatId, currentUserId, currentUserName, text, fileData, fileName, fileType)
                },
                onBack = { currentScreen = Screen.MainNav },
                uriToBase64 = { uri -> chatRepository.uriToBase64(context, uri) }
            )
        }
        is Screen.MainNav -> {
            Scaffold(
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(Icons.Default.Chat, contentDescription = "Chats") },
                            label = { Text("Chats") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(Icons.Default.Person, contentDescription = "Profile") },
                            label = { Text("Profile") }
                        )
                    }
                }
            ) { innerPadding ->
                Box(modifier = Modifier.padding(innerPadding)) {
                    if (selectedTab == 0) {
                        ChatListScreen(
                            currentUserId = currentUserId,
                            currentUserName = currentUserName,
                            chats = chats,
                            onChatClick = { chatId, title ->
                                currentScreen = Screen.Room(chatId, title)
                            },
                            onStartAiChat = {
                                scope.launch {
                                    val aiChatId = chatRepository.getOrCreateAiChat(currentUserId)
                                    currentScreen = Screen.Room(aiChatId, "ChatWave AI")
                                }
                            },
                            onSearchUser = { query ->
                                chatRepository.searchUsers(query, currentUserId)
                            },
                            onStartDirectChat = { otherUserId, otherName ->
                                scope.launch {
                                    val chatId = chatRepository.getOrCreateChat(currentUserId, otherUserId, otherName)
                                    currentScreen = Screen.Room(chatId, otherName)
                                }
                            }
                        )
                    } else {
                        ProfileScreen(
                            user = user,
                            currentUserProfile = userProfile,
                            onUpdateProfile = { newUsername, newPhone ->
                                userProfile?.let {
                                    val updated = it.copy(username = newUsername, phoneNumber = newPhone)
                                    chatRepository.saveOrUpdateUser(updated)
                                    userProfile = updated
                                }
                            },
                            onSignOut = onSignOut
                        )
                    }
                }
            }
        }
    }
}
