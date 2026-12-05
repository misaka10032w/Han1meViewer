package com.yenaly.han1meviewer.ui.settings

import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.entity.HKeyframeEntity
import com.yenaly.han1meviewer.logic.entity.HKeyframeJson
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.navigation.settings.toPrettyCountdownRemindString
import com.yenaly.han1meviewer.ui.settings.screen.HKeyframeSettingsScreen
import com.yenaly.han1meviewer.ui.settings.screen.HKeyframeSettingsUiState
import com.yenaly.han1meviewer.ui.settings.screen.HKeyframesScreen
import com.yenaly.han1meviewer.ui.settings.screen.SharedHKeyframesScreen
import com.yenaly.han1meviewer.ui.settings.viewmodel.SettingsViewModel
import com.yenaly.han1meviewer.util.clip.copyToClipboard

@Composable
fun HKeyframesTopBarActions(onImportClick: () -> Unit) {
    FilledIconButton(onClick = onImportClick) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = stringResource(R.string.h_keyframes_import_shared),
        )
    }
}

@Composable
fun HKeyframesRouteScreen(
    onOpenVideo: (String) -> Unit,
    importDialogVisible: Boolean,
    onImportDialogDismiss: () -> Unit,
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    UiEffectHost(effects = viewModel.effects)
    val items by viewModel.loadAllHKeyframes()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var sharedHKeyframeEntity by remember { mutableStateOf<HKeyframeEntity?>(null) }

    val notDetected = stringResource(R.string.h_keyframes_shared_by_other_not_detected)
    val parseFailed = stringResource(R.string.import_fail_reason_exception)
    val copied = stringResource(R.string.copy_to_clipboard)

    if (importDialogVisible) {
        ImportSharedHKeyframeDialog(
            onDismiss = onImportDialogDismiss,
            onConfirm = { content ->
                when (val result = parseSharedHKeyframe(content)) {
                    is SharedHKeyframeParseResult.Success -> {
                        sharedHKeyframeEntity = result.entity
                        onImportDialogDismiss()
                    }

                    SharedHKeyframeParseResult.NotDetected ->
                        GlobalToasts.show(notDetected, level = GlobalToasts.ToastLevel.WARNING)

                    SharedHKeyframeParseResult.Failed ->
                        GlobalToasts.show(parseFailed, level = GlobalToasts.ToastLevel.ERROR)
                }
            },
        )
    }

    HKeyframesScreen(
        items = items,
        onOpenVideo = onOpenVideo,
        onDeleteEntity = { entity ->
            viewModel.deleteHKeyframes(entity)
        },
        onUpdateEntityTitle = { entity, newTitle ->
            viewModel.updateHKeyframes(entity.copy(title = newTitle))
        },
        onDeleteKeyframe = { videoCode, keyframe ->
            viewModel.removeHKeyframe(videoCode, keyframe)
        },
        onUpdateKeyframe = { videoCode, oldKeyframe, newKeyframe ->
            viewModel.modifyHKeyframe(videoCode, oldKeyframe, newKeyframe)
        },
        onCopyShareContent = {
            it.copyToClipboard()
            GlobalToasts.show(copied, level = GlobalToasts.ToastLevel.INFO)
        },
    )

    sharedHKeyframeEntity?.let { entity ->
        ConfirmDialog(
            visible = true,
            title = stringResource(R.string.h_keyframes_shared_by_other_detected),
            message = stringResource(
                R.string.shared_h_keyframe_detected_msg,
                entity.title,
                entity.videoCode,
                entity.keyframes.size,
            ).trimIndent(),
            confirmText = stringResource(R.string.confirm),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                viewModel.insertHKeyframes(entity.copy(lastModifiedTime = System.currentTimeMillis()))
                sharedHKeyframeEntity = null
            },
            onDismiss = { sharedHKeyframeEntity = null },
        )
    }
}

private val shareRegex = Regex(">>>(.+)<<<")

/** 解析他人分享的关键 H 帧：成功、没有分享串、有串但解析不了。 */
private sealed interface SharedHKeyframeParseResult {
    data class Success(val entity: HKeyframeEntity) : SharedHKeyframeParseResult
    data object NotDetected : SharedHKeyframeParseResult
    data object Failed : SharedHKeyframeParseResult
}

private fun parseSharedHKeyframe(content: String): SharedHKeyframeParseResult {
    val toBase64 = shareRegex.find(content)?.groupValues?.get(1)
        ?: return SharedHKeyframeParseResult.NotDetected
    return runCatching {
        val toJson = String(Base64.decode(toBase64.toByteArray(), Base64.DEFAULT))
        HKeyframeJson.decodeFromString<HKeyframeEntity>(toJson)
    }.fold(
        onSuccess = { SharedHKeyframeParseResult.Success(it) },
        onFailure = {
            Log.w("HKeyframes", "导入分享的关键 H 帧失败", it)
            SharedHKeyframeParseResult.Failed
        },
    )
}

@Composable
private fun ImportSharedHKeyframeDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var content by remember { mutableStateOf("") }
    ConfirmDialog(
        visible = true,
        title = stringResource(R.string.h_keyframes_import_shared),
        message = null,
        confirmText = stringResource(R.string.confirm),
        dismissText = stringResource(R.string.cancel),
        onConfirm = { onConfirm(content) },
        onDismiss = { onDismiss() },
        cancelable = true,
        content = {
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text(stringResource(R.string.h_keyframes_import_shared_hint)) },
            )
        },
    )
}

@Composable
fun SharedHKeyframesRouteScreen(
    onOpenVideo: (String) -> Unit,
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val items by viewModel.loadAllSharedHKeyframes()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    SharedHKeyframesScreen(
        items = items,
        onOpenVideo = onOpenVideo,
    )
}

@Composable
fun HKeyframeSettingsRouteScreen(
    onNavigateToHKeyframes: () -> Unit,
    onNavigateToSharedHKeyframes: () -> Unit,
) {
    val context = LocalContext.current
    val settings by AppDataStore.settings.state.collectAsStateWithLifecycle()
    val uiState = remember(settings, context) { buildHKeyframeSettingsUiState(context) }

    HKeyframeSettingsScreen(
        state = uiState,
        onHKeyframesEnableChange = { enabled ->
            AppDataStore.settings.set { it.copy(hKeyframe = it.hKeyframe.copy(enabled = enabled)) }
        },
        onOpenHKeyframeManage = onNavigateToHKeyframes,
        onSharedHKeyframesEnableChange = { enabled ->
            AppDataStore.settings.set { it.copy(hKeyframe = it.hKeyframe.copy(sharedEnabled = enabled)) }
        },
        onSharedHKeyframesUseFirstChange = { useFirst ->
            AppDataStore.settings.set { it.copy(hKeyframe = it.hKeyframe.copy(sharedUseFirst = useFirst)) }
        },
        onOpenSharedHKeyframeManage = onNavigateToSharedHKeyframes,
        onShowCommentWhenCountdownChange = { enabled ->
            AppDataStore.settings.set { it.copy(hKeyframe = it.hKeyframe.copy(showCommentWhenCountdown = enabled)) }
        },
        onWhenCountdownRemindChange = { seconds ->
            AppDataStore.settings.set { it.copy(hKeyframe = it.hKeyframe.copy(countdownRemindSec = seconds)) }
        },
    )
}

private fun buildHKeyframeSettingsUiState(context: Context): HKeyframeSettingsUiState {
    return HKeyframeSettingsUiState(
        hKeyframesEnable = Preferences.hKeyframesEnable,
        hKeyframesSummary = if (Preferences.hKeyframesEnable) {
            context.getString(R.string.h_keyframes_enable_tip)
        } else {
            context.getString(R.string.h_keyframes_disable_tip)
        },
        sharedHKeyframesEnable = Preferences.sharedHKeyframesEnable,
        sharedHKeyframesUseFirst = Preferences.sharedHKeyframesUseFirst,
        showCommentWhenCountdown = Preferences.showCommentWhenCountdown,
        whenCountdownRemind = Preferences.whenCountdownRemind / 1000,
        whenCountdownRemindSummary = toPrettyCountdownRemindString(
            context,
            Preferences.whenCountdownRemind / 1000
        ),
    )
}
