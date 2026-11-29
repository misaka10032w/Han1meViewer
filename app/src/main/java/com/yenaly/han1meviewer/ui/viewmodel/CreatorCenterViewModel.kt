package com.yenaly.han1meviewer.ui.viewmodel

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.base.BaseViewModel
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.CreatorSort
import com.yenaly.han1meviewer.logic.model.CreatorTab
import com.yenaly.han1meviewer.logic.model.CreatorUploadingItem
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.screen.home.creatorcenter.CreatorCenterUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CreatorCenterViewModel(application: Application) : BaseViewModel(application) {

    private val _selectedTab = MutableStateFlow(CreatorTab.Uploaded)

    private val _uploadedSort = MutableStateFlow(CreatorSort.Latest)
    private val _uploadingSort = MutableStateFlow(CreatorSort.Latest)

    private val _uploadedItems = MutableStateFlow(emptyList<HanimeInfo>())
    private val _uploadingItems = MutableStateFlow(emptyList<CreatorUploadingItem>())

    private val _uploadedState = MutableStateFlow<PageState<MyListItems<HanimeInfo>>>(PageState.Loading)
    private val _uploadingState = MutableStateFlow<PageState<MyListItems<CreatorUploadingItem>>>(PageState.Loading)

    private val _uploadedPage = MutableStateFlow(0)
    private val _uploadingPage = MutableStateFlow(0)

    private val _uploadedTotalPages = MutableStateFlow(1)
    private val _uploadingTotalPages = MutableStateFlow(1)

    private val _uploadedLoadingMore = MutableStateFlow(false)
    private val _uploadingLoadingMore = MutableStateFlow(false)

    private var uploadedRefreshing = false
    private var uploadingRefreshing = false

    /** 对外暴露的唯一 UI 状态流。 */
    val uiState: StateFlow<CreatorCenterUiState> = combine(
        _selectedTab,
        _uploadedItems, _uploadingItems,
        _uploadedState, _uploadingState,
        _uploadedSort, _uploadingSort,
        _uploadedPage, _uploadingPage,
        _uploadedTotalPages, _uploadingTotalPages,
        _uploadedLoadingMore, _uploadingLoadingMore,
    ) { array ->
        @Suppress("UNCHECKED_CAST")
        CreatorCenterUiState(
            selectedTab = array[0] as CreatorTab,
            uploadedItems = array[1] as List<HanimeInfo>,
            uploadingItems = array[2] as List<CreatorUploadingItem>,
            uploadedState = array[3] as PageState<*>,
            uploadingState = array[4] as PageState<*>,
            uploadedSort = array[5] as CreatorSort,
            uploadingSort = array[6] as CreatorSort,
            uploadedPage = array[7] as Int,
            uploadingPage = array[8] as Int,
            uploadedTotalPages = array[9] as Int,
            uploadingTotalPages = array[10] as Int,
            uploadedLoadingMore = array[11] as Boolean,
            uploadingLoadingMore = array[12] as Boolean,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CreatorCenterUiState())

    fun selectTab(tab: CreatorTab) {
        _selectedTab.value = tab
    }

    fun refreshUploaded(sort: CreatorSort = _uploadedSort.value) {
        _uploadedSort.value = sort
        uploadedRefreshing = true
        _uploadedPage.value = 0
        _uploadedItems.value = emptyList()
        _uploadedState.value = PageState.Loading
        loadUploadedPage(1)
    }

    fun loadMoreUploaded() {
        if (_uploadedLoadingMore.value || _uploadedState.value is PageState.Loading || _uploadedState.value is PageState.NoMoreData) return
        loadUploadedPage(_uploadedPage.value + 1)
    }

    fun goToPageUploaded(page: Int) {
        if (_uploadedLoadingMore.value) return
        uploadedRefreshing = true
        _uploadedPage.value = 0
        _uploadedItems.value = emptyList()
        _uploadedState.value = PageState.Loading
        loadUploadedPage(page)
    }

    fun refreshUploading(sort: CreatorSort = _uploadingSort.value) {
        _uploadingSort.value = sort
        uploadingRefreshing = true
        _uploadingPage.value = 0
        _uploadingItems.value = emptyList()
        _uploadingState.value = PageState.Loading
        loadUploadingPage(1)
    }

    fun loadMoreUploading() {
        if (_uploadingLoadingMore.value || _uploadingState.value is PageState.Loading || _uploadingState.value is PageState.NoMoreData) return
        loadUploadingPage(_uploadingPage.value + 1)
    }

    fun goToPageUploading(page: Int) {
        if (_uploadingLoadingMore.value) return
        uploadingRefreshing = true
        _uploadingPage.value = 0
        _uploadingItems.value = emptyList()
        _uploadingState.value = PageState.Loading
        loadUploadingPage(page)
    }

    fun isLoggedIn(): Boolean = Preferences.isAlreadyLogin && Preferences.savedUserId.isNotBlank()

    private fun loadUploadedPage(page: Int) {
        val userId = Preferences.savedUserId
        if (userId.isBlank()) {
            _uploadedState.value = PageState.Error(IllegalStateException(application.getString(R.string.not_logged_in_currently)))
            return
        }
        _uploadedLoadingMore.value = !uploadedRefreshing && _uploadedItems.value.isNotEmpty()
        viewModelScope.launch {
            NetworkRepo.getUploadedVideos(userId, _uploadedSort.value, page).collect { state ->
                _uploadedState.value = state
                _uploadedItems.update { previous ->
                    when (state) {
                        is PageState.Success -> {
                            val incoming = state.info.hanimeInfo
                            _uploadedTotalPages.value = state.info.maxPage
                            if (incoming.isEmpty()) {
                                _uploadedState.value = PageState.NoMoreData
                            } else {
                                _uploadedPage.value = page
                            }
                            val base = if (uploadedRefreshing) emptyList() else previous
                            uploadedRefreshing = false
                            _uploadedLoadingMore.value = false
                            (base + incoming).distinctBy(HanimeInfo::videoCode)
                        }

                        is PageState.Loading -> previous
                        else -> {
                            uploadedRefreshing = false
                            _uploadedLoadingMore.value = false
                            previous
                        }
                    }
                }
            }
        }
    }

    private fun loadUploadingPage(page: Int) {
        val userId = Preferences.savedUserId
        if (userId.isBlank()) {
            _uploadingState.value = PageState.Error(IllegalStateException(application.getString(R.string.not_logged_in_currently)))
            return
        }
        _uploadingLoadingMore.value = !uploadingRefreshing && _uploadingItems.value.isNotEmpty()
        viewModelScope.launch {
            NetworkRepo.getUploadingVideos(userId, _uploadingSort.value, page).collect { state ->
                _uploadingState.value = state
                _uploadingItems.update { previous ->
                    when (state) {
                        is PageState.Success -> {
                            val incoming = state.info.hanimeInfo
                            _uploadingTotalPages.value = state.info.maxPage
                            if (incoming.isEmpty()) {
                                _uploadingState.value = PageState.NoMoreData
                            } else {
                                _uploadingPage.value = page
                            }
                            val base = if (uploadingRefreshing) emptyList() else previous
                            uploadingRefreshing = false
                            _uploadingLoadingMore.value = false
                            (base + incoming).distinctBy(CreatorUploadingItem::videoCode)
                        }

                        is PageState.Loading -> previous
                        else -> {
                            uploadingRefreshing = false
                            _uploadingLoadingMore.value = false
                            previous
                        }
                    }
                }
            }
        }
    }
}
