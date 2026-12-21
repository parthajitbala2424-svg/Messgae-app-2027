package com.example.data

import com.example.model.ChatThread
import com.example.model.StatusStory
import com.example.model.UserProfile

data class ChatDashboardStats(
    val totalActiveChats: Int,
    val unreadChats: Int,
    val totalUnreadMessages: Int,
    val groupCount: Int,
    val pinnedCount: Int,
    val archivedCount: Int,
    val onlineCount: Int,
    val storyCount: Int
)

/**
 * Pure core analytics helper computing real-time Bento Grid dashboard KPIs.
 * Keeps UI composables light, deterministic, and easy to unit test.
 */
object ChatDashboardMetrics {
    fun compute(
        chats: List<ChatThread>,
        allUsers: List<UserProfile>,
        statuses: List<StatusStory>,
        currentUserId: String,
        isDecoyMode: Boolean = false,
        lockedChatIds: Set<String> = emptySet()
    ): ChatDashboardStats {
        val visible = if (isDecoyMode) {
            chats.filter { !it.savedVault && it.id !in lockedChatIds }
        } else {
            chats
        }
        var active = 0
        var unreadChats = 0
        var unreadMsgs = 0
        var groups = 0
        var pinned = 0
        var archived = 0

        for (c in visible) {
            val isArch = currentUserId in c.archivedBy
            if (isArch) {
                archived++
                continue
            }
            active++
            val u = (c.unreadCounts[currentUserId] ?: 0).coerceAtLeast(0)
            if (u > 0) {
                unreadChats++
                unreadMsgs += u
            }
            if (c.group) groups++
            if (currentUserId in c.pinnedBy) pinned++
        }

        val online = allUsers.count { it.uid != currentUserId && it.online && it.showOnlineStatus }
        val storyUsers = statuses.distinctBy { it.userId }.size

        return ChatDashboardStats(
            totalActiveChats = active,
            unreadChats = unreadChats,
            totalUnreadMessages = unreadMsgs,
            groupCount = groups,
            pinnedCount = pinned,
            archivedCount = archived,
            onlineCount = online,
            storyCount = storyUsers
        )
    }

    fun formatPulseSubtitle(stats: ChatDashboardStats): String {
        val onlinePart = if (stats.onlineCount > 0) "${stats.onlineCount} online" else "Ready to chat"
        val unreadPart = when {
            stats.totalUnreadMessages > 0 -> "${stats.totalUnreadMessages} new"
            stats.unreadChats > 0 -> "${stats.unreadChats} unseen"
            else -> "All caught up"
        }
        return "$onlinePart • $unreadPart"
    }
}
