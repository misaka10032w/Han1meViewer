package com.yenaly.han1meviewer.logic

import com.yenaly.han1meviewer.logic.exception.ParseException
import com.yenaly.han1meviewer.logic.model.UserCommentHistoryItem
import com.yenaly.han1meviewer.logic.model.UserCommentHistoryKind
import com.yenaly.han1meviewer.logic.model.UserCommentHistoryPage
import com.yenaly.han1meviewer.logic.state.PageState
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * 解析网站 `/user/{id}/comments` 的服务端渲染页面。
 *
 * 该页面在未登录时也能访问。行 ID 同时给出记录类型和该条记录自身的 ID；
 * 跳转目标则从标题链接的 `v`、`comment`、`reply` 查询参数读取。
 */
object UserCommentHistoryParser {
    private val rowIdRegex = Regex("""user-tab-item-comments-(comment|reply)-(\d+)""")
    private val digitsRegex = Regex("""\d[\d,]*""")

    fun parse(body: String, requestedPage: Int): PageState<UserCommentHistoryPage> {
        val document = Jsoup.parse(body)
        val rows = document.select("div.user-activity-row")
        if (rows.isEmpty()) {
            // 没有记录以及越界页码都会渲染空状态；不能把它当成页面结构损坏。
            if (document.selectFirst("div.user-activity-empty") != null) {
                return PageState.Empty
            }
            throw ParseException("User comment history rows and empty state are both missing.")
        }

        val items = rows.mapNotNull(::parseItem)
        if (items.isEmpty()) {
            throw ParseException("User comment history rows could not be parsed.")
        }

        val currentPage = requestedPage.coerceAtLeast(1)
        val totalPages = maxOf(
            currentPage,
            document.select("a.page-link[href]")
                .mapNotNull { parseQuery(it.attr("href"))["page"]?.toIntOrNull() }
                .maxOrNull() ?: currentPage,
        )
        return PageState.Success(
            UserCommentHistoryPage(
                items = items,
                currentPage = currentPage,
                totalPages = totalPages,
            )
        )
    }

    private fun parseItem(row: Element): UserCommentHistoryItem? {
        val rowId = rowIdRegex.matchEntire(row.id()) ?: return null
        val kind = when (rowId.groupValues[1]) {
            "comment" -> UserCommentHistoryKind.COMMENT
            else -> UserCommentHistoryKind.REPLY
        }
        val ownId = rowId.groupValues[2]
        val ownLink = row.selectFirst("h4.video-title a[href]")?.attr("href").orEmpty()
        val query = parseQuery(ownLink)
        val videoCode = query["v"]?.takeIf { it.isNotBlank() }
        val content = row.selectFirst("h4.video-title a")?.text()?.trim().orEmpty()
        if (content.isEmpty()) return null

        val commentId = when (kind) {
            UserCommentHistoryKind.COMMENT -> query["comment"]?.takeIf { it.isNotBlank() } ?: ownId
            UserCommentHistoryKind.REPLY -> query["comment"]?.takeIf { it.isNotBlank() }
        }
        val replyId = when (kind) {
            UserCommentHistoryKind.COMMENT -> null
            UserCommentHistoryKind.REPLY -> query["reply"]?.takeIf { it.isNotBlank() } ?: ownId
        }

        val statSpans = row.selectFirst("div.meta-stats")?.select("span").orEmpty()
        return UserCommentHistoryItem(
            id = ownId,
            kind = kind,
            videoCode = videoCode,
            thumbnailUrl = row.selectFirst("img.main-thumb")?.attr("src")
                ?.trim()?.takeIf { it.isNotEmpty() },
            context = row.selectFirst("div.meta-author a")?.text()?.trim()
                ?.takeIf { it.isNotEmpty() },
            content = content,
            likeCount = statSpans.getOrNull(1)?.text()
                ?.let { digitsRegex.find(it)?.value?.replace(",", "")?.toIntOrNull() },
            date = statSpans.getOrNull(2)?.text()?.trim().orEmpty(),
            commentId = commentId,
            replyId = replyId,
        )
    }

    private fun parseQuery(href: String): Map<String, String> {
        val query = href.substringAfter('?', missingDelimiterValue = "")
            .substringBefore('#')
        if (query.isEmpty()) return emptyMap()
        return query.split('&').mapNotNull { part ->
            if (!part.contains('=')) return@mapNotNull null
            val key = part.substringBefore('=')
            val value = part.substringAfter('=')
            if (key.isBlank()) null else key to value
        }.toMap()
    }
}
