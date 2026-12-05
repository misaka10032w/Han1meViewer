package com.yenaly.han1meviewer.ui.viewmodel

import androidx.annotation.StringRes
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * ViewModel 发给页面的一次性效果。页面用 `UiEffectHost` 收集：[Toast]、[Message] 直接展示，
 * 页面专属效果（如 SearchViewModel.NewSearchStarted）实现本接口后由页面自行处理。
 *
 * 规则：VM 不直接调用 `GlobalToasts.show` / `ActionPrompts.show`。
 */
interface UiEffect {
    data class Toast(
        @StringRes val resId: Int,
        val level: GlobalToasts.ToastLevel = GlobalToasts.ToastLevel.INFO,
        val formatArgs: List<Any> = emptyList(),
    ) : UiEffect

    /** 动态文案：[text] 为空时展示 [fallbackResId]。 */
    data class Message(
        val text: String?,
        @StringRes val fallbackResId: Int,
        val level: GlobalToasts.ToastLevel = GlobalToasts.ToastLevel.INFO,
    ) : UiEffect

    /** 发表了一条评论；[counted] 为 true 表示已本地插入列表，评论角标需要 +1。 */
    data class CommentPosted(val counted: Boolean) : UiEffect
}

/** 列表"用户主动刷新"结束后的统一反馈。 */
internal fun refreshResultEffect(success: Boolean): UiEffect.Toast =
    if (success) UiEffect.Toast(R.string.refresh_success, GlobalToasts.ToastLevel.SUCCESS)
    else UiEffect.Toast(R.string.refresh_failed, GlobalToasts.ToastLevel.ERROR)

/** 供 PagedListLoader 的 onUserRefreshFinished 直接引用。 */
internal fun MutableSharedFlow<UiEffect>.emitRefreshResult(success: Boolean) {
    tryEmit(refreshResultEffect(success))
}
