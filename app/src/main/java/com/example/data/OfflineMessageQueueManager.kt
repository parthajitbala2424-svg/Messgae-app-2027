package com.example.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.service.OfflineMessageQueueWorker
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class QueuedOfflineMessage(
    val id: String = UUID.randomUUID().toString(),
    val chatId: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val fileData: String = "",
    val fileName: String = "",
    val fileType: String = "text",
    val fileSize: Long = 0L,
    val audioDurationSec: Int = 0,
    val spoiler: Boolean = false,
    val silent: Boolean = false,
    val viewOnce: Boolean = false,
    val topicTag: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

object OfflineMessageQueueManager {
    private const val PREFS_NAME = "chatwave_offline_queue"
    private const val KEY_QUEUE = "queued_messages_json"
    private const val UNIQUE_WORK_NAME = "chatwave_offline_flush"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun getAllPending(context: Context): List<QueuedOfflineMessage> {
        val raw = prefs(context).getString(KEY_QUEUE, "[]") ?: "[]"
        val out = mutableListOf<QueuedOfflineMessage>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out += QueuedOfflineMessage(
                    id = o.optString("id"),
                    chatId = o.optString("chatId"),
                    senderId = o.optString("senderId"),
                    senderName = o.optString("senderName"),
                    text = o.optString("text"),
                    fileData = o.optString("fileData"),
                    fileName = o.optString("fileName"),
                    fileType = o.optString("fileType", "text"),
                    fileSize = o.optLong("fileSize", 0L),
                    audioDurationSec = o.optInt("audioDurationSec", 0),
                    spoiler = o.optBoolean("spoiler", false),
                    silent = o.optBoolean("silent", false),
                    viewOnce = o.optBoolean("viewOnce", false),
                    topicTag = o.optString("topicTag"),
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                )
            }
        } catch (_: Throwable) {
        }
        return out
    }

    fun getPendingForChat(context: Context, chatId: String): List<QueuedOfflineMessage> =
        getAllPending(context).filter { it.chatId == chatId }

    @Synchronized
    private fun saveAll(context: Context, list: List<QueuedOfflineMessage>) {
        val arr = JSONArray()
        list.forEach { m ->
            val o = JSONObject().apply {
                put("id", m.id)
                put("chatId", m.chatId)
                put("senderId", m.senderId)
                put("senderName", m.senderName)
                put("text", m.text)
                put("fileData", m.fileData)
                put("fileName", m.fileName)
                put("fileType", m.fileType)
                put("fileSize", m.fileSize)
                put("audioDurationSec", m.audioDurationSec)
                put("spoiler", m.spoiler)
                put("silent", m.silent)
                put("viewOnce", m.viewOnce)
                put("topicTag", m.topicTag)
                put("createdAtMs", m.createdAtMs)
            }
            arr.put(o)
        }
        prefs(context).edit().putString(KEY_QUEUE, arr.toString()).apply()
    }

    @Synchronized
    fun enqueue(context: Context, msg: QueuedOfflineMessage): List<QueuedOfflineMessage> {
        val updated = (getAllPending(context) + msg).takeLast(60)
        saveAll(context, updated)
        scheduleFlushWorker(context)
        return updated
    }

    @Synchronized
    fun removeById(context: Context, id: String): List<QueuedOfflineMessage> {
        val updated = getAllPending(context).filterNot { it.id == id }
        saveAll(context, updated)
        return updated
    }

    fun scheduleFlushWorker(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<OfflineMessageQueueWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        } catch (_: Throwable) {
        }
    }
}
