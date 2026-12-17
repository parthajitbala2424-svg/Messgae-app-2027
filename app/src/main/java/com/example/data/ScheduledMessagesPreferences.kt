package com.example.data

import android.content.Context
import com.example.service.ScheduledMessageWorker
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ScheduledMessageItem(
    val id: String,
    val chatId: String,
    val chatTitle: String,
    val text: String,
    val deliverAtMs: Long,
    val spoiler: Boolean = false,
    val silent: Boolean = false
)

class ScheduledMessagesPreferences(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("chatwave_scheduled_msgs", Context.MODE_PRIVATE)

    fun loadAll(): List<ScheduledMessageItem> {
        val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val chatId = obj.optString("chatId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val text = obj.optString("text").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                ScheduledMessageItem(
                    id = id,
                    chatId = chatId,
                    chatTitle = obj.optString("chatTitle", "Chat"),
                    text = text,
                    deliverAtMs = obj.optLong("deliverAtMs", 0L),
                    spoiler = obj.optBoolean("spoiler", false),
                    silent = obj.optBoolean("silent", false)
                )
            }.sortedBy { it.deliverAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveAll(items: List<ScheduledMessageItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("chatId", item.chatId)
            obj.put("chatTitle", item.chatTitle)
            obj.put("text", item.text)
            obj.put("deliverAtMs", item.deliverAtMs)
            obj.put("spoiler", item.spoiler)
            obj.put("silent", item.silent)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    fun enqueue(
        chatId: String,
        chatTitle: String,
        text: String,
        deliverAtMs: Long,
        spoiler: Boolean = false,
        silent: Boolean = false
    ): List<ScheduledMessageItem> {
        val current = loadAll().toMutableList()
        val newItem = ScheduledMessageItem(
            id = UUID.randomUUID().toString().take(10),
            chatId = chatId,
            chatTitle = chatTitle,
            text = text.trim(),
            deliverAtMs = deliverAtMs,
            spoiler = spoiler,
            silent = silent
        )
        current.add(newItem)
        val sorted = current.sortedBy { it.deliverAtMs }
        saveAll(sorted)
        ScheduledMessageWorker.schedule(appContext, newItem)
        return sorted
    }

    fun remove(id: String): List<ScheduledMessageItem> {
        val updated = loadAll().filterNot { it.id == id }
        saveAll(updated)
        ScheduledMessageWorker.cancel(appContext, id)
        return updated
    }

    companion object {
        private const val KEY_ITEMS = "scheduled_items_json"
    }
}
