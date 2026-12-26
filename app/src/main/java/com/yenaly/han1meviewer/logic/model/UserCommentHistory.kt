package com.yenaly.han1meviewer.logic.model

/** 用户评论档案页的筛选项，值直接对应网站的 `sub` 参数。 */
enum class UserCommentHistoryFilter(val queryValue: String) {
    ALL("all"),
    COMMENT("comment"),
    REPLY("reply"),
}

enum class UserCommentHistoryKind {
    COMMENT,
    REPLY,
}

/**
 * 用户在网站「评论与回复」里的一条记录。
 *
 * @property id 该条评论或回复自己的 ID
 * @property commentId 定位时使用的评论 ID：主评论是自己的 ID，回复是其父评论 ID
 * @property replyId 回复自己的 ID；主评论为 null
 * @property context 网站列表展示的上下文：主评论是视频信息，回复是被回复的评论
 */
data class UserCommentHistoryItem(
    val id: String,
    val kind: UserCommentHistoryKind,
    /** 原视频链接缺失时为 null（例如网站历史记录里的 `href="#"`），仍应展示该条记录。 */
    val videoCode: String?,
    val thumbnailUrl: String?,
    val context: String?,
    val content: String,
    val likeCount: Int?,
    val date: String,
    val commentId: String?,
    val replyId: String?,
) {
    val stableKey: String get() = "${kind.name}:$id"
}

data class UserCommentHistoryPage(
    val items: List<UserCommentHistoryItem>,
    val currentPage: Int,
    val totalPages: Int,
) {
    val hasMore: Boolean get() = currentPage < totalPages
}
