package com.yenaly.han1meviewer.ui.viewmodel.mylist

import android.app.Application
import com.yenaly.han1meviewer.Preferences
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.model.MyListType
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.viewmodel.AppViewModel.csrfToken
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

class WatchLaterSubViewModel(application: Application) : MyListSubViewModel(application) {

    var watchLaterPage = 1

    val watchLaterStateFlow: StateFlow<PageState<MyListItems<HanimeInfo>>> = itemsStateFlow.asStateFlow()
    val watchLaterFlow: StateFlow<List<HanimeInfo>> = itemsFlow.asStateFlow()

    fun getMyWatchLaterItems(page: Int) {
        loadItems(MyListType.WATCH_LATER, Preferences.savedUserId, page)
    }

    private val _deleteMyWatchLaterFlow = MutableSharedFlow<PageState<Boolean>>()
    val deleteMyWatchLaterFlow = _deleteMyWatchLaterFlow.asSharedFlow()

    fun deleteMyWatchLater(videoCode: String) {
        deleteItem(
            deleteCall = {
                NetworkRepo.addToMyList(
                    listCode = "save",
                    videoCode = videoCode,
                    isChecked = false,
                    csrfToken = csrfToken,
                )
            },
            emitTo = _deleteMyWatchLaterFlow,
            identifier = videoCode,
            mapState = { state ->
                when (state) {
                    is PageState.Error -> PageState.Error(state.throwable)
                    PageState.Loading -> PageState.Loading
                    is PageState.Success -> PageState.Success(true)
                    else -> PageState.Error(IllegalStateException("unexpected state: $state"))
                }
            },
        )
    }

    override fun clearMyListItems() {
        super.clearMyListItems()
        watchLaterPage = 1
    }
}