package com.yenaly.han1meviewer.ui.library.screen

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.base.PermissionRequester
import com.yenaly.han1meviewer.logic.model.HanimeResolution
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.util.net.requestPostNotificationPermission
import com.yenaly.han1meviewer.worker.BatchDownloadHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 复用应用现有的存储权限（API 27–28 的 WRITE_EXTERNAL_STORAGE）与通知权限检查流程。
 * 权限弹窗等待在调用方 UI 协程中进行，避免阻塞后台队列状态锁。
 */
fun runWithDownloadPermissions(
    context: Context,
    scope: CoroutineScope,
    onGranted: () -> Unit,
) {
    val requester = context as? PermissionRequester
    val proceedWithNotification = {
        scope.launch {
            context.requestPostNotificationPermission()
            onGranted()
        }
        Unit
    }
    if (requester == null) {
        proceedWithNotification()
        return
    }
    requester.requestStoragePermission(
        onGranted = proceedWithNotification,
        onDenied = {
            GlobalToasts.show(
                context.getString(R.string.storage_permission_denied_toast),
                level = GlobalToasts.ToastLevel.WARNING,
            )
        },
        onPermanentlyDenied = {
            GlobalToasts.show(
                context.getString(R.string.storage_permission_denied_toast),
                level = GlobalToasts.ToastLevel.WARNING,
            )
        },
    )
}

/**
 * 多选模式下覆盖在视频卡片上的选中遮罩与勾选角标。
 */
@Composable
fun SelectableVideoCardOverlay(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) primary.copy(alpha = 0.22f)
                else Color.Black.copy(alpha = 0.12f)
            )
            .then(
                if (selected) Modifier.border(2.dp, primary, RoundedCornerShape(12.dp))
                else Modifier
            )
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_baseline_check_circle_24),
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(26.dp),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .border(2.dp, Color.White, CircleShape),
            )
        }
    }
}

/**
 * 批量下载画质选择弹窗。
 */
@Composable
fun BatchQualityDialog(
    visible: Boolean,
    selectedCount: Int,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return

    val options = remember {
        listOf(BatchDownloadHelper.QUALITY_HIGHEST) + HanimeResolution.QUALITY_OPTIONS.reversed()
    }
    var selectedQuality by remember { mutableStateOf(BatchDownloadHelper.QUALITY_HIGHEST) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.batch_download_quality_title, selectedCount))
        },
        text = {
            Column {
                options.forEach { option ->
                    val label = if (option == BatchDownloadHelper.QUALITY_HIGHEST) {
                        stringResource(R.string.batch_download_quality_highest)
                    } else {
                        option
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedQuality = option }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                    ) {
                        RadioButton(
                            selected = selectedQuality == option,
                            onClick = { selectedQuality = option },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selectedQuality) }) {
                Text(text = stringResource(R.string.batch_download_start))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel))
            }
        },
    )
}
