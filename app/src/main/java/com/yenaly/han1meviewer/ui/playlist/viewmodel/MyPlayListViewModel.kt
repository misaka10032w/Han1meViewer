package com.yenaly.han1meviewer.ui.playlist.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.constant.EMPTY_STRING
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.model.Playlists
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.ui.playlist.model.PlaylistUiState
import com.yenaly.han1meviewer.ui.viewmodel.PagedListLoader
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.ui.viewmodel.collectActionResult
import com.yenaly.han1meviewer.ui.viewmodel.emitRefreshResult
import com.yenaly.han1meviewer.ui.viewmodel.emitSuccess
import com.yenaly.han1meviewer.ui.viewmodel.observeLoginState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaylistSheetScrollState(
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0,
)

/** 清单已被删除，页面需要关闭清单弹层。 */
data object PlaylistDeleted : UiEffect

/**
 * 播放清单。主列表和弹层（单个清单内的视频）各一个分页加载器。
 */
@HiltViewModel
class MyPlayListViewModel @Inject constructor(private val appSession: AppSession) : ViewModel() {

    // ---------- 主列表：我的全部播放清单 ----------

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()


    private val playlistsLoader = PagedListLoader.ofItems(
        onUserRefreshFinished = { _effects.emitRefreshResult(it) },
        scope = viewModelScope,
        key = Playlists.Playlist::listCode,
        fetch = { page -> NetworkRepo.getPlaylists(page, Preferences.savedUserId) },
        items = { it.playlists },
        wrap = { accumulated, incoming -> incoming.copy(playlists = accumulated) },
        totalPages = { it.maxPage },
    )

    val myPlaylistsFlow: StateFlow<PageState<PagedList<Playlists>>> = playlistsLoader.state

    fun refreshMyPlayList() = playlistsLoader.refresh()

    fun loadMoreMyPlayList() = playlistsLoader.loadMore()

    fun goToPlaylistListPage(page: Int) = playlistsLoader.goToPage(page)

    // ---------- 弹层：单个清单内的视频 ----------

    private var currentListCode: String = EMPTY_STRING
    private val _playlistDesc = MutableStateFlow<String?>(null)
    val playlistDesc = _playlistDesc.asStateFlow()

    private val playlistLoader = PagedListLoader.ofItems(
        onUserRefreshFinished = { _effects.emitRefreshResult(it) },
        scope = viewModelScope,
        key = HanimeInfo::videoCode,
        fetch = { page -> NetworkRepo.getMyPlayListItems(page, currentListCode) },
        items = { it.hanimeInfo },
        wrap = { accumulated, incoming -> incoming.copy(hanimeInfo = accumulated) },
        totalPages = { it.maxPage },
        onPageLoaded = { _, info -> _playlistDesc.value = info.desc },
    )

    val playlistStateFlow: StateFlow<PageState<PagedList<MyListItems<HanimeInfo>>>> = playlistLoader.state

    init {
        observeLoginState(
            // 登出后列表已清空，登录新账号时自动加载，不必重新进入页面
            onLogin = { if (playlistsLoader.state.value.dataOrNull == null) refreshMyPlayList() },
            onLogout = {
                playlistsLoader.clear()
                clearPlaylistItems()
            },
        )
    }

    /** 弹层刷新总是清空旧内容重新加载（仍在飞的上一个清单的请求会被打断）。 */
    fun refreshPlaylistItems(listCode: String) {
        if (listCode.isBlank()) return
        currentListCode = listCode
        _playlistDesc.value = null
        playlistLoader.refresh(keepCache = false)
    }

    fun loadMorePlaylistItems(listCode: String) {
        if (listCode.isBlank()) return
        currentListCode = listCode
        playlistLoader.loadMore()
    }

    fun goToPlaylistPage(page: Int, listCode: String) {
        if (listCode.isBlank()) return
        currentListCode = listCode
        playlistLoader.goToPage(page)
    }

    fun clearPlaylistItems() = playlistLoader.clear()

    // ---------- 弹层状态 ----------

    private val _showSheet = MutableStateFlow(false)
    private val _currentListInfo = MutableStateFlow<Pair<String, String>?>(null)
    val currentListInfo = _currentListInfo.asStateFlow()
    private val _playlistSheetScrollStates = MutableStateFlow<Map<String, PlaylistSheetScrollState>>(emptyMap())

    val mainUiState: StateFlow<PlaylistUiState> = combine(
        _showSheet,
        _currentListInfo,
    ) { showSheet, info ->
        PlaylistUiState(
            showSheet = showSheet,
            selectedListCode = info?.first ?: "",
            selectedListTitle = info?.second ?: "",
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlaylistUiState())

    fun setShowSheet(value: Boolean) {
        _showSheet.value = value
    }

    fun setListInfo(code: String, title: String) {
        _currentListInfo.value = code to title
    }

    fun updatePlaylistSheetScrollState(
        listCode: String,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
    ) {
        if (listCode.isBlank()) return
        _playlistSheetScrollStates.update { prev ->
            prev + (
                listCode to PlaylistSheetScrollState(
                    firstVisibleItemIndex = firstVisibleItemIndex,
                    firstVisibleItemScrollOffset = firstVisibleItemScrollOffset,
                )
                )
        }
    }

    fun getPlaylistSheetScrollState(listCode: String): PlaylistSheetScrollState {
        return _playlistSheetScrollStates.value[listCode] ?: PlaylistSheetScrollState()
    }

    // ---------- 动作结果：提示与成功后的刷新都由 VM 发出，页面只收集 effects ----------

    // 从清单里移除某视频
    fun deleteFromPlaylist(itemId: String, position: Int) {
        viewModelScope.launch {
            _effects.collectActionResult(
                NetworkRepo.deleteMyListItems(itemId, position, appSession.csrfToken.value),
                failedResId = R.string.delete_failed,
            ) {
                playlistLoader.update { payload ->
                    if (position !in payload.hanimeInfo.indices) payload
                    else payload.copy(
                        hanimeInfo = payload.hanimeInfo.toMutableList().also { list -> list.removeAt(position) }
                    )
                }
                // 清单内的视频数会变，主列表同步刷新
                playlistsLoader.refresh()
                _effects.emitSuccess(R.string.delete_success)
            }
        }
    }

    // 编辑或删除 Playlist
    fun modifyPlaylist(listCode: String, title: String, desc: String, delete: Boolean) {
        viewModelScope.launch {
            _effects.collectActionResult(
                NetworkRepo.modifyPlaylist(listCode, title, desc, delete, appSession.csrfToken.value),
                failedResId = R.string.modify_failed,
            ) { result ->
                if (result.isDeleted) {
                    clearPlaylistItems()
                    _effects.emitSuccess(R.string.delete_success)
                    _effects.emit(PlaylistDeleted)
                } else {
                    // 弹层标题取自点击清单时记下的 currentListInfo，改完要同步，否则要重新打开弹层才会更新
                    if (_currentListInfo.value?.first == listCode) {
                        setListInfo(listCode, title)
                    }
                    _effects.emitSuccess(R.string.modify_success)
                    refreshPlaylistItems(listCode)
                }
                playlistsLoader.refresh()
            }
        }
    }

    // 创建 Playlist
    fun createPlaylist(title: String, description: String) {
        viewModelScope.launch {
            _effects.collectActionResult(
                NetworkRepo.createPlaylist(EMPTY_STRING, title, description, appSession.csrfToken.value),
                failedResId = R.string.add_failed,
            ) {
                playlistsLoader.refresh()
                _effects.emitSuccess(R.string.add_success)
            }
        }
    }
}
