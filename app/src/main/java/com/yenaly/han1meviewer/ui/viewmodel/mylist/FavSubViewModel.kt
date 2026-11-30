package com.yenaly.han1meviewer.ui.viewmodel.mylist

import android.app.Application
import com.yenaly.han1meviewer.Preferences
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.model.MyListType
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow

class FavSubViewModel(application: Application) : MyListSubViewModel(application, MyListType.FAV_VIDEO) {

    private var csrfToken: String? = null

    val favVideoStateFlow: StateFlow<PageState<PagedList<MyListItems<HanimeInfo>>>> = itemsState

    override fun onPageLoaded(info: MyListItems<HanimeInfo>) {
        csrfToken = info.csrfToken
    }

    private val _deleteMyFavVideoFlow = MutableSharedFlow<PageState<Boolean>>()
    val deleteMyFavVideoFlow = _deleteMyFavVideoFlow.asSharedFlow()

    fun deleteMyFavVideo(videoCode: String) {
        deleteItem(
            deleteCall = {
                NetworkRepo.addToMyFavVideo(
                    videoCode = videoCode,
                    likeStatus = true,
                    currentUserId = Preferences.savedUserId,
                    token = csrfToken,
                )
            },
            emitTo = _deleteMyFavVideoFlow,
            identifier = videoCode,
            mapState = { it },
        )
    }
}
