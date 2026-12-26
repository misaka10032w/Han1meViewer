package com.yenaly.han1meviewer.logic

import com.yenaly.han1meviewer.logic.state.PageState
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentReplyParserTest {

    @Test
    fun `new single-node replies are all parsed instead of pairing adjacent replies`() {
        val repliesHtml = (0 until 7).joinToString("") { index ->
            val replyId = (304516 + index).toString()
            """
                <div data-reply-id="$replyId">
                  <div class="report-btn-wrapper">
                    <a href="/user/1"><img class="img-circle" src="https://cdn.example/avatar-$index.jpg"></a>
                    <div class="comment-index-text"><a href="/user/1">用户$index</a><span style="color:gray">3小時前</span></div>
                    <div class="comment-index-text">回复内容$index</div>
                    <span class="report-btn report-reply-btn" data-reportable-id="$replyId" data-reportable-type="reply">more_vert</span>
                  </div>
                  <div style="padding-left:45px">
                    <span class="material-icons-outlined" style="font-size:1.12em">thumb_up</span>
                    <span style="font-size:0.90em">$index</span>
                    <span class="material-icons-outlined" style="font-size:1.12em">thumb_down</span>
                    <span class="comment-reply-btn" style="color:gray">回复</span>
                  </div>
                </div>
            """.trimIndent()
        }
        val html = """<div id="reply-start-644273">$repliesHtml</div>"""
        val body = """{"comment_id":"644273","replies":${Json.encodeToString(html)}}"""

        val state = CommentReplyParser.parseReplies(body)
        assertTrue(state is PageState.Success)
        val replies = (state as PageState.Success).info.videoComment
        assertEquals(7, replies.size)
        assertEquals(
            listOf("304516", "304517", "304518", "304519", "304520", "304521", "304522"),
            replies.map { it.id },
        )
        replies.forEachIndexed { index, reply ->
            assertTrue(reply.isChildComment)
            assertEquals("用户$index", reply.username)
            assertEquals("回复内容$index", reply.content)
            assertEquals(index, reply.thumbUp)
            assertEquals("reply", reply.reportableType)
        }
        assertEquals("304516", replies.first().reportableId)
        assertNull(replies.first().post.foreignId)
    }

    @Test
    fun `authenticated single-node reply reads like form from inside the same node`() {
        val html = """
            <div id="reply-start-644273">
              <div data-reply-id="304516">
                <div class="report-btn-wrapper">
                  <img class="img-circle" src="https://cdn.example/avatar.jpg">
                  <div class="comment-index-text"><a href="/user/1">示例用户</a><span>3小時前</span></div>
                  <div class="comment-index-text">回复正文</div>
                  <span class="report-btn report-reply-btn" data-reportable-id="304516" data-reportable-type="reply">more_vert</span>
                </div>
                <form class="comment-like-form" action="/commentLike">
                  <span class="material-icons-outlined">thumb_up</span><span>4</span>
                  <input id="foreign_id" name="foreign_id" value="304516">
                  <input id="is_positive" name="is_positive" value="1">
                  <input name="comment-likes-count" value="9">
                  <input name="comment-likes-sum" value="10">
                  <input name="like-comment-status" value="1">
                  <input name="unlike-comment-status" value="0">
                </form>
              </div>
            </div>
        """.trimIndent()
        val reply = CommentReplyParser.parseReplyHtml(html).single()

        assertEquals("304516", reply.id)
        assertEquals("304516", reply.reportableId)
        assertEquals("reply", reply.reportableType)
        assertEquals(9, reply.thumbUp)
        assertEquals("304516", reply.post.foreignId)
        assertTrue(reply.post.isPositive)
        assertEquals(9, reply.post.commentLikesCount)
        assertEquals(10, reply.post.commentLikesSum)
        assertTrue(reply.post.likeCommentStatus)
        assertFalse(reply.post.unlikeCommentStatus)
    }

    @Test
    fun `legacy paired reply markup remains supported and single reply response accepts new node`() {
        fun oldPair(id: String) = """
            <div class="reply-basic">
              <a href="/user/1"><img class="img-circle" src="https://cdn.example/avatar.jpg"></a>
              <div class="comment-index-text"><a href="/user/1">旧用户</a><span>1天前</span></div>
              <div class="comment-index-text">旧格式回复$id</div>
              <span class="report-btn" data-reportable-id="$id" data-reportable-type="reply">more_vert</span>
            </div>
            <div class="reply-like-form">
              <input id="foreign_id" name="foreign_id" value="$id">
              <input name="comment-likes-count" value="2">
              <input name="comment-likes-sum" value="3">
              <input name="like-comment-status" value="0">
              <input name="unlike-comment-status" value="0">
            </div>
        """.trimIndent()

        val legacyHtml = """<div id="reply-start-1">${oldPair("11")}${oldPair("12")}</div>"""
        val legacy = CommentReplyParser.parseReplyHtml(legacyHtml)
        assertEquals(2, legacy.size)
        assertEquals(listOf("旧格式回复11", "旧格式回复12"), legacy.map { it.content })
        assertEquals(listOf("11", "12"), legacy.map { it.post.foreignId })
        assertEquals(listOf(2, 2), legacy.map { it.thumbUp })
        assertNull(legacy.first().id)

        val singleHtml = """
            <div data-reply-id="99">
              <img class="img-circle" src="https://cdn.example/avatar.jpg">
              <div class="comment-index-text"><a href="/user/1">新用户</a><span>刚刚</span></div>
              <div class="comment-index-text">新格式单条回复</div>
              <span class="report-btn" data-reportable-id="99" data-reportable-type="reply">more_vert</span>
              <span class="material-icons-outlined">thumb_up</span><span>1</span>
            </div>
        """.trimIndent()
        val single = CommentReplyParser.parseSingleReplyHtml(singleHtml)
        assertEquals("99", single?.id)
        assertEquals("新格式单条回复", single?.content)
        assertEquals(1, single?.thumbUp)
    }
}
