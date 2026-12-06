package com.yenaly.han1meviewer.ui.component.feedback

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import kotlinx.coroutines.flow.Flow

/**
 * 收集 ViewModel 的一次性效果：[UiEffect.Toast]、[UiEffect.Message] 直接展示，其余效果交给 [onEffect]。
 * 页面处于 STARTED 以上时才消费，避免后台页面弹出提示。
 */
@Composable
fun UiEffectHost(
    effects: Flow<UiEffect>,
    lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current,
    onEffect: suspend (UiEffect) -> Unit = {},
) {
    val context = LocalContext.current
    val currentOnEffect by rememberUpdatedState(onEffect)
    LaunchedEffect(effects, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            effects.collect { effect ->
                when (effect) {
                    is UiEffect.Toast -> effect.show(context)
                    is UiEffect.Message -> effect.show(context)

                    else -> currentOnEffect(effect)
                }
            }
        }
    }
}

fun UiEffect.Toast.show(context: Context) {
    val text = if (formatArgs.isEmpty()) context.getString(resId) else context.getString(resId, *formatArgs.toTypedArray())
    GlobalToasts.show(text, level = level)
}

fun UiEffect.Message.show(context: Context) {
    val message = when {
        text != null -> text
        formatArgs.isEmpty() -> context.getString(fallbackResId)
        else -> context.getString(fallbackResId, *formatArgs.toTypedArray())
    }
    GlobalToasts.show(message, level = level)
}
