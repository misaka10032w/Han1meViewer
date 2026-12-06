package com.yenaly.han1meviewer.ui.library.viewmodel

import android.content.Context
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.model.MyListType
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class WatchLaterSubViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val appSession: AppSession,
) : MyListSubViewModel(MyListType.WATCH_LATER) {

    val watchLaterStateFlow: StateFlow<PageState<PagedList<MyListItems<HanimeInfo>>>> = itemsState

    fun deleteMyWatchLater(videoCode: String) {
        deleteItem(
            deleteCall = {
                NetworkRepo.addToMyList(
                    listCode = "save",
                    videoCode = videoCode,
                    isChecked = false,
                    csrfToken = appSession.csrfToken.value,
                )
            },
            identifier = videoCode,
        )
    }
}