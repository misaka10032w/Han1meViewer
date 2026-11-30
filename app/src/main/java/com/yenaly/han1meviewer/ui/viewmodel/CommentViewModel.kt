package com.yenaly.han1meviewer.ui.viewmodel
import javax.inject.Inject
import dagger.hilt.android.lifecycle.HiltViewModel
import androidx.lifecycle.ViewModel

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.FirebaseConstants
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.CommentPlace
import com.yenaly.han1meviewer.logic.model.PostCommentResult
import com.yenaly.han1meviewer.logic.model.ReportReason
import com.yenaly.han1meviewer.logic.model.VideoCommentArgs
import com.yenaly.han1meviewer.logic.model.VideoComments
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.component.GlobalToasts
import com.yenaly.han1meviewer.ui.screen.video.CommentSortType
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.util.HAnalytics
import com.yenaly.han1meviewer.util.applicationContext
import com.yenaly.han1meviewer.util.loadAssetAs
import com.yenaly.han1meviewer.util.unsafeLazy
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.dataOrNull

/**
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2022/06/28 028 14:18
 */
@HiltViewModel
class CommentViewModel @Inject constructor(private val appSession: AppSession) : ViewModel() {

    data class CommentUiState(
        val firstVisibleItemIndex: Int = 0,
        val firstVisibleItemScrollOffset: Int = 0,
        val childCommentId: String? = null,
    )

    lateinit var code: String

    private val commentUiStateMap = mutableMapOf<String, CommentUiState>()

    var currentUserId: String? = null
    //reportMessage为点击举报按钮之后的响应及错误信息
    private val _reportMessage = MutableSharedFlow<Message>()
    val reportMessage = _reportMessage.asSharedFlow()
    data class Message(
        @param:StringRes val resId: Int,
        val args: List<Any> = emptyList()
    )

    // 评论分批加载（每批 100 条）：载荷里的 nextCommentOffset 是游标，fetch 按页码换算；
    // PagedList.hasMore 与 hasMoreComments 同步，刷新 / 加载下一批的进度在 Success 的标记里
    private var nextCommentOffset: Int? = null
    private var currentCommentType: String? = null

    /** 最近一次請求的評論目標（影片代碼或預覽月份），用於避免把上一個月份的預取評論誤用到新的月份。 */
    var lastCommentCode: String? = null
        private set

    private val commentLoader = PagedListLoader.ofItems(
        scope = viewModelScope,
        key = { it.id },
        fetch = { page ->
            NetworkRepo.getComments(
                currentCommentType.orEmpty(),
                lastCommentCode.orEmpty(),
                if (page == 1) null else nextCommentOffset,
            )
        },
        items = { it.videoComment },
        wrap = { accumulated, incoming ->
            VideoComments(
                videoComment = accumulated.toMutableList(),
                currentUserId = incoming.currentUserId,
                csrfToken = incoming.csrfToken,
                hasMoreComments = incoming.hasMoreComments,
                nextCommentOffset = incoming.nextCommentOffset,
            )
        },
        totalPages = { 1 },
        hasMore = { incoming, added -> incoming.hasMoreComments && added },
    )

    val videoCommentStateFlow: StateFlow<PageState<PagedList<VideoComments>>> = commentLoader.state

    // 某条评论的回复列表，一次性加载
    private val _videoReplyStateFlow =
        MutableStateFlow<PageState<List<VideoComments.VideoComment>>>(PageState.Loading)
    val videoReplyStateFlow = _videoReplyStateFlow.asStateFlow()

    private val _postCommentFlow =
        MutableSharedFlow<PageState<PostCommentResult>>(replay = 0)
    val postCommentFlow = _postCommentFlow.asSharedFlow()

    private val _postReplyFlow =
        MutableSharedFlow<PageState<PostCommentResult>>(replay = 0)
    val postReplyFlow = _postReplyFlow.asSharedFlow()

    private val _commentLikeFlow =
        MutableSharedFlow<PageState<VideoCommentArgs>>(replay = 0)
    val commentLikeFlow = _commentLikeFlow.asSharedFlow()
    val reportReason by unsafeLazy {
        loadAssetAs<List<ReportReason>>("report_reason.json").orEmpty()
    }

    private val _currentSortType = MutableStateFlow(CommentSortType.LATEST)
    val currentSortType = _currentSortType.asStateFlow()
    fun setSortType(type: CommentSortType) {
        _currentSortType.value = type
    }

    fun getCommentUiState(code: String): CommentUiState {
        return commentUiStateMap[code] ?: CommentUiState()
    }

    fun setCommentScrollState(
        code: String,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
    ) {
        val current = commentUiStateMap[code] ?: CommentUiState()
        commentUiStateMap[code] = current.copy(
            firstVisibleItemIndex = firstVisibleItemIndex,
            firstVisibleItemScrollOffset = firstVisibleItemScrollOffset,
        )
    }

    fun setChildCommentId(code: String, childCommentId: String?) {
        val current = commentUiStateMap[code] ?: CommentUiState()
        commentUiStateMap[code] = current.copy(childCommentId = childCommentId)
    }

    fun clearCommentData() {
        nextCommentOffset = null
        commentLoader.clear()
    }

    /** 首次加载；同一目标已有数据时（下拉刷新）保留列表并标记 isRefreshing，结束后弹 Toast。 */
    fun getComment(type: String, code: String) {
        val sameTarget = code == lastCommentCode
        currentCommentType = type
        lastCommentCode = code
        nextCommentOffset = null
        commentLoader.refresh(keepCache = sameTarget)
    }

    /** 加载下一批评论（网站每批 100 条），与网站一致按 data-comment-id 去重。 */
    fun loadMoreComments() {
        val offset = commentLoader.state.value.dataOrNull?.items?.nextCommentOffset ?: return
        nextCommentOffset = offset
        commentLoader.loadMore()
    }

    /**
     * 预取/进场场景的加载：同一目标已成功加载过则跳过请求。
     *
     * 全屏切换会让播放页在「折叠布局 / 分栏布局」间切换（≥840dp 横屏为分栏），
     * tabs 子树被销毁重组、预取的 LaunchedEffect 重跑——没有该守卫时每次切换
     * 都会把评论状态重置为 Loading（列表清空闪加载）并重新请求。
     * 下拉刷新走 [getComment] 保持强制重拉。
     */
    fun getCommentIfNeeded(type: String, code: String) {
        if (code == lastCommentCode && commentLoader.state.value is PageState.Success) return
        getComment(type, code)
    }

    fun updateComments(comments: List<VideoComments.VideoComment>) {
        if (commentLoader.state.value.dataOrNull != null) {
            commentLoader.update { it.copy(videoComment = comments.toMutableList()) }
        } else {
            commentLoader.set(VideoComments(comments.toMutableList(), currentUserId))
        }
    }

    /** 每次获取评论回复时都会重新加载；已有回复时的重拉（下拉刷新）结束后弹 Toast。 */
    fun getCommentReply(commentId: String) {
        val userRefresh = _videoReplyStateFlow.value is PageState.Success
        viewModelScope.launch {
            _videoReplyStateFlow.value = PageState.Loading
            NetworkRepo.getCommentReply(commentId).collect { state ->
                when (state) {
                    is PageState.Success -> {
                        _videoReplyStateFlow.value = PageState.Success(state.info.videoComment.toList())
                        if (userRefresh) toastRefreshResult(success = true)
                    }
                    is PageState.Error -> {
                        _videoReplyStateFlow.value = PageState.Error(state.throwable)
                        if (userRefresh) toastRefreshResult(success = false)
                    }
                    else -> Unit
                }
            }
        }
    }

    fun postComment(
        currentUserId: String,
        targetUserId: String,
        type: String,
        text: String,
    ) {
        viewModelScope.launch {
            NetworkRepo.postComment(appSession.csrfToken, currentUserId, targetUserId, type, text)
                .collect { state ->
                    _postCommentFlow.emit(state)
                    logCommentPostEvent(type = type, isReply = false, state = state)
                    // 網站響應直接帶新評論，本地插入到列表頂部（與網頁前端一致），
                    // 不再重新拉取——評論超過一批（100 條）時新評論不一定在第一頁，
                    // 盲目刷新反而看不到自己的評論，還會丟掉已加載的分頁。
                    val newComment = (state as? PageState.Success)?.info?.comment
                    if (newComment != null) {
                        mutateComments { prev ->
                            val key = newComment.id
                            if (key != null && prev.any { it.id == key }) prev else listOf(newComment) + prev
                        }
                    }
                }
        }
    }

    fun postReply(
        replyCommentId: String,
        text: String,
    ) {
        viewModelScope.launch {
            NetworkRepo.postCommentReply(appSession.csrfToken, replyCommentId, text)
                .collect { state ->
                    _postReplyFlow.emit(state)
                    logCommentPostEvent(type = null, isReply = true, state = state)
                    val result = (state as? PageState.Success)?.info ?: return@collect
                    // 新回覆直接插入子評論列表末尾
                    result.comment?.let { newReply ->
                        _videoReplyStateFlow.update { state ->
                            if (state is PageState.Success) state.copy(info = state.info + newReply) else state
                        }
                    }
                    // 父評論的「查看 N 則回覆」+1
                    result.parentCommentId?.let { parentId ->
                        mutateComments { prev ->
                            prev.map { comment ->
                                if (comment.replyTargetIdOrNull == parentId) {
                                    comment.copy(
                                        hasMoreReplies = true,
                                        replyCount = (comment.replyCount ?: 0) + 1,
                                    )
                                } else {
                                    comment
                                }
                            }
                        }
                    }
                }
        }
    }

    /**
     * 评论发送结果埋点。
     */
    private fun logCommentPostEvent(
        type: String?,
        isReply: Boolean,
        state: PageState<PostCommentResult>,
    ) {
        when (state) {
            PageState.NoMoreData, PageState.Empty -> Unit
            is PageState.Success -> HAnalytics.logEvent(
                FirebaseConstants.EVENT_COMMENT_POST,
                FirebaseConstants.PARAM_METHOD to (type ?: "reply"),
                FirebaseConstants.PARAM_RESULT to "success",
            )

            is PageState.Error -> HAnalytics.logEvent(
                FirebaseConstants.EVENT_COMMENT_POST,
                FirebaseConstants.PARAM_METHOD to (type ?: "reply"),
                FirebaseConstants.PARAM_RESULT to "failure",
                FirebaseConstants.PARAM_REASON to state.throwable.message,
            )

            PageState.Loading -> Unit
        }
    }

    fun likeComment(
        isPositive: Boolean, commentPosition: Int,
        comment: VideoComments.VideoComment, likeCommentStatus: Boolean = false,
        unlikeCommentStatus: Boolean = false,
    ) = likeCommentInternal(
        CommentPlace.COMMENT, isPositive, commentPosition,
        comment, likeCommentStatus, unlikeCommentStatus
    )

    fun likeChildComment(
        isPositive: Boolean, commentPosition: Int,
        comment: VideoComments.VideoComment, likeCommentStatus: Boolean = false,
        unlikeCommentStatus: Boolean = false,
    ) = likeCommentInternal(
        CommentPlace.CHILD_COMMENT, isPositive, commentPosition,
        comment, likeCommentStatus, unlikeCommentStatus
    )

    private fun likeCommentInternal(
        commentPlace: CommentPlace,
        isPositive: Boolean,
        commentPosition: Int,
        comment: VideoComments.VideoComment,
        likeCommentStatus: Boolean = false,
        unlikeCommentStatus: Boolean = false,
    ) {
        viewModelScope.launch {
            NetworkRepo.likeComment(
                appSession.csrfToken,
                commentPlace,
                comment.post.foreignId,
                isPositive,
                comment.post.commentLikesCount ?: 0,
                comment.post.commentLikesSum ?: 0,
                likeCommentStatus,
                unlikeCommentStatus,
                commentPosition, comment
            ).collect { argState ->
                _commentLikeFlow.emit(argState)
                if (argState is PageState.Success) {
                    when (commentPlace) {
                        CommentPlace.COMMENT -> mutateComments { prevList ->
                            prevList.map { item ->
                                if (item.reportableId == comment.reportableId) {
                                    item.handleCommentLike(argState.info)
                                } else {
                                    item
                                }
                            }
                        }

                        CommentPlace.CHILD_COMMENT -> _videoReplyStateFlow.update { state ->
                            if (state !is PageState.Success) state else state.copy(
                                info = state.info.map { item ->
                                    if (item.reportableId == comment.reportableId) {
                                        item.handleCommentLike(argState.info)
                                    } else {
                                        item
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun VideoComments.VideoComment.handleCommentLike(
        args: VideoCommentArgs,
    ) = if (args.isPositive) {
        this.incLikesCount(cancel = post.likeCommentStatus)
    } else {
        this.decLikesCount(cancel = post.unlikeCommentStatus)
    }

    fun handleCommentLike(args: VideoCommentArgs) {
        if (args.isPositive) {
            if (args.comment.post.likeCommentStatus) {
                GlobalToasts.show(applicationContext.getString(R.string.cancel_thumb_up_success), level = GlobalToasts.ToastLevel.SUCCESS)
            } else {
                GlobalToasts.show(applicationContext.getString(R.string.thumb_up_success), level = GlobalToasts.ToastLevel.SUCCESS)
            }
        } else {
            if (args.comment.post.unlikeCommentStatus) {
                GlobalToasts.show(applicationContext.getString(R.string.cancel_thumb_down_success), level = GlobalToasts.ToastLevel.SUCCESS)
            } else {
                GlobalToasts.show(applicationContext.getString(R.string.thumb_down_success), level = GlobalToasts.ToastLevel.SUCCESS)
            }
        }
    }

    fun reportComment(
        reason: String,
        currentUserId: String?,
        redirectUrl: String,
        reportableType: String?,
        reportableId: String?
    ){
        viewModelScope.launch {
            Log.i("ReportComment", "csrfToken:${appSession.csrfToken}")
            NetworkRepo.reportComment(
                csrfToken = appSession.csrfToken,
                reason = reason,
                currentUserId = currentUserId,
                redirectUrl = redirectUrl,
                reportableType = reportableType,
                reportableId = reportableId
            ).collect { state ->
                when(state){
                    PageState.NoMoreData, PageState.Empty -> Unit
                    is PageState.Error -> {
                        _reportMessage.emit(
                            Message(
                                R.string.report_failed,
                                listOf(state.throwable.message ?: "unknown")
                            )
                        )
                    }
                    PageState.Loading -> {

                    }
                    is PageState.Success<*> -> {
                        _reportMessage.emit(Message(R.string.report_success))
                    }
                }
            }
        }
    }
    fun clearVideoReplyList() {
        _videoReplyStateFlow.value = PageState.Loading
    }

    // 就地修改评论列表，保留分页与进行中标记
    private fun mutateComments(transform: (List<VideoComments.VideoComment>) -> List<VideoComments.VideoComment>) {
        commentLoader.update { it.copy(videoComment = transform(it.videoComment).toMutableList()) }
    }
}
