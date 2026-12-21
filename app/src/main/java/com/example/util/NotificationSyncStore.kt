package com.example.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class NotifHistoryEntry(
    val senderName: String,
    val text: String,
    val isSelf: Boolean,
    val timestampMs: Long
)

object NotificationSyncStore {
    private const val PREFS_NAME = "chatwave_notif_sync_store"
    private const val KEY_INITIALIZED = "initialized"
    private const val KEY_LAST_TIMES = "last_chat_times"
    private const val KEY_NOTIFIED_CALLS = "notified_call_ids"
    private const val KEY_HISTORY_PREFIX = "msg_hist_"
    const val MAX_HISTORY_ENTRIES = 6
    private const val MAX_NOTIFIED_CALLS = 60

    fun shouldNotifyChat(
        prevMs: Long,
        updatedMs: Long,
        unreadCount: Int,
        isMuted: Boolean,
        fromOther: Boolean,
        isForeground: Boolean
    ): Boolean {
        return !isForeground &&
            !isMuted &&
            fromOther &&
            unreadCount > 0 &&
            updatedMs > prevMs
    }

    fun appendHistoryList(
        existing: List<NotifHistoryEntry>,
        entry: NotifHistoryEntry,
        maxEntries: Int = MAX_HISTORY_ENTRIES
    ): List<NotifHistoryEntry> {
        val cleanedText = entry.text.trim()
        if (cleanedText.isBlank()) return existing.takeLast(maxEntries)
        // Avoid duplicating the exact same trailing message on rapid retries
        val last = existing.lastOrNull()
        if (last != null && last.isSelf == entry.isSelf && last.senderName == entry.senderName && last.text == cleanedText && kotlin.math.abs(entry.timestampMs - last.timestampMs) < 3_000L) {
            return existing.takeLast(maxEntries)
        }
        return (existing + entry.copy(text = cleanedText)).takeLast(maxEntries)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isInitialized(context: Context): Boolean =
        prefs(context).getBoolean(KEY_INITIALIZED, false)

    fun getLastChatTime(context: Context, chatId: String): Long {
        if (chatId.isBlank()) return 0L
        return try {
            val raw = prefs(context).getString(KEY_LAST_TIMES, null) ?: return 0L
            JSONObject(raw).optLong(chatId, 0L)
        } catch (_: Throwable) {
            0L
        }
    }

    fun setLastChatTime(context: Context, chatId: String, timeMs: Long) {
        if (chatId.isBlank() || timeMs <= 0L) return
        try {
            val sp = prefs(context)
            val obj = try {
                JSONObject(sp.getString(KEY_LAST_TIMES, null) ?: "{}")
            } catch (_: Throwable) {
                JSONObject()
            }
            val current = obj.optLong(chatId, 0L)
            if (timeMs >= current) {
                obj.put(chatId, timeMs)
                sp.edit()
                    .putBoolean(KEY_INITIALIZED, true)
                    .putString(KEY_LAST_TIMES, obj.toString())
                    .apply()
            }
        } catch (_: Throwable) {
        }
    }

    fun seedInitialTimes(context: Context, times: Map<String, Long>) {
        try {
            val sp = prefs(context)
            val obj = try {
                JSONObject(sp.getString(KEY_LAST_TIMES, null) ?: "{}")
            } catch (_: Throwable) {
                JSONObject()
            }
            for ((chatId, timeMs) in times) {
                if (chatId.isNotBlank() && timeMs > obj.optLong(chatId, 0L)) {
                    obj.put(chatId, timeMs)
                }
            }
            sp.edit()
                .putBoolean(KEY_INITIALIZED, true)
                .putString(KEY_LAST_TIMES, obj.toString())
                .apply()
        } catch (_: Throwable) {
        }
    }

    fun hasNotifiedCall(context: Context, callId: String): Boolean {
        if (callId.isBlank()) return false
        return try {
            prefs(context).getStringSet(KEY_NOTIFIED_CALLS, emptySet())?.contains(callId) == true
        } catch (_: Throwable) {
            false
        }
    }

    fun markCallNotified(context: Context, callId: String) {
        if (callId.isBlank()) return
        try {
            val sp = prefs(context)
            val updated = sp.getStringSet(KEY_NOTIFIED_CALLS, emptySet()).orEmpty().toMutableList()
            if (!updated.contains(callId)) {
                updated.add(callId)
            }
            val trimmed = updated.takeLast(MAX_NOTIFIED_CALLS).toSet()
            sp.edit().putStringSet(KEY_NOTIFIED_CALLS, trimmed).apply()
        } catch (_: Throwable) {
        }
    }

    fun getMessageHistory(context: Context, chatId: String): List<NotifHistoryEntry> {
        if (chatId.isBlank()) return emptyList()
        return try {
            val raw = prefs(context).getString("$KEY_HISTORY_PREFIX$chatId", null) ?: return emptyList()
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val text = obj.optString("t", "").trim()
                    if (text.isBlank()) continue
                    add(
                        NotifHistoryEntry(
                            senderName = obj.optString("s", "ChatWave"),
                            text = text,
                            isSelf = obj.optBoolean("m", false),
                            timestampMs = obj.optLong("ts", System.currentTimeMillis())
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun appendMessageHistory(
        context: Context,
        chatId: String,
        senderName: String,
        text: String,
        isSelf: Boolean,
        timestampMs: Long = System.currentTimeMillis()
    ): List<NotifHistoryEntry> {
        if (chatId.isBlank()) return emptyList()
        val updated = appendHistoryList(
            existing = getMessageHistory(context, chatId),
            entry = NotifHistoryEntry(
                senderName = senderName.ifBlank { if (isSelf) "You" else "ChatWave" },
                text = text,
                isSelf = isSelf,
                timestampMs = timestampMs
            )
        )
        try {
            val arr = JSONArray()
            updated.forEach { e ->
                arr.put(
                    JSONObject().apply {
                        put("s", e.senderName)
                        put("t", e.text)
                        put("m", e.isSelf)
                        put("ts", e.timestampMs)
                    }
                )
            }
            prefs(context).edit().putString("$KEY_HISTORY_PREFIX$chatId", arr.toString()).apply()
        } catch (_: Throwable) {
        }
        return updated
    }

    fun clearMessageHistory(context: Context, chatId: String) {
        if (chatId.isBlank()) return
        try {
            prefs(context).edit().remove("$KEY_HISTORY_PREFIX$chatId").apply()
        } catch (_: Throwable) {
        }
    }

    fun clearAll(context: Context) {
        try {
            prefs(context).edit().clear().apply()
        } catch (_: Throwable) {
        }
    }
}
