package com.yenaly.han1meviewer.logic

import com.yenaly.han1meviewer.logic.exception.ParseException
import com.yenaly.han1meviewer.logic.model.VideoComments
import com.yenaly.han1meviewer.logic.state.PageState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * 解析 `/loadReplies` 与 `replyComment` 响应里的回复 HTML。
 *
 * 2026-12 网站改为「一条回复一个 `div[data-reply-id]`」，基本信息、点赞表单都在同一个
 * 节点内；旧响应则是「基本信息节点 + 点赞表单节点」成对出现。两种结构都需支持，
 * 否则新版 7 条回复会按旧逻辑只解析出 3 条，后面的回复定位也会失败。
 */
object CommentReplyParser {

    fun parseReplies(body: String): PageState<VideoComments> {
        val root = runCatching { Json.parseToJsonElement(body).jsonObject }
            .getOrElse { throw ParseException("Comment reply response is not valid JSON.") }
        val html = root["replies"]?.jsonPrimitive?.contentOrNull
            ?: throw ParseException("Comment reply response is missing replies HTML.")
        return PageState.Success(VideoComments(parseReplyHtml(html).toMutableList()))
    }

    fun parseReplyHtml(html: String): List<VideoComments.VideoComment> {
        val document = Jsoup.parse(html).body()
        val replyStart = document.selectFirst("div[id^=reply-start]") ?: return emptyList()
        val children = replyStart.children()
        val replies = mutableListOf<VideoComments.VideoComment>()
        var index = 0
        while (index < children.size) {
            val current = children[index]
            if (current.hasAttr("data-reply-id")) {
                replies += parseReply(current, current, current.attr("data-reply-id"))
                index += 1
            } else {
                val likeForm = children.getOrNull(index + 1)
                    ?.takeUnless { it.hasAttr("data-reply-id") }
                if (likeForm != null) {
                    replies += parseReply(current, likeForm, id = null)
                    index += 2
                } else {
                    index += 1
                }
            }
        }
        return replies
    }

    /**
     * 解析发表回复响应中的单个回复。新版可能已经是一个 `div[data-reply-id]`，
     * 旧版仍是两个兄弟节点。
     */
    fun parseSingleReplyHtml(html: String): VideoComments.VideoComment? {
        val document = Jsoup.parse(html).body()
        document.selectFirst("[data-reply-id]")?.let {
            return parseReply(it, it, it.attr("data-reply-id").takeIf(String::isNotBlank))
        }
        val children = document.children()
        val basic = children.getOrNull(0) ?: return null
        val likeForm = children.getOrNull(1) ?: return null
        return parseReply(basic, likeForm, id = null)
    }

    private fun parseReply(
        basic: Element,
        likeForm: Element,
        id: String?,
    ): VideoComments.VideoComment {
        val avatarUrl = basic.selectFirst("img")
            ?.let { it.absUrl("src").ifBlank { it.attr("src") } }
            ?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw ParseException("commentReply", "avatarUrl")
        val textClasses = basic.getElementsByClass("comment-index-text")
        val nameAndDate = textClasses.firstOrNull()
        val username = nameAndDate?.selectFirst("a")?.ownText()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: throw ParseException("commentReply", "name")
        val date = nameAndDate.selectFirst("span")?.ownText()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: throw ParseException("commentReply", "date")
        val content = textClasses.getOrNull(1)?.text()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: throw ParseException("commentReply", "content")

        // 登录态有 input；匿名或新样式下退回图标旁的可见数字。
        val thumbUp = likeForm.selectFirst("input[name=comment-likes-count]")
            ?.attr("value")?.trim()?.toIntOrNull()
            ?: likeForm.select("span")
                .firstOrNull { it.text().trim() == "thumb_up" }
                ?.nextElementSibling()
                ?.text()?.trim()?.toIntOrNull()
            ?: likeForm.select("span[style]").getOrNull(1)?.text()?.trim()?.toIntOrNull()

        val foreignId = likeForm.getElementById("foreign_id")?.attr("value")
        val isPositive = likeForm.getElementById("is_positive")?.attr("value")
        val commentLikesCount =
            likeForm.selectFirst("input[name=comment-likes-count]")?.attr("value")
        val commentLikesSum =
            likeForm.selectFirst("input[name=comment-likes-sum]")?.attr("value")
        val likeCommentStatus =
            likeForm.selectFirst("input[name=like-comment-status]")?.attr("value")
        val unlikeCommentStatus =
            likeForm.selectFirst("input[name=unlike-comment-status]")?.attr("value")

        val post = VideoComments.VideoComment.POST(
            foreignId = foreignId,
            isPositive = isPositive == "1",
            commentLikesCount = commentLikesCount?.toIntOrNull(),
            commentLikesSum = commentLikesSum?.toIntOrNull(),
            likeCommentStatus = likeCommentStatus == "1",
            unlikeCommentStatus = unlikeCommentStatus == "1",
        )
        val reportButton = basic.selectFirst("span.report-btn")
        return VideoComments.VideoComment(
            avatar = avatarUrl,
            username = username,
            date = date,
            content = content,
            thumbUp = thumbUp,
            id = id,
            isChildComment = true,
            post = post,
            reportableId = reportButton?.attr("data-reportable-id"),
            reportableType = reportButton?.attr("data-reportable-type"),
            redirectUrl = "",
        )
    }
}
