package com.yenaly.han1meviewer.ui.download

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.entity.download.VideoWithCategories
import com.yenaly.han1meviewer.logic.state.DownloadState
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.dialog.ImportProgressDialog
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.download.screen.DownloadScreen
import com.yenaly.han1meviewer.ui.download.model.DownloadEvent
import com.yenaly.han1meviewer.ui.download.viewmodel.DownloadViewModel
import com.yenaly.han1meviewer.util.file.SafFileManager
import com.yenaly.han1meviewer.util.file.SafFileManager.ImportFailureReason
import com.yenaly.han1meviewer.util.ext.application
import com.yenaly.han1meviewer.util.file.openDownloadedHanimeVideoLocally
import com.yenaly.han1meviewer.worker.HanimeDownloadManager

/** 下载页的对话框状态；同一时刻只会出现一个。 */
private sealed interface DownloadDialog {
    data class VideoNotExistConfirm(val video: VideoWithCategories) : DownloadDialog
    data class DeleteVideoConfirm(val video: VideoWithCategories) : DownloadDialog
    data object ImportDownloadedConfirm : DownloadDialog
    data class ImportResult(val result: SafFileManager.ImportResult) : DownloadDialog
}

@Composable
fun DownloadRouteScreen(
    onBack: () -> Unit,
    onNavigateToVideo: (String) -> Unit,
    onNavigateToLocalVideo: (String, String?) -> Unit,
) {
    val context = LocalContext.current
    val viewModel: DownloadViewModel = hiltViewModel()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    UiEffectHost(effects = viewModel.effects)
    // 本页对话框互斥，用一个 sealed 状态代替一组布尔；导入进度是独立的过程态
    var dialog by remember { mutableStateOf<DownloadDialog?>(null) }

    val selectCustomDirectory = stringResource(R.string.select_custom_directory)
    val groupNameEmpty = stringResource(R.string.group_name_empty)
    val permissionError = stringResource(R.string.permission_error)

    val handleEvent: (DownloadEvent) -> Unit = { event ->
        when (event) {
            is DownloadEvent.OnPauseAll -> HanimeDownloadManager.pauseAll(event.items)
            is DownloadEvent.OnResumeAll -> event.items.forEach { entity ->
                // 只恢复确实处于暂停/失败状态的任务；Queued/Unknown 已在调度队列中，
                // 重复 Resume 会打乱顺序，甚至重复创建任务。
                if (entity.state == DownloadState.Paused || entity.state == DownloadState.Failed) {
                    HanimeDownloadManager.resumeTask(entity)
                }
            }
            is DownloadEvent.OnPauseItem -> HanimeDownloadManager.stopTask(event.item)
            is DownloadEvent.OnResumeItem -> HanimeDownloadManager.resumeTask(event.item)
            is DownloadEvent.OnDeleteDownloadingItem -> HanimeDownloadManager.deleteTask(event.item)

            is DownloadEvent.OnImportDownloaded -> {
                if (!Preferences.safDownloadPath.isNullOrBlank() &&
                    !Preferences.isUsePrivateStorage && importState !is DownloadViewModel.ImportState.Running
                ) {
                    dialog = DownloadDialog.ImportDownloadedConfirm
                } else {
                    GlobalToasts.show(selectCustomDirectory, level = GlobalToasts.ToastLevel.WARNING)
                }
            }

            is DownloadEvent.OnOpenDownloadedVideo -> onNavigateToVideo(event.video.video.videoCode)
            is DownloadEvent.OnLocalPlayback -> onNavigateToLocalVideo(
                event.video.video.videoCode, event.video.video.videoUri
            )

            is DownloadEvent.OnExternalPlayback -> {
                context.openDownloadedHanimeVideoLocally(event.video.video.videoUri) {
                    dialog = DownloadDialog.VideoNotExistConfirm(event.video)
                }
            }

            is DownloadEvent.OnDeleteDownloadedVideo -> dialog = DownloadDialog.DeleteVideoConfirm(event.video)

            is DownloadEvent.OnMoveVideoGroup -> viewModel.updateVideoGroup(
                event.video.video.videoCode, event.groupId
            )

            is DownloadEvent.OnRenameGroup -> {
                viewModel.updateGroupName(event.groupId, event.newName)
            }

            is DownloadEvent.OnCreateGroup -> {
                if (event.name.isBlank()) {
                    GlobalToasts.show(groupNameEmpty, level = GlobalToasts.ToastLevel.WARNING)
                } else {
                    viewModel.createNewGroup(event.name)
                }
            }

            is DownloadEvent.OnDeleteGroup -> {
                viewModel.deleteGroup(event.group)
            }

            is DownloadEvent.OnBatchDelete -> {
                event.videos.forEach { video ->
                    viewModel.deleteDownload(video.video.videoCode)
                }
            }

            is DownloadEvent.OnBatchMoveGroup -> event.videos.forEach { video ->
                viewModel.updateVideoGroup(video.video.videoCode, event.groupId)
            }

            // 以下事件由 Screen 层自行处理，Route 不关心
            is DownloadEvent.OnToggleGroup,
            is DownloadEvent.OnCreateGroupDialogChange,
            is DownloadEvent.OnPageChange,
            is DownloadEvent.OnToggleMultiSelect,
            is DownloadEvent.OnToggleVideoSelection,
            is DownloadEvent.OnSelectAllCurrentGroup,
            is DownloadEvent.OnBatchMoveRequest -> Unit
        }
    }

    DownloadScreen(
        downloadingFlow = viewModel.loadAllDownloadingHanime(),
        downloadedFlow = viewModel.downloaded,
        downloadedGroupsFlow = viewModel.downloadedGroups,
        collapseDownloadedGroup = Preferences.collapseDownloadedGroup,
        onBack = onBack,
        onLoadDownloaded = {
            viewModel.loadAllDownloadedHanime(
                sortedBy = HanimeDownloadEntity.SortedBy.ID,
                ascending = false,
            )
        },
        onEvent = handleEvent,
    )

    ConfirmDialog(
        visible = dialog == DownloadDialog.ImportDownloadedConfirm,
        title = application.getString(R.string.read_download_dir_title),
        message = application.getString(R.string.read_download_dir_message),
        confirmText = application.getString(R.string.ok),
        dismissText = application.getString(R.string.cancel),
        onConfirm = {
            dialog = null
            viewModel.importDownloaded()
        },
        onDismiss = { dialog = null },
    )

    // 导入结束后：权限被拒或全部成功给提示，有失败项弹结果详情
    LaunchedEffect(importState) {
        val finished = importState as? DownloadViewModel.ImportState.Finished ?: return@LaunchedEffect
        if (finished.result == null) {
            GlobalToasts.show(permissionError, level = GlobalToasts.ToastLevel.ERROR)
        } else if (finished.result.failureCount == 0) {
            GlobalToasts.show(
                application.getString(R.string.import_success_count, finished.result.successCount),
                level = GlobalToasts.ToastLevel.SUCCESS,
            )
        } else {
            dialog = DownloadDialog.ImportResult(finished.result)
        }
        viewModel.consumeImportResult()
    }

    (importState as? DownloadViewModel.ImportState.Running)?.let { progress ->
        ImportProgressDialog(
            visible = true,
            title = stringResource(R.string.read_download_dir_title),
            statusText = stringResource(R.string.reading_download_dir),
            imported = progress.imported,
            total = progress.total,
            currentName = progress.currentName,
            wavyProgress = true,
        )
    }

    (dialog as? DownloadDialog.ImportResult)?.let { state ->
        val result = state.result
        ConfirmDialog(
            visible = true,
        title = stringResource(R.string.import_result_title),
        message = null,
        confirmText = stringResource(R.string.ok),
        dismissText = null,
        onConfirm = { dialog = null },
        onDismiss = { dialog = null },
        cancelable = true,
        content = {
            Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(stringResource(R.string.import_success_count, result.successCount))
                    if (result.failureCount > 0) {
                        Text(stringResource(R.string.import_fail_count, result.failureCount))
                        for ((name, reason) in result.failures) {
                            val reasonText = when (reason) {
                                ImportFailureReason.INVALID_FOLDER_NAME ->
                                    stringResource(R.string.import_fail_reason_invalid_name)
                                ImportFailureReason.MISSING_INFO_JSON ->
                                    stringResource(R.string.import_fail_reason_missing_info)
                                ImportFailureReason.MISSING_VIDEO ->
                                    stringResource(R.string.import_fail_reason_missing_video)
                                ImportFailureReason.IMPORT_EXCEPTION ->
                                    stringResource(R.string.import_fail_reason_exception)
                            }
                            Text("• ${name}（$reasonText）")
                        }
                        Text(stringResource(R.string.import_fail_suggestion))
                    }
                }
        },
    )
    }

    (dialog as? DownloadDialog.VideoNotExistConfirm)?.video?.let { video ->
        ConfirmDialog(
            visible = true,
            title = application.getString(R.string.video_not_exist),
            message = application.getString(R.string.video_deleted_sure_to_delete_item),
            confirmText = application.getString(R.string.delete),
            dismissText = application.getString(R.string.cancel),
            onConfirm = {
                viewModel.deleteDownloadHanimeBy(video.video.videoCode, video.video.quality)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
    }

    (dialog as? DownloadDialog.DeleteVideoConfirm)?.video?.let { video ->
        ConfirmDialog(
            visible = true,
            title = application.getString(R.string.sure_to_delete),
            message = application.getString(R.string.prepare_to_delete_s, video.video.title),
            confirmText = application.getString(R.string.confirm),
            dismissText = application.getString(R.string.cancel),
            onConfirm = {
                dialog = null
                viewModel.deleteDownload(video.video.videoCode)
            },
            onDismiss = { dialog = null },
        )
    }
}
