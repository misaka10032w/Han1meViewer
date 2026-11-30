package com.yenaly.han1meviewer.ui.screen.home.myplaylist

/**
 * 播放清单页的弹层 UI 状态。
 *
 * 主列表 / 弹层的数据与分页进度都在 ViewModel 的 [com.yenaly.han1meviewer.logic.state.PageState] 流里，
 * 这里只放 state 算不出来的东西。
 *
 * @param showSheet 是否显示详情底部弹窗
 * @param selectedListCode 选中的播放列表代码
 * @param selectedListTitle 选中的播放列表标题
 */
data class PlaylistUiState(
    val showSheet: Boolean = false,
    val selectedListCode: String = "",
    val selectedListTitle: String = "",
)

/**
 * 播放列表页面用户交互事件。
 */
sealed interface PlaylistEvent {
    /** 下拉刷新 */
    data object OnRefresh : PlaylistEvent

    /** 加载更多播放列表 */
    data object OnLoadMore : PlaylistEvent

    /** 跳到指定页 */
    data class OnGoToPage(val page: Int) : PlaylistEvent

    /** 点击播放列表 → 打开详情弹窗 */
    data class OnPlaylistClick(val listCode: String, val title: String) : PlaylistEvent

    /** 关闭详情弹窗 */
    data object OnDismissSheet : PlaylistEvent

    /** 返回上一页 */
    data object OnBack : PlaylistEvent

    /** 创建新播放列表 */
    data class OnCreatePlaylist(val title: String, val desc: String) : PlaylistEvent
}
