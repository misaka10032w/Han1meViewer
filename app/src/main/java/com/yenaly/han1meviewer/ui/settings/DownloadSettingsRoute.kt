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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.network.interceptor.SpeedLimitInterceptor
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.ui.activity.MainActivity
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.dialog.TripleButtonDialog
import com.yenaly.han1meviewer.ui.navigation.settings.toDownloadCountLimitPrettyString
import com.yenaly.han1meviewer.ui.navigation.settings.toDownloadSpeedPrettyString
import com.yenaly.han1meviewer.ui.settings.screen.DownloadSettingsScreen
import com.yenaly.han1meviewer.ui.settings.screen.DownloadSettingsUiState
import com.yenaly.han1meviewer.util.file.SafFileManager
import com.yenaly.han1meviewer.worker.HanimeDownloadManager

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
    val settings by AppDataStore.settings.state.collectAsStateWithLifecycle()
    // 本页对话框互斥，用一个 sealed 状态代替一组布尔；导入进度是独立的过程态
    var dialog by remember { mutableStateOf<DownloadDialog?>(null) }
    var importInProgress by remember { mutableStateOf(false) }
    var importMigrated by remember { mutableIntStateOf(0) }
    var importTotal by remember { mutableIntStateOf(0) }
    val uiState = remember(settings, context) { buildDownloadSettingsUiState(context) }

    val noDirectorySelected = stringResource(R.string.no_directory_selected)
    val storagePermissionDenied = stringResource(R.string.storage_permission_denied_toast)
    val defaultPathRestored = stringResource(R.string.default_path_restored)
    val noExportableFiles = stringResource(R.string.no_exportable_files)
    val permissionError = stringResource(R.string.permission_error)

    val openDirectoryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            SafFileManager.persistUriPermission(context, result.data)
            AppDataStore.settings.set { it.copy(download = it.download.copy(usePrivateStorage = false)) }
            GlobalToasts.show(resources.getString(R.string.directory_saved, result.data.toString()), level = GlobalToasts.ToastLevel.SUCCESS)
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
            if (!Preferences.isUsePrivateStorage &&
                !Preferences.safDownloadPath.isNullOrBlank() &&
                SafFileManager.checkSafPermissions(context)
            ) {
                dialog = DownloadDialog.ImportConfirm
            } else {
                dialog = DownloadDialog.ImportPathHint
            }
        },
        onDownloadCountLimitChange = { value ->
            AppDataStore.settings.set { it.copy(download = it.download.copy(countLimit = value)) }
            HanimeDownloadManager.maxConcurrentDownloadCount = value
        },
        onDownloadSpeedLimitChange = { value ->
            AppDataStore.settings.set { it.copy(download = it.download.copy(speedLimitIndex = value)) }
        },
        onDownloadAutoGroupChange = { checked ->
            AppDataStore.settings.set { it.copy(download = it.download.copy(autoGroup = checked)) }
        },
        onCollapseDownloadedGroupChange = { checked ->
            AppDataStore.settings.set { it.copy(download = it.download.copy(collapseDownloadedGroup = checked)) }
        },
    )

    if (!Preferences.isUsePrivateStorage) {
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
            AppDataStore.settings.set {
                it.copy(download = it.download.copy(usePrivateStorage = true, safTreeUri = null))
            }
            dialog = null
            GlobalToasts.show(defaultPathRestored, level = GlobalToasts.ToastLevel.SUCCESS)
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

private fun buildDownloadSettingsUiState(context: Context): DownloadSettingsUiState {
    val uri = SafFileManager.getSavedUri()
    val pathSummary = if (Preferences.isUsePrivateStorage) {
        context.getExternalFilesDir(null)?.absolutePath.orEmpty()
    } else {
        DocumentFile.fromTreeUri(
            context,
            uri ?: return DownloadSettingsUiState(
                downloadPathSummary = context.getString(R.string.unknown_error),
                downloadCountLimit = Preferences.downloadCountLimit,
                downloadCountLimitSummary = toDownloadCountLimitPrettyString(
                    context,
                    Preferences.downloadCountLimit
                ),
                downloadSpeedLimitIndex = Preferences.downloadSpeedLimitIndex,
                downloadSpeedLimitSummary = SpeedLimitInterceptor.SPEED_BYTES[Preferences.downloadSpeedLimitIndex]
                    .toDownloadSpeedPrettyString(context),
                downloadAutoGroup = Preferences.downloadAutoGroup,
                collapseDownloadedGroup = Preferences.collapseDownloadedGroup,
            )
        )?.name ?: uri.toString()
    }
    val speedIndex = Preferences.downloadSpeedLimitIndex
    return DownloadSettingsUiState(
        downloadPathSummary = pathSummary,
        downloadCountLimit = Preferences.downloadCountLimit,
        downloadCountLimitSummary = toDownloadCountLimitPrettyString(
            context,
            Preferences.downloadCountLimit
        ),
        downloadSpeedLimitIndex = speedIndex,
        downloadSpeedLimitSummary = SpeedLimitInterceptor.SPEED_BYTES[speedIndex]
            .toDownloadSpeedPrettyString(context),
        downloadAutoGroup = Preferences.downloadAutoGroup,
        collapseDownloadedGroup = Preferences.collapseDownloadedGroup,
    )
}
