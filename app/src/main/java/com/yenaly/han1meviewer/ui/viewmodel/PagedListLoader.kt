package com.yenaly.han1meviewer.ui.viewmodel

import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.canLoadMore
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isBusy
import com.yenaly.han1meviewer.ui.component.GlobalToasts
import com.yenaly.han1meviewer.util.applicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * 以 [MyListItems] 为页载荷的分页加载器，ViewModel 只需提供单页请求。
 * 刷新 / 加载下一页的进度在 [state] 的 Success 标记里，[keepCache] 为 false（换了排序）时清空重载。
 *
 * @param key 去重 / 删除用的 item 标识，一般是 videoCode
 * @param onPageLoaded 某页加载完成后的钩子，例如记录 csrfToken
 * @param fetch 单页请求，排序等条件由调用方闭包捕获
 */
class PagedListLoader<I>(
    private val scope: CoroutineScope,
    private val key: (I) -> Any,
    private val onPageLoaded: (MyListItems<I>) -> Unit = {},
    private val fetch: suspend (page: Int) -> Flow<PageState<MyListItems<I>>>,
) {
    val state = MutableStateFlow<PageState<PagedList<MyListItems<I>>>>(PageState.Loading)

    private val cached = mutableListOf<I>()
    private var totalPages = 1
    private var job: Job? = null

    private val isBusy: Boolean get() = state.value.isBusy

    fun refresh(keepCache: Boolean = true) {
        if (isBusy) return
        if (!keepCache) cached.clear()
        val snapshot = state.value.dataOrNull?.takeIf { keepCache }
        state.value = when {
            snapshot == null -> PageState.Loading
            else -> PageState.Success(snapshot, isRefreshing = true)
        }
        // 已有数据时的刷新是用户主动触发的，结束后要给反馈
        load(page = 1, refresh = true, snapshot = snapshot, userRefresh = snapshot != null)
    }

    fun loadMore() {
        val current = state.value
        if (!current.canLoadMore) return
        val paged = current.dataOrNull ?: return
        load(page = paged.page + 1, refresh = false, snapshot = paged)
    }

    fun goToPage(page: Int) {
        if (isBusy) return
        cached.clear()
        state.value = PageState.Loading
        load(page = page, refresh = true, snapshot = null)
    }

    fun clear() {
        job?.cancel()
        cached.clear()
        totalPages = 1
        state.value = PageState.Loading
    }

    fun removeItem(itemKey: Any) {
        cached.removeAll { key(it) == itemKey }
        val current = state.value
        if (current is PageState.Success) {
            state.value = current.copy(info = current.info.copy(items = toItems()))
        }
    }

    private fun load(
        page: Int,
        refresh: Boolean,
        snapshot: PagedList<MyListItems<I>>?,
        userRefresh: Boolean = false,
    ) {
        if (!refresh && snapshot != null) {
            state.value = PageState.Success(snapshot, isNextPageLoading = true)
        }
        job = scope.launch {
            try {
                collectPage(page, refresh, snapshot, userRefresh)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // fetch 本身抛出（如未登录）
                state.value = PageState.Error(e, snapshot)
                if (userRefresh) toastRefreshResult(success = false)
            }
        }
    }

    private suspend fun collectPage(
        page: Int,
        refresh: Boolean,
        snapshot: PagedList<MyListItems<I>>?,
        userRefresh: Boolean,
    ) {
        fetch(page).collect { result ->
            when (result) {
                is PageState.Success -> {
                    if (refresh) cached.clear()
                    val before = cached.size
                    // 翻页边界可能重叠，重复 key 会让 Lazy key 冲突崩溃
                    cached.addAll(result.info.hanimeInfo.filter { new -> cached.none { key(it) == key(new) } })
                    totalPages = result.info.maxPage
                    onPageLoaded(result.info)
                    publish(page, hasMore = cached.size > before)
                    if (userRefresh) toastRefreshResult(success = true)
                }

                // 越界页码：仓库发 Empty / NoMoreData，这一页没有数据
                PageState.Empty, PageState.NoMoreData -> {
                    if (refresh) cached.clear()
                    publish(page, hasMore = false)
                    if (userRefresh) toastRefreshResult(success = true)
                }

                is PageState.Error -> {
                    state.value = PageState.Error(result.throwable, snapshot)
                    if (userRefresh) toastRefreshResult(success = false)
                }
                // 仓库的 Loading 不透传
                else -> Unit
            }
        }
    }

    // 空页不计入已加载页数
    private fun publish(page: Int, hasMore: Boolean) {
        state.value = PageState.Success(
            PagedList(
                items = toItems(),
                page = if (hasMore) page else (page - 1).coerceAtLeast(0),
                totalPages = totalPages,
                hasMore = hasMore,
            )
        )
    }

    private fun toItems() = MyListItems(
        hanimeInfo = cached.toList(),
        maxPage = totalPages,
    )
}

// 刷新期间内容保持可见、指示器一闪而过，没有这条提示用户无法确认刷新是否发生
internal fun toastRefreshResult(success: Boolean) {
    if (success) {
        GlobalToasts.show(applicationContext.getString(R.string.refresh_success), level = GlobalToasts.ToastLevel.SUCCESS)
    } else {
        GlobalToasts.show(applicationContext.getString(R.string.refresh_failed), level = GlobalToasts.ToastLevel.ERROR)
    }
}
