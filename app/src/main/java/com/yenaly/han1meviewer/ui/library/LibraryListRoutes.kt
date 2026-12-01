package com.yenaly.han1meviewer.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.library.screen.VideoGridScreen
import com.yenaly.han1meviewer.ui.library.viewmodel.FavSubViewModel
import com.yenaly.han1meviewer.ui.library.viewmodel.WatchLaterSubViewModel

@Composable
fun FavVideoRouteScreen(
    onBack: () -> Unit,
    onNavigateToVideo: (String) -> Unit,
) {
    val fav: FavSubViewModel = hiltViewModel()
    UiEffectHost(effects = fav.effects)
    val state by fav.favVideoStateFlow.collectAsStateWithLifecycle()

    VideoGridScreen(
        state = state,
        deleteStateFlow = fav.deleteMyFavVideoFlow,
        titleRes = R.string.fav_video,
        helpMessageRes = R.string.long_press_to_cancel_fav,
        deleteTitleRes = R.string.delete_fav,
        onBack = onBack,
        onOpenVideo = { onNavigateToVideo(it.videoCode) },
        onDeleteItem = { item -> fav.deleteMyFavVideo(item.videoCode) },
        onRefresh = fav::refresh,
        onLoadMore = fav::loadMore,
        onGoToPage = fav::goToPage,
    )
}

@Composable
fun WatchLaterRouteScreen(
    onBack: () -> Unit,
    onNavigateToVideo: (String) -> Unit,
) {
    val wl: WatchLaterSubViewModel = hiltViewModel()
    UiEffectHost(effects = wl.effects)
    val state by wl.watchLaterStateFlow.collectAsStateWithLifecycle()

    VideoGridScreen(
        state = state,
        deleteStateFlow = wl.deleteMyWatchLaterFlow,
        titleRes = R.string.watch_later,
        helpMessageRes = R.string.long_press_to_cancel_watch_later,
        deleteTitleRes = R.string.delete_watch_later,
        onBack = onBack,
        onOpenVideo = { onNavigateToVideo(it.videoCode) },
        onDeleteItem = { item -> wl.deleteMyWatchLater(item.videoCode) },
        onRefresh = wl::refresh,
        onLoadMore = wl::loadMore,
        onGoToPage = wl::goToPage,
    )
}
