package com.yenaly.han1meviewer.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.MySubscriptions
import com.yenaly.han1meviewer.logic.model.SubscriptionItem
import com.yenaly.han1meviewer.logic.model.SubscriptionVideosItem
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.canLoadMore
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isBusy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * 我的订阅。刷新 / 加载下一页的进度都在 [subscriptionsState] 的 Success 标记里。
 */
class MySubscriptionsViewModel : ViewModel() {

    private val _subscriptionsState =
        MutableStateFlow<PageState<PagedList<MySubscriptions>>>(PageState.Loading)
    val subscriptionsState: StateFlow<PageState<PagedList<MySubscriptions>>> =
        _subscriptionsState.asStateFlow()

    private val cachedVideos = mutableListOf<SubscriptionVideosItem>()
    private val cachedArtists = mutableListOf<SubscriptionItem>()
    private var totalPages = 1

    fun reset() {
        _subscriptionsState.value = PageState.Loading
    }

    fun refresh() = load(page = 1, refresh = true)

    fun loadMore() {
        val current = _subscriptionsState.value
        if (!current.canLoadMore) return
        val paged = current.dataOrNull ?: return
        load(page = paged.page + 1, refresh = false)
    }

    fun goToPage(page: Int) {
        if (_subscriptionsState.value.isBusy) return
        cachedVideos.clear()
        cachedArtists.clear()
        totalPages = 1
        _subscriptionsState.value = PageState.Loading
        load(page = page, refresh = true)
    }

    private fun load(page: Int, refresh: Boolean) {
        val current = _subscriptionsState.value
        if (current.isBusy) return
        val cached = current.dataOrNull
        // 已有数据时的刷新是用户主动触发的，结束后要给反馈
        val userRefresh = refresh && cached != null
        _subscriptionsState.value = when {
            cached == null -> PageState.Loading
            refresh -> PageState.Success(cached, isRefreshing = true)
            else -> PageState.Success(cached, isNextPageLoading = true)
        }
        viewModelScope.launch {
            NetworkRepo.getMySubscriptions(page = page)
                .catch { e ->
                    _subscriptionsState.value = PageState.Error(e, cached)
                    if (userRefresh) toastRefreshResult(success = false)
                }
                .collect { state ->
                    when (state) {
                        is PageState.Success -> {
                            val info = state.info
                            if (refresh) {
                                cachedArtists.clear()
                                cachedVideos.clear()
                            }
                            cachedArtists.addAll(info.subscriptions)
                            totalPages = info.maxPage
                            // 翻页边界可能重叠：加载下一页期间若有新投稿，按时间排序的
                            // 两页会在边界返回重复条目；订阅列表以 videoCode 为 Lazy key，
                            // 重复会抛 "Key was already used" 崩溃，拼接时跳过已有条目。
                            val newVideos = info.subscriptionsVideos.filter { incoming ->
                                cachedVideos.none { it.videoCode == incoming.videoCode }
                            }
                            cachedVideos.addAll(newVideos)
                            publish(page, hasMore = newVideos.isNotEmpty())
                            if (userRefresh) toastRefreshResult(success = true)
                            Log.i("getMySubscriptions", "page:$page loaded")
                        }

                        // 越界页码：仓库发 Empty / NoMoreData，这一页没有数据
                        PageState.Empty, PageState.NoMoreData -> {
                            if (refresh) {
                                cachedArtists.clear()
                                cachedVideos.clear()
                            }
                            publish(page, hasMore = false)
                            if (userRefresh) toastRefreshResult(success = true)
                        }

                        is PageState.Error -> {
                            _subscriptionsState.value = PageState.Error(state.throwable, cached)
                            if (userRefresh) toastRefreshResult(success = false)
                        }

                        // 仓库的 Loading 不透传
                        else -> Unit
                    }
                }
        }
    }

    // 空页不计入已加载页数
    private fun publish(page: Int, hasMore: Boolean) {
        _subscriptionsState.value = PageState.Success(
            PagedList(
                items = MySubscriptions(cachedArtists.toList(), cachedVideos.toList(), totalPages),
                page = if (hasMore) page else (page - 1).coerceAtLeast(if (cachedVideos.isEmpty()) 0 else 1),
                totalPages = totalPages,
                hasMore = hasMore,
            )
        )
    }
}
