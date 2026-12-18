package com.example.widget

import android.content.Context
import com.example.model.ChatThread
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

data class WidgetChatItem(
    val chatId: String,
    val title: String,
    val lastMessage: String,
    val unreadCount: Int,
    val timeLabel: String
)

object WidgetSnapshotPrefs {
    private const val PREFS_NAME = "chatwave_widget_prefs"
    private const val KEY_CHATS_JSON = "chats_json"
    private const val KEY_USER_NAME = "current_user_name"

    fun saveSnapshot(
        context: Context,
        currentUserId: String,
        currentUserName: String,
        chats: List<ChatThread>
    ) {
        try {
            val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
            val visible = chats
                .filter { currentUserId !in it.archivedBy }
                .sortedWith(
                    compareByDescending<ChatThread> { currentUserId in it.pinnedBy }
                        .thenByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                )
                .take(4)

            val arr = JSONArray()
            for (c in visible) {
                val title = when {
                    c.aiChat -> "ChatWave AI"
                    c.savedVault -> "Saved Vault"
                    c.group -> c.groupName.ifBlank { "Group Chat" }
                    else -> c.participantNames.entries.firstOrNull { it.key != currentUserId }?.value?.ifBlank { "Chat" } ?: "Chat"
                }
                val timeLabel = c.updatedAt?.toDate()?.let { timeFmt.format(it) } ?: ""
                val obj = JSONObject().apply {
                    put("chatId", c.id)
                    put("title", title)
                    put("lastMessage", c.lastMessage.ifBlank { "Tap to open chat" })
                    put("unreadCount", c.unreadCounts[currentUserId] ?: 0)
                    put("timeLabel", timeLabel)
                }
                arr.put(obj)
            }

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CHATS_JSON, arr.toString())
                .putString(KEY_USER_NAME, currentUserName)
                .apply()
        } catch (_: Throwable) {}
    }

    fun updateLatestOutgoingMessage(context: Context, chatId: String, text: String) {
        try {
            val items = loadSnapshot(context).toMutableList()
            val idx = items.indexOfFirst { it.chatId == chatId }
            if (idx >= 0) {
                val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
                val cur = items[idx]
                items[idx] = cur.copy(
                    lastMessage = text,
                    unreadCount = 0,
                    timeLabel = timeFmt.format(java.util.Date())
                )
                val arr = JSONArray()
                items.forEach { item ->
                    arr.put(
                        JSONObject().apply {
                            put("chatId", item.chatId)
                            put("title", item.title)
                            put("lastMessage", item.lastMessage)
                            put("unreadCount", item.unreadCount)
                            put("timeLabel", item.timeLabel)
                        }
                    )
                }
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_CHATS_JSON, arr.toString())
                    .apply()
            }
        } catch (_: Throwable) {}
    }

    fun loadSnapshot(context: Context): List<WidgetChatItem> {
        return try {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CHATS_JSON, null) ?: return emptyList()
            val arr = JSONArray(raw)
            val list = ArrayList<WidgetChatItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("chatId", "")
                if (id.isNotBlank()) {
                    list.add(
                        WidgetChatItem(
                            chatId = id,
                            title = o.optString("title", "Chat"),
                            lastMessage = o.optString("lastMessage", ""),
                            unreadCount = o.optInt("unreadCount", 0),
                            timeLabel = o.optString("timeLabel", "")
                        )
                    )
                }
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun loadUserName(context: Context): String {
        return try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_USER_NAME, "") ?: ""
        } catch (_: Throwable) {
            ""
        }
    }
}
