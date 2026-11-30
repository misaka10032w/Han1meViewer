package com.yenaly.han1meviewer.ui.screen.home.subscription

/**
 * 订阅页面用户交互事件。
 */
sealed interface SubscriptionEvent {
    /** 点击作者 */
    data class OnClickArtist(val artistName: String) : SubscriptionEvent

    /** 长按作者 */
    data class OnLongClickArtist(val artistName: String) : SubscriptionEvent

    /** 点击视频 */
    data class OnClickVideo(val videoCode: String) : SubscriptionEvent

    /** 长按视频 */
    data class OnLongClickVideo(val videoCode: String, val title: String) : SubscriptionEvent

    /** 下拉刷新 */
    data object OnRefresh : SubscriptionEvent

    /** 加载更多 */
    data object OnLoadMore : SubscriptionEvent

    /** 跳到指定页 */
    data class OnGoToPage(val page: Int) : SubscriptionEvent

    /** 返回 */
    data object OnBack : SubscriptionEvent
}
