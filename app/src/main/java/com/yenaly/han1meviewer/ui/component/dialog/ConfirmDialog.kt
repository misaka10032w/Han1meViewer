package com.yenaly.han1meviewer.ui.component.dialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.tooling.preview.Preview
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview

/**
 * 确认对话框组件。
 *
 * 基于 Material3 AlertDialog 封装，控制显示隐藏和双按钮回调。
 *
 * @param visible 是否显示对话框
 * @param title 标题文本
 * @param message 内容文本，为 null 时不显示正文（例如只有标题的退出确认）
 * @param content 自定义正文（例如带图片的说明），非空时忽略 [message]
 * @param confirmText 确认按钮文本
 * @param dismissText 取消按钮文本
 * @param onConfirm 确认回调
 * @param onDismiss 取消回调
 * @param cancelable 为 false 时点外部 / 返回键不触发 [onDismiss]
 * @sample ConfirmDialogPreview
 */
@Composable
fun ConfirmDialog(
    visible: Boolean,
    title: String,
    message: String?,
    // 任一按钮文案为 null 时不显示该按钮，用于只有「取消」的选择列表类对话框
    confirmText: String?,
    dismissText: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancelable: Boolean = true,
    confirmEnabled: Boolean = true,
    content: (@Composable () -> Unit)? = null,
) {
    if (!visible) return
    // 须在父 composition 读，见 DialogBody
    val windowHeightPx = LocalWindowInfo.current.containerSize.height

    AlertDialog(
        onDismissRequest = { if (cancelable) onDismiss() },
        title = { Text(text = title) },
        // 自定义 content 自行决定滚动（多数已带 verticalScroll），不能再套一层 DialogBody，否则无限高约束崩溃
        text = content ?: message?.let { { DialogBody(windowHeightPx) { Text(text = it) } } },
        confirmButton = {
            confirmText?.let { TextButton(onClick = onConfirm, enabled = confirmEnabled) { Text(it) } }
        },
        dismissButton = {
            dismissText?.let { TextButton(onClick = onDismiss) { Text(it) } }
        },
    )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun ConfirmDialogPreview() {
    ComponentPreview {
        ConfirmDialog(
            visible = true,
            title = "删除历史记录",
            message = "确定要删除这条记录吗？",
            confirmText = "删除",
            dismissText = "取消",
            onConfirm = {},
            onDismiss = {},
        )
    }
}
