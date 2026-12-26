package com.yenaly.han1meviewer.logic.network

import com.yenaly.han1meviewer.constant.GETCHU_BASE_URL
import com.yenaly.han1meviewer.constant.HANIME_BASE_URL
import com.yenaly.han1meviewer.logic.network.service.GetchuService
import com.yenaly.han1meviewer.logic.network.service.HGitHubService
import com.yenaly.han1meviewer.logic.network.service.HanimeBaseService
import com.yenaly.han1meviewer.logic.network.service.HanimeCommentService
import com.yenaly.han1meviewer.logic.network.service.HanimeMyListService
import com.yenaly.han1meviewer.logic.network.service.HanimeNotificationService
import com.yenaly.han1meviewer.logic.network.service.HanimeSubscriptionService
import com.yenaly.han1meviewer.util.analytics.HAnalytics

/**
 * @project Hanime1
 * @author Yenaly Liew
 * @time 2022/06/08 008 22:35
 */
object HanimeNetwork {
    var hanimeService = _hanimeService
        private set
    var githubService = _githubService
        private set
    var getchuService = _getchuService
        private set
    var commentService = _commentService
        private set
    var myListService = _myListService
        private set
    var subscriptionService = _subscriptionService
        private set
    var notificationService = _notificationService
        private set

    private val _hanimeService
        get() = ServiceCreator.create<HanimeBaseService>(HANIME_BASE_URL)

    private val _githubService
        get() = ServiceCreator.createGitHubApi<HGitHubService>()

    private val _getchuService
        get() = ServiceCreator.createGetchu<GetchuService>(GETCHU_BASE_URL)

    private val _commentService
        get() = ServiceCreator.create<HanimeCommentService>(HANIME_BASE_URL)

    private val _myListService
        get() = ServiceCreator.create<HanimeMyListService>(HANIME_BASE_URL)

    private val _subscriptionService
        get() = ServiceCreator.create<HanimeSubscriptionService>(HANIME_BASE_URL)

    private val _notificationService
        get() = ServiceCreator.create<HanimeNotificationService>(HANIME_BASE_URL)

    fun rebuildNetwork() {
        ServiceCreator.rebuildOkHttpClient()
        hanimeService = _hanimeService
        getchuService = _getchuService
        commentService = _commentService
        myListService = _myListService
        subscriptionService = _subscriptionService
        notificationService = _notificationService
        // 网络设置变化后同步 Crashlytics 上下文键
        HAnalytics.updateNetworkContextKeys()
    }
}
