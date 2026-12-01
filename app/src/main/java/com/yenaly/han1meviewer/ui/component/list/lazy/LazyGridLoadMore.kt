package com.yenaly.han1meviewer.ui.component.list.lazy

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.canLoadMore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/** 网格滑到距底部 [threshold] 个 item 以内。 */
fun LazyGridState.isNearBottom(threshold: Int = 4): Boolean {
    val total = layoutInfo.totalItemsCount
    if (total == 0) return false
    val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return false
    return lastVisible >= total - threshold
}

/**
 * 分页网格的加载更多触发器：滑到底部附近且还能加载下一页时回调。
 * 以 canLoadMore 为 key，加载完成、列表变长后用户已离新的底部很远，不会连续翻页。
 *
 * @param enabled 为 false 时不触发（分页模式走 PaginationPager）
 */
@Composable
fun LazyGridState.LoadMoreEffect(
    state: PageState<PagedList<*>>,
    enabled: Boolean = true,
    threshold: Int = 4,
    onLoadMore: () -> Unit,
) {
    val canLoadMore = state.canLoadMore
    LaunchedEffect(this, canLoadMore, enabled, threshold) {
        if (!canLoadMore || !enabled) return@LaunchedEffect
        snapshotFlow { isNearBottom(threshold) }
            .distinctUntilChanged()
            .filter { it }
            .collect { onLoadMore() }
    }
}
