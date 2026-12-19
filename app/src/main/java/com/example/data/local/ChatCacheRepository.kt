package com.example.data.local

import android.content.Context
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date

class ChatCacheRepository(context: Context) {
    private val appContext = context.applicationContext
    private val dao = ChatLocalDatabase.getInstance(appContext).chatCacheDao()

    suspend fun getCachedChats(ownerUid: String): List<ChatThread> = withContext(Dispatchers.IO) {
        if (ownerUid.isBlank()) return@withContext emptyList()
        try {
            dao.getChatsForUser(ownerUid).mapNotNull { decodeChat(it.payloadJson) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun cacheChats(ownerUid: String, chats: List<ChatThread>) = withContext(Dispatchers.IO) {
        if (ownerUid.isBlank()) return@withContext
        try {
            val entities = chats.map { chat ->
                CachedChatEntity(
                    id = chat.id,
                    ownerUid = ownerUid,
                    isPinned = ownerUid in chat.pinnedBy,
                    updatedAtMs = chat.updatedAt?.toDate()?.time ?: 0L,
                    payloadJson = encodeChat(chat).toString()
                )
            }
            dao.deleteChatsForUser(ownerUid)
            if (entities.isNotEmpty()) {
                dao.upsertChats(entities)
            }
        } catch (_: Exception) {}
    }

    suspend fun getCachedMessages(chatId: String): List<ChatMessage> = withContext(Dispatchers.IO) {
        if (chatId.isBlank()) return@withContext emptyList()
        try {
            dao.getMessagesForChat(chatId).mapNotNull { decodeMessage(it.payloadJson) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun getCachedMessagesPaged(chatId: String, limit: Int, offset: Int): List<ChatMessage> = withContext(Dispatchers.IO) {
        if (chatId.isBlank()) return@withContext emptyList()
        try {
            dao.getMessagesPaged(chatId, limit.coerceIn(1, 200), offset.coerceAtLeast(0))
                .mapNotNull { decodeMessage(it.payloadJson) }
                .reversed()
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun searchMessagesOffline(query: String): List<ChatMessage> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()
        try {
            dao.searchMessagesOffline(clean).mapNotNull { decodeMessage(it.payloadJson) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun cacheMessages(chatId: String, messages: List<ChatMessage>) = withContext(Dispatchers.IO) {
        if (chatId.isBlank()) return@withContext
        try {
            // Keep latest 250 messages per room and skip huge inline binary blobs > 120KB in offline cache
            val entities = messages.takeLast(250).map { msg ->
                val lightFileData = if (msg.fileData.length > 160_000 || msg.viewOnce) "" else msg.fileData
                val cacheMsg = msg.copy(fileData = lightFileData)
                CachedMessageEntity(
                    id = cacheMsg.id,
                    chatId = chatId,
                    timestampMs = cacheMsg.timestamp?.toDate()?.time ?: 0L,
                    payloadJson = encodeMessage(cacheMsg).toString()
                )
            }
            dao.deleteMessagesForChat(chatId)
            if (entities.isNotEmpty()) {
                dao.upsertMessages(entities)
            }
        } catch (_: Exception) {}
    }

    suspend fun clearAllCache() = withContext(Dispatchers.IO) {
        try {
            dao.clearAllMessages()
            dao.clearAllChats()
        } catch (_: Exception) {}
    }

    fun getDatabaseSizeBytes(): Long {
        val dbFile = appContext.getDatabasePath(ChatLocalDatabase.DB_NAME)
        val walFile = java.io.File("${dbFile.absolutePath}-wal")
        val shmFile = java.io.File("${dbFile.absolutePath}-shm")
        return listOf(dbFile, walFile, shmFile).sumOf { if (it.exists()) it.length() else 0L }
    }

    private fun encodeChat(c: ChatThread): JSONObject {
        return JSONObject().apply {
            put("id", c.id)
            put("participants", JSONArray(c.participants))
            put("participantNames", JSONObject(c.participantNames))
            put("participantPhotos", JSONObject(c.participantPhotos))
            put("group", c.group)
            put("groupName", c.groupName)
            put("adminId", c.adminId)
            put("aiChat", c.aiChat)
            put("lastMessage", c.lastMessage)
            put("lastSenderId", c.lastSenderId)
            put("updatedAtMs", c.updatedAt?.toDate()?.time ?: 0L)
            put("unreadCounts", JSONObject().apply {
                c.unreadCounts.forEach { (k, v) -> put(k, v) }
            })
            put("pinnedBy", JSONArray(c.pinnedBy))
            put("mutedBy", JSONArray(c.mutedBy))
            put("archivedBy", JSONArray(c.archivedBy))
            put("pinnedMessageId", c.pinnedMessageId)
            put("pinnedMessageText", c.pinnedMessageText)
            put("disappearSeconds", c.disappearSeconds)
            put("lastMessageReadBy", JSONArray(c.lastMessageReadBy))
            put("savedVault", c.savedVault)
            put("topics", JSONArray(c.topics))
        }
    }

    private fun decodeChat(jsonStr: String): ChatThread? {
        return try {
            val o = JSONObject(jsonStr)
            val updatedMs = o.optLong("updatedAtMs", 0L)
            ChatThread(
                id = o.optString("id"),
                participants = o.optJSONArray("participants").toStringList(),
                participantNames = o.optJSONObject("participantNames").toStringMap(),
                participantPhotos = o.optJSONObject("participantPhotos").toStringMap(),
                group = o.optBoolean("group", false),
                groupName = o.optString("groupName"),
                adminId = o.optString("adminId"),
                aiChat = o.optBoolean("aiChat", false),
                lastMessage = o.optString("lastMessage"),
                lastSenderId = o.optString("lastSenderId"),
                updatedAt = if (updatedMs > 0L) Timestamp(Date(updatedMs)) else null,
                unreadCounts = o.optJSONObject("unreadCounts").toIntMap(),
                pinnedBy = o.optJSONArray("pinnedBy").toStringList(),
                mutedBy = o.optJSONArray("mutedBy").toStringList(),
                archivedBy = o.optJSONArray("archivedBy").toStringList(),
                pinnedMessageId = o.optString("pinnedMessageId"),
                pinnedMessageText = o.optString("pinnedMessageText"),
                disappearSeconds = o.optLong("disappearSeconds", 0L),
                lastMessageReadBy = o.optJSONArray("lastMessageReadBy").toStringList(),
                savedVault = o.optBoolean("savedVault", false),
                topics = o.optJSONArray("topics").toStringList()
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeMessage(m: ChatMessage): JSONObject {
        return JSONObject().apply {
            put("id", m.id)
            put("senderId", m.senderId)
            put("senderName", m.senderName)
            put("text", m.text)
            put("fileData", m.fileData)
            put("fileName", m.fileName)
            put("fileType", m.fileType)
            put("fileSize", m.fileSize)
            put("audioDurationSec", m.audioDurationSec)
            put("replyToId", m.replyToId)
            put("replyToSender", m.replyToSender)
            put("replyToText", m.replyToText)
            put("reactions", JSONObject(m.reactions))
            put("readBy", JSONArray(m.readBy))
            put("starredBy", JSONArray(m.starredBy))
            put("pollQuestion", m.pollQuestion)
            put("pollOptions", JSONArray(m.pollOptions))
            put("pollVotes", JSONObject().apply {
                m.pollVotes.forEach { (k, v) -> put(k, v) }
            })
            put("edited", m.edited)
            put("deleted", m.deleted)
            put("forwarded", m.forwarded)
            put("spoiler", m.spoiler)
            put("silent", m.silent)
            put("taskTitle", m.taskTitle)
            put("taskItems", JSONArray(m.taskItems))
            put("taskDoneBy", JSONObject().apply {
                m.taskDoneBy.forEach { (k, v) -> put(k, JSONArray(v)) }
            })
            put("latitude", m.latitude)
            put("longitude", m.longitude)
            put("locationLabel", m.locationLabel)
            put("liveLocationUntilMs", m.liveLocationUntilMs)
            put("viewOnce", m.viewOnce)
            put("viewOnceOpened", m.viewOnceOpened)
            put("topicTag", m.topicTag)
            put("timestampMs", m.timestamp?.toDate()?.time ?: 0L)
        }
    }

    private fun decodeMessage(jsonStr: String): ChatMessage? {
        return try {
            val o = JSONObject(jsonStr)
            val tsMs = o.optLong("timestampMs", 0L)
            ChatMessage(
                id = o.optString("id"),
                senderId = o.optString("senderId"),
                senderName = o.optString("senderName"),
                text = o.optString("text"),
                fileData = o.optString("fileData"),
                fileName = o.optString("fileName"),
                fileType = o.optString("fileType", "text"),
                fileSize = o.optLong("fileSize", 0L),
                audioDurationSec = o.optInt("audioDurationSec", 0),
                replyToId = o.optString("replyToId"),
                replyToSender = o.optString("replyToSender"),
                replyToText = o.optString("replyToText"),
                reactions = o.optJSONObject("reactions").toStringMap(),
                readBy = o.optJSONArray("readBy").toStringList(),
                starredBy = o.optJSONArray("starredBy").toStringList(),
                pollQuestion = o.optString("pollQuestion"),
                pollOptions = o.optJSONArray("pollOptions").toStringList(),
                pollVotes = o.optJSONObject("pollVotes").toLongMap(),
                edited = o.optBoolean("edited", false),
                deleted = o.optBoolean("deleted", false),
                forwarded = o.optBoolean("forwarded", false),
                spoiler = o.optBoolean("spoiler", false),
                silent = o.optBoolean("silent", false),
                taskTitle = o.optString("taskTitle"),
                taskItems = o.optJSONArray("taskItems").toStringList(),
                taskDoneBy = o.optJSONObject("taskDoneBy").toStringListMap(),
                latitude = o.optDouble("latitude", 0.0),
                longitude = o.optDouble("longitude", 0.0),
                locationLabel = o.optString("locationLabel"),
                liveLocationUntilMs = o.optLong("liveLocationUntilMs", 0L),
                viewOnce = o.optBoolean("viewOnce", false),
                viewOnceOpened = o.optBoolean("viewOnceOpened", false),
                topicTag = o.optString("topicTag"),
                timestamp = if (tsMs > 0L) Timestamp(Date(tsMs)) else null
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotEmpty() } }
    }

    private fun JSONObject?.toStringMap(): Map<String, String> {
        if (this == null) return emptyMap()
        val res = mutableMapOf<String, String>()
        keys().forEach { k -> res[k] = optString(k) }
        return res
    }

    private fun JSONObject?.toIntMap(): Map<String, Int> {
        if (this == null) return emptyMap()
        val res = mutableMapOf<String, Int>()
        keys().forEach { k -> res[k] = optInt(k, 0) }
        return res
    }

    private fun JSONObject?.toLongMap(): Map<String, Long> {
        if (this == null) return emptyMap()
        val res = mutableMapOf<String, Long>()
        keys().forEach { k -> res[k] = optLong(k, 0L) }
        return res
    }

    private fun JSONObject?.toStringListMap(): Map<String, List<String>> {
        if (this == null) return emptyMap()
        val res = mutableMapOf<String, List<String>>()
        keys().forEach { k -> res[k] = optJSONArray(k).toStringList() }
        return res
    }
}
