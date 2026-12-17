package com.example.ui.contacts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.UserProfile
import com.example.ui.components.ChatWaveMainHeader
import com.example.ui.components.ExternalChannel
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.components.UserAvatar
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    allUsers: List<UserProfile>,
    onSearchUser: suspend (String) -> List<UserProfile>,
    onStartChat: suspend (UserProfile) -> Unit,
    onStartCall: suspend (UserProfile, String) -> Unit,
    onOpenSocialBridge: (channel: ExternalChannel, phone: String, instagram: String) -> Unit,
    onOpenMeetings: () -> Unit = {}
) {
    var query by remember { mutableStateOf("") }
    var remoteResults by remember { mutableStateOf<List<UserProfile>?>(null) }
    val scope = rememberCoroutineScope()

    val displayedUsers = remember(query, allUsers, remoteResults) {
        if (query.isBlank()) allUsers
        else {
            val q = query.trim().lowercase().removePrefix("@")
            val localMatches = allUsers.filter {
                it.name.lowercase().contains(q) ||
                    it.username.lowercase().contains(q) ||
                    it.phoneNumber.lowercase().contains(q) ||
                    it.instagramHandle.lowercase().contains(q) ||
                    it.email.lowercase().contains(q)
            }
            ((remoteResults ?: emptyList()) + localMatches).distinctBy { it.uid }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ChatWaveMainHeader(
                title = "People & Calls",
                subtitle = "${allUsers.size} contacts • Audio, Video & Meetings",
                actions = {
                    HeaderFrostedIconButton(
                        onClick = onOpenMeetings,
                        contentDescription = "New Meeting"
                    ) {
                        Icon(Icons.Default.Groups, contentDescription = "New Meeting")
                    }
                    HeaderFrostedIconButton(
                        onClick = { onOpenSocialBridge(ExternalChannel.WHATSAPP, "", "") },
                        contentDescription = "Omni-Send Hub"
                    ) {
                        Icon(Icons.Default.SendToMobile, contentDescription = "Omni-Send Hub")
                    }
                }
            )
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
                value = query,
                onValueChange = {
                    query = it
                    if (it.trim().length >= 2) {
                        scope.launch { remoteResults = onSearchUser(it) }
                    } else {
                        remoteResults = null
                    }
                },
                placeholder = { Text("Search @username, phone, Instagram, or name") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )

            if (displayedUsers.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No matching contacts found",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(displayedUsers, key = { it.uid }) { user ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { scope.launch { onStartChat(user) } },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    UserAvatar(
                                        name = user.name.ifBlank { user.username },
                                        photoUrl = user.photoUrl,
                                        size = 48.dp,
                                        isOnline = user.online && user.showOnlineStatus
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = user.name.ifBlank { user.username },
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        val handles = buildList {
                                            if (user.username.isNotBlank()) add("@${user.username}")
                                            if (user.phoneNumber.isNotBlank()) add(user.phoneNumber)
                                            if (user.instagramHandle.isNotBlank()) add("IG:@${user.instagramHandle}")
                                        }.joinToString(" • ")
                                        Text(
                                            text = handles,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (user.status.isNotBlank()) {
                                            Text(
                                                text = user.status,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(onClick = { scope.launch { onStartCall(user, "audio") } }) {
                                        Icon(Icons.Default.Call, contentDescription = "Voice Call ${user.name}", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { scope.launch { onStartCall(user, "video") } }) {
                                        Icon(Icons.Default.Videocam, contentDescription = "Video Call ${user.name}", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = { scope.launch { onStartChat(user) } },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .height(38.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Chat", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            onOpenSocialBridge(ExternalChannel.WHATSAPP, user.phoneNumber, user.instagramHandle)
                                        },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = Color(0xFF25D366).copy(alpha = 0.16f),
                                            contentColor = Color(0xFF128C7E)
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .height(38.dp)
                                    ) {
                                        Text("WhatsApp", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            onOpenSocialBridge(ExternalChannel.INSTAGRAM, user.phoneNumber, user.instagramHandle)
                                        },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = Color(0xFFC13584).copy(alpha = 0.16f),
                                            contentColor = Color(0xFFC13584)
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .height(38.dp)
                                    ) {
                                        Text("Instagram", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            onOpenSocialBridge(ExternalChannel.SMS, user.phoneNumber, user.instagramHandle)
                                        },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = Color(0xFF0284C7).copy(alpha = 0.16f),
                                            contentColor = Color(0xFF0284C7)
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .weight(0.85f)
                                            .minimumInteractiveComponentSize()
                                            .height(38.dp)
                                    ) {
                                        Text("SMS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
