package com.yenaly.han1meviewer.ui.component.text

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow

/**
 * 让 state-based 文本框的 [TextFieldState] 与父级提升的 `String` 值保持双向同步。
 *
 * Compose 1.13 起 `BasicTextField(value, onValueChange)` 风格已弃用，但很多调用方的状态仍以
 * `String` 形式提升在 ViewModel / 父组合项里。此函数在二者之间桥接：
 *
 * - **用户输入 → 父级**：监听 [TextFieldState.text]，变化时回调 [onValueChange]。
 * - **父级 → 输入框**：[value] 与输入框当前内容不一致时写回输入框，光标置于末尾
 *   （典型场景：清空按钮、历史记录回填、步进按钮改值）。
 *
 * 用户输入引起的 [onValueChange] 回传到父级后，[value] 与输入框内容一致，不会再次写回，
 * 因此光标位置在输入过程中得以保留。[value] 只作为初值和"外部改值"的来源，
 * 不会在每次重组时重置输入框。
 *
 * 若 [onValueChange] 对传入的文本做了修改（如 trim），父级的值视为最终结果并写回输入框，
 * 与旧的受控组件语义一致。
 */
@Composable
fun rememberSyncedTextFieldState(
    value: String,
    onValueChange: (String) -> Unit,
): TextFieldState {
    val state = rememberTextFieldState(value)
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)

    // 用户输入 → 父级
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .collect { text ->
                if (text != currentValue) currentOnValueChange(text)
            }
    }
    // 父级 → 输入框（仅当差异不是由用户输入造成的）
    LaunchedEffect(value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    return state
}
