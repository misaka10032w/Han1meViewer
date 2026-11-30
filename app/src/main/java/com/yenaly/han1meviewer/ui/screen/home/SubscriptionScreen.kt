package com.yenaly.han1meviewer.ui.screen.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isPullRefreshing
import com.yenaly.han1meviewer.ui.component.HanimePullToRefreshBox
import com.yenaly.han1meviewer.ui.component.PageContent
import com.yenaly.han1meviewer.ui.component.RefreshResultEffect
import com.yenaly.han1meviewer.ui.component.appbar.HanimeScaffold
import com.yenaly.han1meviewer.ui.component.appbar.rememberPinnedAppBarScrollBehavior
import com.yenaly.han1meviewer.ui.screen.home.subscription.SubscriptionContent
import com.yenaly.han1meviewer.ui.screen.home.subscription.SubscriptionEvent
import com.yenaly.han1meviewer.ui.viewmodel.MySubscriptionsViewModel

/**
 * 订阅页面 Screen 层。
 *
 * 只负责从 [MySubscriptionsViewModel] 取分页状态、转发事件；渲染委托给 [SubscriptionContent]。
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
    val scrollBehavior = rememberPinnedAppBarScrollBehavior()
    val gridState = rememberLazyGridState()
    val refreshState = rememberPullToRefreshState()
    RefreshResultEffect(state)

    LaunchedEffect(Unit) {
        if (state is PageState.Loading && state.dataOrNull == null) viewModel.refresh()
    }

    val handleEvent: (SubscriptionEvent) -> Unit = { event ->
        when (event) {
            SubscriptionEvent.OnBack -> navigateBack()
            is SubscriptionEvent.OnClickArtist -> onClickArtist(event.artistName)
            is SubscriptionEvent.OnLongClickArtist -> onLongClickArtist(event.artistName)
            is SubscriptionEvent.OnClickVideo -> onClickVideosItem(event.videoCode)
            is SubscriptionEvent.OnLongClickVideo -> onLongClickVideosItem(event.videoCode, event.title)
            SubscriptionEvent.OnRefresh -> viewModel.refresh()
            SubscriptionEvent.OnLoadMore -> viewModel.loadMore()
            is SubscriptionEvent.OnGoToPage -> viewModel.goToPage(event.page)
        }
    }

    HanimeScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        title = stringResource(R.string.my_subscribe),
        onBack = null,
        scrollBehavior = scrollBehavior,
    ) { innerPadding ->
        HanimePullToRefreshBox(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            state = refreshState,
            isRefreshing = state.isPullRefreshing,
            onRefresh = { handleEvent(SubscriptionEvent.OnRefresh) },
        ) {
            PageContent(
                state = state,
                onRetry = { handleEvent(SubscriptionEvent.OnRefresh) },
            ) {
                SubscriptionContent(
                    state = state,
                    onEvent = handleEvent,
                    gridState = gridState,
                )
            }
        }
    }
}
