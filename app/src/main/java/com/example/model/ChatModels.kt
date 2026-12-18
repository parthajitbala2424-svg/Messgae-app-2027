package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val uid: String = "",
    val name: String = "",
    val email: String = "",
    val username: String = "",
    val phoneNumber: String = "",
    val instagramHandle: String = "",
    val photoUrl: String = "",
    val status: String = "Hey there! I am using ChatWave.",
    val online: Boolean = false,
    val showReadReceipts: Boolean = true,
    val showOnlineStatus: Boolean = true,
    val e2eePublicKey: String = "",
    val blockedUserIds: List<String> = emptyList(),
    val lastSeen: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatThread(
    @DocumentId val id: String = "",
    val participants: List<String> = emptyList(),
    val participantNames: Map<String, String> = emptyMap(),
    val participantPhotos: Map<String, String> = emptyMap(),
    val group: Boolean = false,
    val groupName: String = "",
    val adminId: String = "",
    val aiChat: Boolean = false,
    val lastMessage: String = "",
    val lastSenderId: String = "",
    val updatedAt: Timestamp? = null,
    val unreadCounts: Map<String, Int> = emptyMap(),
    val typingUsers: Map<String, Boolean> = emptyMap(),
    val pinnedBy: List<String> = emptyList(),
    val mutedBy: List<String> = emptyList(),
    val archivedBy: List<String> = emptyList(),
    val pinnedMessageId: String = "",
    val pinnedMessageText: String = "",
    val disappearSeconds: Long = 0L,
    val lastMessageReadBy: List<String> = emptyList(),
    val savedVault: Boolean = false,
    val topics: List<String> = emptyList()
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val text: String = "",
    val fileData: String = "",
    val fileName: String = "",
    val fileType: String = "text", // "text", "image", "document", "audio", "poll"
    val fileSize: Long = 0L,
    val audioDurationSec: Int = 0,
    val replyToId: String = "",
    val replyToSender: String = "",
    val replyToText: String = "",
    val reactions: Map<String, String> = emptyMap(),
    val readBy: List<String> = emptyList(),
    val starredBy: List<String> = emptyList(),
    val pollQuestion: String = "",
    val pollOptions: List<String> = emptyList(),
    val pollVotes: Map<String, Long> = emptyMap(),
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val forwarded: Boolean = false,
    val spoiler: Boolean = false,
    val silent: Boolean = false,
    val taskTitle: String = "",
    val taskItems: List<String> = emptyList(),
    val taskDoneBy: Map<String, List<String>> = emptyMap(),
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val locationLabel: String = "",
    val liveLocationUntilMs: Long = 0L,
    val viewOnce: Boolean = false,
    val viewOnceOpened: Boolean = false,
    val topicTag: String = "",
    val timestamp: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DeviceSession(
    @DocumentId val id: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val platform: String = "Android",
    val appVersion: String = "",
    val lastActive: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatusStory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val userPhoto: String = "",
    val text: String = "",
    val imageData: String = "",
    val bgColorHex: Long = 0xFF008069,
    val viewedBy: List<String> = emptyList(),
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val callerPhoto: String = "",
    val calleeId: String = "",
    val calleeName: String = "",
    val calleePhoto: String = "",
    val chatId: String = "",
    val callType: String = "audio", // "audio" or "video"
    val status: String = "ringing", // "ringing", "active", "ended", "declined", "missed"
    val callerMicMuted: Boolean = false,
    val calleeMicMuted: Boolean = false,
    val callerVideoOn: Boolean = true,
    val calleeVideoOn: Boolean = true,
    val durationSec: Long = 0L,
    val offerSdp: String = "",
    val answerSdp: String = "",
    val callerCandidates: List<String> = emptyList(),
    val calleeCandidates: List<String> = emptyList(),
    val callerVideoSnapshot: String = "",
    val calleeVideoSnapshot: String = "",
    val activeReaction: String = "",
    val reactionSenderId: String = "",
    val raisedHands: List<String> = emptyList(),
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class IceCandidateData(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0,
    val sdp: String = ""
)

@Keep
@IgnoreExtraProperties
data class MeetingSession(
    @DocumentId val id: String = "",
    val meetingCode: String = "",
    val title: String = "ChatWave Meeting",
    val hostId: String = "",
    val hostName: String = "",
    val hostPhoto: String = "",
    val status: String = "active", // "active", "ended"
    val participants: List<String> = emptyList(),
    val participantNames: Map<String, String> = emptyMap(),
    val participantPhotos: Map<String, String> = emptyMap(),
    val participantMuted: Map<String, Boolean> = emptyMap(),
    val participantVideoOff: Map<String, Boolean> = emptyMap(),
    val participantSnapshots: Map<String, String> = emptyMap(),
    val offerSdp: String = "",
    val raisedHands: List<String> = emptyList(),
    val activeReaction: String = "",
    val reactionSenderName: String = "",
    val screenSharingUid: String = "",
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MeetingChatMessage(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val text: String = "",
    val timestamp: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SketchStroke(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val colorArgb: Long = 0xFF34D399,
    val strokeWidth: Float = 6f,
    val points: List<String> = emptyList(),
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BroadcastChannel(
    @DocumentId val id: String = "",
    val name: String = "",
    val handle: String = "",
    val description: String = "",
    val category: String = "Community",
    val ownerId: String = "",
    val adminIds: List<String> = emptyList(),
    val subscriberIds: List<String> = emptyList(),
    val verified: Boolean = false,
    val lastPostText: String = "",
    val updatedAt: Timestamp? = null,
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChannelPost(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val text: String = "",
    val imageData: String = "",
    val pollQuestion: String = "",
    val pollOptions: List<String> = emptyList(),
    val pollVotes: Map<String, Long> = emptyMap(),
    val reactions: Map<String, String> = emptyMap(),
    val viewedBy: List<String> = emptyList(),
    val pinned: Boolean = false,
    val timestamp: Timestamp? = null
)

