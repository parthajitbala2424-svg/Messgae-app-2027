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

    @Query("SELECT * FROM cached_messages WHERE chatId = :chatId ORDER BY timestampMs DESC LIMIT :limit OFFSET :offset")
    suspend fun getMessagesPaged(chatId: String, limit: Int, offset: Int): List<CachedMessageEntity>

    @Query("SELECT * FROM cached_messages WHERE LOWER(payloadJson) LIKE '%' || LOWER(:query) || '%' ORDER BY timestampMs DESC LIMIT 60")
    suspend fun searchMessagesOffline(query: String): List<CachedMessageEntity>

    @Query("SELECT COUNT(*) FROM cached_messages")
    suspend fun countCachedMessages(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(messages: List<CachedMessageEntity>)

    @Query("DELETE FROM cached_messages WHERE chatId = :chatId")
    suspend fun deleteMessagesForChat(chatId: String)

    @Query("DELETE FROM cached_chats")
    suspend fun clearAllChats()

    @Query("DELETE FROM cached_messages")
    suspend fun clearAllMessages()
}
