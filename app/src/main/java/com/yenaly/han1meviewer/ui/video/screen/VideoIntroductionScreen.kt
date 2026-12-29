package com.yenaly.han1meviewer.ui.video.screen

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.entity.CheckInRecordEntity
import com.yenaly.han1meviewer.logic.entity.CheckInType
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.filter.applyKeywordDisplayFilter
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.HanimeResolution
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.logic.model.ResolutionLinkMap
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.content.ErrorContent
import com.yenaly.han1meviewer.ui.component.content.LoadingContent
import com.yenaly.han1meviewer.ui.component.content.rememberRandomLoadingHint
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.dialog.PermissionSettingsDialog
import com.yenaly.han1meviewer.ui.component.dialog.TextInputDialog
import com.yenaly.han1meviewer.ui.component.dialog.TextInputField
import com.yenaly.han1meviewer.ui.component.dialog.TripleButtonDialog
import com.yenaly.han1meviewer.ui.component.filter.rememberContentFilter
import com.yenaly.han1meviewer.ui.component.layout.BottomSheetHandler
import com.yenaly.han1meviewer.ui.component.list.forwardPlaceholderScroll
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyColumn
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyRow
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview
import com.yenaly.han1meviewer.ui.component.preview.fakeVideoIntroduction
import com.yenaly.han1meviewer.ui.component.settings.PawSwitch
import com.yenaly.han1meviewer.ui.component.text.ExpandableRichText
import com.yenaly.han1meviewer.ui.component.video.TagChipGroup
import com.yenaly.han1meviewer.ui.component.video.VideoCardItem
import com.yenaly.han1meviewer.ui.component.video.rememberCardResponsiveWidth
import com.yenaly.han1meviewer.ui.library.screen.BatchQualityDialog
import com.yenaly.han1meviewer.ui.theme.SpacingNormal
import com.yenaly.han1meviewer.ui.theme.VideoNormalCardMinWidth
import com.yenaly.han1meviewer.ui.theme.VideoSimplifiedCardMinWidth
import com.yenaly.han1meviewer.util.net.requestPostNotificationPermission
import com.yenaly.han1meviewer.util.text.DisplayTextLocalizer
import com.yenaly.han1meviewer.util.text.toSimplified
import com.yenaly.han1meviewer.util.text.toTraditional
import com.yenaly.han1meviewer.worker.BatchDownloadHelper
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.format
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val previewSafeDateFormat = LocalDate.Formats.ISO

/**
 * 分组名下拉搜索最多展示的结果数量与其高度上限。
 */
private const val MAX_GROUP_SUGGESTIONS = 8
private val GroupSuggestionMenuMaxHeight = 180.dp

/**
 * 分组名输入框最多显示的行数，超出后输入框内可滚动。
 */
private const val GROUP_NAME_MAX_LINES = 3

/**
 * 下载确认对话框内容区的最大高度占屏幕高度的比例。
 */
private const val DIALOG_CONTENT_HEIGHT_RATIO = 0.6f

data class DownloadPromptState(
    val newQuality: String,
    val oldQuality: String? = null,
)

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
     * @param autoGroupName 自动分组的目标分组名，null 表示不自动分组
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

@Composable
private fun DownloadQualityDialog(
    videoUrls: ResolutionLinkMap,
    onDismiss: () -> Unit,
    onOpenOfficial: () -> Unit,
    onSelectQuality: (String) -> Unit,
) {
    val qualities = videoUrls.keys.toList()
    ConfirmDialog(
        visible = true,
        title = stringResource(R.string.download),
        message = null,
        confirmText = null,
        dismissText = stringResource(R.string.cancel),
        onConfirm = { },
        onDismiss = { onDismiss() },
        cancelable = true,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                qualities.forEach { quality ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = false,
                                onClick = {
                                    if (quality == HanimeResolution.RES_UNKNOWN) {
                                        onOpenOfficial()
                                    } else {
                                        onSelectQuality(quality)
                                    }
                                },
                            )
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(quality)
                        if (quality == HanimeResolution.RES_UNKNOWN) {
                            Text(
                                text = stringResource(R.string.go_to_official),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        },
    )
}

/**
 * 按「快速繁简转换」的选择把文本转为繁体或简体。
 */
private fun String.toChineseScript(traditional: Boolean): String {
    return if (traditional) toTraditional() else toSimplified()
}

/**
 * 自动分组的默认分组名。
 *
 * 影片标题与详情页主标题（[TitleSection]）一致，没有中文标题时退回原名；
 * 系列名称没有时同样退回影片标题。最后按 [traditional] 快速转换繁简。
 *
 * @param nameFromSeriesName 组名是否来自系列名称
 */
private fun HanimeVideo.suggestedGroupName(
    nameFromSeriesName: Boolean,
    traditional: Boolean,
): String {
    val videoTitle = chineseTitle?.takeIf { it.isNotBlank() } ?: title
    val seriesName = playlist?.playlistName?.takeIf { it.isNotBlank() }
    val baseName = if (nameFromSeriesName) seriesName ?: videoTitle else videoTitle
    return baseName.toChineseScript(traditional)
}

/**
 * 分组名的模糊匹配：忽略大小写，并把繁简、日文汉字归一化后再比对；
 * 输入为空时列出全部分组，方便直接挑选。
 */
private fun DownloadGroupEntity.matchesGroupQuery(query: String): Boolean {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return true
    if (name.contains(trimmed, ignoreCase = true)) return true
    return name.toSimplified().contains(trimmed.toSimplified(), ignoreCase = true)
}

@Composable
private fun DownloadConfirmDialog(
    video: HanimeVideo,
    prompt: DownloadPromptState,
    groups: List<DownloadGroupEntity>,
    recommendedGroupId: Int?,
    // 三个开关的当前值与写入回调；写入由页面交给 ViewModel
    initialAutoGroup: Boolean,
    initialNameFromSeriesName: Boolean,
    initialNameTraditional: Boolean,
    writeAutoGroup: (Boolean) -> Unit,
    writeNameFromSeriesName: (Boolean) -> Unit,
    writeNameTraditional: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (autoGroupName: String?) -> Unit,
    onOpenOfficial: () -> Unit,
) {
    var autoGroup by remember { mutableStateOf(initialAutoGroup) }
    var nameFromSeriesName by remember { mutableStateOf(initialNameFromSeriesName) }
    var nameTraditional by remember { mutableStateOf(initialNameTraditional) }
    var groupName by remember {
        mutableStateOf(video.suggestedGroupName(nameFromSeriesName, nameTraditional))
    }
    var groupNameExpanded by remember { mutableStateOf(false) }
    // 用户手动改过名称后，切换下方的组名来源/繁简转换或推荐分组都不再覆盖它
    var groupNameEdited by remember { mutableStateOf(false) }

    val recommendedGroup = remember(groups, recommendedGroupId) {
        groups.firstOrNull { it.id == recommendedGroupId }
    }
    // 同系列已有分组时推荐该分组，优先于按组名来源生成的名字
    LaunchedEffect(recommendedGroup) {
        if (recommendedGroup != null && !groupNameEdited) {
            groupName = recommendedGroup.name
        }
    }

    fun regenerateGroupName() {
        if (!groupNameEdited) {
            groupName = video.suggestedGroupName(nameFromSeriesName, nameTraditional)
        }
    }

    fun onNameSourceChange(fromSeriesName: Boolean) {
        nameFromSeriesName = fromSeriesName
        writeNameFromSeriesName(fromSeriesName)
        regenerateGroupName()
    }

    fun onScriptConversionChange(toTraditional: Boolean) {
        nameTraditional = toTraditional
        writeNameTraditional(toTraditional)
        regenerateGroupName()
    }

    val selectableGroups = remember(groups) {
        groups.filter { it.id != DownloadGroupEntity.DEFAULT_GROUP_ID }
    }
    val groupSuggestions = remember(groupName, selectableGroups) {
        selectableGroups.filter { it.matchesGroupQuery(groupName) }
            .take(MAX_GROUP_SUGGESTIONS)
    }

    val trimmedGroupName = groupName.trim()
    val existingGroup = groups.firstOrNull { it.name == trimmedGroupName }
    val suggestionsExpanded = groupNameExpanded && groupSuggestions.isNotEmpty()

    TripleButtonDialog(
        visible = true,
        title = stringResource(
            if (prompt.oldQuality != null) R.string.sure_to_redownload else R.string.sure_to_download
        ),
        positiveText = stringResource(R.string.sure),
        negativeText = stringResource(R.string.no),
        neutralText = stringResource(R.string.go_to_official),
        onPositive = {
            val target = trimmedGroupName.takeIf { autoGroup && it.isNotEmpty() }
            onConfirm(target)
        },
        onNegative = onDismiss,
        onNeutral = onOpenOfficial,
        onDismiss = onDismiss,
        positiveEnabled = !autoGroup || trimmedGroupName.isNotEmpty(),
        content = {
            BoxWithConstraints {
                Column(
                    modifier = Modifier
                        .heightIn(max = maxHeight * DIALOG_CONTENT_HEIGHT_RATIO)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.download_video_detail_below))
                    prompt.oldQuality?.let {
                        Text(stringResource(R.string.check_video_exists_in_download, it))
                    }
                    Text(stringResource(R.string.name_with_colon) + video.title)
                    Text(
                        stringResource(R.string.quality_with_colon) + if (
                            prompt.oldQuality != null && prompt.oldQuality != prompt.newQuality
                        ) {
                            "${prompt.oldQuality} → ${prompt.newQuality}"
                        } else {
                            prompt.newQuality
                        }
                    )
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(stringResource(R.string.download_auto_group))
                            when {
                                !autoGroup -> Text(
                                    text = stringResource(R.string.download_auto_group_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                existingGroup != null -> DownloadGroupTargetHint(
                                    icon = Icons.Outlined.FolderOpen,
                                    text = stringResource(
                                        R.string.download_auto_group_reuse,
                                        existingGroup.name,
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                )

                                else -> DownloadGroupTargetHint(
                                    icon = Icons.Outlined.CreateNewFolder,
                                    text = stringResource(
                                        R.string.download_auto_group_create,
                                        trimmedGroupName,
                                    ),
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }
                        PawSwitch(
                            checked = autoGroup,
                            onCheckedChange = { checked ->
                                autoGroup = checked
                                writeAutoGroup(checked)
                            },
                        )
                    }
                    if (autoGroup) {
                        ExposedDropdownMenuBox(
                            expanded = suggestionsExpanded,
                            onExpandedChange = { groupNameExpanded = it },
                        ) {
                            OutlinedTextField(
                                value = groupName,
                                onValueChange = { value ->
                                    groupName = value.replace("\n", "")
                                    groupNameEdited = true
                                    groupNameExpanded = true
                                },
                                label = { Text(stringResource(R.string.group_name)) },
                                maxLines = GROUP_NAME_MAX_LINES,
                                trailingIcon = {
                                    if (groupName.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                // 清空即回到「按上方选项自动命名」的状态
                                                groupName = ""
                                                groupNameEdited = false
                                            },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Clear,
                                                contentDescription = stringResource(R.string.close),
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                            )
                            ExposedDropdownMenu(
                                expanded = suggestionsExpanded,
                                onDismissRequest = { groupNameExpanded = false },
                                modifier = Modifier.heightIn(max = GroupSuggestionMenuMaxHeight),
                            ) {
                                groupSuggestions.forEach { group ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = group.name,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        onClick = {
                                            groupName = group.name
                                            groupNameEdited = true
                                            groupNameExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                        DownloadGroupOptionRow(
                            label = stringResource(R.string.download_group_title_from),
                            options = listOf(
                                stringResource(R.string.download_group_title_from_video_title) to false,
                                stringResource(R.string.download_group_title_from_series_name) to true,
                            ),
                            selected = nameFromSeriesName,
                            onSelect = ::onNameSourceChange,
                        )
                        DownloadGroupOptionRow(
                            label = stringResource(R.string.download_group_name_quick_tc_sc_conversion),
                            options = listOf(
                                stringResource(R.string.download_group_script_simplified) to false,
                                stringResource(R.string.download_group_script_traditional) to true,
                            ),
                            selected = nameTraditional,
                            onSelect = ::onScriptConversionChange,
                        )
                    }
                    Text(
                        text = stringResource(R.string.after_download_tips),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

/**
 * 分组名最终去向的提示行，复用已有分组与新建分组用图标和颜色区分。
 */
@Composable
private fun DownloadGroupTargetHint(
    icon: ImageVector,
    text: String,
    color: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = color,
        )
    }
}

/**
 * 分组名的选择行，如「组名来自：影片标题 / 系列名称」。
 */
@Composable
private fun <T> DownloadGroupOptionRow(
    label: String,
    options: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { [text, value] ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(text) },
                )
            }
        }
    }
}

@Composable
private fun QuickCheckInDialog(
    video: HanimeVideo,
    onDismiss: () -> Unit,
    onConfirm: (CheckInRecordEntity) -> Unit,
) {
    TextInputDialog(
        visible = true,
        title = video.title,
        fields = listOf(
            TextInputField(
                placeholder = stringResource(R.string.dialog_feeling_hint),
                minLines = 3,
                maxChars = 200,
            ),
        ),
        confirmText = stringResource(R.string.dialog_confirm),
        dismissText = stringResource(R.string.dialog_cancel),
        onDismiss = onDismiss,
        onConfirm = { values ->
            val time = LocalTime.now()
                .format(DateTimeFormatter.ofPattern("HH:mm"))
            val sep = "\u001E"
            val record = CheckInRecordEntity(
                date = java.time.LocalDate.now().toString(),
                time = time,
                type = CheckInType.MASTURBATION.storeName,
                sideDishes = "${video.title}$sep${video.playlist?.video?.firstOrNull { it.isPlaying }?.videoCode ?: ""}".removeSuffix(
                    sep
                ),
                feeling = values.firstOrNull().orEmpty(),
            )
            onConfirm(record)
        },
    )
}

@Composable
private fun MyListDialog(
    myList: HanimeVideo.MyList,
    onDismiss: () -> Unit,
    onConfirm: (List<Boolean>) -> Unit,
) {
    var selectedStates by remember(myList.myListInfo) {
        mutableStateOf(myList.myListInfo.map { it.isSelected })
    }

    ConfirmDialog(
        visible = true,
        title = stringResource(R.string.add_to_playlist),
        message = null,
        confirmText = stringResource(R.string.confirm),
        dismissText = stringResource(R.string.back),
        onConfirm = { onConfirm(selectedStates) },
        onDismiss = { onDismiss() },
        cancelable = true,
        content = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(myList.myListInfo.indices.toList()) { index ->
                    val info = myList.myListInfo[index]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = selectedStates[index],
                                onValueChange = { checked ->
                                    selectedStates =
                                        selectedStates.toMutableList().also { it[index] = checked }
                                },
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(
                            checked = selectedStates[index],
                            onCheckedChange = null,
                        )
                        Text(info.title)
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistBottomSheet(
    playlist: HanimeVideo.Playlist,
    autoPlayNext: Boolean,
    onAutoPlayNextChange: (Boolean) -> Unit,
    reverseSeriesOrder: Boolean,
    onReverseSeriesOrderChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onOpenVideo: (HanimeInfo) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playingIndex = remember(playlist.video) {
        playlist.video.indexOfFirst { it.isPlaying }.coerceAtLeast(0)
    }
    val uniqueCodes = remember(playlist.video) {
        playlist.video.map { it.videoCode }.distinct()
    }
    var selectionMode by remember(playlist) { mutableStateOf(false) }
    var selectedCodes by remember(playlist) { mutableStateOf<Set<String>>(emptySet()) }
    var qualityDialogVisible by remember(playlist) { mutableStateOf(false) }
    val allSelected = uniqueCodes.isNotEmpty() && selectedCodes.size == uniqueCodes.size

    BatchQualityDialog(
        visible = qualityDialogVisible,
        selectedCount = selectedCodes.size,
        onConfirm = { quality ->
            val targets = playlist.video
                .distinctBy { it.videoCode }
                .filter { it.videoCode in selectedCodes }
            val appContext = context.applicationContext
            val groupName = playlist.playlistName?.takeIf { it.isNotBlank() }
            qualityDialogVisible = false
            selectionMode = false
            selectedCodes = emptySet()
            scope.launch {
                context.requestPostNotificationPermission()
                BatchDownloadHelper.enqueueVideos(
                    context = appContext,
                    items = targets,
                    preferredQuality = quality,
                    autoGroupName = groupName,
                )
            }
        },
        onDismiss = { qualityDialogVisible = false },
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetHandler() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = if (selectionMode) {
                                stringResource(R.string.batch_download_selected, selectedCodes.size)
                            } else {
                                stringResource(R.string.series_video)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!selectionMode) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.blank_brackets, playlist.video.size),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (selectionMode) {
                        TextButton(
                            onClick = {
                                selectedCodes = if (allSelected) emptySet() else uniqueCodes.toSet()
                            },
                        ) {
                            Text(
                                text = stringResource(
                                    if (allSelected) R.string.batch_download_deselect_all else R.string.select_all
                                )
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        FilledIconButton(
                            onClick = { qualityDialogVisible = true },
                            enabled = selectedCodes.isNotEmpty(),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_baseline_download_24),
                                contentDescription = stringResource(R.string.batch_download),
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        FilledIconButton(
                            onClick = {
                                selectionMode = false
                                selectedCodes = emptySet()
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_baseline_close_24),
                                contentDescription = stringResource(R.string.cancel),
                            )
                        }
                    } else if (playlist.video.isNotEmpty()) {
                        FilledIconButton(
                            onClick = {
                                selectionMode = true
                                selectedCodes = emptySet()
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_baseline_download_24),
                                contentDescription = stringResource(R.string.batch_download),
                            )
                        }
                    }
                }

                playlist.playlistName?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PlaylistSwitch(
                        label = stringResource(R.string.reverse_series_order),
                        checked = reverseSeriesOrder,
                        onCheckedChange = onReverseSeriesOrderChange,
                    )
                    PlaylistSwitch(
                        label = stringResource(R.string.auto_play_next),
                        checked = autoPlayNext,
                        onCheckedChange = onAutoPlayNextChange,
                    )
                }
            }

            val listState = remember(playlist, playingIndex) {
                LazyListState(firstVisibleItemIndex = playingIndex)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(playlist.video, key = { it.videoCode }) { item ->
                    val isSelected = item.videoCode in selectedCodes
                    val toggleSelect = {
                        selectedCodes = if (isSelected) {
                            selectedCodes - item.videoCode
                        } else {
                            selectedCodes + item.videoCode
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    selectionMode && isSelected ->
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    item.isPlaying ->
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    else ->
                                        MaterialTheme.colorScheme.surface
                                }
                            )
                            .combinedClickable(
                                enabled = selectionMode || !item.isPlaying,
                                onClick = {
                                    if (selectionMode) toggleSelect() else onOpenVideo(item)
                                },
                                onLongClick = {
                                    if (!selectionMode) {
                                        selectionMode = true
                                        selectedCodes = setOf(item.videoCode)
                                    } else {
                                        toggleSelect()
                                    }
                                },
                            )
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (selectionMode) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { toggleSelect() },
                            )
                        }
                        AsyncImage(
                            model = item.coverUrl,
                            contentDescription = item.title,
                            modifier = Modifier
                                .width(100.dp)
                                .height(66.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (item.isPlaying) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.currentArtist.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.isPlaying) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.duration.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.isPlaying) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.views.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.isPlaying) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.uploadTime.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.isPlaying) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (item.isPlaying) {
                            Text(
                                text = stringResource(R.string.now_playing),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistSection(
    artist: HanimeVideo.Artist,
    onOpenArtist: () -> Unit,
    onToggleSubscribe: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onOpenArtist, onLongClick = null)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = artist.avatarUrl,
                contentDescription = artist.name,
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = artist.genre,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            artist.post?.let {
                if (artist.isSubscribed) {
                    OutlinedButton(
                        onClick = onToggleSubscribe,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = BorderStroke(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Text(text = stringResource(R.string.subscribed))
                    }
                } else {
                    Button(onClick = onToggleSubscribe) {
                        Text(text = stringResource(R.string.subscribe))
                    }
                }
            }
        }
    }
}

@Composable
private fun TitleSection(video: HanimeVideo, onCopyText: (String) -> Unit) {
    val primaryTitle = video.chineseTitle?.takeIf { it.isNotBlank() } ?: video.title
    val secondaryTitle = video.title.takeIf { it != primaryTitle }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SelectionContainer {
            Text(
                text = primaryTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = { },
                )
            )
        }

        secondaryTitle?.let {
            SelectionContainer {
                Text(
                    text = it,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.combinedClickable(
                        onClick = {},
                        onLongClick = { },
                    )
                )
            }
        }
    }
}

@Composable
private fun MetaSection(
    video: HanimeVideo,
    fromDownload: Boolean,
    onRateVideo: (Boolean) -> Unit,
) {
    val viewsText = if (fromDownload) {
        stringResource(R.string.s_view_times, "0721")
    } else {
        DisplayTextLocalizer.localizeViews(video.views.toString())
    }
    val uploadTime = video.uploadTime?.format(previewSafeDateFormat).orEmpty()

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!fromDownload && video.ratingCount != null) {
            VideoRatingButtons(
                video = video,
                onRateVideo = onRateVideo,
            )
        }
        MetaInfoItem(
            icon = {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            },
            text = viewsText,
        )

        MetaInfoItem(
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            },
            text = uploadTime,
        )
    }
}

@Composable
private fun MetaInfoItem(
    icon: @Composable () -> Unit,
    text: String,
) {
    Row(
        modifier = Modifier.height(32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        icon()
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun VideoRatingButtons(
    video: HanimeVideo,
    onRateVideo: (Boolean) -> Unit,
) {
    val likeContentColor by animateColorAsState(
        targetValue = if (video.isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "LikeColor"
    )
    val likeContainerColor by animateColorAsState(
        targetValue = if (video.isFav) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        },
        label = "LikeContainer"
    )

    val dislikeContentColor by animateColorAsState(
        targetValue = if (video.isUnlike) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "DislikeColor"
    )
    val dislikeContainerColor by animateColorAsState(
        targetValue = if (video.isUnlike) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        },
        label = "DislikeContainer"
    )

    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .height(32.dp)
                .clip(RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp))
                .background(likeContainerColor)
                .combinedClickable(onClick = { onRateVideo(true) })
                .padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector =
                    if (video.isFav) Icons.Filled.ThumbUp
                    else Icons.Outlined.ThumbUp,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = likeContentColor,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "${video.likeRatio ?: 0}% (${video.ratingCount ?: 0})",
                style = MaterialTheme.typography.labelMedium,
                color = likeContentColor,
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(32.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        )

        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 32.dp)
                .clip(RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp))
                .background(dislikeContainerColor)
                .combinedClickable(onClick = { onRateVideo(false) }),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector =
                    if (video.isUnlike) Icons.Filled.ThumbDown
                    else Icons.Outlined.ThumbDown,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = dislikeContentColor
            )
        }
    }
}

@Composable
private fun ExpandableIntroductionSection(
    introduction: String,
    onIntroductionLinkClick: (String) -> Unit,
) {
    if (introduction.isBlank()) return
    ExpandableRichText(
        text = introduction,
        onLinkClick = onIntroductionLinkClick,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ActionSection(
    isFav: Boolean,
    hasOriginalComic: Boolean,
    onQuickCheckIn: () -> Unit,
    onOpenOriginalComic: (() -> Unit)?,
    onToggleFavorite: () -> Unit,
    onManageMyList: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onCopyShareText: () -> Unit,
    onOpenWebPage: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VideoActionButton(
            iconRes = R.drawable.ic_baseline_check_circle_24,
            label = stringResource(R.string.quick_checkin),
            onClick = onQuickCheckIn,
        )
        if (hasOriginalComic && onOpenOriginalComic != null) {
            VideoActionButton(
                iconRes = R.drawable.ic_baseline_book,
                label = stringResource(R.string.original_comic),
                onClick = onOpenOriginalComic,
            )
        }
        VideoActionButton(
            iconRes = if (isFav) R.drawable.ic_baseline_favorite_24 else R.drawable.ic_baseline_favorite_border_24,
            label = if (isFav) stringResource(R.string.liked) else stringResource(R.string.add_to_fav),
            onClick = onToggleFavorite,
        )
        VideoActionButton(
            iconRes = R.drawable.baseline_format_list_bulleted_24,
            label = stringResource(R.string.add_to_playlist),
            onClick = onManageMyList,
        )
        VideoActionButton(
            iconRes = R.drawable.ic_baseline_download_24,
            label = stringResource(R.string.download),
            onClick = onDownload,
        )
        VideoActionButton(
            iconRes = R.drawable.ic_baseline_share_24,
            label = stringResource(R.string.share),
            onClick = onShare,
            onLongClick = onCopyShareText,
        )
        VideoActionButton(
            iconRes = R.drawable.ic_ext_link,
            label = stringResource(R.string.ext_player),
            onClick = onOpenExternalPlayer,
        )
        VideoActionButton(
            iconRes = R.drawable.ic_baseline_language_24,
            label = stringResource(R.string.jump_to_webpage),
            onClick = onOpenWebPage,
        )
    }
}

@Composable
private fun VideoActionButton(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .widthIn(min = 76.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun TagsSection(
    tags: List<String>,
    onTagClick: (String) -> Unit,
) {
    TagChipGroup(
        tags = tags,
        collapsible = true,
        collapsedMaxLines = 2,
        modifier = Modifier.fillMaxWidth(),
        onTagClick = onTagClick,
    )
}

@Composable
private fun PlaylistSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .minimumInteractiveComponentSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PawSwitch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun PlaylistSection(
    playlist: HanimeVideo.Playlist,
    initialIndex: Int?,
    onOpenVideo: (HanimeInfo) -> Unit,
    onShowAllPlaylist: (() -> Unit)?,
    onPlaylistScrollChange: (Int) -> Unit,
) {
    val [_, itemsToShow] = rememberCardResponsiveWidth()
    val videos = playlist.video
    val playingIndex = videos.indexOfFirst { it.isPlaying }
    val visibleItemCount = itemsToShow.toInt().coerceAtLeast(1)
    val centeredInitialIndex = if (playingIndex >= 0) {
        val centerOffset = (itemsToShow / 2f).toInt()
        val maxStartIndex = (videos.size - visibleItemCount).coerceAtLeast(0)
        (playingIndex - centerOffset).coerceIn(0, maxStartIndex)
    } else {
        0
    }
    val resolvedInitialIndex = (initialIndex ?: centeredInitialIndex)
        .coerceIn(0, videos.lastIndex.coerceAtLeast(0))
    val listState = remember(videos, resolvedInitialIndex) {
        LazyListState(firstVisibleItemIndex = resolvedInitialIndex)
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect(onPlaylistScrollChange)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            title = stringResource(R.string.series_video),
            subtitle = playlist.playlistName,
            actionText = if (onShowAllPlaylist != null) stringResource(R.string.more) else null,
            onActionClick = onShowAllPlaylist,
        )
        val [cardWidth, _] = rememberCardResponsiveWidth()
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 16.dp)
        ) {
            items(videos, key = { it.videoCode }) { item ->
                VideoCardItem(
                    modifier = Modifier.width(cardWidth),
                    videoItem = item,
                    isHorizontalCard = item.itemType == HanimeInfo.NORMAL,
                    isPlaying = item.isPlaying,
                    onClickVideosItem = { onOpenVideo(item) },
                    onLongClickVideosItem = { _, _ -> },
                )
            }
        }
    }
}

@Composable
internal fun RelatedVideosSection(
    videos: List<HanimeInfo>,
    onOpenVideo: (HanimeInfo) -> Unit,
) {
    val contentFilter = rememberContentFilter()
    val visibleVideos = remember(videos, contentFilter) {
        videos.applyKeywordDisplayFilter(contentFilter)
    }
    if (visibleVideos.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(SpacingNormal),
    ) {
        SectionHeader(title = stringResource(R.string.related_video))

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isNormal = visibleVideos.firstOrNull()?.itemType == HanimeInfo.NORMAL
            val minCardWidth =
                if (isNormal) VideoNormalCardMinWidth else VideoSimplifiedCardMinWidth
            val spacing = SpacingNormal
            val columns = maxOf(2, ((maxWidth + spacing) / (minCardWidth + spacing)).toInt())
            val itemWidth = ((maxWidth - (spacing * (columns - 1))) / columns) - 0.5.dp
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                maxItemsInEachRow = columns,
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalArrangement = Arrangement.spacedBy(spacing)
            ) {
                visibleVideos.forEach { item ->
                    VideoCardItem(
                        modifier = Modifier.width(itemWidth),
                        videoItem = item,
                        isHorizontalCard = item.itemType == HanimeInfo.NORMAL,
                        isKeywordBlocked = contentFilter.matchesTitle(item.title),
                        onClickVideosItem = { onOpenVideo(item) },
                        onLongClickVideosItem = { _, _ -> },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.padding(start = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                )
                subtitle?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!actionText.isNullOrBlank() && onActionClick != null) {
                TextButton(onClick = onActionClick) {
                    Text(actionText)
                }
            }
        }
        HorizontalDivider()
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
