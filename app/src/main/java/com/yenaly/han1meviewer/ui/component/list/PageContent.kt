package com.yenaly.han1meviewer.ui.component.list

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.content.ErrorContent
import com.yenaly.han1meviewer.ui.component.content.LoadingContent
import com.yenaly.han1meviewer.ui.component.content.rememberRandomLoadingHint

/**
 * 页面三态视图：加载中 / 出错 / 空时各自渲染默认内容，否则渲染 [content]。
 *
 * 页面手里有 [PageState] 时优先用 [PageContent] 的 state 重载；这里保留布尔版本给
 * 数据不在 state 里（例如分页累积在页面自己列表里）的页面。默认三态统一为
 * [LoadingContent]（随机提示）/ [ErrorContent]（可重试）/ [EmptyContent]。
 */
@Composable
fun PageContent(
    isLoading: Boolean,
    isError: Boolean,
    isEmpty: Boolean,
    modifier: Modifier = Modifier,
    loadingMessage: String = rememberRandomLoadingHint(),
    errorMessage: String = "",
    emptyHint: String = "",
    onRetry: () -> Unit = {},
    loading: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingContent(message = loadingMessage)
        }
    },
    error: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ErrorContent(message = errorMessage, onRetry = onRetry)
        }
    },
    empty: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyContent(hint = emptyHint)
        }
    },
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier) {
        when {
            isError -> error()
            isLoading -> loading()
            isEmpty -> empty()
            else -> content()
        }
    }
}

/**
 * [PageState] 版本：手里有数据（含 [PageState.Error.cachedInfo]）就直接把数据交给 [content]；
 * 首次加载、无缓存的错误、[PageState.Empty] / [PageState.NoMoreData] 走默认三态。
 *
 * @param isEmpty 数据为空的判定（如分页列表一条都没有），命中时显示空态
 */
@Composable
fun <T> PageContent(
    state: PageState<T>,
    modifier: Modifier = Modifier,
    loadingMessage: String = rememberRandomLoadingHint(),
    emptyHint: String = "",
    onRetry: () -> Unit = {},
    isEmpty: (T) -> Boolean = { false },
    loading: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingContent(message = loadingMessage)
        }
    },
    error: @Composable (Throwable) -> Unit = {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ErrorContent(message = it.message, onRetry = onRetry)
        }
    },
    empty: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyContent(hint = emptyHint)
        }
    },
    content: @Composable (T) -> Unit,
) {
    val data = state.dataOrNull
    Box(modifier = modifier) {
        when {
            data != null && isEmpty(data) -> empty()
            data != null -> content(data)
            state is PageState.Loading -> loading()
            state is PageState.Error -> error(state.throwable)
            else -> empty()
        }
    }
}

val <T> PageState<T>.isFirstPageLoading: Boolean
    get() = this is PageState.Loading

val <T> PageState<T>.isFirstPageError: Boolean
    get() = this is PageState.Error && cachedInfo == null

val <T> PageState<T>.isFirstPageEmpty: Boolean
    get() = this is PageState.Empty

/** 静态占位页自身没有滚动距离，将拖动和惯性传给外层折叠头、下拉刷新。 */
@Composable
internal fun Modifier.forwardPlaceholderScroll(enabled: Boolean): Modifier =
    if (enabled) scrollable(rememberScrollableState { 0f }, Orientation.Vertical) else this
