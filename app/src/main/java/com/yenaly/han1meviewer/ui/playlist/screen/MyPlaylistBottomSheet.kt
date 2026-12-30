package com.yenaly.han1meviewer.ui.playlist.screen

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults.topAppBarColors
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isLoadingNextPage
import com.yenaly.han1meviewer.ui.component.layout.BottomSheetHandler
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.list.LoadMoreFooter
import com.yenaly.han1meviewer.ui.component.list.PaginationPager
import com.yenaly.han1meviewer.ui.component.dialog.TextInputDialog
import com.yenaly.han1meviewer.ui.component.dialog.TextInputField
import com.yenaly.han1meviewer.ui.component.video.VideoCardItem
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyVerticalGrid
import com.yenaly.han1meviewer.ui.component.list.lazy.LoadMoreEffect
import com.yenaly.han1meviewer.ui.component.video.RetryableImage
import com.yenaly.han1meviewer.ui.library.screen.BatchQualityDialog
import com.yenaly.han1meviewer.ui.library.screen.SelectableVideoCardOverlay
import com.yenaly.han1meviewer.ui.library.screen.runWithDownloadPermissions
import com.yenaly.han1meviewer.ui.theme.SpacingNormal
import com.yenaly.han1meviewer.ui.theme.VideoNormalCardMinWidth
import com.yenaly.han1meviewer.ui.playlist.viewmodel.MyPlayListViewModel
import com.yenaly.han1meviewer.ui.playlist.viewmodel.PlaylistDeleted
import com.yenaly.han1meviewer.worker.BatchDownloadHelper
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch

/** 播放清单面板的对话框状态；同一时刻只会出现一个。 */
private sealed interface PlaylistSheetDialog {
    data object DeletePlaylistConfirm : PlaylistSheetDialog
    data class DeleteItemConfirm(val itemId: String, val title: String, val index: Int) : PlaylistSheetDialog
    data object EditPlaylist : PlaylistSheetDialog
}

/**
 * 播放列表详情底部弹窗。
 *
 * @param listCode 播放列表代码
 * @param onDismiss 关闭回调
 * @param playListTitle 播放列表标题
 * @param onClickItem 点击视频项回调
 * @param onLongClickItem 长按视频项回调
 * @param vm 播放列表 ViewModel（弹窗内需要直接观察 ViewModel StateFlow）
 * @param context Android Context
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistBottomSheet(
    listCode: String,
    onDismiss: () -> Unit,
    playListTitle: String,
    onClickItem: (String) -> Unit,
    onLongClickItem: (String, String) -> Unit,
    vm: MyPlayListViewModel,
    context: Context,
) {
    val playlistState by vm.playlistStateFlow.collectAsState()
    val playlist = playlistState.dataOrNull?.items?.hanimeInfo.orEmpty()
    val unknownError = stringResource(R.string.unknown_error)
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    if (listCode.isNotEmpty()) {
        vm.setListInfo(listCode, playListTitle)
    }

    val listInfo by vm.currentListInfo.collectAsState()
    val currentCode = listInfo?.first ?: ""
    val currentTitle = listInfo?.second ?: ""
    val savedScrollState = remember(currentCode, vm) {
        vm.getPlaylistSheetScrollState(currentCode)
    }
    val gridState = remember(currentCode) {
        LazyGridState(
            firstVisibleItemIndex = savedScrollState.firstVisibleItemIndex,
            firstVisibleItemScrollOffset = savedScrollState.firstVisibleItemScrollOffset,
        )
    }

    LaunchedEffect(currentCode) {
        if (currentCode.isNotEmpty()) {
            if (playlist.isEmpty()) {
                vm.refreshPlaylistItems(currentCode)
            }
        } else {
            GlobalToasts.show(unknownError, level = GlobalToasts.ToastLevel.ERROR)
        }
    }

    LaunchedEffect(Unit) { sheetState.show() }

    LaunchedEffect(gridState, currentCode) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                vm.updatePlaylistSheetScrollState(currentCode, index, offset)
            }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, dragHandle = null) {
        if (playlist.isEmpty() && playlistState is PageState.Loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (playlist.isEmpty() && playlistState is PageState.Error) {
            Box(Modifier
                .fillMaxSize()
                .height(200.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.load_failed_retry))
            }
        } else {
            AnimatedVisibility(visible = true, enter = fadeIn()) {
                PlaylistSheetContent(
                    gridState = gridState,
                    listCode = currentCode,
                    playlist = playlist,
                    onDismiss = onDismiss,
                    playListTitle = currentTitle,
                    playlistDesc = vm.playlistDesc,
                    playlistState = playlistState,
                    onClickItem = onClickItem,
                    onLongClickItem = onLongClickItem,
                    vm = vm,
                    context = context,
                )
                if (playlist.isEmpty()) {
                    EmptyContent(stringResource(R.string.empty_content))
                }
            }
        }
    }

    // 清单被删除后带动画收起弹层；提示由页面的 UiEffectHost 统一展示
    LaunchedEffect(vm) {
        vm.effects.filterIsInstance<PlaylistDeleted>().collect {
            sheetState.hide()
            onDismiss()
        }
    }
}

@Composable
private fun PlaylistSheetContent(
    gridState: LazyGridState,
    listCode: String,
    playlist: List<HanimeInfo>,
    onDismiss: () -> Unit,
    playListTitle: String,
    playlistDesc: StateFlow<String?>,
    playlistState: PageState<PagedList<MyListItems<HanimeInfo>>>,
    onClickItem: (String) -> Unit,
    onLongClickItem: (String, String) -> Unit,
    vm: MyPlayListViewModel,
    context: Context,
) {
    // 播放清单面板的对话框互斥，用一个 sealed 状态代替一组布尔
    var dialog by remember { mutableStateOf<PlaylistSheetDialog?>(null) }
    var selectionMode by remember(listCode) { mutableStateOf(false) }
    var selectedCodes by remember(listCode) { mutableStateOf<Set<String>>(emptySet()) }
    var qualityDialogVisible by remember(listCode) { mutableStateOf(false) }
    val desc by playlistDesc.collectAsState()
    val searchPagination = Preferences.searchPagination
    val scope = rememberCoroutineScope()
    val currentPlaylistCodes = remember(playlist) { playlist.map { it.videoCode }.toSet() }
    val allSelected = currentPlaylistCodes.isNotEmpty() && selectedCodes.size == currentPlaylistCodes.size

    LaunchedEffect(currentPlaylistCodes) {
        if (selectedCodes.isNotEmpty()) {
            selectedCodes = selectedCodes.intersect(currentPlaylistCodes)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(Modifier
            .fillMaxWidth()
            .height(240.dp)) {
            BottomSheetHandler()

            if (playlist.isNotEmpty()) {
                RetryableImage(
                    model = playlist.first().coverUrl,
                    contentDescription = playlist.first().title,
                    placeholder = painterResource(R.drawable.h_chan_loading),
                    error = painterResource(R.drawable.h_chan_load_failed),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                            ),
                            startY = 0f, endY = Float.POSITIVE_INFINITY
                        )
                    )
            )
            TopAppBar(
                title = { Text(playListTitle, color = Color.White) },
                colors = topAppBarColors(containerColor = Color.Transparent)
            )

            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Color.Transparent)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier
                        .weight(1f)
                        .padding(start = 8.dp)) {
                        Text(
                            desc ?: "",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = Color.White.copy(alpha = 0.8f)
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (selectionMode) {
                        Button(
                            onClick = {
                                selectedCodes = if (allSelected) {
                                    emptySet()
                                } else {
                                    playlist.map { it.videoCode }.toSet()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.85f)),
                            modifier = Modifier.height(40.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    if (allSelected) R.string.batch_download_deselect_all else R.string.select_all
                                ),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { qualityDialogVisible = true },
                            enabled = selectedCodes.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(40.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_baseline_download_24),
                                stringResource(R.string.batch_download),
                                tint = Color.White
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                selectionMode = false
                                selectedCodes = emptySet()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.7f)),
                            modifier = Modifier.size(40.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_baseline_close_24),
                                stringResource(R.string.cancel),
                                tint = Color.Black
                            )
                        }
                    } else {
                        if (playlist.isNotEmpty()) {
                            Button(
                                onClick = {
                                    selectionMode = true
                                    selectedCodes = emptySet()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier.size(40.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_baseline_download_24),
                                    stringResource(R.string.batch_download),
                                    tint = Color.White
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        Button(
                            onClick = { dialog = PlaylistSheetDialog.DeletePlaylistConfirm },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                            modifier = Modifier.size(40.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_baseline_delete_24),
                                stringResource(R.string.delete),
                                tint = Color.White
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { dialog = PlaylistSheetDialog.EditPlaylist },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.7f)),
                            modifier = Modifier.size(40.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.baseline_edit_24),
                                stringResource(R.string.edit),
                                tint = Color.Red
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val columns = maxOf(2, (maxWidth / VideoNormalCardMinWidth).toInt())

            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = VideoNormalCardMinWidth),
                contentPadding = PaddingValues(SpacingNormal),
                horizontalArrangement = Arrangement.spacedBy(SpacingNormal),
                verticalArrangement = Arrangement.spacedBy(SpacingNormal)
            ) {
                itemsIndexed(playlist) { index, item ->
                    val isSelected = item.videoCode in selectedCodes
                    Box {
                        VideoCardItem(
                            videoItem = item,
                            isHorizontalCard = true,
                            onClickVideosItem = { code ->
                                if (selectionMode) {
                                    selectedCodes = if (code in selectedCodes) {
                                        selectedCodes - code
                                    } else {
                                        selectedCodes + code
                                    }
                                } else {
                                    onClickItem(code)
                                }
                            },
                        ) { code, _ ->
                            if (selectionMode) {
                                selectedCodes = if (code in selectedCodes) {
                                    selectedCodes - code
                                } else {
                                    selectedCodes + code
                                }
                            } else {
                                item.playlistItemId?.let { itemId ->
                                    dialog = PlaylistSheetDialog.DeleteItemConfirm(itemId, item.title, index)
                                }
                            }
                        }
                        if (selectionMode) {
                            SelectableVideoCardOverlay(
                                selected = isSelected,
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                    }
                }

                val paged = playlistState.dataOrNull
                if (paged != null && paged.hasMore || playlistState.isLoadingNextPage) {
                    item(span = { GridItemSpan(columns) }) {
                        if (!searchPagination) {
                            LoadMoreFooter(
                                state = playlistState,
                                onRetry = { vm.loadMorePlaylistItems(listCode) },
                            )
                        }
                    }
                }

                if (playlist.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        if (searchPagination && paged != null) {
                            PaginationPager(
                                currentPage = paged.page.coerceAtLeast(1),
                                totalPages = paged.totalPages,
                                onPageSelected = { page ->
                                    vm.goToPlaylistPage(page, listCode)
                                    scope.launch { gridState.scrollToItem(0) }
                                },
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            gridState.LoadMoreEffect(playlistState, enabled = !searchPagination) {
                vm.loadMorePlaylistItems(listCode)
            }

            BatchQualityDialog(
                visible = qualityDialogVisible,
                selectedCount = selectedCodes.size,
                onConfirm = { quality ->
                    val targets = playlist.filter { it.videoCode in selectedCodes }
                    val appContext = context.applicationContext
                    qualityDialogVisible = false
                    selectionMode = false
                    selectedCodes = emptySet()
                    runWithDownloadPermissions(context, scope) {
                        BatchDownloadHelper.enqueueVideos(
                            context = appContext,
                            items = targets,
                            preferredQuality = quality,
                            autoGroupName = playListTitle.takeIf { it.isNotBlank() },
                        )
                    }
                },
                onDismiss = { qualityDialogVisible = false },
            )

            (dialog as? PlaylistSheetDialog.DeleteItemConfirm)?.let { (itemId, title, index) ->
                ConfirmDialog(
                    visible = true,
                    title = context.getString(R.string.delete_playlist),
                    message = context.getString(R.string.sure_to_delete_s, title),
                    confirmText = context.getString(R.string.confirm),
                    dismissText = context.getString(R.string.cancel),
                    onConfirm = {
                        vm.deleteFromPlaylist(
                            itemId,
                            index
                        ); dialog = null
                    },
                    onDismiss = { dialog = null },
                )
            }

            ConfirmDialog(
                visible = dialog == PlaylistSheetDialog.DeletePlaylistConfirm,
                title = context.getString(R.string.delete_the_playlist),
                message = context.getString(R.string.sure_to_delete),
                confirmText = context.getString(R.string.confirm),
                dismissText = context.getString(R.string.cancel),
                onConfirm = {
                    vm.modifyPlaylist(
                        listCode,
                        playListTitle,
                        desc.orEmpty(),
                        true
                    ); dialog = null
                },
                onDismiss = { dialog = null },
            )

            TextInputDialog(
                visible = dialog == PlaylistSheetDialog.EditPlaylist,
                title = context.getString(R.string.modify_title_or_desc),
                fields = listOf(
                    TextInputField(
                        label = context.getString(R.string.playlist_title),
                        initialValue = playListTitle,
                    ),
                    TextInputField(
                        label = context.getString(R.string.playlist_description),
                        initialValue = desc.orEmpty(),
                    ),
                ),
                confirmText = context.getString(R.string.confirm),
                dismissText = context.getString(R.string.cancel),
                onConfirm = { values ->
                    dialog = null
                    vm.modifyPlaylist(
                        listCode,
                        values.getOrElse(0) { playListTitle },
                        values.getOrElse(1) { desc.orEmpty() },
                        false
                    )
                },
                onDismiss = { dialog = null },
            )
        }
    }
}
