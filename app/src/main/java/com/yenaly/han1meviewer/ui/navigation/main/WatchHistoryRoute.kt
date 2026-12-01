package com.yenaly.han1meviewer.ui.navigation.main

import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.yenaly.han1meviewer.ui.component.UiEffectHost
import com.yenaly.han1meviewer.ui.screen.home.WatchHistoryTabScreen
import com.yenaly.han1meviewer.ui.viewmodel.HomePageViewModel
import com.yenaly.han1meviewer.ui.viewmodel.OnlineWatchHistoryViewModel

@Composable
fun WatchHistoryRouteScreen(
    onBack: () -> Unit,
    onNavigateToVideo: (String) -> Unit,
) {
    val localViewModel: HomePageViewModel = hiltViewModel()
    val onlineViewModel: OnlineWatchHistoryViewModel = hiltViewModel()

    UiEffectHost(effects = onlineViewModel.effects)
    WatchHistoryTabScreen(
        localHistoriesFlow = localViewModel.loadAllWatchHistories(),
        onlineState = onlineViewModel.state,
        onlineSort = onlineViewModel.selectedSort,
        onlineDeleteStateFlow = onlineViewModel.deleteFlow,
        onBack = onBack,
        onOpenLocalVideo = { onNavigateToVideo(it.videoCode) },
        onDeleteLocalHistory = localViewModel::deleteWatchHistory,
        onDeleteAllLocalHistories = localViewModel::deleteAllWatchHistories,
        onOpenOnlineVideo = { onNavigateToVideo(it.videoCode) },
        onDeleteOnlineVideo = onlineViewModel::deleteItem,
        onRefreshOnline = onlineViewModel::refresh,
        onLoadMoreOnline = onlineViewModel::loadNextPage,
        onGoToPageOnline = onlineViewModel::goToPage,
    )
}
