package com.example.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CustomChatFolder(
    val id: String,
    val name: String,
    val chatIds: List<String>
)

class CustomFoldersPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("chatwave_custom_folders", Context.MODE_PRIVATE)

    fun loadFolders(): List<CustomChatFolder> {
        val raw = prefs.getString(KEY_FOLDERS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = obj.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val chatsArr = obj.optJSONArray("chatIds") ?: JSONArray()
                val chatIds = (0 until chatsArr.length()).mapNotNull { j -> chatsArr.optString(j).takeIf { it.isNotBlank() } }
                CustomChatFolder(id = id, name = name, chatIds = chatIds)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveFolders(folders: List<CustomChatFolder>) {
        val arr = JSONArray()
        folders.forEach { folder ->
            val obj = JSONObject()
            obj.put("id", folder.id)
            obj.put("name", folder.name)
            obj.put("chatIds", JSONArray(folder.chatIds))
            arr.put(obj)
        }
        prefs.edit().putString(KEY_FOLDERS, arr.toString()).apply()
    }

    fun upsertFolder(id: String?, name: String, chatIds: List<String>): List<CustomChatFolder> {
        val cleanName = name.trim().take(24)
        if (cleanName.isBlank()) return loadFolders()
        val current = loadFolders().toMutableList()
        val targetId = id ?: UUID.randomUUID().toString().take(8)
        val newFolder = CustomChatFolder(targetId, cleanName, chatIds.distinct())
        val idx = current.indexOfFirst { it.id == targetId }
        if (idx >= 0) current[idx] = newFolder else current.add(newFolder)
        saveFolders(current)
        return current
    }

    fun deleteFolder(id: String): List<CustomChatFolder> {
        val updated = loadFolders().filterNot { it.id == id }
        saveFolders(updated)
        return updated
    }

    companion object {
        private const val KEY_FOLDERS = "folders_json"
    }
}
