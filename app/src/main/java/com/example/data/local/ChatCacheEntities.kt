package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cached_chats")
data class CachedChatEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val isPinned: Boolean,
    val updatedAtMs: Long,
    val payloadJson: String
)

@Entity(tableName = "cached_messages")
data class CachedMessageEntity(
    @PrimaryKey val id: String,
    val chatId: String,
    val timestampMs: Long,
    val payloadJson: String
)
