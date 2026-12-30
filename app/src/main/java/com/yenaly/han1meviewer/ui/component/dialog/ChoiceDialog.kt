package com.yenaly.han1meviewer.ui.component.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.component.settings.SettingChoiceItem
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview

/**
 * 通用单选对话框。
 *
 * 默认点击选项就通过 [onSelect] 生效；如果提供 [onConfirm]，
 * 则 [onSelect] 只更新选中值，点击确认按钮后才执行 [onConfirm]。
 */
@Composable
fun ChoiceDialog(
    title: String,
    options: List<Pair<String, String>>,
    selectedValue: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    visible: Boolean = true,
    confirmText: String? = null,
    onConfirm: (() -> Unit)? = null,
) {
    HanimeDialog(
        visible = visible,
        title = title,
        onDismiss = onDismiss,
        content = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                options.forEach { (label, value) ->
                    SettingChoiceItem(
                        title = label,
                        selected = selectedValue == value,
                        onClick = { onSelect(value) },
                    )
                }
            }
        },
        confirmButton = {
            if (onConfirm != null) {
                TextButton(onClick = onConfirm) {
                    Text(confirmText ?: stringResource(R.string.confirm))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun ChoiceDialogPreview() {
    ComponentPreview {
        ChoiceDialog(
            title = "选择播放器",
            options = listOf("ExoPlayer" to "exo", "MPV" to "mpv"),
            selectedValue = "exo",
            onDismiss = {},
            onSelect = {},
            visible = true,
        )
    }
}
