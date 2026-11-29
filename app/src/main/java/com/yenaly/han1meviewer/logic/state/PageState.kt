package com.yenaly.han1meviewer.logic.state

/**
 * 页面加载状态的唯一类型（原先的 WebsiteState / PageLoadingState / VideoLoadingState 已合并到此）。
 *
 * - [Loading]：首次加载中，手里没有数据
 * - [Success]：有数据；分页场景下 [Success.isNextPageLoading] / [Success.isRefreshing] 描述后续动作
 * - [NoMoreData]：分页已到底，数据在页面/ViewModel 自己累积的列表里
 * - [Empty]：加载成功但没有内容
 * - [Error]：加载失败；[Error.cachedInfo] 非空表示仍可展示旧数据
 *
 * UI 统一经 [com.yenaly.han1meviewer.ui.component.PageContent] 消费。
 */
sealed class PageState<out T> {
    data class Success<out T>(
        val info: T,
        val isNextPageLoading: Boolean = false,
        val isRefreshing: Boolean = false
    ) : PageState<T>()

    data object Loading : PageState<Nothing>()

    data object NoMoreData : PageState<Nothing>()

    data object Empty : PageState<Nothing>()

    data class Error<out T>(
        val throwable: Throwable,
        val cachedInfo: T? = null
    ) : PageState<T>()
}

val <T> PageState<T>.hasData: Boolean
    get() = when (this) {
        is PageState.Success -> true
        is PageState.Error -> cachedInfo != null
        else -> false
    }

val <T> PageState<T>.dataOrNull: T?
    get() = when (this) {
        is PageState.Success -> info
        is PageState.Error -> cachedInfo
        else -> null
    }
