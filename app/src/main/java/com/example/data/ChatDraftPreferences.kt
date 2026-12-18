package com.example.data

import android.content.Context

class ChatDraftPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("chatwave_drafts_prefs", Context.MODE_PRIVATE)

    fun loadDraft(chatId: String): String {
        if (chatId.isBlank()) return ""
        return prefs.getString("draft_$chatId", "") ?: ""
    }

    fun saveDraft(chatId: String, text: String) {
        if (chatId.isBlank()) return
        val editor = prefs.edit()
        if (text.isBlank()) {
            editor.remove("draft_$chatId")
        } else {
            editor.putString("draft_$chatId", text)
        }
        editor.apply()
    }

    fun clearDraft(chatId: String) {
        if (chatId.isBlank()) return
        prefs.edit().remove("draft_$chatId").apply()
    }

    fun loadAllDrafts(): Map<String, String> {
        val result = mutableMapOf<String, String>()
        prefs.all.forEach { (key, value) ->
            if (key.startsWith("draft_") && value is String && value.isNotBlank()) {
                result[key.removePrefix("draft_")] = value
            }
        }
        return result
    }
}
