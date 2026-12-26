package com.yenaly.han1meviewer.ui.viewmodel

import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.canLoadMore
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isBusy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 分页加载器：持有 [state]，刷新 / 加载下一页 / 跳页的状态转换与合并只在这里实现。
 * 页载荷 P 如何累积由 [merge] 决定（刷新、跳页时 [merge] 收到的 cached 为 null）；列表型载荷用 [ofItems]。
 */
class PagedListLoader<P : Any>(
    private val scope: CoroutineScope,
    private val fetch: suspend (page: Int) -> Flow<PageState<P>>,
    private val merge: (cached: P?, incoming: P) -> Merged<P>,
    private val onPageLoaded: (page: Int, payload: P) -> Unit = { _, _ -> },
    private val onUserRefreshFinished: (Boolean) -> Unit,
) {
    /**
     * 一次合并的结果：累积后的载荷、是否还有下一页、服务端总页数，
     * 以及本页是否真的新增了条目（用于区分有数据的末页和接口返回的空尾页）。
     */
    class Merged<P>(
        val payload: P,
        val hasMore: Boolean,
        val totalPages: Int,
        val pageAddedItems: Boolean,
    )

    private val _state = MutableStateFlow<PageState<PagedList<P>>>(PageState.Loading)
    val state: StateFlow<PageState<PagedList<P>>> = _state.asStateFlow()

    private data class LoadRequest(val page: Int, val replace: Boolean, val userRefresh: Boolean)

    private var lastRequest: LoadRequest? = null
    private var totalPages = 1
    private var job: Job? = null

    private val isBusy: Boolean get() = _state.value.isBusy

    /**
     * [keepCache] 为 false 时丢弃现有内容重来（换了查询条件或目标），即使有请求在飞也直接打断；
     * 为 true 时若有请求在进行中则忽略。已有数据时的刷新是用户主动触发，结束后给反馈。
     */
    fun refresh(keepCache: Boolean = true) {
        if (keepCache && isBusy) return
        val snapshot = _state.value.dataOrNull?.takeIf { keepCache }
        _state.value = when {
            snapshot == null -> PageState.Loading
            else -> PageState.Success(snapshot, isRefreshing = true)
        }
        load(LoadRequest(page = 1, replace = true, userRefresh = snapshot != null))
    }

    fun loadMore() {
        val current = _state.value
        val paged = current.dataOrNull ?: return
        val request = when {
            current is PageState.Error -> lastRequest ?: return
            current.canLoadMore -> LoadRequest(
                page = paged.page + 1,
                replace = false,
                userRefresh = false
            )

            else -> return
        }
        _state.value = PageState.Success(
            paged, isRefreshing = request.userRefresh, isNextPageLoading = !request.userRefresh,
        )
        load(request)
    }

    /** 跳到指定页并替换内容；[keepVisible] 为 true 时加载期间保留旧页而不是显示 Loading。 */
    fun goToPage(page: Int, keepVisible: Boolean = false) {
        if (isBusy) return
        val snapshot = _state.value.dataOrNull?.takeIf { keepVisible }
        _state.value = if (snapshot != null) PageState.Success(
            snapshot,
            isNextPageLoading = true
        ) else PageState.Loading
        load(LoadRequest(page = page, replace = true, userRefresh = false))
    }

    fun clear() {
        job?.cancel()
        totalPages = 1
        _state.value = PageState.Loading
    }

    /** 就地修改当前载荷，保留页码与分页标记；非 Success 时忽略。 */
    fun update(transform: (P) -> P) {
        val current = _state.value as? PageState.Success ?: return
        _state.value = current.copy(info = current.info.copy(items = transform(current.info.items)))
    }

    /** 直接设置载荷，视为第 1 页且没有下一页。 */
    fun set(payload: P) {
        job?.cancel()
        totalPages = 1
        _state.value = PageState.Success(PagedList(payload, page = 1, hasMore = false))
    }

    private fun load(request: LoadRequest) {
        lastRequest = request
        val (page, replace, userRefresh) = request
        job?.cancel()
        job = scope.launch {
            try {
                fetch(page).collect { result ->
                    // 合并基线与错误回退都取当前状态，请求期间的本地改动（删条目等）不会被覆盖
                    val current = _state.value.dataOrNull
                    when (result) {
                        is PageState.Success -> {
                            val merged = merge(if (replace) null else current?.items, result.info)
                            totalPages = merged.totalPages
                            onPageLoaded(page, result.info)
                            // 有些旧接口在越界时返回「成功但空」的载荷，而不是 Empty；
                            // 这种页没有新增条目，不应把已加载页码向前推进。
                            val loadedPage = if (merged.pageAddedItems) page else current?.page ?: 0
                            publish(loadedPage, merged.payload, merged.hasMore)
                            if (userRefresh) onUserRefreshFinished(true)
                        }

                        // 越界页码：仓库发 Empty / NoMoreData，这一页没有数据
                        PageState.Empty, PageState.NoMoreData -> {
                            // 越界的空页不增加已加载页数，停留在上一页。
                            if (!replace && current != null) {
                                publish(
                                    current.page.coerceAtLeast(1),
                                    current.items,
                                    hasMore = false
                                )
                            } else {
                                _state.value = PageState.Empty
                            }
                            if (userRefresh) onUserRefreshFinished(true)
                        }

                        is PageState.Error -> {
                            _state.value = PageState.Error(result.throwable, current)
                            if (userRefresh) onUserRefreshFinished(false)
                        }

                        // 仓库的 Loading 不透传
                        else -> Unit
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // fetch 本身抛出（如未登录）
                _state.value = PageState.Error(e, _state.value.dataOrNull)
                if (userRefresh) onUserRefreshFinished(false)
            }
        }
    }

    private fun publish(page: Int, payload: P, hasMore: Boolean) {
        _state.value = PageState.Success(
            PagedList(
                items = payload,
                // page 是实际成功加载的页码；只有请求到越界空页时才由调用方保留上一页。
                page = page,
                totalPages = totalPages,
                hasMore = hasMore,
            )
        )
    }

    companion object {
        /**
         * 列表型载荷：按 [key] 去重累积（key 为 null 的条目始终保留），[wrap] 用累积后的列表重建载荷，
         * 以保留 csrfToken 等字段。默认"本页有新条目即还有下一页"，评论等带游标的列表用 [hasMore] 覆盖。
         */
        fun <P : Any, I> ofItems(
            scope: CoroutineScope,
            key: (I) -> Any?,
            fetch: suspend (page: Int) -> Flow<PageState<P>>,
            items: (P) -> List<I>,
            wrap: (accumulated: List<I>, incoming: P) -> P,
            totalPages: (P) -> Int,
            onPageLoaded: (page: Int, payload: P) -> Unit = { _, _ -> },
            onUserRefreshFinished: (Boolean) -> Unit = { },
            hasMore: (incoming: P, added: Boolean) -> Boolean = { _, added -> added },
        ): PagedListLoader<P> = PagedListLoader(
            scope = scope,
            fetch = fetch,
            merge = { cached, incoming ->
                val previous = cached?.let(items).orEmpty()
                val seen = previous.mapNotNull(key).toHashSet()
                val added =
                    items(incoming).filter { item -> key(item)?.let { seen.add(it) } != false }
                Merged(
                    payload = wrap(previous + added, incoming),
                    hasMore = hasMore(incoming, added.isNotEmpty()),
                    totalPages = totalPages(incoming),
                    pageAddedItems = added.isNotEmpty(),
                )
            },
            onPageLoaded = onPageLoaded,
            onUserRefreshFinished = onUserRefreshFinished,
        )
    }
}
