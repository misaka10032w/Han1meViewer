package com.yenaly.han1meviewer.logic.model

/** 与网站 `/notifications?filter=...` 保持一致的筛选值。 */
enum class HanimeNotificationFilter(val queryValue: String) {
    ALL("all"),
    UNREAD("unread"),
    REPLIES("replies"),
    LIKES("likes"),
    SYSTEM("system"),
}

/** 通知在 App 内可打开的目标，从网站通知链接的 watch 查询参数解析。 */
data class HanimeNotificationTarget(
    val videoCode: String,
    val commentId: String? = null,
    val replyId: String? = null,
)

/** 通知卡片使用的语义类型；用于给点赞、评论/回复和其余通知不同的视觉标记。 */
enum class HanimeNotificationDisplayType {
    LIKE,
    REPLY,
    OTHER,
}

/**
 * 网站通知列表中的一项。
 *
 * 网站把回复评论、评论影片、影片点赞等消息都由服务端渲染成 `actor + message`，
 * 并附带 `data-notif-id` / `data-notif-kind` 和跳转链接。保留这些原始信息，
 * 后续出现新通知类型时也能显示，不会因为 App 不认识而丢失整页。
 */
data class HanimeNotification(
    val id: String,
    val kind: String,
    val actor: String,
    val message: String,
    val time: String,
    val avatarUrl: String?,
    val thumbnailUrl: String?,
    val isUnread: Boolean,
    val target: HanimeNotificationTarget?,
    val rawHref: String?,
) {
    val stableKey: String get() = "notification:$id"

    val displayType: HanimeNotificationDisplayType
        get() {
            val text = message.lowercase()
            return when {
                // 先判断点赞：「赞了你的评论」也包含 comment，不能因此被归成回复。
                likeMarkers.any { text.contains(it) } -> HanimeNotificationDisplayType.LIKE
                replyMarkers.any { text.contains(it) } -> HanimeNotificationDisplayType.REPLY
                else -> HanimeNotificationDisplayType.OTHER
            }
        }

    private companion object {
        val likeMarkers =
            listOf("讚好", "赞好", "讚了", "赞了", "點讚", "点赞", "like", "いいね", "高評価")
        val replyMarkers = listOf(
            "評論", "评论", "回覆", "回复", "comment", "replied", "reply", "コメント", "返信",
        )
    }
}

data class HanimeNotificationPage(
    val items: List<HanimeNotification>,
    val currentPage: Int,
    val totalPages: Int,
) {
    val hasMore: Boolean get() = currentPage < totalPages
}

data class HanimeNotificationDropdown(
    val items: List<HanimeNotification>,
    val reportedUnreadCount: Int,
    val csrfToken: String?,
) {
    val unreadItemCount: Int get() = items.count { it.isUnread }
}
