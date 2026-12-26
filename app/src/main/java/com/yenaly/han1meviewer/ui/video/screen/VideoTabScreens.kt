package com.yenaly.han1meviewer.ui.video.screen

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.constant.VIDEO_COMMENT_PREFIX
import com.yenaly.han1meviewer.logic.entity.CheckInRecordEntity
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.prefs.Preferences.isAlreadyLogin
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.comment.screen.ChildCommentScreen
import com.yenaly.han1meviewer.ui.comment.screen.CommentScreen
import com.yenaly.han1meviewer.ui.comment.viewmodel.CommentViewModel
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.content.LoadingContent
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.layout.BottomSheetHandler
import com.yenaly.han1meviewer.ui.component.list.forwardPlaceholderScroll
import com.yenaly.han1meviewer.ui.theme.HanimeTheme
import com.yenaly.han1meviewer.ui.video.viewmodel.VideoViewModel
import com.yenaly.han1meviewer.util.getHanimeShareText
import kotlinx.coroutines.launch

@Composable
fun RenderVideoIntroductionContent(
    videoCode: String,
    viewModel: VideoViewModel,
    fromDownload: Boolean,
    hideRelatedInIntro: Boolean,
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
    onOpenExternalPlayer: () -> Unit,
    onOpenOriginalComic: (String) -> Unit,
    onOpenShare: (String, String) -> Unit,
    onCopyText: (String) -> Unit,
    onIntroductionLinkClick: (String) -> Unit,
    stringLongPressShare: String,
) {
    val videoState = viewModel.hanimeVideoStateFlow.collectAsStateWithLifecycle().value
    val video = viewModel.hanimeVideoFlow.collectAsStateWithLifecycle().value
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val videoShareText = video?.title?.let { title ->
        getHanimeShareText(title, videoCode)
    }.orEmpty()
    val introScrollState = viewModel.getIntroScrollState(videoCode)
    val reverseSeriesOrder = settings.player.reverseSeriesOrder

    HanimeTheme {
        VideoIntroductionScreen(
            video = video,
            state = videoState,
            fromDownload = fromDownload,
            hideRelatedInIntro = hideRelatedInIntro,
            shareText = videoShareText,
            playlistInitialIndex = viewModel.getPlaylistFirstVisibleIndex(
                videoCode,
                reverseSeriesOrder
            ),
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
            onOpenExternalPlayer = onOpenExternalPlayer,
            onOpenOriginalComic = video?.originalComic
                ?.takeIf { it.isNotBlank() }
                ?.let { comicLink -> { onOpenOriginalComic(comicLink) } },
            onCopyText = onCopyText,
            onShowAllPlaylist = if (!fromDownload && video?.playlist != null) {
                {}
            } else {
                null
            },
            onPlaylistScrollChange = { index ->
                viewModel.setPlaylistFirstVisibleIndex(videoCode, reverseSeriesOrder, index)
            },
            onIntroductionScrollChange = { index, offset ->
                viewModel.setIntroScrollState(videoCode, index, offset)
            },
            onIntroductionLinkClick = onIntroductionLinkClick,
            downloadGroups = viewModel.downloadGroups.collectAsStateWithLifecycle().value,
            recommendedGroupId = viewModel.recommendedGroupId.collectAsStateWithLifecycle().value,
            downloadAutoGroup = settings.download.autoGroup,
            groupNameFromSeriesName = settings.download.groupNameFromSeriesName,
            // 繁简转换是三态设置，空值表示跟随视频标题语言
            groupNameTraditional = settings.download.groupNameTraditional
                ?: (settings.player.videoLanguage == "zht"),
            autoPlayNext = settings.player.autoPlayNext,
            reverseSeriesOrder = reverseSeriesOrder,
            onDownloadAutoGroupChange = viewModel::setDownloadAutoGroup,
            onGroupNameFromSeriesNameChange = viewModel::setGroupNameFromSeriesName,
            onGroupNameTraditionalChange = viewModel::setGroupNameTraditional,
            onAutoPlayNextChange = viewModel::setAutoPlayNext,
            onReverseSeriesOrderChange = viewModel::setReverseSeriesOrder,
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
        if (relatedVideos.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .forwardPlaceholderScroll(LocalVideoHeaderScrollConnection.current != null),
                contentAlignment = Alignment.Center,
            ) {
                if (video == null && videoState is PageState.Loading) {
                    LoadingContent()
                } else {
                    EmptyContent(hint = stringResource(R.string.here_is_empty))
                }
            }
        } else {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RenderVideoCommentContent(
    videoCode: String,
    viewModel: CommentViewModel,
) {
    val smallIssueText = stringResource(R.string.there_is_a_small_issue)
    val commentUiState = remember(videoCode) {
        viewModel.getCommentUiState(videoCode)
    }
    val focusReady by viewModel.focusReady.collectAsStateWithLifecycle()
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

    LaunchedEffect(focusReady) {
        val target = focusReady ?: return@LaunchedEffect
        if (target.replyId != null) {
            // 先丢掉上一个父评论的旧回复，再打开面板；面板进场后自行请求当前回复。
            viewModel.prepareCommentReply(target.commentId)
            childCommentId = target.commentId
            viewModel.setChildCommentId(videoCode, target.commentId)
        }
    }

    HanimeTheme {
        // 评论数据请求与角标收集已上提到 VideoRouteContent：
        // 评论页不随播放页进场预组合，请求在 tabs 层进场即发出。

        childCommentId?.let { currentCommentId ->
            ModalBottomSheet(
                onDismissRequest = {
                    childCommentId = null
                    viewModel.setChildCommentId(videoCode, null)
                    viewModel.clearVideoReplyList()
                },
                sheetState = childSheetState,
                dragHandle = null,
            ) {
                LaunchedEffect(currentCommentId) {
                    viewModel.getCommentReply(currentCommentId)
                }
                BottomSheetHandler()
                ChildCommentScreen(
                    commentStateFlow = viewModel.videoReplyStateFlow,
                    reportReasons = viewModel.reportReason,
                    isAlreadyLogin = isAlreadyLogin,
                    onRetry = { viewModel.getCommentReply(currentCommentId) },
                    onReply = { _, text ->
                        viewModel.postReply(currentCommentId, text)
                    },
                    onReport = { comment, reason ->
                        viewModel.reportComment(
                            reason.reasonKey ?: reason.value,
                            viewModel.currentUserId,
                            "${Preferences.baseUrl}watch?v=${videoCode}",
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
                    onReplyStateChange = { isReplying ->
                        if (isReplying) {
                            scope.launch { childSheetState.expand() }
                        }
                    },
                    focusedReplyId = focusReady
                        ?.takeIf { it.commentId == currentCommentId }
                        ?.replyId,
                    onFocusConsumed = viewModel::consumeFocus,
                    onFocusTargetMissing = viewModel::onFocusTargetMissing,
                )
            }
        }

        CommentScreen(
            headerScrollConnection = LocalVideoHeaderScrollConnection.current,
            commentStateFlow = viewModel.videoCommentStateFlow,
            currentSortType = viewModel.currentSortType,
            reportReasons = viewModel.reportReason,
            isPreviewCommentPrefetched = false,
            isAlreadyLogin = isAlreadyLogin,
            onRefresh = { viewModel.getComment(VIDEO_COMMENT_PREFIX, videoCode) },
            onReply = { comment, text ->
                if (!isAlreadyLogin) return@CommentScreen
                val replyTargetId = comment.replyTargetIdOrNull
                if (replyTargetId == null) {
                    GlobalToasts.show(smallIssueText)
                    return@CommentScreen
                }
                viewModel.postReply(replyTargetId, text)
            },
            onReport = { comment, reason ->
                viewModel.reportComment(
                    reason.reasonKey ?: reason.value,
                    viewModel.currentUserId,
                    "${Preferences.baseUrl}watch?v=${videoCode}",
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
                    GlobalToasts.show(smallIssueText)
                    return@CommentScreen
                }
                childCommentId = replyTargetId
                viewModel.setChildCommentId(videoCode, replyTargetId)
            },
            onSortChange = { viewModel.setSortType(it) },
            onComposeComment = {
                viewModel.currentUserId?.let { id ->
                    viewModel.postComment(id, videoCode, VIDEO_COMMENT_PREFIX, it)
                } ?: GlobalToasts.show(smallIssueText)
            },
            onLoadMore = { viewModel.loadMoreComments() },
            initialFirstVisibleItemIndex = commentUiState.firstVisibleItemIndex,
            initialFirstVisibleItemScrollOffset = commentUiState.firstVisibleItemScrollOffset,
            onCommentScrollChange = { index, offset ->
                viewModel.setCommentScrollState(videoCode, index, offset)
            },
            // 回复目标也先滚动并高亮父评论，让回复面板后面的主列表停在正确位置；
            // 外部 focus 留到子回复真正定位后再消费。
            focusedCommentId = focusReady?.commentId,
            consumeFocusAfterScroll = focusReady?.replyId == null,
            onFocusConsumed = viewModel::consumeFocus,
            onFocusTargetMissing = viewModel::onFocusTargetMissing,
        )
    }
}
