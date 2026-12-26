package com.yenaly.han1meviewer.ui.comment.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.constant.FirebaseConstants
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.CommentPlace
import com.yenaly.han1meviewer.logic.model.PostCommentResult
import com.yenaly.han1meviewer.logic.model.ReportReason
import com.yenaly.han1meviewer.logic.model.VideoCommentArgs
import com.yenaly.han1meviewer.logic.model.VideoComments
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.canLoadMore
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isBusy
import com.yenaly.han1meviewer.ui.comment.screen.CommentSortType
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.viewmodel.PagedListLoader
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.ui.viewmodel.emitRefreshResult
import com.yenaly.han1meviewer.ui.viewmodel.emitSuccess
import com.yenaly.han1meviewer.util.analytics.HAnalytics
import com.yenaly.han1meviewer.util.ext.shortHash
import com.yenaly.han1meviewer.util.ext.unsafeLazy
import com.yenaly.han1meviewer.util.file.loadAssetAs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2022/06/28 028 14:18
 */
@HiltViewModel
class CommentViewModel @Inject constructor(private val appSession: AppSession) : ViewModel() {

    data class CommentAnchor(
        val commentId: String,
        val replyId: String? = null,
    )

    data class CommentUiState(
        val firstVisibleItemIndex: Int = 0,
        val firstVisibleItemScrollOffset: Int = 0,
        val childCommentId: String? = null,
    )

    private val commentUiStateMap = mutableMapOf<String, CommentUiState>()

    /**
     * 当前登录用户 id。页面只在评论列表的第一批响应里给出，分页加载（第二批起）和预取的列表都不带，
     * 此时用已保存的登录用户 id 兜底，否则举报、发表评论会因缺 userId 失败。
     */
    val currentUserId: String?
        get() = commentLoader.state.value.dataOrNull?.items?.currentUserId
            ?: Preferences.savedUserId.takeIf { it.isNotBlank() }

    // 评论分批加载（每批 100 条）：载荷里的 nextCommentOffset 是游标，fetch 按页码换算；
    // PagedList.hasMore 与 hasMoreComments 同步，刷新 / 加载下一批的进度在 Success 的标记里
    private var nextCommentOffset: Int? = null
    private var currentCommentType: String? = null

    /** 最近一次請求的評論目標（影片代碼或預覽月份），用於避免把上一個月份的預取評論誤用到新的月份。 */
    var lastCommentCode: String? = null
        private set

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    private val commentLoader = PagedListLoader.ofItems(
        onUserRefreshFinished = { _effects.emitRefreshResult(it) },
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

    val reportReason by unsafeLazy {
        loadAssetAs<List<ReportReason>>("report_reason.json").orEmpty()
    }

    private val _currentSortType = MutableStateFlow(CommentSortType.LATEST)
    val currentSortType = _currentSortType.asStateFlow()
    fun setSortType(type: CommentSortType) {
        _currentSortType.value = type
    }

    private val _focusReady = MutableStateFlow<CommentAnchor?>(null)

    /** 已确认主评论（必要时连同回复目标）存在，等待评论页滚动并高亮。 */
    val focusReady: StateFlow<CommentAnchor?> = _focusReady.asStateFlow()

    private var focusJob: Job? = null
    private var lastFocusAnchor: CommentAnchor? = null

    /**
     * 定位到评论；回复目标还需要评论页打开父评论的回复面板。
     *
     * 主评论按网站游标分批加载，目标可能不在首批。这里逐批拉到目标或服务端没有更多为止，
     * 找到后才交给界面滚动；失败提示由一次性 effect 统一展示。
     */
    fun focusComment(commentId: String, replyId: String? = null) {
        val anchor = CommentAnchor(commentId, replyId?.takeIf { it.isNotBlank() })
        // 屏幕旋转会重跑进场 effect，不能因为同一条路由就再次抢滚动位置。
        if (anchor == lastFocusAnchor) return
        lastFocusAnchor = anchor
        _focusReady.value = null
        focusJob?.cancel()
        focusJob = viewModelScope.launch {
            if (loadCommentsUntilContains(commentId)) {
                _focusReady.value = anchor
            } else {
                _effects.tryEmit(
                    UiEffect.Toast(
                        R.string.comment_target_not_found,
                        GlobalToasts.ToastLevel.WARNING,
                    )
                )
            }
        }
    }

    fun consumeFocus() {
        _focusReady.value = null
    }

    fun onFocusTargetMissing() {
        _focusReady.value = null
        _effects.tryEmit(
            UiEffect.Toast(
                R.string.comment_target_not_found,
                GlobalToasts.ToastLevel.WARNING,
            )
        )
    }

    private suspend fun loadCommentsUntilContains(commentId: String): Boolean {
        while (true) {
            when (val state = commentLoader.state.value) {
                PageState.Loading -> {
                    commentLoader.state.first { it !is PageState.Loading }
                    continue
                }

                is PageState.Success -> {
                    if (state.info.items.videoComment.any { it.matchesCommentId(commentId) }) return true
                    if (state.isBusy) {
                        commentLoader.state.first {
                            it !is PageState.Loading && (it !is PageState.Success || !it.isBusy)
                        }
                        continue
                    }
                    if (!state.canLoadMore || state.info.items.nextCommentOffset == null) return false
                    loadMoreComments()
                    commentLoader.state.first {
                        it !is PageState.Loading && (it !is PageState.Success || !it.isBusy)
                    }
                }

                // 网络错误时页面已有错误与重试入口；保留这次定位，等用户重试成功后继续。
                is PageState.Error -> commentLoader.state.first { it !is PageState.Error }
                else -> return false
            }
        }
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
        focusJob?.cancel()
        focusJob = null
        _focusReady.value = null
        lastFocusAnchor = null
        nextCommentOffset = null
        commentLoader.clear()
    }

    /** 首次加载；同一目标已有数据时（下拉刷新）保留列表并标记 isRefreshing，结束后弹 Toast。 */
    fun getComment(type: String, code: String) {
        val sameTarget = code == lastCommentCode
        if (!sameTarget) {
            focusJob?.cancel()
            focusJob = null
            _focusReady.value = null
            lastFocusAnchor = null
        }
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

    private var replyJob: Job? = null
    private var currentReplyCommentId: String? = null

    /**
     * 定位回复前先清掉上一个父评论的回复，避免回复面板拿到旧列表后误判目标不存在。
     * 实际请求仍由回复面板进场时的 [getCommentReply] 发起。
     */
    fun prepareCommentReply(commentId: String) {
        if (currentReplyCommentId == commentId) return
        replyJob?.cancel()
        currentReplyCommentId = null
        _videoReplyStateFlow.value = PageState.Loading
    }

    /** 每次获取评论回复时都会重新加载；已有回复时的重拉（下拉刷新）结束后弹 Toast。 */
    fun getCommentReply(commentId: String) {
        val userRefresh = _videoReplyStateFlow.value is PageState.Success
        // 取消上一次未完成的加载，旧响应晚到也不会覆盖当前面板
        currentReplyCommentId = commentId
        replyJob?.cancel()
        replyJob = viewModelScope.launch {
            _videoReplyStateFlow.value = PageState.Loading
            NetworkRepo.getCommentReply(commentId).collect { state ->
                if (commentId != currentReplyCommentId) return@collect
                when (state) {
                    is PageState.Success -> {
                        _videoReplyStateFlow.value =
                            PageState.Success(state.info.videoComment.toList())
                        if (userRefresh) _effects.emitRefreshResult(true)
                    }

                    is PageState.Error -> {
                        _videoReplyStateFlow.value = PageState.Error(state.throwable)
                        if (userRefresh) _effects.emitRefreshResult(false)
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
            NetworkRepo.postComment(
                appSession.csrfToken.value,
                currentUserId,
                targetUserId,
                type,
                text
            )
                .collect { state ->
                    logCommentPostEvent(type = type, isReply = false, state = state)
                    val result = (state as? PageState.Success)?.info
                    if (result == null) {
                        emitPostFailure(state)
                        return@collect
                    }
                    // 網站響應直接帶新評論，本地插入到列表頂部（與網頁前端一致），
                    // 不再重新拉取——評論超過一批（100 條）時新評論不一定在第一頁，
                    // 盲目刷新反而看不到自己的評論，還會丟掉已加載的分頁。
                    val newComment = result.comment
                    if (newComment != null) {
                        mutateComments { prev ->
                            val key = newComment.id
                            if (key != null && prev.any { it.id == key }) prev else listOf(
                                newComment
                            ) + prev
                        }
                    } else {
                        // 響應裏沒有新評論（解析失敗），退回重拉
                        getComment(type, targetUserId)
                    }
                    _effects.emit(
                        UiEffect.Toast(
                            R.string.comment_post_success,
                            GlobalToasts.ToastLevel.SUCCESS
                        )
                    )
                    _effects.emit(UiEffect.CommentPosted(counted = newComment != null))
                }
        }
    }

    fun postReply(
        replyCommentId: String,
        text: String,
    ) {
        viewModelScope.launch {
            NetworkRepo.postCommentReply(appSession.csrfToken.value, replyCommentId, text)
                .collect { state ->
                    logCommentPostEvent(type = null, isReply = true, state = state)
                    val result = (state as? PageState.Success)?.info
                    if (result == null) {
                        emitPostFailure(state)
                        return@collect
                    }
                    // 新回覆直接插入子評論列表末尾；響應裏沒有新回覆（解析失敗）時退回重拉子評論
                    val newReply = result.comment
                    if (newReply != null) {
                        _videoReplyStateFlow.update { replyState ->
                            if (replyState is PageState.Success) replyState.copy(info = replyState.info + newReply) else replyState
                        }
                    } else {
                        getCommentReply(replyCommentId)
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
                    _effects.emit(
                        UiEffect.Toast(
                            R.string.reply_post_success,
                            GlobalToasts.ToastLevel.SUCCESS
                        )
                    )
                }
        }
    }

    /** 發送失敗的統一提示：優先用服務端返回的信息，沒有則用通用文案。 */
    private suspend fun emitPostFailure(state: PageState<PostCommentResult>) {
        if (state is PageState.Error) {
            _effects.emit(
                UiEffect.Message(
                    state.throwable.message,
                    R.string.send_failed,
                    GlobalToasts.ToastLevel.ERROR,
                )
            )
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
        HAnalytics.logResult(
            FirebaseConstants.EVENT_COMMENT_POST,
            state,
            FirebaseConstants.PARAM_METHOD to (type ?: "reply"),
        )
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
                appSession.csrfToken.value,
                commentPlace,
                comment.post.foreignId,
                isPositive,
                comment.post.commentLikesCount ?: 0,
                comment.post.commentLikesSum ?: 0,
                likeCommentStatus,
                unlikeCommentStatus,
                commentPosition, comment
            ).collect { state ->
                // 结果提示只在这里发一次：此前主评论页与回复面板各自收集结果流，面板打开时会弹两次
                when (state) {
                    is PageState.Success -> {
                        when (commentPlace) {
                            CommentPlace.COMMENT -> mutateComments { prevList ->
                                prevList.map { item ->
                                    if (item.reportableId == comment.reportableId) {
                                        item.handleCommentLike(state.info)
                                    } else {
                                        item
                                    }
                                }
                            }

                            CommentPlace.CHILD_COMMENT -> _videoReplyStateFlow.update { replyState ->
                                if (replyState !is PageState.Success) replyState else replyState.copy(
                                    info = replyState.info.map { item ->
                                        if (item.reportableId == comment.reportableId) {
                                            item.handleCommentLike(state.info)
                                        } else {
                                            item
                                        }
                                    },
                                )
                            }
                        }
                        _effects.emitSuccess(likeResultResId(comment, isPositive))
                    }

                    PageState.Loading -> Unit
                    // 失败原先在主评论页静默、在回复面板弹原始异常，统一为都提示
                    is PageState.Error -> _effects.tryEmit(
                        UiEffect.Message(
                            state.throwable.message,
                            R.string.unknown_error,
                            GlobalToasts.ToastLevel.ERROR
                        )
                    )

                    else -> _effects.tryEmit(
                        UiEffect.Message(
                            null,
                            R.string.unknown_error,
                            GlobalToasts.ToastLevel.ERROR
                        )
                    )
                }
            }
        }
    }

    /** 点赞结果提示：按点赞前的状态区分"点赞"与"取消点赞"。 */
    private fun likeResultResId(comment: VideoComments.VideoComment, isPositive: Boolean): Int =
        when {
            isPositive && comment.post.likeCommentStatus -> R.string.cancel_thumb_up_success
            isPositive -> R.string.thumb_up_success
            comment.post.unlikeCommentStatus -> R.string.cancel_thumb_down_success
            else -> R.string.thumb_down_success
        }

    private fun VideoComments.VideoComment.handleCommentLike(
        args: VideoCommentArgs,
    ) = if (args.isPositive) {
        this.incLikesCount(cancel = post.likeCommentStatus)
    } else {
        this.decLikesCount(cancel = post.unlikeCommentStatus)
    }

    fun reportComment(
        reason: String,
        currentUserId: String?,
        redirectUrl: String,
        reportableType: String?,
        reportableId: String?
    ) {
        viewModelScope.launch {
            Log.i("ReportComment", "csrfToken: ${appSession.csrfToken.value?.shortHash()}")
            NetworkRepo.reportComment(
                csrfToken = appSession.csrfToken.value,
                reason = reason,
                currentUserId = currentUserId,
                redirectUrl = redirectUrl,
                reportableType = reportableType,
                reportableId = reportableId
            ).collect { state ->
                when (state) {
                    is PageState.Success -> _effects.emitSuccess(R.string.report_success)
                    PageState.Loading -> Unit
                    // Empty / NoMoreData 原先静默，按失败提示
                    is PageState.Error -> _effects.tryEmit(reportFailedEffect(state.throwable.message))
                    else -> _effects.tryEmit(reportFailedEffect(null))
                }
            }
        }
    }

    private fun reportFailedEffect(reason: String?): UiEffect.Message =
        UiEffect.Message(
            text = null,
            fallbackResId = R.string.report_failed,
            level = GlobalToasts.ToastLevel.ERROR,
            formatArgs = listOf(reason ?: "unknown"),
        )

    fun clearVideoReplyList() {
        replyJob?.cancel()
        currentReplyCommentId = null
        _videoReplyStateFlow.value = PageState.Loading
    }

    // 就地修改评论列表，保留分页与进行中标记
    private fun mutateComments(transform: (List<VideoComments.VideoComment>) -> List<VideoComments.VideoComment>) {
        commentLoader.update { it.copy(videoComment = transform(it.videoComment).toMutableList()) }
    }
}
