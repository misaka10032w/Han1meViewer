package com.yenaly.han1meviewer.ui.component.dialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview

/**
 * 权限被永久拒绝后的引导对话框：说明 + 「前往设置」/「取消」。
 */
@Composable
fun PermissionSettingsDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    title: String = stringResource(R.string.permission_permanently_denied_title),
    message: String = stringResource(R.string.storage_permission_settings_message),
) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Text(text = message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = stringResource(R.string.go_to_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel))
            }
        },
    )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun PermissionSettingsDialogPreview() {
    ComponentPreview {
        PermissionSettingsDialog(
            visible = true,
            onDismiss = {},
            onConfirm = {},
        )
    }
}
