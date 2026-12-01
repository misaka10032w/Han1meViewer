package com.yenaly.han1meviewer.ui.creatorcenter.screen

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.model.CreatorSort
import com.yenaly.han1meviewer.logic.model.CreatorTab
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.isPullRefreshing
import com.yenaly.han1meviewer.ui.component.layout.CollapsingHeaderBox
import com.yenaly.han1meviewer.ui.component.list.HanimePullToRefreshBox
import com.yenaly.han1meviewer.ui.component.list.LoadMoreFooter
import com.yenaly.han1meviewer.ui.component.list.PageContent
import com.yenaly.han1meviewer.ui.component.list.PaginationPager
import com.yenaly.han1meviewer.ui.component.video.VideoCardItem
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.content.ErrorContent
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyVerticalGrid
import com.yenaly.han1meviewer.ui.component.list.lazy.LoadMoreEffect
import com.yenaly.han1meviewer.ui.component.video.rememberVideoGridColumns
import com.yenaly.han1meviewer.ui.creatorcenter.model.CreatorCenterEvent
import com.yenaly.han1meviewer.ui.creatorcenter.model.CreatorCenterUiState
import com.yenaly.han1meviewer.ui.theme.SpacingNormal
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 创作者中心「已上传」tab。
 *
 * @param uiState 页面 UI 状态
 * @param onEvent 用户事件回调
 */
@Composable
fun CreatorUploadedPage(
    uiState: CreatorCenterUiState,
    onEvent: (CreatorCenterEvent) -> Unit,
) {
    CreatorTabPage(
        state = uiState.uploadedState,
        sort = uiState.uploadedSort,
        tab = CreatorTab.Uploaded,
        errorTitleRes = R.string.creator_uploaded_load_failed,
        emptyTitleRes = R.string.creator_uploaded_empty_title,
        emptyDescRes = R.string.creator_uploaded_empty_description,
        onEvent = onEvent,
        key = { it.videoCode },
    ) { item ->
        VideoCardItem(
            videoItem = item,
            onClickVideosItem = { onEvent(CreatorCenterEvent.OnOpenUploadedVideo(item)) },
            onLongClickVideosItem = { _, _ -> },
        )
    }
}

/**
 * 创作者中心「审核中」tab。
 *
 * @param uiState 页面 UI 状态
 * @param onEvent 用户事件回调
 */
@Composable
fun CreatorUploadingPage(
    uiState: CreatorCenterUiState,
    onEvent: (CreatorCenterEvent) -> Unit,
) {
    CreatorTabPage(
        state = uiState.uploadingState,
        sort = uiState.uploadingSort,
        tab = CreatorTab.Uploading,
        errorTitleRes = R.string.creator_uploading_load_failed,
        emptyTitleRes = R.string.creator_uploading_empty_title,
        emptyDescRes = R.string.creator_uploading_empty_description,
        onEvent = onEvent,
        key = { it.videoCode },
    ) { item ->
        CreatorUploadingCard(
            item = item,
            onClick = { onEvent(CreatorCenterEvent.OnOpenUploadingVideo(item)) },
        )
    }
}

/**
 * 两个 tab 共用的分页网格：排序行 + 下拉刷新 + 三态 + 加载更多。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <I> CreatorTabPage(
    state: PageState<PagedList<MyListItems<I>>>,
    sort: CreatorSort,
    tab: CreatorTab,
    @StringRes errorTitleRes: Int,
    @StringRes emptyTitleRes: Int,
    @StringRes emptyDescRes: Int,
    onEvent: (CreatorCenterEvent) -> Unit,
    key: (I) -> Any,
    itemContent: @Composable (I) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val refreshState = rememberPullToRefreshState()
    var sortBarVisible by rememberSaveable { mutableStateOf(true) }
    val searchPagination = Preferences.searchPagination
    val scope = rememberCoroutineScope()

    gridState.LoadMoreEffect(state, enabled = !searchPagination) {
        onEvent(CreatorCenterEvent.OnLoadMore(tab))
    }

    LaunchedEffect(gridState) {
        var previousIndex = 0
        var previousOffset = 0
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (currentIndex, currentOffset) ->
                sortBarVisible = when {
                    !gridState.canScrollBackward -> true
                    currentIndex < previousIndex -> true
                    currentIndex > previousIndex -> false
                    currentOffset < previousOffset -> true
                    currentOffset > previousOffset -> false
                    else -> sortBarVisible
                }
                previousIndex = currentIndex
                previousOffset = currentOffset
            }
    }

    CollapsingHeaderBox(
        headerVisible = sortBarVisible,
        modifier = Modifier.fillMaxSize(),
        header = {
                CreatorSortRow(
                    sort = sort,
                    onRefresh = { onEvent(CreatorCenterEvent.OnSortChange(tab, it)) },
                )
        },
    ) { contentPaddingTop ->
            HanimePullToRefreshBox(
                isRefreshing = state.isPullRefreshing,
                state = refreshState,
                onRefresh = { onEvent(CreatorCenterEvent.OnRefresh(tab)) },
                modifier = Modifier.fillMaxSize(),
                indicatorTopPadding = contentPaddingTop,
            ) {
                PageContent(
                    state = state,
                    onRetry = { onEvent(CreatorCenterEvent.OnRefresh(tab)) },
                    isEmpty = { it.items.hanimeInfo.isEmpty() },
                    error = {
                        ErrorContent(
                            title = stringResource(errorTitleRes),
                            onRetry = { onEvent(CreatorCenterEvent.OnRefresh(tab)) },
                        )
                    },
                    empty = {
                        EmptyContent(
                            hint = stringResource(emptyTitleRes),
                            subHint = stringResource(emptyDescRes),
                        )
                    },
                ) { paged ->
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(rememberVideoGridColumns()),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = SpacingNormal, end = SpacingNormal,
                                top = SpacingNormal + contentPaddingTop, bottom = SpacingNormal,
                            ),
                        horizontalArrangement = Arrangement.spacedBy(SpacingNormal),
                        verticalArrangement = Arrangement.spacedBy(SpacingNormal),
                    ) {
                        items(paged.items.hanimeInfo, key = key) { item -> itemContent(item) }
                        if (paged.items.hanimeInfo.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                if (searchPagination) {
                                    PaginationPager(
                                        currentPage = paged.page.coerceAtLeast(1),
                                        totalPages = paged.totalPages,
                                        onPageSelected = { page ->
                                            onEvent(CreatorCenterEvent.OnGoToPage(tab, page))
                                            scope.launch { gridState.scrollToItem(0) }
                                        },
                                        modifier = Modifier.padding(vertical = 4.dp),
                                    )
                                } else {
                                    LoadMoreFooter(
                                        state = state,
                                        onRetry = { onEvent(CreatorCenterEvent.OnLoadMore(tab)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
    }
}
