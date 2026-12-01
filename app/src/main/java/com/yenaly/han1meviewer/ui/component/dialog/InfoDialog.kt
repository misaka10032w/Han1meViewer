package com.yenaly.han1meviewer.ui.component.dialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview

/**
 * 单按钮提示对话框：标题 + 正文（或自定义 [content]）+ 确认。
 *
 * @param cancelable 为 false 时点外部 / 返回键不关闭
 * @param content 自定义正文（例如带图片的说明），非空时忽略 [message]；高度由 [DialogBody] 限制
 * @param onDismiss 点外部 / 返回键时的回调，默认与确认相同
 */
@Composable
fun InfoDialog(
    visible: Boolean,
    title: String,
    message: String? = null,
    confirmText: String = stringResource(R.string.confirm),
    cancelable: Boolean = true,
    content: (@Composable () -> Unit)? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit = onConfirm,
) {
    if (!visible) return
    // 须在父 composition 读，见 DialogBody
    val windowHeightPx = LocalWindowInfo.current.containerSize.height
    AlertDialog(
        onDismissRequest = { if (cancelable) onDismiss() },
        title = { Text(text = title) },
        // 自定义 content 自行决定滚动，不能再套一层 DialogBody
        text = content ?: message?.let { { DialogBody(windowHeightPx) { Text(text = it) } } },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = confirmText)
            }
        },
    )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun InfoDialogPreview() {
    ComponentPreview {
        InfoDialog(
            visible = true,
            title = "注意",
            message = "自定义镜像站地址不合法",
            onConfirm = {},
        )
    }
}
