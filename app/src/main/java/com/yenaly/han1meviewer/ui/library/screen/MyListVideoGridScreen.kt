package com.yenaly.han1meviewer.ui.library.screen

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.tooling.preview.Preview
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isPullRefreshing
import com.yenaly.han1meviewer.ui.component.appbar.HanimeScaffold
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.content.ErrorContent
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.list.HanimePullToRefreshBox
import com.yenaly.han1meviewer.ui.component.list.PageContent
import com.yenaly.han1meviewer.ui.component.list.lazy.LoadMoreEffect
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview
import com.yenaly.han1meviewer.ui.component.preview.fakeHomePageVideos
import com.yenaly.han1meviewer.worker.BatchDownloadHelper

/**
 * 通用视频网格页面 Screen 层。
 *
 * 为"稍后观看"、"收藏视频"等列表页面提供统一的 Scaffold + 下拉刷新 + 删除确认逻辑，
 * 渲染委托给 [VideoGridContent]。分页数据与进度都在 [state] 里。
 *
 * @param state 分页页状态
 * @param titleRes 标题资源 ID
 * @param helpMessageRes 帮助信息资源 ID
 * @param deleteTitleRes 删除确认标题资源 ID
 * @param onBack 返回回调
 * @param onOpenVideo 打开视频详情回调
 * @param onDeleteItem 删除视频回调
 * @param onRefresh 下拉刷新回调
 * @param onLoadMore 加载更多回调
 * @param onGoToPage 跳转到指定页回调
 */
@Composable
fun VideoGridScreen(
    state: PageState<PagedList<MyListItems<HanimeInfo>>>,
    titleRes: Int,
    helpMessageRes: Int,
    deleteTitleRes: Int,
    onBack: () -> Unit,
    onOpenVideo: (HanimeInfo) -> Unit,
    onDeleteItem: (HanimeInfo) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onGoToPage: (Int) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    var pendingDelete by remember { mutableStateOf<HanimeInfo?>(null) }
    var helpDialogVisible by rememberSaveable { mutableStateOf(false) }
    // 选择状态是一组瞬态 UI 状态：页面重建时一起重置，避免恢复到“多选模式但未选中任何项”。
    var selectionMode by remember { mutableStateOf(false) }
    var selectedCodes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var qualityDialogVisible by remember { mutableStateOf(false) }
    val searchPagination = Preferences.searchPagination
    val items = state.dataOrNull?.items?.hanimeInfo.orEmpty()
    val currentItemCodes = remember(items) { items.map { it.videoCode }.toSet() }
    val allSelected = currentItemCodes.isNotEmpty() && selectedCodes.size == currentItemCodes.size

    LaunchedEffect(currentItemCodes) {
        if (selectedCodes.isNotEmpty()) {
            selectedCodes = selectedCodes.intersect(currentItemCodes)
        }
    }

    LaunchedEffect(Unit) {
        if (state is PageState.Loading) onRefresh()
    }

    gridState.LoadMoreEffect(state, enabled = !searchPagination, onLoadMore = onLoadMore)

    ConfirmDialog(
        visible = pendingDelete != null,
        title = stringResource(deleteTitleRes),
        message = stringResource(R.string.sure_to_delete_s, pendingDelete?.title.orEmpty()),
        confirmText = stringResource(R.string.delete),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            pendingDelete?.let(onDeleteItem)
            pendingDelete = null
        },
        onDismiss = { pendingDelete = null },
    )

    ConfirmDialog(
        visible = helpDialogVisible,
        title = stringResource(R.string.help),
        message = stringResource(helpMessageRes),
        confirmText = stringResource(R.string.ok),
        dismissText = stringResource(R.string.close),
        onConfirm = { helpDialogVisible = false },
        onDismiss = { helpDialogVisible = false },
    )

    BatchQualityDialog(
        visible = qualityDialogVisible,
        selectedCount = selectedCodes.size,
        onConfirm = { quality ->
            val targets = items.filter { it.videoCode in selectedCodes }
            val appContext = context.applicationContext
            qualityDialogVisible = false
            selectionMode = false
            selectedCodes = emptySet()
            runWithDownloadPermissions(context, scope) {
                BatchDownloadHelper.enqueueVideos(
                    context = appContext,
                    items = targets,
                    preferredQuality = quality,
                )
            }
        },
        onDismiss = { qualityDialogVisible = false },
    )

    HanimeScaffold(
        title = if (selectionMode) {
            stringResource(R.string.batch_download_selected, selectedCodes.size)
        } else {
            stringResource(titleRes)
        },
        subtitle = {
            Text(
                text = pluralStringResource(R.plurals.video_count, items.size, items.size),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        onBack = {
            if (selectionMode) {
                selectionMode = false
                selectedCodes = emptySet()
            } else {
                onBack()
            }
        },
        actions = {
            if (selectionMode) {
                TextButton(
                    onClick = {
                        selectedCodes = if (allSelected) {
                            emptySet()
                        } else {
                            items.map { it.videoCode }.toSet()
                        }
                    },
                ) {
                    Text(
                        text = stringResource(
                            if (allSelected) R.string.batch_download_deselect_all else R.string.select_all
                        )
                    )
                }
                FilledIconButton(
                    onClick = { qualityDialogVisible = true },
                    enabled = selectedCodes.isNotEmpty(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_download_24),
                        contentDescription = stringResource(R.string.batch_download),
                    )
                }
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
            } else {
                if (items.isNotEmpty()) {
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
                FilledIconButton(onClick = { helpDialogVisible = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_help_24),
                        contentDescription = stringResource(R.string.help),
                    )
                }
            }
        },
    ) { paddingValues ->
        HanimePullToRefreshBox(
            isRefreshing = state.isPullRefreshing,
            state = rememberPullToRefreshState(),
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            PageContent(
                state = state,
                onRetry = onRefresh,
                isEmpty = { it.items.hanimeInfo.isEmpty() },
                error = {
                    ErrorContent(
                        title = stringResource(R.string.load_failed_retry),
                        onRetry = onRefresh,
                        modifier = Modifier.align(Alignment.Center),
                    )
                },
                empty = {
                    EmptyContent(hint = stringResource(R.string.empty_content))
                },
            ) {
                VideoGridContent(
                    state = state,
                    gridState = gridState,
                    onOpenVideo = onOpenVideo,
                    onDeleteItem = { pendingDelete = it },
                    onGoToPage = onGoToPage,
                    onLoadMore = onLoadMore,
                    selectionMode = selectionMode,
                    selectedCodes = selectedCodes,
                    onToggleSelect = { code ->
                        selectedCodes = if (code in selectedCodes) {
                            selectedCodes - code
                        } else {
                            selectedCodes + code
                        }
                    },
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun VideoGridScreenPreview() {
    ComponentPreview {
        VideoGridScreen(
            state = PageState.Success(
                PagedList(MyListItems(fakeHomePageVideos.take(6), maxPage = 10), page = 2, totalPages = 10)
            ),
            titleRes = R.string.fav_video,
            helpMessageRes = R.string.long_press_to_cancel_fav,
            deleteTitleRes = R.string.delete_fav,
            onBack = {},
            onOpenVideo = {},
            onDeleteItem = {},
            onRefresh = {},
            onLoadMore = {},
            onGoToPage = {},
        )
    }
}
