package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ChatCacheDao {
    @Query("SELECT * FROM cached_chats WHERE ownerUid = :ownerUid ORDER BY isPinned DESC, updatedAtMs DESC")
    suspend fun getChatsForUser(ownerUid: String): List<CachedChatEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChats(chats: List<CachedChatEntity>)

    @Query("DELETE FROM cached_chats WHERE ownerUid = :ownerUid")
    suspend fun deleteChatsForUser(ownerUid: String)

    @Query("SELECT * FROM cached_messages WHERE chatId = :chatId ORDER BY timestampMs ASC")
    suspend fun getMessagesForChat(chatId: String): List<CachedMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(messages: List<CachedMessageEntity>)

    @Query("DELETE FROM cached_messages WHERE chatId = :chatId")
    suspend fun deleteMessagesForChat(chatId: String)

    @Query("DELETE FROM cached_chats")
    suspend fun clearAllChats()

    @Query("DELETE FROM cached_messages")
    suspend fun clearAllMessages()
}
