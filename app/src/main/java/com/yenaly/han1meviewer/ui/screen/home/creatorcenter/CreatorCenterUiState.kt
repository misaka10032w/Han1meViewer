package com.yenaly.han1meviewer.ui.screen.home.creatorcenter

import com.yenaly.han1meviewer.logic.model.CreatorSort
import com.yenaly.han1meviewer.logic.model.CreatorTab
import com.yenaly.han1meviewer.logic.model.CreatorUploadingItem
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList

/**
 * 创作者中心页面 UI 状态。两个 tab 的数据、页码、刷新 / 加载更多进度都在各自的分页状态里。
 *
 * @param selectedTab 当前选中的 Tab
 * @param uploadedState 已上传 Tab 的分页状态
 * @param uploadingState 审核中 Tab 的分页状态
 * @param uploadedSort 已上传排序方式
 * @param uploadingSort 审核中排序方式
 */
data class CreatorCenterUiState(
    val selectedTab: CreatorTab = CreatorTab.Uploaded,
    val uploadedState: PageState<PagedList<MyListItems<HanimeInfo>>> = PageState.Loading,
    val uploadingState: PageState<PagedList<MyListItems<CreatorUploadingItem>>> = PageState.Loading,
    val uploadedSort: CreatorSort = CreatorSort.Latest,
    val uploadingSort: CreatorSort = CreatorSort.Latest,
)

/**
 * 创作者中心用户交互事件。
 */
sealed interface CreatorCenterEvent {
    /** 切换 Tab */
    data class OnTabChange(val tab: CreatorTab) : CreatorCenterEvent

    /** 切换排序并刷新 */
    data class OnSortChange(val tab: CreatorTab, val sort: CreatorSort) : CreatorCenterEvent

    /** 加载更多 */
    data class OnLoadMore(val tab: CreatorTab) : CreatorCenterEvent

    /** 跳到指定页 */
    data class OnGoToPage(val tab: CreatorTab, val page: Int) : CreatorCenterEvent

    /** 刷新 */
    data class OnRefresh(val tab: CreatorTab) : CreatorCenterEvent

    /** 打开视频 */
    data class OnOpenUploadedVideo(val item: HanimeInfo) : CreatorCenterEvent

    /** 打开审核中视频 */
    data class OnOpenUploadingVideo(val item: CreatorUploadingItem) : CreatorCenterEvent

    /** 返回 */
    data object OnBack : CreatorCenterEvent
}
