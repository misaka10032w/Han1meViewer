package com.yenaly.han1meviewer.ui.playlist.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isPullRefreshing
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.list.HanimePullToRefreshBox
import com.yenaly.han1meviewer.ui.component.dialog.TextInputDialog
import com.yenaly.han1meviewer.ui.component.dialog.TextInputField
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.component.appbar.HanimeScaffold
import com.yenaly.han1meviewer.ui.component.appbar.rememberPinnedAppBarScrollBehavior
import com.yenaly.han1meviewer.ui.playlist.model.PlaylistEvent
import com.yenaly.han1meviewer.ui.playlist.viewmodel.MyPlayListViewModel

/**
 * 播放列表页面 Screen 层。
 *
 * 持有 [MyPlayListViewModel]，管理缓存、下拉刷新、底部弹窗等状态编排。
 * 渲染委托给 [PlaylistContent] 和 [PlaylistBottomSheet]。
 *
 * @param viewModel 播放列表 ViewModel
 * @param navigateBack 返回回调
 * @param onClickItem 点击视频项回调
 * @param onLongClickItem 长按视频项回调
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaylistScreen(
    viewModel: MyPlayListViewModel,
    navigateBack: () -> Unit,
    onClickItem: (String) -> Unit,
    onLongClickItem: (String, String) -> Unit,
) {
    UiEffectHost(effects = viewModel.effects)
    val state by viewModel.myPlaylistsFlow.collectAsState()
    val uiState by viewModel.mainUiState.collectAsState()
    val scrollBehavior = rememberPinnedAppBarScrollBehavior()
    val refreshState = rememberPullToRefreshState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var temporarilyHideSheetForNavigation by rememberSaveable { mutableStateOf(false) }
    var createPlaylistDialogVisible by rememberSaveable { mutableStateOf(false) }
    val addFailed = stringResource(R.string.add_failed)
    val addSuccess = stringResource(R.string.add_success)

    LaunchedEffect(Unit) {
        if (state is PageState.Loading && state.dataOrNull == null) viewModel.refreshMyPlayList()
    }

    DisposableEffect(lifecycleOwner, uiState.showSheet) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && uiState.showSheet) {
                temporarilyHideSheetForNavigation = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.createPlaylistFlow.collect { result ->
            when (result) {
                PageState.NoMoreData, PageState.Empty -> Unit
                is PageState.Error -> GlobalToasts.show(addFailed, level = GlobalToasts.ToastLevel.ERROR)
                is PageState.Loading -> Unit
                is PageState.Success -> {
                    GlobalToasts.show(addSuccess, level = GlobalToasts.ToastLevel.SUCCESS)
                    viewModel.refreshMyPlayList()
                }
            }
        }
    }

    val handleEvent: (PlaylistEvent) -> Unit = { event ->
        when (event) {
            PlaylistEvent.OnBack -> navigateBack()
            PlaylistEvent.OnRefresh -> viewModel.refreshMyPlayList()
            PlaylistEvent.OnLoadMore -> viewModel.loadMoreMyPlayList()
            is PlaylistEvent.OnGoToPage -> viewModel.goToPlaylistListPage(event.page)
            is PlaylistEvent.OnPlaylistClick -> {
                viewModel.setShowSheet(true)
                viewModel.setListInfo(event.listCode, event.title)
            }
            PlaylistEvent.OnDismissSheet -> {
                temporarilyHideSheetForNavigation = false
                viewModel.setShowSheet(false)
                viewModel.clearPlaylistItems()
            }
            is PlaylistEvent.OnCreatePlaylist -> viewModel.createPlaylist(event.title, event.desc)
        }
    }

    HanimeScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        title = stringResource(R.string.my_list),
        onBack = navigateBack,
        scrollBehavior = scrollBehavior,
        actions = {
            FilledIconButton(onClick = { createPlaylistDialogVisible = true }) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.create_new_playlist)
                )
            }
        },
    ) { innerPadding ->
        HanimePullToRefreshBox(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            state = refreshState,
            isRefreshing = state.isPullRefreshing,
            onRefresh = { handleEvent(PlaylistEvent.OnRefresh) },
        ) {
            // 加载 / 错误 / 空态由 PlaylistContent 内部的 PageContent 统一处理
            PlaylistContent(state = state, onEvent = handleEvent)

            if (uiState.showSheet && !temporarilyHideSheetForNavigation) {
                PlaylistBottomSheet(
                    listCode = uiState.selectedListCode,
                    onDismiss = { handleEvent(PlaylistEvent.OnDismissSheet) },
                    playListTitle = uiState.selectedListTitle,
                    onClickItem = { item ->
                        temporarilyHideSheetForNavigation = true
                        onClickItem(item)
                    },
                    onLongClickItem = onLongClickItem,
                    vm = viewModel,
                    context = context,
                )
            }
        }

        TextInputDialog(
            visible = createPlaylistDialogVisible,
            title = stringResource(R.string.create_new_playlist),
            fields = listOf(
                TextInputField(label = stringResource(R.string.playlist_title)),
                TextInputField(label = stringResource(R.string.playlist_description)),
            ),
            confirmText = stringResource(R.string.confirm),
            dismissText = stringResource(R.string.cancel),
            onConfirm = { values ->
                createPlaylistDialogVisible = false
                handleEvent(
                    PlaylistEvent.OnCreatePlaylist(
                        values.getOrElse(0) { "" },
                        values.getOrElse(1) { "" },
                    )
                )
            },
            onDismiss = { createPlaylistDialogVisible = false },
        )
    }
}
