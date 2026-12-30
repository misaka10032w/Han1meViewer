package com.yenaly.han1meviewer.ui.download.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.VideoWithCategories
import com.yenaly.han1meviewer.logic.model.DownloadHeaderNode
import com.yenaly.han1meviewer.logic.model.DownloadItemNode
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyColumn
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview
import com.yenaly.han1meviewer.ui.component.preview.fakeDownloadedGroups
import com.yenaly.han1meviewer.ui.component.preview.fakeDownloadedNodes
import com.yenaly.han1meviewer.ui.download.model.DownloadEvent
import com.yenaly.han1meviewer.ui.download.model.DownloadUiState

/**
 * 已下载 Tab 页面（Content 层）。
 *
 * 接收 [DownloadUiState] + [DownloadEvent] 回调，支持多选批量移动和删除。
 *
 * @param uiState 页面 UI 状态
 * @param onEvent 用户交互事件回调
 */
@Composable
fun DownloadedScreen(
    uiState: DownloadUiState,
    listState: LazyListState,
    onEvent: (DownloadEvent) -> Unit,
) {
    var pendingRename by remember { mutableStateOf<DownloadHeaderNode?>(null) }
    var pendingMoveVideo by remember { mutableStateOf<VideoWithCategories?>(null) }
    var pendingBatchDeleteVideos by remember { mutableStateOf<List<VideoWithCategories>?>(null) }

    CreateGroupDialog(
        visible = uiState.showCreateGroupDialog,
        groups = uiState.displayGroups,
        onDismiss = { onEvent(DownloadEvent.OnCreateGroupDialogChange(false)) },
        onConfirm = {
            onEvent(DownloadEvent.OnCreateGroup(it))
            onEvent(DownloadEvent.OnCreateGroupDialogChange(false))
        },
        onDeleteGroup = { onEvent(DownloadEvent.OnDeleteGroup(it)) },
    )

    GroupRenameDialog(
        header = pendingRename,
        groups = uiState.displayGroups,
        onDismiss = { pendingRename = null },
        onConfirm = { header, newName ->
            uiState.displayGroups.find { it.id == header.groupId }?.let { group ->
                onEvent(DownloadEvent.OnRenameGroup(group.id, newName))
            }
            pendingRename = null
        },
        onDelete = { header ->
            uiState.displayGroups.find { it.id == header.groupId }
                ?.let { onEvent(DownloadEvent.OnDeleteGroup(it)) }
            pendingRename = null
        },
    )

    MoveGroupDialog(
        video = pendingMoveVideo,
        groups = uiState.displayGroups,
        onDismiss = { pendingMoveVideo = null },
        onConfirm = { video, groupId ->
            onEvent(DownloadEvent.OnMoveVideoGroup(video, groupId))
            pendingMoveVideo = null
        },
    )

    if (uiState.downloadedNodes.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyContent(
                hint = stringResource(R.string.empty_content),
                subHint = stringResource(R.string.downloaded),
            )
        }
        return
    }

    val listBottomPadding by animateDpAsState(
        targetValue = if (uiState.multiSelectMode) 72.dp else 8.dp,
        animationSpec = tween(220),
        label = "downloaded_list_bottom_padding",
    )
    val downloadedItems = remember(uiState.downloadedNodes) {
        uiState.downloadedNodes.filterIsInstance<DownloadItemNode>()
    }
    val selectedVideos = downloadedItems
        .filter { it.data.video.id in uiState.selectedVideoIds }
        .map { it.data }
    // 退出多选时会立即清空选中项，保留上一次的数量让操作区滑出时内容不闪动
    var retainedSelectedCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(uiState.multiSelectMode, selectedVideos.size) {
        if (uiState.multiSelectMode) retainedSelectedCount = selectedVideos.size
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(bottom = listBottomPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(uiState.downloadedNodes, key = {
                when (it) {
                    is DownloadHeaderNode -> "header-${it.groupId}"
                    is DownloadItemNode -> "item-${it.parentKey}-${it.data.video.id}"
                }
            }) { node ->
                when (node) {
                    is DownloadHeaderNode -> {
                        DownloadGroupHeader(
                            header = node,
                            onToggle = { onEvent(DownloadEvent.OnToggleGroup(node.groupId)) },
                            onRename = {
                                if (node.groupId == DownloadGroupEntity.DEFAULT_GROUP_ID) {
                                    // 默认分组不可重命名
                                } else if (!uiState.multiSelectMode) {
                                    pendingRename = node
                                }
                            },
                        )
                    }

                    is DownloadItemNode -> {
                        val videoId = node.data.video.id
                        val isSelected = videoId in uiState.selectedVideoIds
                        DownloadedVideoCard(
                            item = node.data,
                            onOpenVideo = {
                                if (!uiState.multiSelectMode) {
                                    onEvent(DownloadEvent.OnOpenDownloadedVideo(node.data))
                                }
                            },
                            onLocalPlayback = {
                                if (!uiState.multiSelectMode) {
                                    onEvent(DownloadEvent.OnLocalPlayback(node.data))
                                }
                            },
                            onExternalPlayback = {
                                if (!uiState.multiSelectMode) {
                                    onEvent(DownloadEvent.OnExternalPlayback(node.data))
                                }
                            },
                            onDeleteVideo = {
                                if (!uiState.multiSelectMode) {
                                    onEvent(DownloadEvent.OnDeleteDownloadedVideo(node.data))
                                }
                            },
                            onMoveGroup = {
                                if (!uiState.multiSelectMode) {
                                    pendingMoveVideo = node.data
                                }
                            },
                            isMultiSelect = uiState.multiSelectMode,
                            isSelected = isSelected,
                            onToggleSelect = {
                                onEvent(DownloadEvent.OnToggleVideoSelection(videoId))
                            },
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = uiState.multiSelectMode,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(animationSpec = tween(220)) { it } +
                    fadeIn(tween(180)),
            exit = slideOutVertically(animationSpec = tween(200)) { it } +
                    fadeOut(tween(120)),
        ) {
            BatchActionBar(
                selectedCount = if (uiState.multiSelectMode) {
                    selectedVideos.size
                } else {
                    retainedSelectedCount
                },
                totalCount = downloadedItems.size,
                onToggleSelectAll = {
                    if (uiState.multiSelectMode) {
                        if (selectedVideos.size == downloadedItems.size) {
                            downloadedItems.forEach {
                                onEvent(DownloadEvent.OnToggleVideoSelection(it.data.video.id))
                            }
                        } else {
                            downloadedItems
                                .filter { it.data.video.id !in uiState.selectedVideoIds }
                                .forEach {
                                    onEvent(DownloadEvent.OnToggleVideoSelection(it.data.video.id))
                                }
                        }
                    }
                },
                onDeleteSelected = {
                    if (uiState.multiSelectMode && selectedVideos.isNotEmpty()) {
                        pendingBatchDeleteVideos = selectedVideos
                    }
                },
                onMoveSelected = {
                    if (uiState.multiSelectMode && selectedVideos.isNotEmpty()) {
                        onEvent(DownloadEvent.OnBatchMoveRequest)
                    }
                },
            )
        }
    }

    pendingBatchDeleteVideos?.let { videos ->
        ConfirmDialog(
            visible = true,
            title = stringResource(R.string.delete),
            message = pluralStringResource(R.plurals.confirm_delete_videos, videos.size, videos.size),
            confirmText = stringResource(R.string.confirm),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                onEvent(DownloadEvent.OnBatchDelete(videos))
                pendingBatchDeleteVideos = null
            },
            onDismiss = { pendingBatchDeleteVideos = null },
        )
    }
}

@Composable
private fun BatchActionBar(
    selectedCount: Int,
    totalCount: Int,
    onToggleSelectAll: () -> Unit,
    onDeleteSelected: () -> Unit,
    onMoveSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAllSelected = selectedCount == totalCount
    val hasSelection = selectedCount > 0

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        shadowElevation = 12.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${selectedCount}/${totalCount}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onToggleSelectAll) {
                    Text(
                        text = if (isAllSelected) {
                            stringResource(R.string.deselect_all)
                        } else {
                            stringResource(R.string.select_all)
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                TextButton(
                    onClick = onMoveSelected,
                    enabled = hasSelection,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.move_group),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                TextButton(
                    onClick = onDeleteSelected,
                    enabled = hasSelection,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                        disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.delete),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (hasSelection) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun DownloadedScreenPreview() {
    ComponentPreview {
        DownloadedScreen(
            uiState = DownloadUiState(
                downloadedNodes = fakeDownloadedNodes,
                displayGroups = fakeDownloadedGroups,
                multiSelectMode = true,
            ),
            listState = rememberLazyListState(),
            onEvent = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun DownloadedScreenEmptyPreview() {
    ComponentPreview {
        DownloadedScreen(
            uiState = DownloadUiState(
                downloadedNodes = emptyList(),
                displayGroups = emptyList(),
            ),
            listState = rememberLazyListState(),
            onEvent = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun BatchActionBarPreview() {
    ComponentPreview {
        BatchActionBar(
            selectedCount = 10,
            totalCount = 19,
            onToggleSelectAll = { },
            onDeleteSelected = { },
            onMoveSelected = { }
        )
    }
}
