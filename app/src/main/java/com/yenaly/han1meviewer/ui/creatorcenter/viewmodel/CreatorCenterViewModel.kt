package com.yenaly.han1meviewer.ui.creatorcenter.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.CreatorSort
import com.yenaly.han1meviewer.logic.model.CreatorTab
import com.yenaly.han1meviewer.logic.model.CreatorUploadingItem
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.ui.creatorcenter.model.CreatorCenterUiState
import com.yenaly.han1meviewer.ui.viewmodel.PagedListLoader
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.ui.viewmodel.emitRefreshResult
import com.yenaly.han1meviewer.ui.viewmodel.observeLoginState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * 创作者中心。两个 tab 各一个分页加载器，数据 / 页码 / 刷新与加载下一页进度都在各自的 state 里。
 */
@HiltViewModel
class CreatorCenterViewModel @Inject constructor(@ApplicationContext private val context: Context) : ViewModel() {

    private val _selectedTab = MutableStateFlow(CreatorTab.Uploaded)
    private val _uploadedSort = MutableStateFlow(CreatorSort.Latest)
    private val _uploadingSort = MutableStateFlow(CreatorSort.Latest)

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    private val uploaded = PagedListLoader.ofItems(
        onUserRefreshFinished = { _effects.emitRefreshResult(it) },
        scope = viewModelScope,
        key = HanimeInfo::videoCode,
        fetch = { page -> NetworkRepo.getUploadedVideos(requireUserId(), _uploadedSort.value, page) },
        items = { it.hanimeInfo },
        wrap = { accumulated, incoming -> incoming.copy(hanimeInfo = accumulated) },
        totalPages = { it.maxPage },
    )

    private val uploading = PagedListLoader.ofItems(
        onUserRefreshFinished = { _effects.emitRefreshResult(it) },
        scope = viewModelScope,
        key = CreatorUploadingItem::videoCode,
        fetch = { page -> NetworkRepo.getUploadingVideos(requireUserId(), _uploadingSort.value, page) },
        items = { it.hanimeInfo },
        wrap = { accumulated, incoming -> incoming.copy(hanimeInfo = accumulated) },
        totalPages = { it.maxPage },
    )

    init {
        // 加载仍由页面按当前标签触发，这里只负责登出时清空本账号的数据
        observeLoginState(
            onLogin = {},
            onLogout = {
                uploaded.clear()
                uploading.clear()
            },
        )
    }

    val uiState: StateFlow<CreatorCenterUiState> = combine(
        _selectedTab,
        _uploadedSort, _uploadingSort,
        uploaded.state, uploading.state,
    ) { tab, uploadedSort, uploadingSort, uploadedState, uploadingState ->
        CreatorCenterUiState(
            selectedTab = tab,
            uploadedSort = uploadedSort,
            uploadingSort = uploadingSort,
            uploadedState = uploadedState,
            uploadingState = uploadingState,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CreatorCenterUiState())

    private fun requireUserId(): String {
        val userId = Preferences.savedUserId
        if (userId.isBlank()) throw IllegalStateException(context.getString(R.string.not_logged_in_currently))
        return userId
    }

    fun selectTab(tab: CreatorTab) {
        _selectedTab.value = tab
    }

    fun refreshUploaded(sort: CreatorSort = _uploadedSort.value) {
        val sortChanged = _uploadedSort.value != sort
        _uploadedSort.value = sort
        uploaded.refresh(keepCache = !sortChanged)
    }

    fun loadMoreUploaded() = uploaded.loadMore()

    fun goToPageUploaded(page: Int) = uploaded.goToPage(page)

    fun refreshUploading(sort: CreatorSort = _uploadingSort.value) {
        val sortChanged = _uploadingSort.value != sort
        _uploadingSort.value = sort
        uploading.refresh(keepCache = !sortChanged)
    }

    fun loadMoreUploading() = uploading.loadMore()

    fun goToPageUploading(page: Int) = uploading.goToPage(page)
}