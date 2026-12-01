package com.yenaly.han1meviewer.ui.component.feedback

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Duration.Companion.milliseconds

/**
 * 带且只带一个操作的底部提示（如"检测到剪贴板中的影片链接 → 进入"）。
 *
 * - 与 [GlobalToasts] 同一视觉家族（[ToastCard]），区别是卡片可触摸、带操作按钮；
 * - 单槽：新提示替换旧提示；点操作或超时即消失；
 * - 由非焦点 [Popup] 承载，卡片外区域的触摸穿透到底层界面。
 *
 * 只允许页面层调用；ViewModel 需要此类提示时应发 `UiEffect.ActionPrompt`，由页面收集后转交这里。
 */
object ActionPrompts {

    const val LONG_DURATION_MILLIS = 5_000L

    data class Prompt(
        val message: String,
        val actionLabel: String,
        val onAction: () -> Unit,
        val durationMillis: Long = LONG_DURATION_MILLIS,
    )

    private val _prompt = MutableStateFlow<Prompt?>(null)
    val prompt: StateFlow<Prompt?> = _prompt.asStateFlow()

    fun show(
        message: String,
        actionLabel: String,
        durationMillis: Long = LONG_DURATION_MILLIS,
        onAction: () -> Unit,
    ) {
        require(message.isNotBlank() && actionLabel.isNotBlank()) { "ActionPrompts 必须同时带文案与操作" }
        _prompt.value = Prompt(message, actionLabel, onAction, durationMillis)
    }

    fun dismiss() {
        _prompt.value = null
    }

    /** 取走当前提示并清空槽位，保证点击与超时竞态下操作最多触发一次。 */
    internal fun consume(): Prompt? {
        val current = _prompt.value
        _prompt.value = null
        return current
    }
}

@Composable
fun ActionPromptHost(modifier: Modifier = Modifier) {
    val prompt by ActionPrompts.prompt.collectAsState()
    val current = prompt ?: return

    // 贴在底部导航栏之上、与 BOTTOM 位置的 Toast 同一基线
    val bottomOffsetPx = with(LocalDensity.current) {
        WindowInsets.navigationBars.getBottom(this) + 60.dp.roundToPx()
    }

    Popup(
        alignment = Alignment.BottomCenter,
        offset = IntOffset(0, -bottomOffsetPx),
        onDismissRequest = { ActionPrompts.dismiss() },
        properties = PopupProperties(
            focusable = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        LaunchedEffect(current) {
            delay(current.durationMillis.milliseconds)
            ActionPrompts.dismiss()
        }
        ToastCard(level = GlobalToasts.ToastLevel.INFO, modifier = modifier) {
            Icon(imageVector = Icons.Default.Info, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = current.message,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 280.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            TextButton(
                onClick = {
                    if (ActionPrompts.consume() != null) current.onAction()
                },
                colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
            ) {
                Text(text = current.actionLabel)
            }
        }
    }
}
