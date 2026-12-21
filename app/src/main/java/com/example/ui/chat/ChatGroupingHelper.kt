package com.example.ui.chat

/**
 * Pure helper utilities for WhatsApp/Telegram-grade message grouping,
 * composer metadata, and reaction pill highlighting.
 */
object ChatGroupingHelper {
    const val DEFAULT_GROUP_WINDOW_MS = 180_000L // 3 minutes

    fun isGroupedWith(
        prevSenderId: String?,
        prevTimeMs: Long?,
        currSenderId: String,
        currTimeMs: Long?,
        prevDeleted: Boolean = false,
        currDeleted: Boolean = false,
        sameDay: Boolean = true,
        windowMs: Long = DEFAULT_GROUP_WINDOW_MS
    ): Boolean {
        if (!sameDay || prevDeleted || currDeleted) return false
        if (prevSenderId.isNullOrBlank() || currSenderId.isBlank()) return false
        if (prevSenderId != currSenderId) return false
        if (prevTimeMs == null || currTimeMs == null) return false
        val delta = kotlin.math.abs(currTimeMs - prevTimeMs)
        return delta <= windowMs
    }

    fun shouldShowSenderName(
        isMe: Boolean,
        isGroupOrAi: Boolean,
        groupedWithPrev: Boolean
    ): Boolean = !isMe && isGroupOrAi && !groupedWithPrev

    fun formatCharCountBadge(length: Int, threshold: Int = 80): String? =
        if (length >= threshold) "$length" else null

    fun isMyReaction(myEmoji: String?, chipEmoji: String): Boolean =
        !myEmoji.isNullOrBlank() && myEmoji == chipEmoji
}
