package com.yenaly.han1meviewer.ui.notification

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimeNotification
import com.yenaly.han1meviewer.logic.model.HanimeNotificationFilter
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.session.NotificationCenter
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.viewmodel.PagedListLoader
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.ui.viewmodel.emitRefreshResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NotificationViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notificationCenter: NotificationCenter,
) : ViewModel() {

    private val _filter = MutableStateFlow(HanimeNotificationFilter.ALL)
    val filter = _filter.asStateFlow()

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    private val _isMarkingAllRead = MutableStateFlow(false)
    val isMarkingAllRead = _isMarkingAllRead.asStateFlow()

    val unreadCount = notificationCenter.unreadCount

    private var currentFilter = HanimeNotificationFilter.ALL

    private val loader = PagedListLoader.ofItems(
        scope = viewModelScope,
        key = { it.stableKey },
        fetch = { page ->
            if (!Preferences.isAlreadyLogin) {
                flowOf(PageState.Error(IllegalStateException(context.getString(R.string.not_logged_in_currently))))
            } else {
                NetworkRepo.getNotifications(currentFilter, page)
            }
        },
        items = { it.items },
        wrap = { accumulated, incoming -> incoming.copy(items = accumulated) },
        totalPages = { it.totalPages },
        hasMore = { incoming, added -> incoming.hasMore && added },
        onUserRefreshFinished = { _effects.emitRefreshResult(it) },
    )

    val state = loader.state

    init {
        notificationCenter.refreshUnreadCount()
        refresh()
    }

    fun setFilter(filter: HanimeNotificationFilter) {
        if (filter == currentFilter) return
        currentFilter = filter
        _filter.value = filter
        loader.refresh(keepCache = false)
        notificationCenter.refreshUnreadCount()
    }

    fun refresh() {
        loader.refresh(keepCache = true)
        notificationCenter.refreshUnreadCount()
    }

    fun loadMore() {
        loader.loadMore()
    }

    /**
     * 点击未读通知时先更新本地条目，再请求网站标记已读。
     * 与网站相同是乐观更新；失败时 NotificationCenter 会重新拉取未读数。
     */
    fun markRead(notification: HanimeNotification) {
        if (!notification.isUnread) return
        loader.update { page ->
            page.copy(
                items = page.items.mapNotNull {
                    when {
                        it.id != notification.id -> it
                        // 「未读」筛选下点开即视为已处理，与返回后重新进入该筛选的结果一致。
                        currentFilter == HanimeNotificationFilter.UNREAD -> null
                        else -> it.copy(isUnread = false)
                    }
                }
            )
        }
        viewModelScope.launch {
            if (!notificationCenter.markRead(notification.id, notification.kind)) {
                _effects.tryEmit(
                    UiEffect.Toast(
                        R.string.notification_read_failed,
                        GlobalToasts.ToastLevel.WARNING,
                    )
                )
            }
        }
    }

    fun markAllRead() {
        if (_isMarkingAllRead.value) return
        _isMarkingAllRead.value = true
        viewModelScope.launch {
            try {
                val unread = loadAllUnreadNotifications()
                if (unread == null) {
                    _effects.tryEmit(
                        UiEffect.Toast(
                            R.string.mark_all_read_failed,
                            GlobalToasts.ToastLevel.ERROR,
                        )
                    )
                    return@launch
                }
                val success = notificationCenter.markAllRead(unread)
                if (success) {
                    loader.update { page ->
                        page.copy(items = page.items.map { it.copy(isUnread = false) })
                    }
                    _effects.tryEmit(
                        UiEffect.Toast(
                            R.string.all_notifications_read,
                            GlobalToasts.ToastLevel.SUCCESS,
                        )
                    )
                } else {
                    _effects.tryEmit(
                        UiEffect.Toast(
                            R.string.mark_all_read_failed,
                            GlobalToasts.ToastLevel.ERROR,
                        )
                    )
                }
                // 未读筛选下所有条目都已消失，不能继续保留旧缓存；其他筛选保留内容刷新。
                loader.refresh(keepCache = currentFilter != HanimeNotificationFilter.UNREAD)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _effects.tryEmit(
                    UiEffect.Toast(
                        R.string.mark_all_read_failed,
                        GlobalToasts.ToastLevel.ERROR,
                    )
                )
            } finally {
                _isMarkingAllRead.value = false
            }
        }
    }

    /**
     * 服务端只有单条已读接口。先把所有未读分页抓齐，再统一提交，避免边标记边翻页造成漏项。
     * 失败时一条都不提交，保留用户重试的机会。
     */
    private suspend fun loadAllUnreadNotifications(): List<HanimeNotification>? {
        val unique = LinkedHashMap<String, HanimeNotification>()
        var page = 1
        while (page <= MAX_MARK_ALL_PAGES) {
            val state = NetworkRepo.getNotifications(HanimeNotificationFilter.UNREAD, page).first()
            when (state) {
                is PageState.Success -> {
                    val payload = state.info
                    payload.items.filter { it.isUnread }.forEach { unique.putIfAbsent(it.id, it) }
                    if (!payload.hasMore) return unique.values.toList()
                    page += 1
                }

                PageState.Empty, PageState.NoMoreData -> return unique.values.toList()
                else -> return null
            }
        }
        return null
    }

    private companion object {
        /** 防止异常响应导致无限翻页；3000 条未读已远超当前正常账号规模。 */
        const val MAX_MARK_ALL_PAGES = 100
    }
}
