package com.example.data

import android.content.Context

data class WebBookmark(
    val title: String,
    val url: String
)

class WebBookmarksPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("chatwave_web_bookmarks", Context.MODE_PRIVATE)

    fun loadBookmarks(): List<WebBookmark> {
        val raw = prefs.getString(KEY_BOOKMARKS, null)
        if (raw.isNullOrBlank()) {
            return listOf(
                WebBookmark("Google Search", "https://www.google.com"),
                WebBookmark("YouTube", "https://m.youtube.com"),
                WebBookmark("Wikipedia", "https://en.wikipedia.org"),
                WebBookmark("GitHub", "https://github.com")
            )
        }
        return raw.split(";;").mapNotNull { entry ->
            val parts = entry.split("||")
            if (parts.size == 2 && parts[1].isNotBlank()) WebBookmark(parts[0], parts[1]) else null
        }
    }

    fun addBookmark(title: String, rawUrl: String): List<WebBookmark> {
        val url = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) {
            rawUrl.trim()
        } else {
            "https://${rawUrl.trim()}"
        }
        val cleanTitle = title.trim().ifBlank { url }
        val updated = (listOf(WebBookmark(cleanTitle, url)) + loadBookmarks())
            .distinctBy { it.url.lowercase() }
            .take(15)
        save(updated)
        return updated
    }

    fun removeBookmark(url: String): List<WebBookmark> {
        val updated = loadBookmarks().filter { it.url != url }
        save(updated)
        return updated
    }

    private fun save(list: List<WebBookmark>) {
        val encoded = list.joinToString(";;") { "${it.title.replace("||", " ").replace(";;", " ")}||${it.url}" }
        prefs.edit().putString(KEY_BOOKMARKS, encoded).apply()
    }

    companion object {
        private const val KEY_BOOKMARKS = "bookmarks_v1"
    }
}
