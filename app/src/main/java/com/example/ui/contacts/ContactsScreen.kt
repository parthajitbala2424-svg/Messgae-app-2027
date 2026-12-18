package com.example.ui.contacts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CallSession
import com.example.model.MeetingSession
import com.example.model.UserProfile
import com.example.ui.components.ChatWaveMainHeader
import com.example.ui.components.ExternalChannel
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.components.UserAvatar
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private enum class PeopleHubTab(val label: String) {
    CONTACTS("Contacts"),
    CALLS("Call Logs"),
    MEETINGS("Meetings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    allUsers: List<UserProfile>,
    currentUserId: String = "",
    recentCalls: List<CallSession> = emptyList(),
    activeMeetings: List<MeetingSession> = emptyList(),
    onSearchUser: suspend (String) -> List<UserProfile>,
    onStartChat: suspend (UserProfile) -> Unit,
    onStartCall: suspend (UserProfile, String) -> Unit,
    onOpenSocialBridge: (channel: ExternalChannel, phone: String, instagram: String) -> Unit,
    onOpenMeetings: () -> Unit = {},
    onJoinMeeting: (String) -> Unit = {},
    onOpenQrScanner: () -> Unit = {}
) {
    var selectedHubTab by remember { mutableStateOf(PeopleHubTab.CONTACTS) }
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
                title = "People & Calls Hub",
                subtitle = "${allUsers.size} contacts • ${recentCalls.size} calls • ${activeMeetings.size} live rooms",
                actions = {
                    HeaderFrostedIconButton(
                        onClick = onOpenQrScanner,
                        contentDescription = "Scan QR Code",
                        modifier = Modifier.testTag("contacts_qr_scanner_btn")
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan QR Code")
                    }
                    HeaderFrostedIconButton(
                        onClick = onOpenMeetings,
                        contentDescription = "New Meeting",
                        modifier = Modifier.testTag("contacts_new_meeting_btn")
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                // 3-tab hub switcher
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PeopleHubTab.entries.forEach { tab ->
                        val badgeCount = when (tab) {
                            PeopleHubTab.CONTACTS -> allUsers.size
                            PeopleHubTab.CALLS -> recentCalls.size
                            PeopleHubTab.MEETINGS -> activeMeetings.size
                        }
                        FilterChip(
                            selected = selectedHubTab == tab,
                            onClick = { selectedHubTab = tab },
                            label = {
                                Text(
                                    text = if (badgeCount > 0) "${tab.label} ($badgeCount)" else tab.label,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hub_tab_${tab.name.lowercase()}")
                        )
                    }
                }

                when (selectedHubTab) {
                    PeopleHubTab.CONTACTS -> {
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
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        )

                        Spacer(modifier = Modifier.height(6.dp))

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
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(displayedUsers, key = { it.uid }) { user ->
                                    ContactHubCard(
                                        user = user,
                                        onStartChat = { scope.launch { onStartChat(user) } },
                                        onStartCall = { type -> scope.launch { onStartCall(user, type) } },
                                        onOpenSocialBridge = { ch ->
                                            onOpenSocialBridge(ch, user.phoneNumber, user.instagramHandle)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    PeopleHubTab.CALLS -> {
                        if (recentCalls.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Default.Call,
                                        contentDescription = null,
                                        modifier = Modifier.size(48.dp),
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "No recent calls yet",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Start an encrypted HD voice or video call from any contact or chat.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(recentCalls, key = { it.id }) { call ->
                                    CallLogItemCard(
                                        call = call,
                                        currentUserId = currentUserId,
                                        allUsers = allUsers,
                                        onCallBack = { peer, callType ->
                                            scope.launch { onStartCall(peer, callType) }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    PeopleHubTab.MEETINGS -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.VideoCall,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Instant Conference Room", fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "Create or join by code with live video, chat & AI recap",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        )
                                    }
                                    Button(
                                        onClick = onOpenMeetings,
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("New")
                                    }
                                }
                            }

                            if (activeMeetings.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            Icons.Default.Groups,
                                            contentDescription = null,
                                            modifier = Modifier.size(48.dp),
                                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = "No active meetings right now",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Tap New above to launch an instant room and invite anyone.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(activeMeetings, key = { it.id }) { meeting ->
                                        MeetingHubCard(
                                            meeting = meeting,
                                            onJoin = { onJoinMeeting(meeting.meetingCode) }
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

@Composable
private fun ContactHubCard(
    user: UserProfile,
    onStartChat: () -> Unit,
    onStartCall: (String) -> Unit,
    onOpenSocialBridge: (ExternalChannel) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onStartChat),
        shape = RoundedCornerShape(18.dp)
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
                IconButton(onClick = { onStartCall("audio") }) {
                    Icon(Icons.Default.Call, contentDescription = "Voice Call ${user.name}", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { onStartCall("video") }) {
                    Icon(Icons.Default.Videocam, contentDescription = "Video Call ${user.name}", tint = MaterialTheme.colorScheme.primary)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onStartChat,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Message", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = { onOpenSocialBridge(ExternalChannel.WHATSAPP) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color(0xFF25D366).copy(alpha = 0.16f),
                            contentColor = Color(0xFF128C7E)
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Default.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("WhatsApp", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onOpenSocialBridge(ExternalChannel.INSTAGRAM) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color(0xFFC13584).copy(alpha = 0.16f),
                            contentColor = Color(0xFFC13584)
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Instagram", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = { onOpenSocialBridge(ExternalChannel.SMS) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color(0xFF0284C7).copy(alpha = 0.16f),
                            contentColor = Color(0xFF0284C7)
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("SMS", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun CallLogItemCard(
    call: CallSession,
    currentUserId: String,
    allUsers: List<UserProfile>,
    onCallBack: (UserProfile, String) -> Unit
) {
    val isOutgoing = call.callerId == currentUserId
    val peerId = if (isOutgoing) call.calleeId else call.callerId
    val peerName = if (isOutgoing) call.calleeName else call.callerName
    val peerPhoto = if (isOutgoing) call.calleePhoto else call.callerPhoto
    val isMissedOrDeclined = call.status == "missed" || call.status == "declined"

    val peerProfile = remember(peerId, allUsers) {
        allUsers.firstOrNull { it.uid == peerId } ?: UserProfile(
            uid = peerId,
            name = peerName.ifBlank { "ChatWave User" },
            photoUrl = peerPhoto
        )
    }

    val callTimeFmt = remember { SimpleDateFormat("MMM d, hh:mm a", Locale.getDefault()) }
    val timeStr = remember(call.createdAt) {
        call.createdAt?.toDate()?.let {
            callTimeFmt.format(it)
        } ?: "Just now"
    }

    val durationText = if (call.durationSec > 0L) {
        val m = call.durationSec / 60
        val s = call.durationSec % 60
        " • %d:%02d".format(m, s)
    } else ""

    Card(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UserAvatar(
                name = peerName.ifBlank { "User" },
                photoUrl = peerPhoto,
                size = 46.dp,
                isOnline = peerProfile.online && peerProfile.showOnlineStatus
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = peerName.ifBlank { "ChatWave User" },
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isMissedOrDeclined && !isOutgoing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        imageVector = when {
                            isMissedOrDeclined -> Icons.AutoMirrored.Filled.CallMissed
                            isOutgoing -> Icons.AutoMirrored.Filled.CallMade
                            else -> Icons.AutoMirrored.Filled.CallReceived
                        },
                        contentDescription = null,
                        tint = if (isMissedOrDeclined) MaterialTheme.colorScheme.error else Color(0xFF10B981),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${call.callType.replaceFirstChar { it.uppercase() }} • $timeStr$durationText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = { onCallBack(peerProfile, "audio") }) {
                Icon(Icons.Default.Call, contentDescription = "Voice Call $peerName", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { onCallBack(peerProfile, "video") }) {
                Icon(Icons.Default.Videocam, contentDescription = "Video Call $peerName", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun MeetingHubCard(
    meeting: MeetingSession,
    onJoin: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = meeting.title.ifBlank { "ChatWave Meeting" },
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Code: ${meeting.meetingCode} • ${meeting.participants.size} inside • Host: ${meeting.hostName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onJoin,
                modifier = Modifier.height(48.dp)
            ) {
                Text("Join", fontWeight = FontWeight.Bold)
            }
        }
    }
}
