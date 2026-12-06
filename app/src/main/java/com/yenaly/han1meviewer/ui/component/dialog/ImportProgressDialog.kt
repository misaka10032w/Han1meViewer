package com.yenaly.han1meviewer.ui.component.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R

/**
 * 导入已下载文件的进度弹窗：零按钮、不可取消，导入期间不提供任何关闭途径。
 *
 * @param currentName 正在处理的文件名，为 null 时不显示这一行
 * @param wavyProgress 为 true 时使用波浪进度条，否则使用普通进度条（保留两个页面原有的样式）
 */
@Composable
fun ImportProgressDialog(
    visible: Boolean,
    title: String,
    statusText: String,
    imported: Int,
    total: Int,
    currentName: String? = null,
    wavyProgress: Boolean = false,
) {
    val fraction = if (total > 0) imported.toFloat() / total else 0f
    val percent = if (total > 0) imported * 100 / total else 0
    ConfirmDialog(
        visible = visible,
        title = title,
        message = null,
        confirmText = null,
        dismissText = null,
        cancelable = false,
        onConfirm = {},
        onDismiss = {},
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = statusText)
                currentName?.let { name ->
                    Text(text = name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (wavyProgress) {
                    LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                }
                Text(text = stringResource(R.string.import_progress_format).format(imported, total, percent))
            }
        },
    )
}
