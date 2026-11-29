package com.yenaly.han1meviewer.ui.screen.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.model.SubscriptionItem
import com.yenaly.han1meviewer.logic.model.SubscriptionVideosItem
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.component.PageContent
import com.yenaly.han1meviewer.ui.component.PullRefreshOverlay
import com.yenaly.han1meviewer.ui.component.appbar.HanimeScaffold
import com.yenaly.han1meviewer.ui.component.appbar.rememberPinnedAppBarScrollBehavior
import com.yenaly.han1meviewer.ui.screen.home.subscription.SubscriptionContent
import com.yenaly.han1meviewer.ui.screen.home.subscription.SubscriptionEvent
import com.yenaly.han1meviewer.ui.screen.home.subscription.SubscriptionUiState
import com.yenaly.han1meviewer.ui.viewmodel.MySubscriptionsViewModel

/**
 * 订阅页面 Screen 层。
 *
 * 持有 [MySubscriptionsViewModel]，管理缓存、下拉刷新、加载更多等状态编排。
 * 渲染委托给 [SubscriptionContent]。
 *
 * @param navigateBack 返回回调
 * @param viewModel 订阅 ViewModel
 * @param onClickArtist 点击作者 → 跳转搜索
 * @param onLongClickArtist 长按作者 → 复制分享文本
 * @param onClickVideosItem 点击视频 → 跳转详情
 * @param onLongClickVideosItem 长按视频 → 复制分享文本
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SubscriptionScreen(
    navigateBack: () -> Unit,
    viewModel: MySubscriptionsViewModel,
    onClickArtist: (String) -> Unit,
    onLongClickArtist: (String) -> Unit,
    onClickVideosItem: (String) -> Unit,
    onLongClickVideosItem: (String, String) -> Unit,
) {
    val state by viewModel.subscriptionsState.collectAsStateWithLifecycle()
    val loadedPage by viewModel.loadedPage.collectAsStateWithLifecycle()
    val cachedArtists = rememberSaveable { mutableStateOf<List<SubscriptionItem>>(emptyList()) }
    val cachedVideos = rememberSaveable { mutableStateOf<List<SubscriptionVideosItem>>(emptyList()) }
    val scrollBehavior = rememberPinnedAppBarScrollBehavior()
    val gridState = rememberLazyGridState()

    val refreshState = rememberPullToRefreshState()
    var isRefreshing by rememberSaveable { mutableStateOf(false) }

    val canLoadMore = viewModel.canLoadMore()

    val maxPage = (state as? PageState.Success)?.info?.maxPage ?: 1

    val showCached = state is PageState.Loading && cachedArtists.value.isNotEmpty() ||
            state is PageState.Error && cachedArtists.value.isNotEmpty()

    LaunchedEffect(state) {
        when (val s = state) {
            is PageState.Success -> {
                cachedArtists.value = s.info.subscriptions.toList()
                cachedVideos.value = s.info.subscriptionsVideos.toList()
            }
            is PageState.Loading -> {
                if (cachedArtists.value.isEmpty()) viewModel.loadMySubscriptions()
            }
            else -> Unit
        }
        if (state !is PageState.Loading) {
            isRefreshing = false
        }
    }

    val uiState = SubscriptionUiState(
        artists = cachedArtists.value,
        videos = cachedVideos.value,
        isRefreshing = isRefreshing,
        canLoadMore = canLoadMore,
        currentPage = loadedPage,
        maxPage = maxPage,
        error = (state as? PageState.Error)?.throwable,
        showCached = showCached,
    )

    val handleEvent: (SubscriptionEvent) -> Unit = { event ->
        when (event) {
            SubscriptionEvent.OnBack -> navigateBack()
            is SubscriptionEvent.OnClickArtist -> onClickArtist(event.artistName)
            is SubscriptionEvent.OnLongClickArtist -> onLongClickArtist(event.artistName)
            is SubscriptionEvent.OnClickVideo -> onClickVideosItem(event.videoCode)
            is SubscriptionEvent.OnLongClickVideo -> onLongClickVideosItem(event.videoCode, event.title)
            SubscriptionEvent.OnRefresh -> {
                isRefreshing = true
                viewModel.loadMySubscriptions(forceReload = true)
            }
            SubscriptionEvent.OnLoadMore -> viewModel.loadMySubscriptions()
            is SubscriptionEvent.OnGoToPage -> viewModel.goToPage(event.page)
        }
    }

    HanimeScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        title = stringResource(R.string.my_subscribe),
        onBack = null,
        scrollBehavior = scrollBehavior,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .pullToRefresh(
                    state = refreshState,
                    isRefreshing = isRefreshing,
                    onRefresh = { handleEvent(SubscriptionEvent.OnRefresh) }
                )
                .background(MaterialTheme.colorScheme.background)
        ) {
            // 有缓存时保持内容可见，加载 / 错误态只在没有任何缓存时占满屏
            val hasCache = cachedArtists.value.isNotEmpty() && cachedVideos.value.isNotEmpty()
            PageContent(
                isLoading = state is PageState.Loading && !hasCache,
                isError = state is PageState.Error && !hasCache,
                isEmpty = false,
                errorMessage = (state as? PageState.Error)?.throwable?.message.orEmpty(),
                onRetry = { handleEvent(SubscriptionEvent.OnRefresh) },
            ) {
                SubscriptionContent(
                    uiState = uiState,
                    onEvent = handleEvent,
                    gridState = gridState,
                )
            }

            PullRefreshOverlay(
                state = refreshState,
                isRefreshing = isRefreshing,
            )
        }
    }
}
