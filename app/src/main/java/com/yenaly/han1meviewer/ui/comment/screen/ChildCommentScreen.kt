package com.yenaly.han1meviewer.ui.comment.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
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
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.content.ErrorContent
import com.yenaly.han1meviewer.ui.component.content.LoadingContent
import com.yenaly.han1meviewer.ui.component.content.rememberRandomLoadingHint
import com.yenaly.han1meviewer.ui.component.dialog.CommentReplyBar
import com.yenaly.han1meviewer.ui.component.dialog.CommentReportDialog
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.filter.rememberContentFilter
import com.yenaly.han1meviewer.ui.component.list.PageContent
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyColumn
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview
import com.yenaly.han1meviewer.ui.component.preview.fakeCommentList
import com.yenaly.han1meviewer.ui.component.video.VideoCommentCard
import com.yenaly.han1meviewer.util.text.parseTimeStrToMinutes
import com.yenaly.han1meviewer.util.text.safeSortedBy
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun ChildCommentScreen(
    commentStateFlow: StateFlow<PageState<List<VideoComments.VideoComment>>>,
    reportReasons: List<ReportReason>,
    isAlreadyLogin: Boolean,
    onRetry: () -> Unit,
    onReply: (VideoComments.VideoComment, String) -> Unit,
    onReport: (VideoComments.VideoComment, ReportReason) -> Unit,
    onThumbUp: (VideoComments.VideoComment) -> Unit,
    onThumbDown: (VideoComments.VideoComment) -> Unit,
    onReplyStateChange: (Boolean) -> Unit = {},
    focusedReplyId: String? = null,
    onFocusConsumed: () -> Unit = {},
    onFocusTargetMissing: () -> Unit = {},
) {
    val state by commentStateFlow.collectAsStateWithLifecycle()
    val comments = (state as? PageState.Success)?.info.orEmpty()
    val containerSize = LocalWindowInfo.current.containerSize
    val maxScreenWidth = containerSize.width.dp

    var replyingComment by remember { mutableStateOf<VideoComments.VideoComment?>(null) }
    var replyText by remember { mutableStateOf(TextFieldValue("")) }
    var reportComment by remember { mutableStateOf<VideoComments.VideoComment?>(null) }
    var selectedReasonIndex by remember { mutableIntStateOf(-1) }

    val loginFirstText = stringResource(R.string.login_first)
    val commentTooShortText = stringResource(R.string.comment_too_short)

    val contentFilter = rememberContentFilter()
    val allSortedComments = remember(comments) {
        comments.safeSortedBy({ parseTimeStrToMinutes(it.date) }, descending = false)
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
    val listState = rememberLazyListState()
    var highlightedReplyId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(focusedReplyId, sortedComments, state) {
        val targetId = focusedReplyId ?: return@LaunchedEffect
        if (state is PageState.Loading) return@LaunchedEffect
        val targetIndex = sortedComments.indexOfFirst { it.matchesCommentId(targetId) }
        if (targetIndex < 0) {
            // 请求失败时页面已有错误与重试入口；保留目标，重试成功后再定位。
            if (state is PageState.Success || state is PageState.Empty || state is PageState.NoMoreData) {
                onFocusTargetMissing()
            }
            return@LaunchedEffect
        }
        listState.animateScrollToItem(targetIndex + if (blockedCommentCount > 0) 1 else 0)
        highlightedReplyId = targetId
        onFocusConsumed()
    }

    LaunchedEffect(highlightedReplyId) {
        val targetId = highlightedReplyId ?: return@LaunchedEffect
        delay(2_500.milliseconds)
        if (highlightedReplyId == targetId) highlightedReplyId = null
    }

    BackHandler(enabled = replyingComment != null) {
        replyingComment = null
        replyText = TextFieldValue("")
    }

    LaunchedEffect(replyingComment) {
        if (replyingComment != null) {
            onReplyStateChange(true)
        }
    }

    Scaffold(
        modifier = Modifier.widthIn(max = maxScreenWidth),
        bottomBar = {
            AnimatedVisibility(
                visible = replyingComment != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                CommentReplyBar(
                    text = replyText,
                    onTextChange = { replyText = it },
                    onSend = {
                        replyingComment?.let { target ->
                            val prefix = "@${target.username}"
                            val contentLength =
                                replyText.text.trim().removePrefix(prefix).trimStart().length
                            if (contentLength < 5) {
                                GlobalToasts.show(
                                    commentTooShortText,
                                    level = GlobalToasts.ToastLevel.WARNING
                                )
                            } else {
                                onReply(target, replyText.text)
                                replyingComment = null
                                replyText = TextFieldValue("")
                            }
                        }
                    },
                    placeholder = stringResource(R.string.reply_child_comment),
                )
            }
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.child_comment),
                style = MaterialTheme.typography.headlineSmall,
            )

            if (allSortedComments.isNotEmpty()) {
                Text(
                    text = pluralStringResource(
                        R.plurals.reply_count,
                        allSortedComments.size,
                        allSortedComments.size
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val initialLoading = state is PageState.Loading && comments.isEmpty()
            val initialError = state is PageState.Error && comments.isEmpty()
            val loadingHint = rememberRandomLoadingHint()
            PageContent(
                isLoading = initialLoading,
                isError = initialError,
                isEmpty = comments.isEmpty(),
                errorMessage = (state as? PageState.Error)?.throwable?.message ?: "",
                onRetry = onRetry,
                loading = {
                    LoadingContent(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                        message = loadingHint,
                    )
                },
                error = {
                    ErrorContent(
                        title = stringResource(R.string.load_reply_failed),
                        message = (state as PageState.Error).throwable.message,
                        onRetry = onRetry,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                    )
                },
                empty = {
                    EmptyContent(hint = stringResource(R.string.comment_not_found))
                },
            ) {
                LazyColumn(
                    state = listState,
                    enableItemAnimation = false,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (blockedCommentCount > 0) {
                        item(key = "blocked_comment_count") {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.keyword_blocked_comments_count,
                                    blockedCommentCount,
                                    blockedCommentCount,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                    items(sortedComments, key = { it.stableKey }) { comment ->
                        VideoCommentCard(
                            comment = comment,
                            isKeywordBlocked = contentFilter.matchesComment(comment.content),
                            isHighlighted = comment.matchesCommentId(highlightedReplyId),
                            onReply = {
                                if (!isAlreadyLogin) {
                                    GlobalToasts.show(
                                        loginFirstText,
                                        level = GlobalToasts.ToastLevel.WARNING
                                    )
                                } else {
                                    replyingComment = comment
                                    replyText = TextFieldValue("@${comment.username} ")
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
                        )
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
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun ChildCommentScreenPreview() {
    ComponentPreview {
        ChildCommentScreen(
            commentStateFlow = MutableStateFlow(PageState.Success(fakeCommentList.toList())),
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
            isAlreadyLogin = true,
            onRetry = {},
            onReply = { _, _ -> },
            onReport = { _, _ -> },
            onThumbUp = {},
            onThumbDown = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun ChildCommentScreenEmptyPreview() {
    ComponentPreview {
        ChildCommentScreen(
            commentStateFlow = MutableStateFlow(PageState.Success(emptyList())),
            reportReasons = emptyList(),
            isAlreadyLogin = true,
            onRetry = {},
            onReply = { _, _ -> },
            onReport = { _, _ -> },
            onThumbUp = {},
            onThumbDown = {},
        )
    }
}
