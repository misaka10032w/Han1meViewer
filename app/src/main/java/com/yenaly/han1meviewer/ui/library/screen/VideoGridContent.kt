package com.yenaly.han1meviewer.ui.library.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.ui.component.list.LoadMoreFooter
import com.yenaly.han1meviewer.ui.component.list.PaginationPager
import com.yenaly.han1meviewer.ui.component.video.VideoCardItem
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyVerticalGrid
import com.yenaly.han1meviewer.ui.component.video.rememberVideoGridColumns
import com.yenaly.han1meviewer.ui.theme.SpacingNormal
import kotlinx.coroutines.launch

/**
 * 视频网格 Content 层。纯 UI，不持有 ViewModel。
 *
 * 直接消费分页页状态，负责网格渲染和 LoadMoreFooter。
 *
 * @param state 分页页状态
 * @param gridState LazyGrid 滚动状态
 * @param onOpenVideo 打开视频详情回调
 * @param onDeleteItem 删除视频项回调
 * @param onGoToPage 跳转到指定页回调
 * @param onLoadMore 加载下一页回调（页脚重试也走这里）
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VideoGridContent(
    state: PageState<PagedList<MyListItems<HanimeInfo>>>,
    gridState: LazyGridState,
    onOpenVideo: (HanimeInfo) -> Unit,
    onDeleteItem: (HanimeInfo) -> Unit,
    onGoToPage: (Int) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selectedCodes: Set<String> = emptySet(),
    onToggleSelect: (String) -> Unit = {},
) {
    val paged = state.dataOrNull ?: return
    val videoColumns = rememberVideoGridColumns()
    val scope = rememberCoroutineScope()
    val searchPagination = Preferences.searchPagination
    LazyVerticalGrid(
        columns = GridCells.Fixed(videoColumns),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(SpacingNormal),
        horizontalArrangement = Arrangement.spacedBy(SpacingNormal),
        verticalArrangement = Arrangement.spacedBy(SpacingNormal)
    ) {
        items(paged.items.hanimeInfo, key = { it.videoCode }) { item ->
            val isSelected = item.videoCode in selectedCodes
            Box {
                VideoCardItem(
                    videoItem = item,
                    isHorizontalCard = true,
                    onClickVideosItem = {
                        if (selectionMode) onToggleSelect(item.videoCode) else onOpenVideo(item)
                    },
                    onLongClickVideosItem = { _, _ ->
                        if (selectionMode) onToggleSelect(item.videoCode) else onDeleteItem(item)
                    },
                )
                if (selectionMode) {
                    SelectableVideoCardOverlay(
                        selected = isSelected,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }
        if (paged.items.hanimeInfo.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (searchPagination) {
                    PaginationPager(
                        currentPage = paged.page.coerceAtLeast(1),
                        totalPages = paged.totalPages,
                        onPageSelected = { page ->
                            onGoToPage(page)
                            scope.launch { gridState.scrollToItem(0) }
                        },
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                } else {
                    LoadMoreFooter(
                        state = state,
                        onRetry = onLoadMore,
                    )
                }
            }
        }
    }
}
