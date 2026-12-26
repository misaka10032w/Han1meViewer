package com.yenaly.han1meviewer.ui.subscription.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.MySubscriptions
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.viewmodel.PagedListLoader
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.ui.viewmodel.emitRefreshResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * 我的订阅。载荷同时带侧栏作者列表和视频列表，两者都按页累积，所以直接给 [com.yenaly.han1meviewer.ui.viewmodel.PagedListLoader] 提供 merge。
 */
@HiltViewModel
class MySubscriptionsViewModel @Inject constructor() : ViewModel() {

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    val specialFollowArtists: StateFlow<Set<String>> =
        AppDataStore.settings.state
            .map { it.subscription.specialFollowArtists }
            .distinctUntilChanged()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = AppDataStore.settings.snapshot.subscription.specialFollowArtists,
            )

    private val loader = PagedListLoader(
        onUserRefreshFinished = { _effects.emitRefreshResult(it) },
        scope = viewModelScope,
        fetch = { page -> NetworkRepo.getMySubscriptions(page = page) },
        merge = { cached, incoming ->
            val previousVideos = cached?.subscriptionsVideos.orEmpty()
            // 翻页边界可能重叠：加载下一页期间若有新投稿，按时间排序的两页会在边界返回重复条目；
            // 订阅列表以 videoCode 为 Lazy key，重复会抛 "Key was already used" 崩溃，拼接时跳过已有条目。
            val newVideos =
                incoming.subscriptionsVideos.filter { v -> previousVideos.none { it.videoCode == v.videoCode } }
            PagedListLoader.Merged(
                payload = MySubscriptions(
                    subscriptions = cached?.subscriptions.orEmpty() + incoming.subscriptions,
                    subscriptionsVideos = previousVideos + newVideos,
                    maxPage = incoming.maxPage,
                ),
                hasMore = newVideos.isNotEmpty(),
                totalPages = incoming.maxPage,
                pageAddedItems = newVideos.isNotEmpty(),
            )
        },
    )

    val subscriptionsState: StateFlow<PageState<PagedList<MySubscriptions>>> = loader.state

    fun reset() = loader.clear()

    fun refresh() = loader.refresh()

    fun loadMore() = loader.loadMore()

    fun goToPage(page: Int) = loader.goToPage(page)

    /** 切换作者的「特别关注」标记；仅在本机保存，用于订阅页作者列表的置顶与图钉显示。 */
    fun toggleSpecialFollow(artistName: String) {
        val key = artistName.trim()
        if (key.isEmpty()) return
        val isSpecialFollow =
            key in AppDataStore.settings.snapshot.subscription.specialFollowArtists
        AppDataStore.settings.set { settings ->
            val artists = settings.subscription.specialFollowArtists
            settings.copy(
                subscription = settings.subscription.copy(
                    specialFollowArtists = if (key in artists) artists - key else artists + key,
                )
            )
        }
        _effects.tryEmit(
            UiEffect.Toast(
                resId = if (isSpecialFollow) R.string.special_follow_removed else R.string.special_follow_added,
                level = if (isSpecialFollow) GlobalToasts.ToastLevel.INFO else GlobalToasts.ToastLevel.SUCCESS,
            )
        )
    }
}
