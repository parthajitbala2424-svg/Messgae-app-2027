package com.example.service

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.ChatRepository
import com.example.data.OfflineMessageQueueManager

class OfflineMessageQueueWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val pending = OfflineMessageQueueManager.getAllPending(applicationContext)
        if (pending.isEmpty()) return Result.success()

        val repo = ChatRepository(applicationContext)
        var anyFailed = false
        for (item in pending) {
            try {
                repo.sendMessage(
                    chatId = item.chatId,
                    senderId = item.senderId,
                    senderName = item.senderName,
                    text = item.text,
                    fileData = item.fileData,
                    fileName = item.fileName,
                    fileType = item.fileType,
                    fileSize = item.fileSize,
                    audioDurationSec = item.audioDurationSec,
                    spoiler = item.spoiler,
                    silent = item.silent,
                    viewOnce = item.viewOnce,
                    topicTag = item.topicTag
                )
                OfflineMessageQueueManager.removeById(applicationContext, item.id)
            } catch (t: Throwable) {
                Log.w("OfflineQueueWorker", "Retry deferred for ${item.id}: ${t.message}")
                anyFailed = true
            }
        }
        return if (anyFailed) Result.retry() else Result.success()
    }
}
