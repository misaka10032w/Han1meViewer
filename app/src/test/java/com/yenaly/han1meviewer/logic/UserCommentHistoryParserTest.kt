package com.yenaly.han1meviewer.logic

import com.yenaly.han1meviewer.logic.exception.ParseException
import com.yenaly.han1meviewer.logic.model.UserCommentHistoryKind
import com.yenaly.han1meviewer.logic.state.PageState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserCommentHistoryParserTest {

    @Test
    fun `parses mixed comments and replies with their anchors`() {
        val body = """
            <html><body>
              <div class="user-activity-list">
                <div class="user-activity-row" id="user-tab-item-comments-comment-644273">
                  <div class="video-item-container">
                    <img class="main-thumb" src="https://cdn.example/thumb-410028.jpg">
                    <div class="meta-author">
                      <a href="https://hanime1.me/watch?v=410028">视频 • 示例作品</a>
                    </div>
                    <h4 class="video-title">
                      <a href="https://hanime1.me/watch?v=410028&amp;comment=644273">自己的主评论</a>
                    </h4>
                    <div class="meta-stats">
                      <span>评论</span><span>1,234 个点赞</span><span>2小时前</span>
                    </div>
                  </div>
                </div>
                <div class="user-activity-row" id="user-tab-item-comments-reply-303770">
                  <div class="video-item-container">
                    <img class="main-thumb" src="https://cdn.example/thumb-409987.jpg">
                    <div class="meta-author">
                      <a href="https://hanime1.me/watch?v=409987&amp;comment=642805">评论 • 被回复的评论摘要</a>
                    </div>
                    <h4 class="video-title">
                      <a href="https://hanime1.me/watch?v=409987&amp;comment=642805&amp;reply=303770">自己的回复</a>
                    </h4>
                    <div class="meta-stats">
                      <span>回复</span><span>6 个点赞</span><span>1周前</span>
                    </div>
                  </div>
                </div>
              </div>
              <div class="user-items-pagination">
                <ul class="pagination">
                  <li class="page-item active"><span class="page-link">1</span></li>
                  <li class="page-item"><a class="page-link" href="/user/1/comments?page=2">2</a></li>
                  <li class="page-item"><a class="page-link" href="/user/1/comments?page=3">3</a></li>
                  <li class="page-item"><a class="page-link" href="/user/1/comments?page=2">›</a></li>
                </ul>
              </div>
            </body></html>
        """.trimIndent()

        val state = UserCommentHistoryParser.parse(body, requestedPage = 1)
        assertTrue(state is PageState.Success)
        val page = (state as PageState.Success).info
        assertEquals(2, page.items.size)
        assertEquals(1, page.currentPage)
        assertEquals(3, page.totalPages)
        assertTrue(page.hasMore)

        val comment = page.items[0]
        assertEquals("644273", comment.id)
        assertEquals(UserCommentHistoryKind.COMMENT, comment.kind)
        assertEquals("410028", comment.videoCode)
        assertEquals("644273", comment.commentId)
        assertNull(comment.replyId)
        assertEquals("自己的主评论", comment.content)
        assertEquals("视频 • 示例作品", comment.context)
        assertEquals("https://cdn.example/thumb-410028.jpg", comment.thumbnailUrl)
        assertEquals(1234, comment.likeCount)
        assertEquals("2小时前", comment.date)

        val reply = page.items[1]
        assertEquals("303770", reply.id)
        assertEquals(UserCommentHistoryKind.REPLY, reply.kind)
        assertEquals("409987", reply.videoCode)
        assertEquals("642805", reply.commentId)
        assertEquals("303770", reply.replyId)
        assertEquals("自己的回复", reply.content)
        assertEquals("评论 • 被回复的评论摘要", reply.context)
        assertEquals(6, reply.likeCount)
        assertEquals("1周前", reply.date)
    }

    @Test
    fun `last page reports no more data`() {
        val body = """
            <html><body>
              <div class="user-activity-list">
                <div class="user-activity-row" id="user-tab-item-comments-comment-1">
                  <img class="main-thumb" src="https://cdn.example/1.jpg">
                  <div class="meta-author"><a href="/watch?v=10">视频 • 标题</a></div>
                  <h4 class="video-title"><a href="/watch?v=10&amp;comment=1">最后一条评论</a></h4>
                  <div class="meta-stats"><span>评论</span><span>0 个点赞</span><span>3天前</span></div>
                </div>
              </div>
              <div class="user-items-pagination">
                <a class="page-link" href="/user/1/comments?page=1">1</a>
                <a class="page-link" href="/user/1/comments?page=2">2</a>
                <a class="page-link" href="/user/1/comments?page=3">3</a>
              </div>
            </body></html>
        """.trimIndent()

        val state = UserCommentHistoryParser.parse(body, requestedPage = 3)
        assertTrue(state is PageState.Success)
        val page = (state as PageState.Success).info
        assertFalse(page.hasMore)
        assertEquals(0, page.items.single().likeCount)
        assertEquals("1", page.items.single().commentId)
    }

    @Test
    fun `empty state and missing markup are distinguished`() {
        val empty = UserCommentHistoryParser.parse(
            """<div class="user-activity-list"></div><div class="user-activity-empty">目前没有相关记录</div>""",
            requestedPage = 1,
        )
        assertTrue(empty is PageState.Empty)

        var failed = false
        try {
            UserCommentHistoryParser.parse(
                "<html><body><div>unexpected markup</div></body></html>",
                1
            )
        } catch (_: ParseException) {
            failed = true
        }
        assertTrue("changed markup must not look like an empty history", failed)
    }

    @Test
    fun `a reply row with hash links is still shown without inventing a video target`() {
        val body = """
            <div class="user-activity-row" id="user-tab-item-comments-reply-297510">
              <div class="playlist-video-card video-item-container no-select">
                <div class="video-info-container">
                  <div class="video-meta-data">
                    <div class="meta-author"><a href="#">評論 • 被回覆的內容摘要</a></div>
                  </div>
                  <h4 class="video-title"><a href="#">自己的回覆內容</a></h4>
                  <div class="video-meta-data">
                    <div class="meta-stats">
                      <span>回覆</span> •
                      <span>0 個讚好</span> •
                      <span>3週前</span>
                    </div>
                  </div>
                </div>
              </div>
            </div>
        """.trimIndent()

        val state = UserCommentHistoryParser.parse(body, requestedPage = 1)
        assertTrue(state is PageState.Success)
        val item = (state as PageState.Success).info.items.single()
        assertEquals("297510", item.id)
        assertEquals(UserCommentHistoryKind.REPLY, item.kind)
        assertNull(item.videoCode)
        assertNull(item.commentId)
        assertEquals("297510", item.replyId)
        assertEquals("自己的回覆內容", item.content)
        assertEquals("評論 • 被回覆的內容摘要", item.context)
        assertEquals(0, item.likeCount)
        assertEquals("3週前", item.date)
    }
}
