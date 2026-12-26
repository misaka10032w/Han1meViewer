package com.yenaly.han1meviewer.ui.comment.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.model.ReportReason
import com.yenaly.han1meviewer.logic.model.VideoComments
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.canLoadMore
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isPullRefreshing
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.content.ErrorContent
import com.yenaly.han1meviewer.ui.component.dialog.CommentReplyBar
import com.yenaly.han1meviewer.ui.component.dialog.CommentReportDialog
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.filter.rememberContentFilter
import com.yenaly.han1meviewer.ui.component.list.HanimePullToRefreshBox
import com.yenaly.han1meviewer.ui.component.list.PageContent
import com.yenaly.han1meviewer.ui.component.list.forwardPlaceholderScroll
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyColumn
import com.yenaly.han1meviewer.ui.component.preview.fakeCommentList
import com.yenaly.han1meviewer.ui.component.video.VideoCommentCard
import com.yenaly.han1meviewer.util.text.parseTimeStrToMinutes
import com.yenaly.han1meviewer.util.text.safeSortedBy
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentScreen(
    modifier: Modifier = Modifier,
    commentStateFlow: StateFlow<PageState<PagedList<VideoComments>>>,
    currentSortType: StateFlow<CommentSortType>,
    reportReasons: List<ReportReason>,
    isPreviewCommentPrefetched: Boolean,
    isAlreadyLogin: Boolean,
    onRefresh: () -> Unit,
    onReply: (VideoComments.VideoComment, String) -> Unit,
    onReport: (VideoComments.VideoComment, ReportReason) -> Unit,
    onThumbUp: (VideoComments.VideoComment) -> Unit,
    onThumbDown: (VideoComments.VideoComment) -> Unit,
    onViewMoreReplies: (VideoComments.VideoComment) -> Unit,
    onSortChange: (CommentSortType) -> Unit,
    onComposeComment: (String) -> Unit,
    // 分批加载：canLoadMore 时滚动到底部自动拉取下一批
    onLoadMore: () -> Unit = {},
    initialFirstVisibleItemIndex: Int = 0,
    initialFirstVisibleItemScrollOffset: Int = 0,
    onCommentScrollChange: (Int, Int) -> Unit = { _, _ -> },
    headerScrollConnection: NestedScrollConnection? = null,
    focusedCommentId: String? = null,
    consumeFocusAfterScroll: Boolean = true,
    onFocusConsumed: () -> Unit = {},
    onFocusTargetMissing: () -> Unit = {},
) {
    val state by commentStateFlow.collectAsStateWithLifecycle()
    val comments = state.dataOrNull?.items?.videoComment.orEmpty()
    val canLoadMore = state.canLoadMore
    val sortType by currentSortType.collectAsStateWithLifecycle()
    val containerSize = LocalWindowInfo.current.containerSize
    val maxScreenWidth = containerSize.width.dp

    var sortSheetVisible by rememberSaveable { mutableStateOf(false) }
    var replyingComment by remember { mutableStateOf<VideoComments.VideoComment?>(null) }
    var reportComment by remember { mutableStateOf<VideoComments.VideoComment?>(null) }
    var commentBarVisible by rememberSaveable { mutableStateOf(false) }
    var replyText by remember { mutableStateOf(TextFieldValue("")) }
    var composeText by remember { mutableStateOf(TextFieldValue("")) }
    var selectedReasonIndex by remember { mutableIntStateOf(-1) }
    val refreshingState = rememberPullToRefreshState()
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialFirstVisibleItemIndex,
        initialFirstVisibleItemScrollOffset = initialFirstVisibleItemScrollOffset,
    )
    val loginFirstText = stringResource(R.string.login_first)
    val commentTooShortText = stringResource(R.string.comment_too_short)

    val contentFilter = rememberContentFilter()
    val allSortedComments = remember(comments, sortType) {
        sortComments(comments, sortType)
    }
    val blockedCommentCount = remember(allSortedComments, contentFilter) {
        allSortedComments.count { contentFilter.matchesComment(it.content) }
    }
    val sortedComments = remember(allSortedComments, contentFilter) {
        if (contentFilter.hideBlocked) {
            allSortedComments.filterNot { contentFilter.matchesComment(it.content) }
        } else {
            allSortedComments
        }
    }
    val showCommentFab by rememberCommentFabVisibility(listState)
    val hasListHeader = allSortedComments.size >= 3 || blockedCommentCount > 0
    var highlightedCommentId by remember { mutableStateOf<String?>(null) }
    // 先暂存定位目标：回复跳转会在子回复高亮后清掉外部 focus，但父评论的滚动动画不能因此被取消。
    var pendingFocusId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(focusedCommentId) {
        if (!focusedCommentId.isNullOrBlank()) pendingFocusId = focusedCommentId
    }

    LaunchedEffect(pendingFocusId, sortedComments) {
        val targetId = pendingFocusId ?: return@LaunchedEffect
        val targetIndex = sortedComments.indexOfFirst { it.matchesCommentId(targetId) }
        if (targetIndex < 0) {
            pendingFocusId = null
            onFocusTargetMissing()
            return@LaunchedEffect
        }
        listState.animateScrollToItem(targetIndex + if (hasListHeader) 1 else 0)
        highlightedCommentId = targetId
        pendingFocusId = null
        if (consumeFocusAfterScroll) onFocusConsumed()
    }

    LaunchedEffect(highlightedCommentId) {
        val targetId = highlightedCommentId ?: return@LaunchedEffect
        delay(2_500.milliseconds)
        if (highlightedCommentId == targetId) highlightedCommentId = null
    }

    // 分批加载：滚动接近列表底部时自动拉取下一批评论。
    // 状态里带上 totalItemsCount：append 新一批后若仍接近底部（比如快速 fling 到底
    // 或列表本就滚不动），nearEnd 恒为 true 时布尔快照不会再次发射，
    // 需要靠条目数变化再次触发（对齐网站 JS append 后的续拉检查）。
    LaunchedEffect(canLoadMore, listState, comments.size) {
        if (!canLoadMore) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            NearEndState(
                nearEnd = info.totalItemsCount > 0 &&
                        (info.visibleItemsInfo.lastOrNull()?.index
                            ?: -1) >= info.totalItemsCount - 4,
                totalItemsCount = info.totalItemsCount,
            )
        }.distinctUntilChanged().collect { state ->
            if (state.nearEnd) onLoadMore()
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { [index, offset] ->
            onCommentScrollChange(index, offset)
        }
    }

    BackHandler(enabled = replyingComment != null || commentBarVisible) {
        replyingComment = null
        replyText = TextFieldValue("")
        commentBarVisible = false
        composeText = TextFieldValue("")
    }

    if (sortSheetVisible) {
        ModalBottomSheet(onDismissRequest = { sortSheetVisible = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.sort_comment),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                CommentSortType.entries.forEach { type ->
                    FilledTonalButton(
                        onClick = {
                            onSortChange(type)
                            sortSheetVisible = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(sortText(type))
                    }
                }
            }
        }
    }

    if (reportComment != null) {
        CommentReportDialog(
            reportReasons = reportReasons,
            selectedReasonIndex = selectedReasonIndex,
            onSelectReason = { selectedReasonIndex = it },
            onConfirm = {
                val reason = reportReasons.getOrNull(selectedReasonIndex)
                val target = reportComment
                if (reason != null && target != null) {
                    onReport(target, reason)
                }
                reportComment = null
                selectedReasonIndex = -1
            },
            onDismiss = {
                reportComment = null
                selectedReasonIndex = -1
            },
        )
    }

    Scaffold(
        modifier = modifier.widthIn(max = maxScreenWidth),
        floatingActionButton = {
            if (isAlreadyLogin) {
                AnimatedVisibility(
                    visible = showCommentFab && replyingComment == null && !commentBarVisible,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                ) {
                    ExtendedFloatingActionButton(
                        text = { Text(stringResource(R.string.comment)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_baseline_reply_24),
                                contentDescription = null,
                            )
                        },
                        onClick = { commentBarVisible = true },
                    )
                }
            }
        },
    ) { paddingValues ->
        val layoutDirection = LocalLayoutDirection.current
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = paddingValues.calculateStartPadding(layoutDirection),
                        end = paddingValues.calculateEndPadding(layoutDirection),
                    )
            ) {
                // 竖屏播放时把头部连接放到刷新容器内侧，评论滚到顶后先展开播放器，
                // 剩余的下拉距离再交给刷新。
                @Composable
                fun BoxScope.ListBody() {
                    val loadError = state is PageState.Error && comments.isEmpty()
                    PageContent(
                        modifier = if (headerScrollConnection != null) {
                            Modifier
                                .fillMaxSize()
                                .nestedScroll(headerScrollConnection)
                                .forwardPlaceholderScroll(comments.isEmpty())
                        } else Modifier,
                        isLoading = state is PageState.Loading && comments.isEmpty(),
                        isError = loadError,
                        isEmpty = comments.isEmpty(),
                        errorMessage = (state as? PageState.Error)?.throwable?.message ?: "",
                        onRetry = onRefresh,
                        error = {
                            ErrorContent(
                                title = stringResource(R.string.load_failed_retry),
                                message = (state as PageState.Error).throwable.message,
                                onRetry = onRefresh,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(16.dp),
                            )
                        },
                        empty = {
                            EmptyContent(hint = stringResource(R.string.comment_not_found))
                        },
                    ) {
                        // 播放页禁用 item 入场动画：折叠联动会持续扩展视口，
                        // 新进入的评论全部以淡入动画进场会造成闪烁；
                        // 每项动画协程在快速滚动时也会掉帧。
                        LazyColumn(
                            state = listState,
                            enableItemAnimation = false,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (hasListHeader) {
                                item {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (blockedCommentCount > 0) {
                                            Text(
                                                text = pluralStringResource(
                                                    R.plurals.keyword_blocked_comments_count,
                                                    blockedCommentCount,
                                                    blockedCommentCount,
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f),
                                            )
                                        } else {
                                            Spacer(Modifier.weight(1f))
                                        }
                                        if (allSortedComments.size >= 3) {
                                            FilledTonalButton(onClick = {
                                                sortSheetVisible = true
                                            }) {
                                                Text(sortText(sortType))
                                            }
                                        }
                                    }
                                }
                            }

                            items(sortedComments, key = { it.stableKey }) { comment ->
                                VideoCommentCard(
                                    comment = comment,
                                    isKeywordBlocked = contentFilter.matchesComment(comment.content),
                                    isHighlighted = comment.matchesCommentId(highlightedCommentId),
                                    onReply = {
                                        if (!isAlreadyLogin) {
                                            GlobalToasts.show(
                                                loginFirstText,
                                                level = GlobalToasts.ToastLevel.WARNING
                                            )
                                        } else {
                                            replyingComment = comment
                                        }
                                    },
                                    onThumbUp = {
                                        if (!isAlreadyLogin) {
                                            GlobalToasts.show(
                                                loginFirstText,
                                                level = GlobalToasts.ToastLevel.WARNING
                                            )
                                        } else {
                                            onThumbUp(comment)
                                        }
                                    },
                                    onThumbDown = {
                                        if (!isAlreadyLogin) {
                                            GlobalToasts.show(
                                                loginFirstText,
                                                level = GlobalToasts.ToastLevel.WARNING
                                            )
                                        } else {
                                            onThumbDown(comment)
                                        }
                                    },
                                    onReport = {
                                        if (!isAlreadyLogin) {
                                            GlobalToasts.show(
                                                loginFirstText,
                                                level = GlobalToasts.ToastLevel.WARNING
                                            )
                                        } else {
                                            reportComment = comment
                                        }
                                    },
                                    onViewMoreReplies = if (comment.hasMoreReplies) {
                                        { onViewMoreReplies(comment) }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                }

                HanimePullToRefreshBox(
                    isRefreshing = state.isPullRefreshing,
                    onRefresh = onRefresh,
                    state = refreshingState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    ListBody()
                }
            }
            AnimatedVisibility(
                visible = replyingComment != null || commentBarVisible,
                modifier = Modifier
                    .align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                if (replyingComment != null) {
                    CommentReplyBar(
                        text = replyText,
                        onTextChange = { replyText = it },
                        onSend = {
                            val text = replyText.text.trim()
                            if (text.length < 5) {
                                GlobalToasts.show(
                                    commentTooShortText,
                                    level = GlobalToasts.ToastLevel.WARNING
                                )
                            } else {
                                replyingComment?.let { onReply(it, replyText.text) }
                                replyingComment = null
                                replyText = TextFieldValue("")
                            }
                        },
                        placeholder = stringResource(R.string.comment),
                    )
                } else {
                    CommentReplyBar(
                        text = composeText,
                        onTextChange = { composeText = it },
                        onSend = {
                            val text = composeText.text.trim()
                            if (text.length < 5) {
                                GlobalToasts.show(
                                    commentTooShortText,
                                    level = GlobalToasts.ToastLevel.WARNING
                                )
                            } else {
                                onComposeComment(text)
                                commentBarVisible = false
                                composeText = TextFieldValue("")
                            }
                        },
                        placeholder = stringResource(R.string.comment),
                    )
                }
            }
        }
    }
}

private fun sortComments(
    list: List<VideoComments.VideoComment>,
    type: CommentSortType,
): List<VideoComments.VideoComment> = when (type) {
    CommentSortType.LATEST -> list.safeSortedBy(
        { parseTimeStrToMinutes(it.date) },
        descending = false
    )

    CommentSortType.EARLIEST -> list.safeSortedBy(
        { parseTimeStrToMinutes(it.date) },
        descending = true
    )

    CommentSortType.MOST_REPLY -> list.safeSortedBy({ it.replyCount ?: 0 }, descending = true)
    CommentSortType.MOST_LIKES -> list.safeSortedBy({ it.realLikesCount ?: 0 }, descending = true)
    CommentSortType.MOST_DISLIKES -> list.safeSortedBy(
        { it.realLikesCount ?: 0 },
        descending = false
    )
}

@Composable
private fun sortText(type: CommentSortType): String = when (type) {
    CommentSortType.LATEST -> stringResource(R.string.sort_by_newest)
    CommentSortType.EARLIEST -> stringResource(R.string.sort_by_oldest)
    CommentSortType.MOST_REPLY -> stringResource(R.string.sort_by_replies)
    CommentSortType.MOST_LIKES -> stringResource(R.string.sort_most_likes)
    CommentSortType.MOST_DISLIKES -> stringResource(R.string.sort_most_dislikes)
}

@Composable
private fun rememberCommentFabVisibility(listState: LazyListState): State<Boolean> {
    return remember(listState) {
        derivedStateOf {
            val scrollOffset = listState.firstVisibleItemScrollOffset
            val firstVisibleItemIndex = listState.firstVisibleItemIndex
            val lastScrolledBackward = listState.lastScrolledBackward
            val lastScrolledForward = listState.lastScrolledForward

            when {
                firstVisibleItemIndex == 0 && scrollOffset == 0 -> true
                lastScrolledBackward -> true
                lastScrolledForward -> false
                else -> true
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun CommentScreenPreview() {
    CommentScreen(
        commentStateFlow = MutableStateFlow(
            PageState.Success(
                PagedList(
                    VideoComments(
                        fakeCommentList.toMutableList(),
                        hasMoreComments = false
                    ), hasMore = false
                )
            )
        ),
        currentSortType = MutableStateFlow(CommentSortType.LATEST),
        reportReasons = listOf(
            ReportReason(
                lang = ReportReason.Language(
                    zhrTW = "垃圾訊息",
                    zhrCN = "垃圾信息",
                    en = "Spam",
                ),
                reasonKey = "spam",
            )
        ),
        isPreviewCommentPrefetched = false,
        isAlreadyLogin = true,
        onRefresh = {},
        onReply = { _, _ -> },
        onReport = { _, _ -> },
        onThumbUp = {},
        onThumbDown = {},
        onViewMoreReplies = {},
        onSortChange = {},
        onComposeComment = {},
    )
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun CommentScreenEmptyPreview() {
    CommentScreen(
        commentStateFlow = MutableStateFlow(
            PageState.Success(
                PagedList(
                    VideoComments(
                        fakeCommentList.toMutableList(),
                        hasMoreComments = false
                    ), hasMore = false
                )
            )
        ),
        currentSortType = MutableStateFlow(CommentSortType.LATEST),
        reportReasons = emptyList(),
        isPreviewCommentPrefetched = false,
        isAlreadyLogin = true,
        onRefresh = {},
        onReply = { _, _ -> },
        onReport = { _, _ -> },
        onThumbUp = {},
        onThumbDown = {},
        onViewMoreReplies = {},
        onSortChange = {},
        onComposeComment = {},
    )
}

/**
 * 分批加载触发状态：nearEnd 表示视口接近列表底部；
 * totalItemsCount 参与相等判断，append 新一批后仍处于底部时能再次触发加载。
 */
private data class NearEndState(
    val nearEnd: Boolean,
    val totalItemsCount: Int,
)
