package com.yenaly.han1meviewer.ui.screen.home.myplaylist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.model.Playlists
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.component.LoadMoreFooter
import com.yenaly.han1meviewer.ui.component.PaginationPager
import com.yenaly.han1meviewer.ui.component.PageContent
import com.yenaly.han1meviewer.ui.component.lazy.LazyVerticalGrid
import com.yenaly.han1meviewer.ui.screen.getColumnCount
import kotlinx.coroutines.launch

/**
 * 播放列表页 Content 层。纯 UI，不持有 ViewModel。
 *
 * 接收 [PlaylistUiState] + [PlaylistEvent] 回调，负责网格展示和动画切换。
 *
 * @param uiState 页面 UI 状态
 * @param onEvent 用户事件回调
 * @param rawState 原始网络状态（用于 Error 的重试和空状态判断）
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaylistContent(
    uiState: PlaylistUiState,
    onEvent: (PlaylistEvent) -> Unit,
    rawState: PageState<Playlists>,
) {
    val gridState = rememberLazyGridState()
    val noMore = uiState.noMorePlaylists
    val loadingMore = uiState.isLoadingMore
    val searchPagination = Preferences.searchPagination
    val scope = rememberCoroutineScope()

    LaunchedEffect(gridState, noMore, loadingMore, searchPagination) {
        snapshotFlow {
            val layoutInfo = gridState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisibleItem >= totalItems - 3 && uiState.playlists.isNotEmpty()
        }.collect { shouldLoad ->
            if (shouldLoad && !loadingMore && !noMore && !searchPagination) {
                onEvent(PlaylistEvent.OnLoadMore)
            }
        }
    }

    AnimatedContent(
        targetState = rawState,
        label = "playlist-content-animation",
        transitionSpec = {
            fadeIn(tween(300)) togetherWith fadeOut(tween(200))
        }
    ) { target ->
        // 有缓存时继续显示网格；首次加载 / 无缓存错误 / 空结果走 PageContent 的默认三态
        val hasCache = uiState.playlists.isNotEmpty()
        PageContent(
            isLoading = target is PageState.Loading && !hasCache,
            isError = target is PageState.Error && !hasCache,
            isEmpty = target is PageState.Success && target.info.playlists.isEmpty() && !hasCache,
            errorMessage = (target as? PageState.Error)?.throwable?.message.orEmpty(),
            emptyHint = stringResource(R.string.empty_content),
            onRetry = { onEvent(PlaylistEvent.OnRefresh) },
        ) {
            LazyVerticalGrid(
                state = gridState,
                // 较窄手机上避免退化成单列，保证播放清单卡片至少两列
                columns = GridCells.Fixed(maxOf(2, getColumnCount(180))),
                contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(uiState.playlists) { playlist ->
                    PlaylistItem(
                        playlist = playlist,
                        modifier = Modifier.height(140.dp)
                    ) {
                        onEvent(
                            PlaylistEvent.OnPlaylistClick(
                                playlist.listCode,
                                playlist.title
                            )
                        )
                    }
                }
                if (uiState.playlists.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        if (searchPagination) {
                            PaginationPager(
                                currentPage = uiState.playlistPage.coerceAtLeast(1),
                                totalPages = uiState.totalPages,
                                onPageSelected = { page ->
                                    onEvent(PlaylistEvent.OnGoToPage(page))
                                    scope.launch { gridState.scrollToItem(0) }
                                },
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        } else {
                            LoadMoreFooter(
                                state = if (uiState.noMorePlaylists) PageState.NoMoreData
                                else if (uiState.isLoadingMore) PageState.Loading
                                else PageState.Success(Unit),
                                loadedPage = uiState.playlistPage - 1,
                                isLoadingMore = uiState.isLoadingMore,
                                onRetry = { onEvent(PlaylistEvent.OnLoadMore) },
                            )
                        }
                    }
                }
            }
        }
    }
}
