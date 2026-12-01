package com.yenaly.han1meviewer.ui.component.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview

/**
 * 文本输入对话框的一个字段。
 *
 * @param label 输入框标签，可为空（此时通常配合 [placeholder]）
 * @param placeholder 为空时的占位提示
 * @param readOnly 只读展示，例如不可修改的视频代码
 * @param isPassword 密码输入：遮罩显示并切换到密码键盘
 * @param minLines 大于 1 时多行输入
 * @param maxChars 最大字数，设置后右下角显示 `n/max` 计数
 * @param inputFilter 输入过滤，例如只允许数字 `{ it.isDigit() }`
 */
data class TextInputField(
    val label: String? = null,
    val initialValue: String = "",
    val keyboardType: KeyboardType = KeyboardType.Text,
    val placeholder: String? = null,
    val readOnly: Boolean = false,
    val isPassword: Boolean = false,
    val minLines: Int = 1,
    val maxChars: Int? = null,
    val inputFilter: ((Char) -> Boolean)? = null,
)

/**
 * 多字段文本输入对话框。字段过多时正文在 [DialogBody] 内滚动。
 *
 * @param enabled 为 false 时禁用所有输入框和按钮，例如提交中
 * @param confirmEnabled 根据当前输入决定确认按钮是否可用
 */
@Composable
fun TextInputDialog(
    visible: Boolean,
    title: String,
    fields: List<TextInputField>,
    confirmText: String,
    dismissText: String,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
    confirmEnabled: (List<String>) -> Boolean = { true },
) {
    if (!visible) return
    // 须在父 composition 读，见 DialogBody
    val windowHeightPx = LocalWindowInfo.current.containerSize.height
    // 字段里的 lambda 影响 data class 相等性，用初始值作 key
    val values = remember(fields.map { it.initialValue }) {
        mutableStateListOf<String>().apply { addAll(fields.map { it.initialValue }) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            DialogBody(windowHeightPx) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    fields.forEachIndexed { index, field ->
                        OutlinedTextField(
                            value = values[index],
                            onValueChange = { input ->
                                val filtered = if (field.inputFilter != null) {
                                    input.filter(field.inputFilter)
                                } else {
                                    input
                                }
                                if (field.maxChars == null || filtered.length <= field.maxChars) {
                                    values[index] = filtered
                                }
                            },
                            label = field.label?.let { text -> { Text(text) } },
                            placeholder = field.placeholder?.let { text -> { Text(text) } },
                            singleLine = field.keyboardType == KeyboardType.Number,
                            minLines = field.minLines,
                            readOnly = field.readOnly,
                            enabled = enabled,
                            visualTransformation = if (field.isPassword) {
                                PasswordVisualTransformation()
                            } else {
                                VisualTransformation.None
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = if (field.isPassword) KeyboardType.Password else field.keyboardType,
                            ),
                            supportingText = field.maxChars?.let { max ->
                                { Text("${values[index].length}/$max") }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(values.toList()) },
                enabled = enabled && confirmEnabled(values.toList()),
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = enabled) {
                Text(dismissText)
            }
        },
    )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun TextInputDialogPreview() {
    ComponentPreview {
        TextInputDialog(
            visible = true,
            title = "创建新清单",
            fields = listOf(
                TextInputField(label = "标题"),
                TextInputField(label = "介绍", minLines = 3, maxChars = 200, placeholder = "写点什么"),
                TextInputField(label = "密码", isPassword = true),
                TextInputField(label = "位置", keyboardType = KeyboardType.Number, inputFilter = { it.isDigit() }),
            ),
            confirmText = "确认",
            dismissText = "取消",
            onConfirm = {},
            onDismiss = {},
        )
    }
}
