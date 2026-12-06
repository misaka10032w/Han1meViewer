package com.yenaly.han1meviewer.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.network.interceptor.SpeedLimitInterceptor
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import com.yenaly.han1meviewer.ui.activity.MainActivity
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.component.dialog.TripleButtonDialog
import com.yenaly.han1meviewer.ui.navigation.settings.toDownloadCountLimitPrettyString
import com.yenaly.han1meviewer.ui.navigation.settings.toDownloadSpeedPrettyString
import com.yenaly.han1meviewer.ui.settings.screen.DownloadSettingsScreen
import com.yenaly.han1meviewer.ui.settings.screen.DownloadSettingsUiState
import com.yenaly.han1meviewer.ui.settings.viewmodel.DownloadSettingsViewModel
import com.yenaly.han1meviewer.util.file.SafFileManager

/** 下载设置页的对话框状态；同一时刻只会出现一个。 */
private sealed interface DownloadDialog {
    data object DownloadPath : DownloadDialog
    data object RestoreDefaultConfirm : DownloadDialog
    data object StoragePermission : DownloadDialog
    data object ImportConfirm : DownloadDialog
    data object ImportPathHint : DownloadDialog
}

@Composable
fun DownloadSettingsRouteScreen(
    activity: MainActivity,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val viewModel: DownloadSettingsViewModel = hiltViewModel()
    UiEffectHost(effects = viewModel.effects)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    // 本页对话框互斥，用一个 sealed 状态代替一组布尔；导入进度是独立的过程态
    var dialog by remember { mutableStateOf<DownloadDialog?>(null) }
    var importInProgress by remember { mutableStateOf(false) }
    var importMigrated by remember { mutableIntStateOf(0) }
    var importTotal by remember { mutableIntStateOf(0) }
    val uiState = remember(settings, context) { buildDownloadSettingsUiState(settings, context) }

    val noDirectorySelected = stringResource(R.string.no_directory_selected)
    val storagePermissionDenied = stringResource(R.string.storage_permission_denied_toast)
    val noExportableFiles = stringResource(R.string.no_exportable_files)
    val permissionError = stringResource(R.string.permission_error)

    val openDirectoryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            viewModel.useSafDirectory(result.data)
        } else {
            GlobalToasts.show(noDirectorySelected, level = GlobalToasts.ToastLevel.INFO)
        }
    }

    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) return@rememberLauncherForActivityResult
        val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (activity.shouldShowRequestPermissionRationale(permission)) {
            GlobalToasts.show(storagePermissionDenied, level = GlobalToasts.ToastLevel.WARNING)
        } else {
            dialog = DownloadDialog.StoragePermission
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
            if (ContextCompat.checkSelfPermission(
                    context,
                    permission
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermission.launch(permission)
            }
        }
    }

    DownloadSettingsScreen(
        state = uiState,
        maxDownloadCountLimit = 10,
        maxDownloadSpeedLimitIndex = SpeedLimitInterceptor.SPEED_BYTES.lastIndex,
        onOpenDownloadPath = { dialog = DownloadDialog.DownloadPath },
        onRestoreDefaultPath = { },
        onImportDownloadedFiles = {
            dialog = if (!settings.download.usePrivateStorage &&
                !settings.download.safTreeUri.isNullOrBlank() &&
                SafFileManager.checkSafPermissions(context)
            ) {
                DownloadDialog.ImportConfirm
            } else {
                DownloadDialog.ImportPathHint
            }
        },
        onDownloadCountLimitChange = viewModel::setCountLimit,
        onDownloadSpeedLimitChange = viewModel::setSpeedLimitIndex,
        onDownloadAutoGroupChange = viewModel::setAutoGroup,
        onCollapseDownloadedGroupChange = viewModel::setCollapseDownloadedGroup,
    )

    if (!settings.download.usePrivateStorage) {
        TripleButtonDialog(
            visible = dialog == DownloadDialog.DownloadPath,
            title = stringResource(R.string.select_download_folder),
            message = stringResource(R.string.select_folder_message),
            negativeText = stringResource(R.string.cancel),
            neutralText = stringResource(R.string.restore_default_path),
            positiveText = stringResource(R.string.ok),
            onNegative = { dialog = null },
            onNeutral = {
                dialog = null
                dialog = DownloadDialog.RestoreDefaultConfirm
            },
            onPositive = {
                dialog = null
                openDirectoryPicker.launch(SafFileManager.buildOpenDirectoryIntent())
            },
            onDismiss = { dialog = null },
        )
    } else {
        ConfirmDialog(
            visible = dialog == DownloadDialog.DownloadPath,
            title = stringResource(R.string.select_download_folder),
            message = stringResource(R.string.select_folder_message),
            confirmText = stringResource(R.string.ok),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                dialog = null
                openDirectoryPicker.launch(SafFileManager.buildOpenDirectoryIntent())
            },
            onDismiss = { dialog = null },
        )
    }

    ConfirmDialog(
        visible = dialog == DownloadDialog.RestoreDefaultConfirm,
        title = stringResource(R.string.restore_default_path),
        message = stringResource(R.string.restore_default_message),
        confirmText = stringResource(R.string.ok),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            viewModel.restoreDefaultPath()
            dialog = null
        },
        onDismiss = { dialog = null },
    )

    ConfirmDialog(
        visible = dialog == DownloadDialog.StoragePermission,
        title = stringResource(R.string.permission_permanently_denied_title),
        message = stringResource(R.string.storage_permission_settings_message),
        confirmText = stringResource(R.string.go_to_settings),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            dialog = null
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = "package:${context.packageName}".toUri()
            }
            context.startActivity(intent)
        },
        onDismiss = { dialog = null },
    )

    ConfirmDialog(
        visible = dialog == DownloadDialog.ImportConfirm,
        title = stringResource(R.string.confirm_import),
        message = stringResource(R.string.import_warning),
        confirmText = stringResource(R.string.ok),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            dialog = null
            importInProgress = true
            importMigrated = 0
            importTotal = 0
            SafFileManager.migratePrivateToSaf(context) { migrated, total ->
                when (total) {
                    0 -> {
                        importInProgress = false
                        GlobalToasts.show(noExportableFiles, level = GlobalToasts.ToastLevel.INFO)
                    }

                    -1 -> {
                        importInProgress = false
                        GlobalToasts.show(permissionError, level = GlobalToasts.ToastLevel.ERROR)
                    }

                    else -> {
                        importMigrated = migrated
                        importTotal = total
                        if (migrated == total) {
                            importInProgress = false
                            GlobalToasts.show(resources.getString(R.string.import_complete, total), level = GlobalToasts.ToastLevel.SUCCESS)
                        }
                    }
                }
            }
        },
        onDismiss = { dialog = null },
    )

    if (dialog == DownloadDialog.ImportPathHint) {
        ConfirmDialog(
            visible = true,
        title = stringResource(R.string.specify_path_first),
        message = null,
        confirmText = stringResource(R.string.understood),
        dismissText = null,
        onConfirm = { dialog = null },
        onDismiss = { dialog = null },
        cancelable = true,
        content = {
            Text(stringResource(R.string.path_permission_message))
        },
    )
    }

    if (importInProgress) {
        // 不可交互的进度弹窗（无按钮、不可取消），对话框原语均带确认按钮，故直接使用 AlertDialog
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.import_progress)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.importing))
                    LinearProgressIndicator(
                        progress = {
                            if (importTotal > 0) importMigrated.toFloat() / importTotal else 0f
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val percent = if (importTotal > 0) importMigrated * 100 / importTotal else 0
                    Text(
                        stringResource(R.string.import_progress_format)
                            .format(importMigrated, importTotal, percent)
                    )
                }
            },
            confirmButton = {},
        )
    }
}

private fun buildDownloadSettingsUiState(settings: AppSettings, context: Context): DownloadSettingsUiState {
    val download = settings.download
    val speedIndex = download.speedLimitIndex
    // 路径摘要：私有存储显示应用的外部私有目录，公共存储显示用户选定目录的名称
    val uri = download.safTreeUri
    val pathSummary = when {
        download.usePrivateStorage -> context.getExternalFilesDir(null)?.absolutePath.orEmpty()
        uri == null -> context.getString(R.string.unknown_error)
        else -> DocumentFile.fromTreeUri(context, uri.toUri())?.name ?: uri
    }
    return DownloadSettingsUiState(
        downloadPathSummary = pathSummary,
        downloadCountLimit = download.countLimit,
        downloadCountLimitSummary = toDownloadCountLimitPrettyString(context, download.countLimit),
        downloadSpeedLimitIndex = speedIndex,
        downloadSpeedLimitSummary = SpeedLimitInterceptor.SPEED_BYTES[speedIndex]
            .toDownloadSpeedPrettyString(context),
        downloadAutoGroup = download.autoGroup,
        collapseDownloadedGroup = download.collapseDownloadedGroup,
    )
}
