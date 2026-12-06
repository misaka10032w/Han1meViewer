package com.yenaly.han1meviewer.ui.component.dialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalWindowInfo

/**
 * 对话框原语：可见性、标题、正文的滚动上限与关闭行为只在这里实现，
 * ConfirmDialog 等薄对话框把各自的正文和按钮委托给它。
 *
 * [message] 与 [content] 二选一：文字正文套 [DialogBody]，超高时在内部滚动；
 * 自定义 [content] 自行决定滚动，不能再套一层 DialogBody，否则无限高约束崩溃。
 *
 * @param cancelable 为 false 时点外部 / 返回键不触发 [onDismiss]
 */
@Composable
internal fun HanimeDialog(
    visible: Boolean,
    title: String,
    onDismiss: () -> Unit,
    cancelable: Boolean = true,
    message: String? = null,
    content: (@Composable () -> Unit)? = null,
    confirmButton: @Composable () -> Unit = {},
    dismissButton: @Composable () -> Unit = {},
) {
    if (!visible) return
    // 须在父 composition 读，见 DialogBody
    val windowHeightPx = LocalWindowInfo.current.containerSize.height

    AlertDialog(
        onDismissRequest = { if (cancelable) onDismiss() },
        title = { Text(text = title) },
        text = content ?: message?.let { { DialogBody(windowHeightPx) { Text(text = it) } } },
        confirmButton = confirmButton,
        dismissButton = dismissButton,
    )
}
