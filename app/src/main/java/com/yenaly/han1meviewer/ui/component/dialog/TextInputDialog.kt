package com.yenaly.han1meviewer.ui.component.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.byValue
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldLabelScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview

/**
 * 文本输入对话框的一个字段。
 *
 * @param label 输入框标签，可为空（此时通常配合 [placeholder]）
 * @param placeholder 为空时的占位提示
 * @param readOnly 只读展示，例如不可修改的视频代码（密码字段固定单行且不可只读，忽略此项）
 * @param isPassword 密码输入：遮罩显示并切换到密码键盘
 * @param minLines 大于 1 时多行输入（密码字段忽略此项）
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
    // 须在父 composition 读，见 DialogBody
    val windowHeightPx = LocalWindowInfo.current.containerSize.height
    // 以 visible 作 key：每次显示都从初始值重新开始。字段里的 lambda 影响 data class 相等性，用初始值作另一个 key
    val states = remember(visible, fields.map { it.initialValue }) {
        fields.map { TextFieldState(it.initialValue) }
    }
    HanimeDialog(
        visible = visible,
        title = title,
        onDismiss = onDismiss,
        content = {
            DialogBody(windowHeightPx) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    fields.forEachIndexed { index, field ->
                        val state = states[index]
                        // label 参数带 TextFieldLabelScope 接收者，须按该类型声明；Compose 不会隐式补接收者
                        val label: (@Composable TextFieldLabelScope.() -> Unit)? =
                            field.label?.let { text -> { Text(text) } }
                        val placeholder: (@Composable () -> Unit)? =
                            field.placeholder?.let { text -> { Text(text) } }
                        val supportingText: (@Composable () -> Unit)? = field.maxChars?.let { max ->
                            { Text("${state.text.length}/$max") }
                        }
                        // 先按 inputFilter 过滤，再检查字数上限；超限时整体拒绝本次输入而非截断（与旧行为一致）
                        val inputTransformation = if (field.inputFilter == null && field.maxChars == null) {
                            null
                        } else {
                            InputTransformation.byValue { current, proposed ->
                                val filtered = field.inputFilter?.let { f -> proposed.filter(f) } ?: proposed
                                if (field.maxChars == null || filtered.length <= field.maxChars) filtered else current
                            }
                        }
                        if (field.isPassword) {
                            // 默认已关闭自动更正并使用密码键盘
                            OutlinedSecureTextField(
                                state = state,
                                modifier = Modifier.fillMaxWidth(),
                                enabled = enabled,
                                label = label,
                                placeholder = placeholder,
                                supportingText = supportingText,
                                inputTransformation = inputTransformation,
                            )
                        } else {
                            OutlinedTextField(
                                state = state,
                                modifier = Modifier.fillMaxWidth(),
                                enabled = enabled,
                                readOnly = field.readOnly,
                                label = label,
                                placeholder = placeholder,
                                supportingText = supportingText,
                                inputTransformation = inputTransformation,
                                lineLimits = if (field.keyboardType == KeyboardType.Number) {
                                    TextFieldLineLimits.SingleLine
                                } else {
                                    TextFieldLineLimits.MultiLine(minHeightInLines = field.minLines)
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = field.keyboardType),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(states.map { it.text.toString() }) },
                enabled = enabled && confirmEnabled(states.map { it.text.toString() }),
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
