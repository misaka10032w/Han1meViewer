package com.yenaly.han1meviewer.logic.session

import com.yenaly.han1meviewer.di.ApplicationScope
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimeNotification
import com.yenaly.han1meviewer.logic.model.HanimeNotificationFilter
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.dataOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 登录态下全局共享的通知未读数。
 *
 * 网站目前给铃铛提供的 `unread_count` 在同一条响应里可能小于通知条目上的未读标记
 * （甚至为 0，但未读筛选仍有多页通知）。这里优先采用服务端计数；计数明显不可用时，
 * 回退为读取「未读」筛选页并累计条目，最多翻到 99+。这样 App 里的未读角标不会因为
 * 网站计数缺失而永远不显示。
 */
@Singleton
class NotificationCenter @Inject constructor(
    @ApplicationScope private val scope: CoroutineScope,
    private val appSession: AppSession,
) {
    private val _unreadCount = MutableStateFlow(0)
    val unreadCount: StateFlow<Int> = _unreadCount.asStateFlow()

    private var refreshJob: Job? = null

    fun refreshUnreadCount() {
        if (!Preferences.isAlreadyLogin) {
            reset()
            return
        }
        if (refreshJob?.isActive == true) return
        refreshJob = scope.launch {
            val count = fetchUnreadCount() ?: return@launch
            _unreadCount.value = count
        }
    }

    fun reset() {
        refreshJob?.cancel()
        refreshJob = null
        _unreadCount.value = 0
    }

    /**
     * 点击未读通知时与网站一致：先本地减少角标，再 POST 标记已读；失败则重新拉取恢复。
     * 已达到 99+ 时无法仅凭一个点击判断是否降回 99，先保持 99+，下次刷新再校正。
     */
    suspend fun markRead(notificationId: String, type: String): Boolean {
        refreshJob?.cancel()
        val before = _unreadCount.value
        if (before in 1..99) _unreadCount.value = before - 1
        val success = NetworkRepo.markNotificationRead(
            notificationId = notificationId,
            type = type,
            csrfToken = appSession.csrfToken.value,
        )
        if (!success) refreshUnreadCount()
        return success
    }

    /**
     * 网站没有独立的「全部已读」接口，这里按单条已读接口处理调用方收集到的全部未读通知。
     * 服务端限制并发，因此同时最多 4 个请求；完成后重新拉取未读数，
     * 既能校正部分失败，也不会把处理期间新到的未读通知误清零。
     */
    suspend fun markAllRead(notifications: List<HanimeNotification>): Boolean {
        if (!Preferences.isAlreadyLogin) return false
        refreshJob?.cancel()
        if (notifications.isEmpty()) {
            refreshUnreadCount()
            return true
        }

        var csrfToken = appSession.csrfToken.value
        if (csrfToken.isNullOrBlank()) {
            val dropdown = NetworkRepo.getNotificationDropdown().first().dataOrNull
            dropdown?.csrfToken?.takeIf { it.isNotBlank() }?.let(appSession::updateCsrfToken)
            csrfToken = appSession.csrfToken.value
        }
        if (csrfToken.isNullOrBlank()) {
            refreshUnreadCount()
            return false
        }
        val token = csrfToken

        // 用户已确认一键已读，先让两处角标立即反馈；最终以服务端重新拉取为准。
        _unreadCount.value = 0
        val results = coroutineScope {
            val permits = Semaphore(4)
            notifications.map { notification ->
                async {
                    permits.withPermit {
                        NetworkRepo.markNotificationRead(
                            notificationId = notification.id,
                            type = notification.kind,
                            csrfToken = token,
                        )
                    }
                }
            }.awaitAll()
        }
        refreshUnreadCount()
        return results.all { it }
    }

    private suspend fun fetchUnreadCount(): Int? {
        val dropdownState = NetworkRepo.getNotificationDropdown().first()
        val dropdown = dropdownState.dataOrNull ?: return null
        dropdown.csrfToken?.takeIf { it.isNotBlank() }?.let(appSession::updateCsrfToken)
        val reported = dropdown.reportedUnreadCount
        val rendered = dropdown.unreadItemCount

        // 服务端计数正常时无需再读整页。只有计数为 0，或比已渲染的未读条目还少时
        // 才用未读筛选页校正；当前网站创作者账号的批量点赞通知正是后一种情况。
        if (reported > 0 && reported >= rendered) {
            return reported.coerceAtMost(MAX_UNREAD)
        }

        var total = 0
        var page = 1
        var failed = false
        val countedIds = hashSetOf<String>()
        while (page <= MAX_UNREAD_PAGES) {
            val state = NetworkRepo.getNotifications(HanimeNotificationFilter.UNREAD, page).first()
            val payload = (state as? PageState.Success)?.info
            if (payload == null) {
                failed = true
                break
            }
            // 翻页期间若有新通知插入，后面的页可能重复前一页的条目；按 ID 去重。
            total += payload.items.count { it.isUnread && countedIds.add(it.id) }
            if (total >= MAX_UNREAD) return MAX_UNREAD
            if (!payload.hasMore) return total
            page++
        }
        // 错误或页数超出保护上限时，保留已经数到的下界，不能用网站错误的 0 覆盖。
        val fallbackCount = maxOf(reported, rendered)
        return when {
            total > 0 -> total.coerceAtMost(MAX_UNREAD)
            fallbackCount > 0 -> fallbackCount.coerceAtMost(MAX_UNREAD)
            failed -> null
            else -> 0
        }
    }

    private companion object {
        /** 达到该值在界面统一显示为 99+。 */
        const val MAX_UNREAD = 100
        const val MAX_UNREAD_PAGES = 4
    }
}
