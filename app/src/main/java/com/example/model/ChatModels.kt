package com.example.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId

data class UserProfile(
    @DocumentId val uid: String = "",
    val name: String = "",
    val email: String = "",
    val username: String = "",
    val phoneNumber: String = "",
    val photoUrl: String = "",
    val status: String = "Hey there! I am using ChatWave.",
    val lastSeen: Timestamp? = null
)

data class ChatThread(
    @DocumentId val id: String = "",
    val participants: List<String> = emptyList(),
    val participantNames: Map<String, String> = emptyMap(),
    val lastMessage: String = "",
    val updatedAt: Timestamp? = null,
    val isAiChat: Boolean = false
)

data class ChatMessage(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val text: String = "",
    val fileData: String = "",
    val fileName: String = "",
    val fileType: String = "", // "image", "document", "audio", "text"
    val timestamp: Timestamp? = null
)
