package com.yenaly.han1meviewer.logic

import com.yenaly.han1meviewer.logic.exception.ParseException
import com.yenaly.han1meviewer.logic.model.HanimeNotification
import com.yenaly.han1meviewer.logic.model.HanimeNotificationDisplayType
import com.yenaly.han1meviewer.logic.state.PageState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationParserTest {

    @Test
    fun `parses page items and video targets including reply anchors`() {
        val body = """
            <html><body>
              <div class="notif-page-list">
                <a class="notif-page-item is-unread" data-notif-id="33813" data-notif-kind="notification"
                   href="https://hanime1.me/watch?v=574&amp;comment=644044">
                  <span class="notif-page-dot-slot"><span class="notif-page-dot"></span></span>
                  <div class="notif-page-avatar"><img src="https://cdn.example/avatar.jpg"></div>
                  <div class="notif-page-content">
                    <div class="notif-page-actor">示例用户</div>
                    <div class="notif-page-message">評論了你的影片：「示例留言」</div>
                    <div class="notif-page-meta">13小时前</div>
                  </div>
                  <div class="notif-page-thumb"><img src="https://cdn.example/thumb.jpg"></div>
                </a>
                <a class="notif-page-item" data-notif-id="9001" data-notif-kind="notification"
                   href="https://hanimeone.me/watch?v=579&amp;comment=642805&amp;reply=303770">
                  <div class="notif-page-content">
                    <div class="notif-page-actor">另一用户</div>
                    <div class="notif-page-message">回覆了你的評論：「示例回覆」</div>
                    <div class="notif-page-meta">1天前</div>
                  </div>
                </a>
              </div>
              <ul class="pagination">
                <li><a class="page-link" href="/notifications?page=1">1</a></li>
                <li><a class="page-link" href="/notifications?page=2">2</a></li>
                <li><a class="page-link" href="/notifications?filter=replies&amp;page=3">3</a></li>
              </ul>
            </body></html>
        """.trimIndent()

        val state = NotificationParser.parsePage(body, requestedPage = 1)
        assertTrue(state is PageState.Success)
        val page = (state as PageState.Success).info
        assertEquals(3, page.totalPages)
        assertTrue(page.hasMore)
        assertEquals(2, page.items.size)

        val reply = page.items[0]
        assertEquals("33813", reply.id)
        assertEquals("notification", reply.kind)
        assertEquals("示例用户", reply.actor)
        assertEquals("評論了你的影片：「示例留言」", reply.message)
        assertEquals("13小时前", reply.time)
        assertEquals("https://cdn.example/avatar.jpg", reply.avatarUrl)
        assertEquals("https://cdn.example/thumb.jpg", reply.thumbnailUrl)
        assertTrue(reply.isUnread)
        assertEquals("574", reply.target?.videoCode)
        assertEquals("644044", reply.target?.commentId)
        assertNull(reply.target?.replyId)

        val nestedReply = page.items[1]
        assertFalse(nestedReply.isUnread)
        assertEquals("579", nestedReply.target?.videoCode)
        assertEquals("642805", nestedReply.target?.commentId)
        assertEquals("303770", nestedReply.target?.replyId)
        assertNull(nestedReply.avatarUrl)
        assertNull(nestedReply.thumbnailUrl)
    }

    @Test
    fun `dropdown parses inconsistent reported count and unread item count separately`() {
        val html =
            "<a href='https://hanime1.me/watch?v=582' class='notif-dropdown-item is-unread' " +
                    "data-notif-id='5083' data-notif-kind='notification'>" +
                    "<div class='notif-item-actor'>示例用户</div>" +
                    "<div class='notif-item-message'>讚好了你的影片：「示例影片」</div>" +
                    "<div class='notif-item-time'>4分钟前</div></a>"
        val body = """{"html":"$html","unread_count":0,"csrf_token":"csrf-token"}"""

        val state = NotificationParser.parseDropdown(body)
        assertTrue(state is PageState.Success)
        val dropdown = (state as PageState.Success).info
        assertEquals(0, dropdown.reportedUnreadCount)
        assertEquals(1, dropdown.unreadItemCount)
        assertEquals("csrf-token", dropdown.csrfToken)
        assertEquals("582", dropdown.items.single().target?.videoCode)
        assertNull(dropdown.items.single().target?.commentId)
    }

    @Test
    fun `empty list and damaged payload are distinguishable`() {
        assertTrue(
            NotificationParser.parsePage(
                """<div class="notif-page-list"></div>""",
                1
            ) is PageState.Empty
        )
        // 系统分类目前没有任何条目：网站只渲染 notif-page-empty，不再输出 notif-page-list。
        assertTrue(
            NotificationParser.parsePage(
                """<div class="notif-page-empty">目前沒有相關通知</div>""",
                1,
            ) is PageState.Empty
        )
        var failed = false
        try {
            NotificationParser.parsePage("<div>unexpected</div>", 1)
        } catch (_: ParseException) {
            failed = true
        }
        assertTrue(failed)

        var badJsonFailed = false
        try {
            NotificationParser.parseDropdown("not json")
        } catch (_: ParseException) {
            badJsonFailed = true
        }
        assertTrue(badJsonFailed)
    }

    @Test
    fun `like and comment or reply notifications have different display types`() {
        fun typeOf(message: String) = HanimeNotification(
            id = "1",
            kind = "notification",
            actor = "actor",
            message = message,
            time = "",
            avatarUrl = null,
            thumbnailUrl = null,
            isUnread = false,
            target = null,
            rawHref = null,
        ).displayType

        assertEquals(HanimeNotificationDisplayType.LIKE, typeOf("和其他 2 人讚好了你的影片：「x」"))
        assertEquals(HanimeNotificationDisplayType.LIKE, typeOf("赞好了你的评论：「x」"))
        assertEquals(HanimeNotificationDisplayType.LIKE, typeOf("liked your comment: x"))
        assertEquals(HanimeNotificationDisplayType.LIKE, typeOf("あなたの動画にいいねしました"))
        assertEquals(HanimeNotificationDisplayType.REPLY, typeOf("評論了你的影片：「x」"))
        assertEquals(HanimeNotificationDisplayType.REPLY, typeOf("回覆了你的評論：「x」"))
        assertEquals(HanimeNotificationDisplayType.REPLY, typeOf("replied to your comment: x"))
        assertEquals(HanimeNotificationDisplayType.REPLY, typeOf("コメントしました"))
        assertEquals(HanimeNotificationDisplayType.OTHER, typeOf("上傳了新影片"))
    }
}
