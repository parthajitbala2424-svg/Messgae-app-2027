package com.example.data

import android.content.Context

class QuickTemplatesPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("chatwave_quick_templates", Context.MODE_PRIVATE)

    fun loadTemplates(): List<String> {
        val raw = prefs.getString(KEY_TEMPLATES, null)
        if (raw.isNullOrBlank()) {
            return listOf(
                "Hey! Call me when you are free.",
                "আমি একটু পরে কথা বলছি।",
                "On my way! Reaching in 10 mins.",
                "Thanks a lot! Let's catch up soon."
            )
        }
        return raw.split("||").filter { it.isNotBlank() }
    }

    fun addTemplate(text: String): List<String> {
        val clean = text.trim()
        if (clean.isBlank()) return loadTemplates()
        val updated = (listOf(clean) + loadTemplates()).distinct().take(12)
        prefs.edit().putString(KEY_TEMPLATES, updated.joinToString("||")).apply()
        return updated
    }

    fun removeTemplate(text: String): List<String> {
        val updated = loadTemplates().filter { it != text }
        prefs.edit().putString(KEY_TEMPLATES, updated.joinToString("||")).apply()
        return updated
    }

    companion object {
        private const val KEY_TEMPLATES = "saved_templates"
    }
}
