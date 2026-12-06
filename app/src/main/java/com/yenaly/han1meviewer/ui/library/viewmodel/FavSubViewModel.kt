package com.yenaly.han1meviewer.ui.library.viewmodel

import android.content.Context
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.model.MyListType
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class FavSubViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val appSession: AppSession,
) : MyListSubViewModel(MyListType.FAV_VIDEO) {

    val favVideoStateFlow: StateFlow<PageState<PagedList<MyListItems<HanimeInfo>>>> = itemsState

    fun deleteMyFavVideo(videoCode: String) {
        deleteItem(
            deleteCall = {
                NetworkRepo.addToMyFavVideo(
                    videoCode = videoCode,
                    likeStatus = true,
                    currentUserId = Preferences.savedUserId,
                    token = appSession.csrfToken.value,
                )
            },
            identifier = videoCode,
        )
    }
}