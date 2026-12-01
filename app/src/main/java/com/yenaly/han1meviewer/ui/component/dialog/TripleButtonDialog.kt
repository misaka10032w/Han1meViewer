package com.yenaly.han1meviewer.ui.component.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview

/**
 * 通用三按钮对话框：正向（确认）/ 反向（取消）/ 中性（第三种操作，例如「转到官方」「重置」）。
 *
 * 任一按钮文案为 null 即不显示该按钮；[content] 为自定义正文（自行决定滚动），
 * 为空时展示 [message]。
 */
@Composable
fun TripleButtonDialog(
    visible: Boolean,
    title: String,
    message: String? = null,
    positiveText: String? = null,
    negativeText: String? = null,
    neutralText: String? = null,
    onPositive: () -> Unit = {},
    onNegative: () -> Unit = {},
    onNeutral: () -> Unit = {},
    onDismiss: () -> Unit,
    cancelable: Boolean = true,
    positiveEnabled: Boolean = true,
    content: (@Composable () -> Unit)? = null,
) {
    if (!visible) return
    val body: (@Composable () -> Unit) = content ?: message?.let { { Text(text = it) } } ?: {}

    AlertDialog(
        onDismissRequest = { if (cancelable) onDismiss() },
        title = { Text(title) },
        text = body,
        confirmButton = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                neutralText?.let { TextButton(onClick = onNeutral) { DialogButtonText(it) } }
                negativeText?.let { TextButton(onClick = onNegative) { DialogButtonText(it) } }
                positiveText?.let {
                    TextButton(onClick = onPositive, enabled = positiveEnabled) { DialogButtonText(it) }
                }
            }
        },
    )
}

@Composable
private fun DialogButtonText(text: String) {
    Text(
        text = text,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun TripleButtonDialogPreview() {
    ComponentPreview {
        TripleButtonDialog(
            visible = true,
            title = "这是标题",
            message = "这是信息",
            negativeText = "取消并关闭",
            neutralText = "恢复默认下载目录",
            positiveText = "选择自定义下载文件夹",
            onNegative = { },
            onNeutral = { },
            onPositive = { },
            onDismiss = { },
        )
    }
}
