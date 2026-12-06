package com.yenaly.han1meviewer.ui.library.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.model.MyListType
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.ui.viewmodel.PagedListLoader
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.ui.viewmodel.collectActionResult
import com.yenaly.han1meviewer.ui.viewmodel.emitRefreshResult
import com.yenaly.han1meviewer.ui.viewmodel.emitSuccess
import com.yenaly.han1meviewer.ui.viewmodel.observeLoginState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * 「我的」视频列表子页（收藏 / 稍后观看）的公共基类，子类只提供 [MyListType] 和删除逻辑。
 */
abstract class MyListSubViewModel(
    private val listType: MyListType,
) : ViewModel() {

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()


    private val loader = PagedListLoader.ofItems(
        onUserRefreshFinished = { _effects.emitRefreshResult(it) },
        scope = viewModelScope,
        key = HanimeInfo::videoCode,
        fetch = { page -> NetworkRepo.getMyListItems(Preferences.savedUserId, listType, page) },
        items = { it.hanimeInfo },
        wrap = { accumulated, incoming -> incoming.copy(hanimeInfo = accumulated) },
        totalPages = { it.maxPage },
        onPageLoaded = { _, info -> onPageLoaded(info) },
    )

    val itemsState: StateFlow<PageState<PagedList<MyListItems<HanimeInfo>>>> get() = loader.state

    init {
        observeLoginState(
            // 登出后列表已清空，登录新账号时自动加载，不必重新进入页面
            onLogin = { if (itemsState.value.dataOrNull == null) refresh() },
            onLogout = { loader.clear() },
        )
    }

    /** 某页加载完成后的钩子，例如记录 csrfToken。 */
    protected open fun onPageLoaded(info: MyListItems<HanimeInfo>) {}

    fun refresh() = loader.refresh()
    fun loadMore() = loader.loadMore()
    fun goToPage(page: Int) = loader.goToPage(page)

    open fun clearMyListItems() = loader.clear()

    /** 删除一条记录：成功后从列表移除并提示，失败提示由 [collectActionResult] 统一给出。 */
    protected fun deleteItem(
        deleteCall: suspend () -> Flow<PageState<*>>,
        identifier: String,
    ) {
        viewModelScope.launch {
            _effects.collectActionResult(deleteCall(), failedResId = R.string.delete_failed) {
                loader.update { it.copy(hanimeInfo = it.hanimeInfo.filterNot { v -> v.videoCode == identifier }) }
                _effects.emitSuccess(R.string.delete_success)
            }
        }
    }
}
