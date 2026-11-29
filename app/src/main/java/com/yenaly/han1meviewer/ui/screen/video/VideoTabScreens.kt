package com.yenaly.han1meviewer.ui.screen.video

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.Preferences
import com.yenaly.han1meviewer.Preferences.isAlreadyLogin
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.VIDEO_COMMENT_PREFIX
import com.yenaly.han1meviewer.getHanimeShareText
import com.yenaly.han1meviewer.logic.entity.CheckInRecordEntity
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.component.BottomSheetHandler
import com.yenaly.han1meviewer.ui.component.GlobalToasts
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.content.LoadingContent
import com.yenaly.han1meviewer.ui.theme.HanimeTheme
import com.yenaly.han1meviewer.ui.viewmodel.CommentViewModel
import com.yenaly.han1meviewer.ui.viewmodel.VideoViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun RenderVideoIntroductionContent(
    videoCode: String,
    viewModel: VideoViewModel,
    pendingDownloadPrompt: DownloadPromptState?,
    onPendingDownloadPromptChange: (DownloadPromptState?) -> Unit,
    onOpenVideo: (HanimeInfo) -> Unit,
    onOpenArtist: (HanimeVideo.Artist) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onToggleSubscribe: (HanimeVideo.Artist) -> Unit,
    onToggleFavorite: (HanimeVideo) -> Unit,
    onRateVideo: (HanimeVideo, Boolean) -> Unit,
    onManageMyList: (HanimeVideo.MyList?, List<Boolean>) -> Unit,
    onQuickCheckIn: (CheckInRecordEntity) -> Unit,
    onPrepareDownload: (String, HanimeVideo?) -> Unit,
    onConfirmDownloadPrompt: (HanimeVideo?, String?) -> Unit,
    onRequestOpenOfficialDownloadPage: () -> Unit,
    onRequestOpenDownloadPermissionSettings: () -> Unit,
    onOpenWebPage: () -> Unit,
    onOpenOriginalComic: (String) -> Unit,
    onOpenShare: (String, String) -> Unit,
    onCopyText: (String) -> Unit,
    onIntroductionLinkClick: (String) -> Unit,
    stringLongPressShare: String,
) {
    val videoState = viewModel.hanimeVideoStateFlow.collectAsStateWithLifecycle().value
    val video = viewModel.hanimeVideoFlow.collectAsStateWithLifecycle().value
    val videoShareText = video?.title?.let { title ->
        getHanimeShareText(title, videoCode)
    }.orEmpty()
    val introScrollState = viewModel.getIntroScrollState(videoCode)

    HanimeTheme {
        VideoIntroductionScreen(
            video = video,
            state = videoState,
            fromDownload = viewModel.fromDownload,
            hideRelatedInIntro = viewModel.hideRelatedInIntro,
            shareText = videoShareText,
            playlistInitialIndex = viewModel.getPlaylistFirstVisibleIndex(videoCode),
            introFirstVisibleItemIndex = introScrollState.firstVisibleItemIndex,
            introFirstVisibleItemScrollOffset = introScrollState.firstVisibleItemScrollOffset,
            downloadPrompt = pendingDownloadPrompt,
            onRetry = { viewModel.getHanimeVideo(videoCode) },
            onOpenVideo = onOpenVideo,
            onOpenArtist = onOpenArtist,
            onNavigateToSearch = { tag ->
                onNavigateToSearch(viewModel.resolveTagSearchKey(tag))
            },
            onToggleSubscribe = onToggleSubscribe,
            onToggleFavorite = { video?.let(onToggleFavorite) },
            onRateVideo = { isPositive ->
                video?.let { onRateVideo(it, isPositive) }
            },
            onManageMyList = { _, selectedStates ->
                onManageMyList(video?.myList, selectedStates)
            },
            onQuickCheckIn = onQuickCheckIn,
            onPrepareDownload = { quality ->
                onPrepareDownload(quality, video)
            },
            onDismissDownloadPrompt = {
                onPendingDownloadPromptChange(null)
            },
            onConfirmDownloadPrompt = { autoGroupName ->
                onConfirmDownloadPrompt(video, autoGroupName)
            },
            onRequestOpenOfficialDownloadPage = onRequestOpenOfficialDownloadPage,
            onRequestOpenDownloadPermissionSettings = onRequestOpenDownloadPermissionSettings,
            onShare = {
                onOpenShare(videoShareText, stringLongPressShare)
            },
            onCopyShareText = {
                if (videoShareText.isNotBlank()) {
                    onCopyText(videoShareText)
                }
            },
            onOpenWebPage = onOpenWebPage,
            onOpenOriginalComic = video?.originalComic
                ?.takeIf { it.isNotBlank() }
                ?.let { comicLink -> { onOpenOriginalComic(comicLink) } },
            onCopyText = onCopyText,
            onShowAllPlaylist = if (!viewModel.fromDownload && video?.playlist != null) {
                {}
            } else {
                null
            },
            onPlaylistScrollChange = { index ->
                viewModel.setPlaylistFirstVisibleIndex(videoCode, index)
            },
            onIntroductionScrollChange = { index, offset ->
                viewModel.setIntroScrollState(videoCode, index, offset)
            },
            onIntroductionLinkClick = onIntroductionLinkClick,
            downloadGroups = viewModel.downloadGroups.collectAsStateWithLifecycle().value,
            recommendedGroupId = viewModel.recommendedGroupId.collectAsStateWithLifecycle().value,
        )
    }
}

/**
 * 「相关影片」标签页内容。
 *
 * 仅在「相关影片独立标签页」开关开启且非本地下载时出现；
 * 复用简介底部的 [RelatedVideosSection]，独立成可滚动页面。
 */
@Composable
fun RenderVideoRelatedContent(
    viewModel: VideoViewModel,
    onOpenVideo: (HanimeInfo) -> Unit,
) {
    val videoState = viewModel.hanimeVideoStateFlow.collectAsStateWithLifecycle().value
    val video = viewModel.hanimeVideoFlow.collectAsStateWithLifecycle().value
    val relatedVideos = video?.relatedHanimes.orEmpty()

    HanimeTheme {
        when {
            video == null && videoState is PageState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingContent()
                }
            }

            relatedVideos.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyContent(hint = stringResource(R.string.here_is_empty))
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding(),
                ) {
                    RelatedVideosSection(
                        videos = relatedVideos,
                        onOpenVideo = onOpenVideo,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RenderVideoCommentContent(
    viewModel: CommentViewModel,
    reportMessages: MutableSharedFlow<CommentMessage>,
    getMessageText: (CommentViewModel.Message) -> String,
) {
    val commentUiState = remember(viewModel.code) {
        viewModel.getCommentUiState(viewModel.code)
    }
    var childCommentId by remember { mutableStateOf(commentUiState.childCommentId) }
    val childSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(
            SheetValue.Hidden,
            SheetValue.PartiallyExpanded,
            SheetValue.Expanded,
        ),
    )
    val scope = rememberCoroutineScope()
    val canLoadMoreComments by viewModel.hasMoreCommentsFlow.collectAsStateWithLifecycle()

    // 發評論/回覆成功的反饋與兜底刷新：
    // 正常路徑下新評論由 ViewModel 本地插入（網站響應自帶渲染 HTML），
    // 不重新拉取——評論超過一批（100 條）時新評論不一定在第一頁，
    // 盲目刷新反而看不到自己的評論，還會丟掉已加載的分頁。
    LaunchedEffect(Unit) {
        viewModel.postCommentFlow.collect { state ->
            when (state) {
                PageState.NoMoreData, PageState.Empty -> Unit
                is PageState.Success -> {
                    GlobalToasts.show(
                        com.yenaly.han1meviewer.util.application.getString(R.string.comment_post_success),
                        level = GlobalToasts.ToastLevel.SUCCESS,
                    )
                    if (state.info.comment == null) {
                        viewModel.getComment(VIDEO_COMMENT_PREFIX, viewModel.code)
                    }
                }

                is PageState.Error -> GlobalToasts.show(
                    state.throwable.message
                        ?: com.yenaly.han1meviewer.util.application.getString(R.string.send_failed),
                    level = GlobalToasts.ToastLevel.ERROR,
                )

                PageState.Loading -> Unit
            }
        }
    }
    LaunchedEffect(Unit) {
        viewModel.postReplyFlow.collect { state ->
            when (state) {
                PageState.NoMoreData, PageState.Empty -> Unit
                is PageState.Success -> {
                    GlobalToasts.show(
                        com.yenaly.han1meviewer.util.application.getString(R.string.reply_post_success),
                        level = GlobalToasts.ToastLevel.SUCCESS,
                    )
                    if (state.info.comment == null) {
                        viewModel.getComment(VIDEO_COMMENT_PREFIX, viewModel.code)
                    }
                }

                is PageState.Error -> GlobalToasts.show(
                    state.throwable.message
                        ?: com.yenaly.han1meviewer.util.application.getString(R.string.send_failed),
                    level = GlobalToasts.ToastLevel.ERROR,
                )

                PageState.Loading -> Unit
            }
        }
    }

    HanimeTheme {
        // 评论数据请求与角标收集已上提到 VideoRouteContent：
        // 评论页不随播放页进场预组合，请求在 tabs 层进场即发出。

        childCommentId?.let { currentCommentId ->
            ModalBottomSheet(
                onDismissRequest = {
                    childCommentId = null
                    viewModel.setChildCommentId(viewModel.code, null)
                    viewModel.clearVideoReplyList()
                },
                sheetState = childSheetState,
                dragHandle = null,
            ) {
                LaunchedEffect(currentCommentId) {
                    viewModel.getCommentReply(currentCommentId)
                }
                BottomSheetHandler()
                val childReportFlow = remember(viewModel.reportMessage) {
                    viewModel.reportMessage.map { message ->
                        val text = if (message.args.isNotEmpty()) {
                            com.yenaly.han1meviewer.util.application.getString(
                                message.resId,
                                *message.args.toTypedArray()
                            )
                        } else {
                            com.yenaly.han1meviewer.util.application.getString(message.resId)
                        }
                        CommentMessage(text)
                    }
                }
                ChildCommentScreen(
                    commentsFlow = viewModel.videoReplyFlow,
                    commentStateFlow = viewModel.videoReplyStateFlow,
                    reportMessageFlow = childReportFlow,
                    postReplyStateFlow = viewModel.postReplyFlow,
                    commentLikeStateFlow = viewModel.commentLikeFlow,
                    reportReasons = viewModel.reportReason,
                    isAlreadyLogin = isAlreadyLogin,
                    onRefresh = { viewModel.getCommentReply(currentCommentId) },
                    onReply = { _, text ->
                        viewModel.postReply(currentCommentId, text)
                    },
                    onReport = { comment, reason ->
                        viewModel.reportComment(
                            reason.reasonKey ?: reason.value,
                            viewModel.currentUserId,
                            "${Preferences.baseUrl}watch?v=${viewModel.code}",
                            comment.reportableType,
                            comment.reportableId,
                        )
                    },
                    onThumbUp = { comment ->
                        viewModel.likeChildComment(
                            true,
                            0,
                            comment,
                            likeCommentStatus = comment.post.likeCommentStatus,
                        )
                    },
                    onThumbDown = { comment ->
                        viewModel.likeChildComment(
                            false,
                            0,
                            comment,
                            unlikeCommentStatus = comment.post.unlikeCommentStatus,
                        )
                    },
                    onCommentLikeSuccess = viewModel::handleCommentLike,
                    onReplyStateChange = { isReplying ->
                        if (isReplying) {
                            scope.launch { childSheetState.expand() }
                        }
                    },
                )
            }
        }

        val sharedReportFlow = remember(reportMessages) { reportMessages.asSharedFlow() }
        CommentScreen(
            commentsFlow = viewModel.videoCommentFlow,
            commentStateFlow = viewModel.videoCommentStateFlow,
            reportMessageFlow = sharedReportFlow,
            currentSortType = viewModel.currentSortType,
            reportReasons = viewModel.reportReason,
            isPreviewCommentPrefetched = false,
            isAlreadyLogin = isAlreadyLogin,
            onRefresh = { viewModel.getComment(VIDEO_COMMENT_PREFIX, viewModel.code) },
            onReply = { comment, text ->
                if (!isAlreadyLogin) return@CommentScreen
                val replyTargetId = comment.replyTargetIdOrNull
                if (replyTargetId == null) {
                    scope.launch {
                        reportMessages.emit(CommentMessage(getMessageText(CommentViewModel.Message(R.string.there_is_a_small_issue))))
                    }
                    return@CommentScreen
                }
                viewModel.postReply(replyTargetId, text)
            },
            onReport = { comment, reason ->
                viewModel.reportComment(
                    reason.reasonKey ?: reason.value,
                    viewModel.currentUserId,
                    "${Preferences.baseUrl}watch?v=${viewModel.code}",
                    comment.reportableType,
                    comment.reportableId,
                )
            },
            onThumbUp = { comment ->
                if (!isAlreadyLogin) return@CommentScreen
                if (comment.isChildComment) {
                    viewModel.likeChildComment(
                        true,
                        0,
                        comment,
                        likeCommentStatus = comment.post.likeCommentStatus,
                    )
                } else {
                    viewModel.likeComment(
                        true,
                        0,
                        comment,
                        likeCommentStatus = comment.post.likeCommentStatus,
                    )
                }
            },
            onThumbDown = { comment ->
                if (!isAlreadyLogin) return@CommentScreen
                if (comment.isChildComment) {
                    viewModel.likeChildComment(
                        false,
                        0,
                        comment,
                        unlikeCommentStatus = comment.post.unlikeCommentStatus,
                    )
                } else {
                    viewModel.likeComment(
                        false,
                        0,
                        comment,
                        unlikeCommentStatus = comment.post.unlikeCommentStatus,
                    )
                }
            },
            onViewMoreReplies = { comment ->
                val replyTargetId = comment.replyTargetIdOrNull
                if (replyTargetId == null) {
                    scope.launch {
                        reportMessages.emit(CommentMessage(getMessageText(CommentViewModel.Message(R.string.there_is_a_small_issue))))
                    }
                    return@CommentScreen
                }
                childCommentId = replyTargetId
                viewModel.setChildCommentId(viewModel.code, replyTargetId)
            },
            onSortChange = { viewModel.setSortType(it) },
            onComposeComment = {
                viewModel.currentUserId?.let { id ->
                    viewModel.postComment(id, viewModel.code, VIDEO_COMMENT_PREFIX, it)
                } ?: scope.launch {
                    reportMessages.emit(CommentMessage(getMessageText(CommentViewModel.Message(R.string.there_is_a_small_issue))))
                }
            },
            canLoadMore = canLoadMoreComments,
            onLoadMore = { viewModel.loadMoreComments() },
            initialFirstVisibleItemIndex = commentUiState.firstVisibleItemIndex,
            initialFirstVisibleItemScrollOffset = commentUiState.firstVisibleItemScrollOffset,
            onCommentScrollChange = { index, offset ->
                viewModel.setCommentScrollState(viewModel.code, index, offset)
            },
        )
    }
}
