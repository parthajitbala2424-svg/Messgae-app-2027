package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.util.ChatNotificationHelper

class ChatWaveWidgetProvider : AppWidgetProvider() {
    companion object {
        private const val ACTION_WIDGET_REFRESH = "com.example.widget.ACTION_REFRESH"

        fun refreshAll(context: Context) {
            try {
                val appCtx = context.applicationContext
                val mgr = AppWidgetManager.getInstance(appCtx) ?: return
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, ChatWaveWidgetProvider::class.java))
                if (ids != null && ids.isNotEmpty()) {
                    for (id in ids) {
                        updateSingleWidget(appCtx, mgr, id)
                    }
                }
            } catch (_: Throwable) {}
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            try {
                val views = RemoteViews(context.packageName, R.layout.widget_chatwave)

                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openAppPi = PendingIntent.getActivity(
                    context,
                    900,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_title, openAppPi)

                val refreshIntent = Intent(context, ChatWaveWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_REFRESH
                }
                val refreshPi = PendingIntent.getBroadcast(
                    context,
                    901,
                    refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.btn_widget_refresh, refreshPi)

                val items = WidgetSnapshotPrefs.loadSnapshot(context).take(3)
                if (items.isEmpty()) {
                    views.setViewVisibility(R.id.widget_empty_text, View.VISIBLE)
                } else {
                    views.setViewVisibility(R.id.widget_empty_text, View.GONE)
                }

                val rowIds = intArrayOf(R.id.row_chat_0, R.id.row_chat_1, R.id.row_chat_2)
                val titleIds = intArrayOf(R.id.chat_title_0, R.id.chat_title_1, R.id.chat_title_2)
                val previewIds = intArrayOf(R.id.chat_preview_0, R.id.chat_preview_1, R.id.chat_preview_2)
                val timeIds = intArrayOf(R.id.chat_time_0, R.id.chat_time_1, R.id.chat_time_2)
                val unreadIds = intArrayOf(R.id.chat_unread_0, R.id.chat_unread_1, R.id.chat_unread_2)
                val replyBtnIds = intArrayOf(R.id.btn_reply_0, R.id.btn_reply_1, R.id.btn_reply_2)

                for (i in 0 until 3) {
                    if (i < items.size) {
                        val item = items[i]
                        views.setViewVisibility(rowIds[i], View.VISIBLE)
                        views.setTextViewText(titleIds[i], item.title)
                        views.setTextViewText(previewIds[i], item.lastMessage)
                        views.setTextViewText(timeIds[i], item.timeLabel)

                        if (item.unreadCount > 0) {
                            views.setViewVisibility(unreadIds[i], View.VISIBLE)
                            views.setTextViewText(
                                unreadIds[i],
                                if (item.unreadCount > 99) "99+" else item.unreadCount.toString()
                            )
                        } else {
                            views.setViewVisibility(unreadIds[i], View.GONE)
                        }

                        val openChatIntent = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(ChatNotificationHelper.EXTRA_CHAT_ID, item.chatId)
                            putExtra(ChatNotificationHelper.EXTRA_CHAT_TITLE, item.title)
                        }
                        val openChatPi = PendingIntent.getActivity(
                            context,
                            1000 + i,
                            openChatIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        views.setOnClickPendingIntent(rowIds[i], openChatPi)

                        val replyIntent = Intent(context, WidgetQuickReplyActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(ChatNotificationHelper.EXTRA_CHAT_ID, item.chatId)
                            putExtra(ChatNotificationHelper.EXTRA_CHAT_TITLE, item.title)
                            putExtra(WidgetQuickReplyActivity.EXTRA_PREVIEW_TEXT, item.lastMessage)
                        }
                        val replyPi = PendingIntent.getActivity(
                            context,
                            2000 + i,
                            replyIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        views.setOnClickPendingIntent(replyBtnIds[i], replyPi)
                    } else {
                        views.setViewVisibility(rowIds[i], View.GONE)
                    }
                }

                appWidgetManager.updateAppWidget(appWidgetId, views)
            } catch (_: Throwable) {}
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_REFRESH) {
            refreshAll(context)
        }
    }
}
