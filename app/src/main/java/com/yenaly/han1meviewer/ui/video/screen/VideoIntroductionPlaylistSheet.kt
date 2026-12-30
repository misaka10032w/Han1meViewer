package com.yenaly.han1meviewer.ui.video.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.ui.component.layout.BottomSheetHandler
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyColumn
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview
import com.yenaly.han1meviewer.ui.component.preview.fakeVideoIntroduction
import com.yenaly.han1meviewer.ui.component.settings.PawSwitch
import com.yenaly.han1meviewer.ui.library.screen.BatchQualityDialog
import com.yenaly.han1meviewer.ui.library.screen.runWithDownloadPermissions
import com.yenaly.han1meviewer.worker.BatchDownloadHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistBottomSheet(
    playlist: HanimeVideo.Playlist,
    autoPlayNext: Boolean,
    onAutoPlayNextChange: (Boolean) -> Unit,
    reverseSeriesOrder: Boolean,
    onReverseSeriesOrderChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onOpenVideo: (HanimeInfo) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playingIndex = remember(playlist.video) {
        playlist.video.indexOfFirst { it.isPlaying }.coerceAtLeast(0)
    }
    val uniqueCodes = remember(playlist.video) {
        playlist.video.map { it.videoCode }.distinct()
    }
    var selectionMode by remember(playlist) { mutableStateOf(false) }
    var selectedCodes by remember(playlist) { mutableStateOf<Set<String>>(emptySet()) }
    var qualityDialogVisible by remember(playlist) { mutableStateOf(false) }
    val allSelected = uniqueCodes.isNotEmpty() && selectedCodes.size == uniqueCodes.size

    BatchQualityDialog(
        visible = qualityDialogVisible,
        selectedCount = selectedCodes.size,
        onConfirm = { quality ->
            val targets = playlist.video
                .distinctBy { it.videoCode }
                .filter { it.videoCode in selectedCodes }
            val appContext = context.applicationContext
            val groupName = playlist.playlistName?.takeIf { it.isNotBlank() }
            qualityDialogVisible = false
            selectionMode = false
            selectedCodes = emptySet()
            runWithDownloadPermissions(context, scope) {
                BatchDownloadHelper.enqueueVideos(
                    context = appContext,
                    items = targets,
                    preferredQuality = quality,
                    autoGroupName = groupName,
                )
            }
        },
        onDismiss = { qualityDialogVisible = false },
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetHandler() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            PlaylistBottomSheetHeader(
                playlistName = playlist.playlistName,
                videoCount = playlist.video.size,
                selectionMode = selectionMode,
                selectedCount = selectedCodes.size,
                allSelected = allSelected,
                autoPlayNext = autoPlayNext,
                onAutoPlayNextChange = onAutoPlayNextChange,
                reverseSeriesOrder = reverseSeriesOrder,
                onReverseSeriesOrderChange = onReverseSeriesOrderChange,
                onToggleSelectAll = {
                    selectedCodes = if (allSelected) emptySet() else uniqueCodes.toSet()
                },
                onDownloadSelected = { qualityDialogVisible = true },
                onEnterSelectionMode = {
                    selectionMode = true
                    selectedCodes = emptySet()
                },
                onExitSelectionMode = {
                    selectionMode = false
                    selectedCodes = emptySet()
                },
            )

            val listState = remember(playlist, playingIndex) {
                LazyListState(firstVisibleItemIndex = playingIndex)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(playlist.video, key = { it.videoCode }) { item ->
                    val isSelected = item.videoCode in selectedCodes
                    val toggleSelect = {
                        selectedCodes = if (isSelected) {
                            selectedCodes - item.videoCode
                        } else {
                            selectedCodes + item.videoCode
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    selectionMode && isSelected ->
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    item.isPlaying ->
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    else ->
                                        MaterialTheme.colorScheme.surface
                                }
                            )
                            .combinedClickable(
                                enabled = selectionMode || !item.isPlaying,
                                onClick = {
                                    if (selectionMode) toggleSelect() else onOpenVideo(item)
                                },
                                onLongClick = {
                                    if (!selectionMode) {
                                        selectionMode = true
                                        selectedCodes = setOf(item.videoCode)
                                    } else {
                                        toggleSelect()
                                    }
                                },
                            )
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AnimatedVisibility(
                            visible = selectionMode,
                            enter = fadeIn(tween(180)) +
                                    expandHorizontally(tween(180)),
                            exit = fadeOut(tween(120)) +
                                    shrinkHorizontally(tween(120)),
                        ) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { toggleSelect() },
                                modifier = Modifier.padding(end = 10.dp),
                            )
                        }
                        AsyncImage(
                            model = item.coverUrl,
                            contentDescription = item.title,
                            modifier = Modifier
                                .width(100.dp)
                                .height(66.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop,
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 10.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (item.isPlaying) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.currentArtist.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.isPlaying) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.duration.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.isPlaying) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.views.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.isPlaying) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.uploadTime.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.isPlaying) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (item.isPlaying) {
                            Text(
                                text = stringResource(R.string.now_playing),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 10.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun PlaylistBottomSheetHeader(
    playlistName: String?,
    videoCount: Int,
    selectionMode: Boolean,
    selectedCount: Int,
    allSelected: Boolean,
    autoPlayNext: Boolean,
    onAutoPlayNextChange: (Boolean) -> Unit,
    reverseSeriesOrder: Boolean,
    onReverseSeriesOrderChange: (Boolean) -> Unit,
    onToggleSelectAll: () -> Unit,
    onDownloadSelected: () -> Unit,
    onEnterSelectionMode: () -> Unit,
    onExitSelectionMode: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 标题和操作区域
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 标题
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedContent(
                    targetState = selectionMode,
                    transitionSpec = {
                        (fadeIn(tween(180)) +
                                slideInVertically { it / 4 }) togetherWith
                                (fadeOut(tween(120)) +
                                        slideOutVertically { -it / 4 })
                    },
                    label = "playlist_header_title",
                ) { selecting ->
                    Text(
                        text = if (selecting) {
                            stringResource(
                                R.string.batch_download_selected,
                                selectedCount,
                            )
                        } else {
                            stringResource(R.string.series_video)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                AnimatedVisibility(
                    visible = !selectionMode,
                    enter = fadeIn(tween(180)) +
                            scaleIn(
                                initialScale = 0.8f,
                                animationSpec = tween(180),
                            ),
                    exit = fadeOut(tween(100)) +
                            scaleOut(
                                targetScale = 0.8f,
                                animationSpec = tween(100),
                            ),
                ) {
                    Surface(
                        color = colors.secondaryContainer,
                        shape = CircleShape,
                    ) {
                        Text(
                            text = videoCount.toString(),
                            modifier = Modifier.padding(
                                horizontal = 9.dp,
                                vertical = 3.dp,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSecondaryContainer,
                        )
                    }
                }
            }

            // 操作按钮
            AnimatedContent(
                targetState = selectionMode,
                transitionSpec = {
                    (fadeIn(tween(180)) +
                            scaleIn(
                                initialScale = 0.9f,
                                animationSpec = tween(180),
                            )) togetherWith
                            (fadeOut(tween(100)) +
                                    scaleOut(
                                        targetScale = 0.9f,
                                        animationSpec = tween(100),
                                    ))
                },
                label = "playlist_header_actions",
            ) { selecting ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (selecting) {
                        TextButton(
                            onClick = onToggleSelectAll,
                        ) {
                            Text(
                                text = stringResource(
                                    if (allSelected) {
                                        R.string.batch_download_deselect_all
                                    } else {
                                        R.string.select_all
                                    }
                                ),
                            )
                        }

                        FilledIconButton(
                            onClick = onDownloadSelected,
                            enabled = selectedCount > 0,
                        ) {
                            Icon(
                                painter = painterResource(
                                    R.drawable.ic_baseline_download_24,
                                ),
                                contentDescription = stringResource(
                                    R.string.batch_download,
                                ),
                            )
                        }

                        FilledTonalIconButton(
                            onClick = onExitSelectionMode,
                        ) {
                            Icon(
                                painter = painterResource(
                                    R.drawable.ic_baseline_close_24,
                                ),
                                contentDescription = stringResource(
                                    R.string.cancel,
                                ),
                            )
                        }
                    } else if (videoCount > 0) {
                        FilledTonalIconButton(
                            onClick = onEnterSelectionMode,
                        ) {
                            Icon(
                                painter = painterResource(
                                    R.drawable.ic_baseline_download_24,
                                ),
                                contentDescription = stringResource(
                                    R.string.batch_download,
                                ),
                            )
                        }
                    }
                }
            }
        }

        // 播放列表名称
        Text(
            text = playlistName.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        // 播放设置
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PlaylistSwitch(
                label = stringResource(R.string.reverse_series_order),
                checked = reverseSeriesOrder,
                onCheckedChange = onReverseSeriesOrderChange,
            )

            PlaylistSwitch(
                label = stringResource(R.string.auto_play_next),
                checked = autoPlayNext,
                onCheckedChange = onAutoPlayNextChange,
            )
        }
    }
}

@Composable
private fun PlaylistSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
                interactionSource = interactionSource,
                indication = null,
            )
            .minimumInteractiveComponentSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PawSwitch(checked = checked, onCheckedChange = null)
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 240)
@Composable
private fun PlaylistBottomSheetHeaderPreview() {
    val playlist = fakeVideoIntroduction.playlist ?: return
    ComponentPreview {
        PlaylistBottomSheetHeader(
            playlistName = playlist.playlistName,
            videoCount = playlist.video.size,
            selectionMode = false,
            selectedCount = 0,
            allSelected = false,
            autoPlayNext = true,
            onAutoPlayNextChange = {},
            reverseSeriesOrder = false,
            onReverseSeriesOrderChange = {},
            onToggleSelectAll = {},
            onDownloadSelected = {},
            onEnterSelectionMode = {},
            onExitSelectionMode = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 240)
@Composable
private fun PlaylistBottomSheetHeaderSelectionPreview() {
    val playlist = fakeVideoIntroduction.playlist ?: return
    ComponentPreview {
        PlaylistBottomSheetHeader(
            playlistName = playlist.playlistName,
            videoCount = playlist.video.size,
            selectionMode = true,
            selectedCount = 2,
            allSelected = false,
            autoPlayNext = true,
            onAutoPlayNextChange = {},
            reverseSeriesOrder = false,
            onReverseSeriesOrderChange = {},
            onToggleSelectAll = {},
            onDownloadSelected = {},
            onEnterSelectionMode = {},
            onExitSelectionMode = {},
        )
    }
}
