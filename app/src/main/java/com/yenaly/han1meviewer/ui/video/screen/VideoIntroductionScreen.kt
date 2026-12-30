package com.yenaly.han1meviewer.ui.video.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.entity.CheckInRecordEntity
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.content.ErrorContent
import com.yenaly.han1meviewer.ui.component.content.LoadingContent
import com.yenaly.han1meviewer.ui.component.content.rememberRandomLoadingHint
import com.yenaly.han1meviewer.ui.component.dialog.PermissionSettingsDialog
import com.yenaly.han1meviewer.ui.component.list.forwardPlaceholderScroll
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyColumn
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview
import com.yenaly.han1meviewer.ui.component.preview.fakeVideoIntroduction
import kotlinx.coroutines.flow.distinctUntilChanged

/** 简介区的弹层互斥，用一个 sealed 状态代替一组布尔 */
private sealed interface IntroDialog {
    data object PlaylistSheet : IntroDialog
    data object QuickCheckIn : IntroDialog
    data object MyList : IntroDialog
    data object DownloadQuality : IntroDialog
    data object PermissionSettings : IntroDialog
}

@Composable
fun VideoIntroductionScreen(
    video: HanimeVideo?,
    state: PageState<HanimeVideo>,
    fromDownload: Boolean,
    hideRelatedInIntro: Boolean,
    shareText: String,
    playlistInitialIndex: Int?,
    introFirstVisibleItemIndex: Int,
    introFirstVisibleItemScrollOffset: Int,
    downloadPrompt: DownloadPromptState?,
    onRetry: () -> Unit,
    onOpenVideo: (HanimeInfo) -> Unit,
    onOpenArtist: (HanimeVideo.Artist) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onToggleSubscribe: (HanimeVideo.Artist) -> Unit,
    onToggleFavorite: () -> Unit,
    onRateVideo: (Boolean) -> Unit,
    onManageMyList: (List<String>, List<Boolean>) -> Unit,
    onQuickCheckIn: (CheckInRecordEntity) -> Unit,
    onPrepareDownload: (String) -> Unit,
    onDismissDownloadPrompt: () -> Unit,
    /**
     *  autoGroupName 自动分组的目标分组名，null 表示不自动分组
     */
    onConfirmDownloadPrompt: (autoGroupName: String?) -> Unit,
    onRequestOpenOfficialDownloadPage: () -> Unit,
    onRequestOpenDownloadPermissionSettings: () -> Unit,
    onShare: () -> Unit,
    onCopyShareText: () -> Unit,
    onOpenWebPage: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onOpenOriginalComic: (() -> Unit)?,
    onCopyText: (String) -> Unit,
    onShowAllPlaylist: (() -> Unit)?,
    onPlaylistScrollChange: (Int) -> Unit,
    onIntroductionScrollChange: (Int, Int) -> Unit,
    onIntroductionLinkClick: (String) -> Unit,
    downloadGroups: List<DownloadGroupEntity> = emptyList(),
    /**
     * 同系列已使用的分组 id，作为自动分组的推荐项
     */
    recommendedGroupId: Int? = null,
    // 弹层里几个开关的当前值与写入回调：值来自设置，写入由页面交给 ViewModel。默认值同设置项的默认值
    downloadAutoGroup: Boolean = true,
    groupNameFromSeriesName: Boolean = false,
    groupNameTraditional: Boolean = false,
    autoPlayNext: Boolean = false,
    reverseSeriesOrder: Boolean = false,
    onDownloadAutoGroupChange: (Boolean) -> Unit = {},
    onGroupNameFromSeriesNameChange: (Boolean) -> Unit = {},
    onGroupNameTraditionalChange: (Boolean) -> Unit = {},
    onAutoPlayNextChange: (Boolean) -> Unit = {},
    onReverseSeriesOrderChange: (Boolean) -> Unit = {},
) {
    val maxScreenWidth = LocalWindowInfo.current.containerSize.width.dp
    val currentVideo = video ?: (state as? PageState.Success)?.info

    Box(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = maxScreenWidth)
            .forwardPlaceholderScroll(currentVideo == null && LocalVideoHeaderScrollConnection.current != null),
    ) {
        val loadingHint = rememberRandomLoadingHint()
        when {
            currentVideo != null -> VideoIntroductionContent(
                video = currentVideo,
                fromDownload = fromDownload,
                hideRelatedInIntro = hideRelatedInIntro,
                shareText = shareText,
                playlistInitialIndex = playlistInitialIndex,
                introFirstVisibleItemIndex = introFirstVisibleItemIndex,
                introFirstVisibleItemScrollOffset = introFirstVisibleItemScrollOffset,
                downloadPrompt = downloadPrompt,
                onOpenVideo = onOpenVideo,
                onOpenArtist = onOpenArtist,
                onNavigateToSearch = onNavigateToSearch,
                onToggleSubscribe = onToggleSubscribe,
                onToggleFavorite = onToggleFavorite,
                onRateVideo = onRateVideo,
                onManageMyList = onManageMyList,
                onQuickCheckIn = onQuickCheckIn,
                onPrepareDownload = onPrepareDownload,
                onDismissDownloadPrompt = onDismissDownloadPrompt,
                onConfirmDownloadPrompt = onConfirmDownloadPrompt,
                onRequestOpenOfficialDownloadPage = onRequestOpenOfficialDownloadPage,
                onRequestOpenDownloadPermissionSettings = onRequestOpenDownloadPermissionSettings,
                onShare = onShare,
                onCopyShareText = onCopyShareText,
                onOpenWebPage = onOpenWebPage,
                onOpenExternalPlayer = onOpenExternalPlayer,
                onOpenOriginalComic = onOpenOriginalComic,
                onCopyText = onCopyText,
                onShowAllPlaylist = onShowAllPlaylist,
                onPlaylistScrollChange = onPlaylistScrollChange,
                onIntroductionScrollChange = onIntroductionScrollChange,
                onIntroductionLinkClick = onIntroductionLinkClick,
                downloadGroups = downloadGroups,
                recommendedGroupId = recommendedGroupId,
                downloadAutoGroup = downloadAutoGroup,
                groupNameFromSeriesName = groupNameFromSeriesName,
                groupNameTraditional = groupNameTraditional,
                autoPlayNext = autoPlayNext,
                reverseSeriesOrder = reverseSeriesOrder,
                onDownloadAutoGroupChange = onDownloadAutoGroupChange,
                onGroupNameFromSeriesNameChange = onGroupNameFromSeriesNameChange,
                onGroupNameTraditionalChange = onGroupNameTraditionalChange,
                onAutoPlayNextChange = onAutoPlayNextChange,
                onReverseSeriesOrderChange = onReverseSeriesOrderChange,
            )

            state is PageState.Error -> ErrorContent(
                title = stringResource(R.string.load_failed_retry),
                message = state.throwable.message,
                onRetry = onRetry,
                modifier = Modifier.align(Alignment.Center),
            )

            state is PageState.Empty -> EmptyContent(
                hint = stringResource(R.string.video_might_not_exist),
            )

            else -> LoadingContent(
                modifier = Modifier.align(Alignment.Center),
                message = loadingHint,
            )
        }
    }
}

@Composable
private fun VideoIntroductionContent(
    video: HanimeVideo,
    fromDownload: Boolean,
    hideRelatedInIntro: Boolean,
    shareText: String,
    playlistInitialIndex: Int?,
    introFirstVisibleItemIndex: Int,
    introFirstVisibleItemScrollOffset: Int,
    downloadPrompt: DownloadPromptState?,
    onOpenVideo: (HanimeInfo) -> Unit,
    onOpenArtist: (HanimeVideo.Artist) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onToggleSubscribe: (HanimeVideo.Artist) -> Unit,
    onToggleFavorite: () -> Unit,
    onRateVideo: (Boolean) -> Unit,
    onManageMyList: (List<String>, List<Boolean>) -> Unit,
    onQuickCheckIn: (CheckInRecordEntity) -> Unit,
    onPrepareDownload: (String) -> Unit,
    onDismissDownloadPrompt: () -> Unit,
    onConfirmDownloadPrompt: (autoGroupName: String?) -> Unit,
    onRequestOpenOfficialDownloadPage: () -> Unit,
    onRequestOpenDownloadPermissionSettings: () -> Unit,
    onShare: () -> Unit,
    onCopyShareText: () -> Unit,
    onOpenWebPage: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onOpenOriginalComic: (() -> Unit)?,
    onCopyText: (String) -> Unit,
    onShowAllPlaylist: (() -> Unit)?,
    onPlaylistScrollChange: (Int) -> Unit,
    onIntroductionScrollChange: (Int, Int) -> Unit,
    onIntroductionLinkClick: (String) -> Unit,
    downloadGroups: List<DownloadGroupEntity>,
    recommendedGroupId: Int?,
    downloadAutoGroup: Boolean,
    groupNameFromSeriesName: Boolean,
    groupNameTraditional: Boolean,
    autoPlayNext: Boolean,
    reverseSeriesOrder: Boolean,
    onDownloadAutoGroupChange: (Boolean) -> Unit,
    onGroupNameFromSeriesNameChange: (Boolean) -> Unit,
    onGroupNameTraditionalChange: (Boolean) -> Unit,
    onAutoPlayNextChange: (Boolean) -> Unit,
    onReverseSeriesOrderChange: (Boolean) -> Unit,
) {
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = introFirstVisibleItemIndex,
        initialFirstVisibleItemScrollOffset = introFirstVisibleItemScrollOffset,
    )
    // 简介区的弹层互斥，用一个 sealed 状态代替一组布尔
    var dialog by remember { mutableStateOf<IntroDialog?>(null) }

    if (dialog == IntroDialog.DownloadQuality) {
        DownloadQualityDialog(
            videoUrls = video.videoUrls,
            onDismiss = { dialog = null },
            onOpenOfficial = {
                dialog = null
                onRequestOpenOfficialDownloadPage()
            },
            onSelectQuality = { quality ->
                dialog = null
                onPrepareDownload(quality)
            },
        )
    }

    if (downloadPrompt != null) {
        DownloadConfirmDialog(
            video = video,
            prompt = downloadPrompt,
            groups = downloadGroups,
            recommendedGroupId = recommendedGroupId,
            initialAutoGroup = downloadAutoGroup,
            initialNameFromSeriesName = groupNameFromSeriesName,
            initialNameTraditional = groupNameTraditional,
            writeAutoGroup = onDownloadAutoGroupChange,
            writeNameFromSeriesName = onGroupNameFromSeriesNameChange,
            writeNameTraditional = onGroupNameTraditionalChange,
            onDismiss = onDismissDownloadPrompt,
            onConfirm = onConfirmDownloadPrompt,
            onOpenOfficial = {
                onDismissDownloadPrompt()
                onRequestOpenOfficialDownloadPage()
            },
        )
    }

    PermissionSettingsDialog(
        visible = dialog == IntroDialog.PermissionSettings,
        onDismiss = { dialog = null },
        onConfirm = {
            dialog = null
            onRequestOpenDownloadPermissionSettings()
        },
    )

    val playlist = remember(video.playlist, reverseSeriesOrder) {
        video.playlist?.inPlaybackOrder(reverseSeriesOrder)
    }
    if (dialog == IntroDialog.PlaylistSheet && playlist != null) {
        PlaylistBottomSheet(
            playlist = playlist,
            autoPlayNext = autoPlayNext,
            onAutoPlayNextChange = onAutoPlayNextChange,
            reverseSeriesOrder = reverseSeriesOrder,
            onReverseSeriesOrderChange = onReverseSeriesOrderChange,
            onDismiss = { dialog = null },
            onOpenVideo = {
                dialog = null
                onOpenVideo(it)
            },
        )
    }

    if (dialog == IntroDialog.QuickCheckIn) {
        QuickCheckInDialog(
            video = video,
            onDismiss = { dialog = null },
            onConfirm = {
                onQuickCheckIn(it)
                dialog = null
            },
        )
    }

    if (dialog == IntroDialog.MyList && video.myList != null) {
        MyListDialog(
            myList = video.myList,
            onDismiss = { dialog = null },
            onConfirm = { selectedStates ->
                onManageMyList(video.myList.titleArray.toList(), selectedStates)
                dialog = null
            },
        )
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.distinctUntilChanged().collect { [index, offset] ->
            onIntroductionScrollChange(index, offset)
        }
    }

    LazyColumn(
        state = listState,
        enableItemAnimation = false,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 6.dp,
            top = 12.dp,
            end = 6.dp,
            bottom = 24.dp + bottomInset
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        video.artist?.let { artist ->
            item(key = "artist") {
                ArtistSection(
                    artist = artist,
                    onOpenArtist = { onOpenArtist(artist) },
                    onToggleSubscribe = { onToggleSubscribe(artist) },
                )
            }
        }

        item(key = "title") {
            TitleSection(video = video, onCopyText = onCopyText)
        }

        item(key = "meta") {
            MetaSection(
                video = video,
                fromDownload = fromDownload,
                onRateVideo = onRateVideo,
            )
        }

        item(key = "intro") {
            ExpandableIntroductionSection(
                introduction = video.introduction.orEmpty(),
                onIntroductionLinkClick = onIntroductionLinkClick,
            )
        }

        if (!fromDownload) {
            item(key = "actions") {
                ActionSection(
                    isFav = video.isFav,
                    hasOriginalComic = !video.originalComic.isNullOrBlank(),
                    onQuickCheckIn = { dialog = IntroDialog.QuickCheckIn },
                    onOpenOriginalComic = onOpenOriginalComic,
                    onToggleFavorite = onToggleFavorite,
                    onManageMyList = { dialog = IntroDialog.MyList },
                    onDownload = { dialog = IntroDialog.DownloadQuality },
                    onShare = onShare,
                    onCopyShareText = onCopyShareText,
                    onOpenWebPage = onOpenWebPage,
                    onOpenExternalPlayer = onOpenExternalPlayer,
                )
            }
        }

        if (video.tags.isNotEmpty()) {
            item(key = "tags") {
                TagsSection(
                    tags = video.tags,
                    onTagClick = onNavigateToSearch,
                )
            }
        }

        if (!fromDownload && playlist != null && playlist.video.isNotEmpty()) {
            item(key = "playlist") {
                PlaylistSection(
                    playlist = playlist,
                    initialIndex = playlistInitialIndex,
                    onOpenVideo = onOpenVideo,
                    onShowAllPlaylist = if (onShowAllPlaylist != null) {
                        { dialog = IntroDialog.PlaylistSheet }
                    } else {
                        null
                    },
                    onPlaylistScrollChange = onPlaylistScrollChange,
                )
            }
        }

        if (!fromDownload && !hideRelatedInIntro && video.relatedHanimes.isNotEmpty()) {
            item(key = "related") {
                RelatedVideosSection(
                    videos = video.relatedHanimes,
                    onOpenVideo = onOpenVideo,
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900, device = "id:pixel_tablet")
@Composable
private fun VideoIntroductionScreenPreview() {
    ComponentPreview {
        VideoIntroductionScreen(
            video = fakeVideoIntroduction,
            state = PageState.Success(fakeVideoIntroduction),
            fromDownload = false,
            hideRelatedInIntro = false,
            shareText = "share text",
            playlistInitialIndex = 1,
            downloadPrompt = null,
            onRetry = {},
            onOpenVideo = {},
            onOpenArtist = {},
            onNavigateToSearch = {},
            onToggleSubscribe = {},
            onToggleFavorite = {},
            onRateVideo = {},
            onManageMyList = { _, _ -> },
            onQuickCheckIn = {},
            onPrepareDownload = {},
            onDismissDownloadPrompt = {},
            onConfirmDownloadPrompt = {},
            onRequestOpenOfficialDownloadPage = {},
            onRequestOpenDownloadPermissionSettings = {},
            onShare = {},
            onCopyShareText = {},
            onOpenWebPage = {},
            onOpenExternalPlayer = {},
            onOpenOriginalComic = {},
            onCopyText = {},
            onShowAllPlaylist = {},
            onPlaylistScrollChange = {},
            introFirstVisibleItemIndex = 0,
            introFirstVisibleItemScrollOffset = 0,
            onIntroductionScrollChange = { _, _ -> },
            onIntroductionLinkClick = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun VideoIntroductionScreenLoadingPreview() {
    ComponentPreview {
        VideoIntroductionScreen(
            video = null,
            state = PageState.Loading,
            fromDownload = false,
            hideRelatedInIntro = false,
            shareText = "",
            playlistInitialIndex = 0,
            downloadPrompt = null,
            onRetry = {},
            onOpenVideo = {},
            onOpenArtist = {},
            onNavigateToSearch = {},
            onToggleSubscribe = {},
            onToggleFavorite = {},
            onRateVideo = {},
            onManageMyList = { _, _ -> },
            onQuickCheckIn = {},
            onPrepareDownload = {},
            onDismissDownloadPrompt = {},
            onConfirmDownloadPrompt = {},
            onRequestOpenOfficialDownloadPage = {},
            onRequestOpenDownloadPermissionSettings = {},
            onShare = {},
            onCopyShareText = {},
            onOpenWebPage = {},
            onOpenExternalPlayer = {},
            onOpenOriginalComic = null,
            onCopyText = {},
            onShowAllPlaylist = null,
            onPlaylistScrollChange = {},
            introFirstVisibleItemIndex = 0,
            introFirstVisibleItemScrollOffset = 0,
            onIntroductionScrollChange = { _, _ -> },
            onIntroductionLinkClick = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun VideoIntroductionScreenErrorPreview() {
    ComponentPreview {
        VideoIntroductionScreen(
            video = null,
            state = PageState.Error(Throwable("network error")),
            fromDownload = false,
            hideRelatedInIntro = false,
            shareText = "",
            playlistInitialIndex = 0,
            downloadPrompt = null,
            onRetry = {},
            onOpenVideo = {},
            onOpenArtist = {},
            onNavigateToSearch = {},
            onToggleSubscribe = {},
            onToggleFavorite = {},
            onRateVideo = {},
            onManageMyList = { _, _ -> },
            onQuickCheckIn = {},
            onPrepareDownload = {},
            onDismissDownloadPrompt = {},
            onConfirmDownloadPrompt = {},
            onRequestOpenOfficialDownloadPage = {},
            onRequestOpenDownloadPermissionSettings = {},
            onShare = {},
            onCopyShareText = {},
            onOpenWebPage = {},
            onOpenExternalPlayer = {},
            onOpenOriginalComic = null,
            onCopyText = {},
            onShowAllPlaylist = null,
            onPlaylistScrollChange = {},
            introFirstVisibleItemIndex = 0,
            introFirstVisibleItemScrollOffset = 0,
            onIntroductionScrollChange = { _, _ -> },
            onIntroductionLinkClick = {},
        )
    }
}
