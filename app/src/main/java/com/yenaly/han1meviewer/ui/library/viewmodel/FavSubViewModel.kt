package com.yenaly.han1meviewer.ui.library.viewmodel

import android.content.Context
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.model.MyListType
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class FavSubViewModel @Inject constructor(@ApplicationContext context: Context) : MyListSubViewModel(MyListType.FAV_VIDEO) {

    private var csrfToken: String? = null

    val favVideoStateFlow: StateFlow<PageState<PagedList<MyListItems<HanimeInfo>>>> = itemsState

    override fun onPageLoaded(info: MyListItems<HanimeInfo>) {
        csrfToken = info.csrfToken
    }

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
            identifier = videoCode,
        )
    }
}