package com.yenaly.han1meviewer.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.state.PageState

/**
 * 下拉刷新结束后的反馈：[PageState.Success.isRefreshing] 由 true 变 false 时弹成功 / 失败 Toast。
 * 首次加载、换排序等走 Loading 的请求不提示。
 */
@Composable
fun RefreshResultEffect(state: PageState<*>) {
    val refreshing = state is PageState.Success && state.isRefreshing
    var wasRefreshing by remember { mutableStateOf(false) }
    val successText = stringResource(R.string.refresh_success)
    val failedText = stringResource(R.string.refresh_failed)
    LaunchedEffect(refreshing) {
        if (refreshing) {
            wasRefreshing = true
            return@LaunchedEffect
        }
        if (!wasRefreshing) return@LaunchedEffect
        wasRefreshing = false
        when (state) {
            is PageState.Success -> GlobalToasts.show(successText, level = GlobalToasts.ToastLevel.SUCCESS)
            is PageState.Error -> GlobalToasts.show(failedText, level = GlobalToasts.ToastLevel.ERROR)
            else -> Unit
        }
    }
}
