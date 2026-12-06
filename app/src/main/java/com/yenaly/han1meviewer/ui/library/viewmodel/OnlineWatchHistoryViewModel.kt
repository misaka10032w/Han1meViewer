package com.yenaly.han1meviewer.ui.library.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.model.OnlineWatchHistorySort
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.ui.viewmodel.PagedListLoader
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.ui.viewmodel.collectActionResult
import com.yenaly.han1meviewer.ui.viewmodel.emitRefreshResult
import com.yenaly.han1meviewer.ui.viewmodel.emitSuccess
import com.yenaly.han1meviewer.ui.viewmodel.observeLoginState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 在线观看记录。刷新 / 加载下一页的进度都在 [state] 的 Success 字段里。
 */
@HiltViewModel
class OnlineWatchHistoryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appSession: AppSession,
) : ViewModel() {

    private val _selectedSort = MutableStateFlow(OnlineWatchHistorySort.Latest)
    val selectedSort = _selectedSort.asStateFlow()

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()


    private val loader = PagedListLoader.ofItems(
        onUserRefreshFinished = { _effects.emitRefreshResult(it) },
        scope = viewModelScope,
        key = HanimeInfo::videoCode,
        fetch = { page ->
            val userId = Preferences.savedUserId
            if (userId.isBlank()) {
                throw IllegalStateException(context.getString(R.string.not_logged_in_currently))
            }
            NetworkRepo.getOnlineWatchHistories(userId, _selectedSort.value, page)
        },
        items = { it.hanimeInfo },
        wrap = { accumulated, incoming -> incoming.copy(hanimeInfo = accumulated) },
        totalPages = { it.maxPage },
    )

    val state: StateFlow<PageState<PagedList<MyListItems<HanimeInfo>>>> get() = loader.state

    init {
        observeLoginState(
            // 登出后列表已清空，登录新账号时自动加载，不必重新进入页面
            onLogin = { if (state.value.dataOrNull == null) refresh() },
            onLogout = { loader.clear() },
        )
    }

    /** 换了排序时清空重载。 */
    fun refresh(sort: OnlineWatchHistorySort = _selectedSort.value) {
        val sortChanged = _selectedSort.value != sort
        _selectedSort.value = sort
        loader.refresh(keepCache = !sortChanged)
    }

    fun loadNextPage() = loader.loadMore()

    fun goToPage(page: Int) = loader.goToPage(page)

    fun deleteItem(item: HanimeInfo) {
        val position = loader.state.value.dataOrNull?.items?.hanimeInfo
            ?.indexOfFirst { it.videoCode == item.videoCode } ?: -1
        if (position < 0) return
        viewModelScope.launch {
            _effects.collectActionResult(
                NetworkRepo.deleteOnlineWatchHistory(
                    videoCode = item.videoCode,
                    position = position,
                    csrfToken = appSession.csrfToken.value,
                ),
                failedResId = R.string.delete_failed,
            ) {
                loader.update {
                    it.copy(hanimeInfo = it.hanimeInfo.filterNot { v -> v.videoCode == item.videoCode })
                }
                _effects.emitSuccess(R.string.delete_success)
            }
        }
    }
}