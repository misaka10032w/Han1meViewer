package com.yenaly.han1meviewer.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.EMPTY_STRING
import com.yenaly.han1meviewer.Preferences
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.ModifiedPlaylistArgs
import com.yenaly.han1meviewer.logic.model.MyListItems
import com.yenaly.han1meviewer.logic.model.Playlists
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.canLoadMore
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isBusy
import com.yenaly.han1meviewer.ui.screen.home.myplaylist.PlaylistUiState
import com.yenaly.han1meviewer.ui.viewmodel.AppViewModel.csrfToken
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

data class PlaylistSheetScrollState(
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0,
)

/**
 * 播放清单。主列表和弹层（单个清单内的视频）各是一个分页状态流，进度在各自 Success 的标记里。
 */
class MyPlayListViewModelV2 : ViewModel() {

    // ---------- 主列表：我的全部播放清单 ----------
    private val _myPlaylistsFlow =
        MutableStateFlow<PageState<PagedList<Playlists>>>(PageState.Loading)
    val myPlaylistsFlow: StateFlow<PageState<PagedList<Playlists>>> = _myPlaylistsFlow.asStateFlow()

    fun refreshMyPlayList() = loadPlaylists(page = 1, refresh = true)

    fun loadMoreMyPlayList() {
        val current = _myPlaylistsFlow.value
        if (!current.canLoadMore) return
        val paged = current.dataOrNull ?: return
        loadPlaylists(page = paged.page + 1, refresh = false)
    }

    fun goToPlaylistListPage(page: Int) {
        if (_myPlaylistsFlow.value.isBusy) return
        _myPlaylistsFlow.value = PageState.Loading
        loadPlaylists(page = page, refresh = true)
    }

    private fun loadPlaylists(page: Int, refresh: Boolean) {
        val current = _myPlaylistsFlow.value
        if (current.isBusy) return
        val cached = current.dataOrNull
        // 已有数据时的刷新是用户主动触发的，结束后要给反馈
        val userRefresh = refresh && cached != null
        _myPlaylistsFlow.value = when {
            cached == null -> PageState.Loading
            refresh -> PageState.Success(cached, isRefreshing = true)
            else -> PageState.Success(cached, isNextPageLoading = true)
        }
        val userId = Preferences.savedUserId
        viewModelScope.launch {
            NetworkRepo.getPlaylists(page, userId).collect { state ->
                when (state) {
                    is PageState.Success -> {
                        val info = state.info
                        val base = if (refresh) emptyList() else cached?.items?.playlists.orEmpty()
                        val merged = (base + info.playlists).distinctBy(Playlists.Playlist::listCode)
                        publishPlaylists(
                            items = Playlists(merged, info.csrfToken, info.maxPage),
                            page = page,
                            hasMore = merged.size > base.size,
                        )
                        if (userRefresh) toastRefreshResult(success = true)
                    }

                    // 越界页码：仓库发 Empty / NoMoreData，这一页没有数据
                    PageState.Empty, PageState.NoMoreData -> {
                        val kept = if (refresh) Playlists(emptyList()) else cached?.items ?: Playlists(emptyList())
                        publishPlaylists(items = kept, page = page, hasMore = false)
                        if (userRefresh) toastRefreshResult(success = true)
                    }

                    is PageState.Error -> {
                        _myPlaylistsFlow.value = PageState.Error(state.throwable, cached)
                        if (userRefresh) toastRefreshResult(success = false)
                    }
                    // 仓库的 Loading 不透传
                    else -> Unit
                }
            }
        }
    }

    // 空页不计入已加载页数
    private fun publishPlaylists(items: Playlists, page: Int, hasMore: Boolean) {
        _myPlaylistsFlow.value = PageState.Success(
            PagedList(
                items = items,
                page = if (hasMore) page else (page - 1).coerceAtLeast(1),
                totalPages = items.maxPage,
                hasMore = hasMore,
            )
        )
    }

    // ---------- 弹层：单个清单内的视频 ----------

    private val _playlistStateFlow =
        MutableStateFlow<PageState<PagedList<MyListItems<HanimeInfo>>>>(PageState.Loading)
    val playlistStateFlow = _playlistStateFlow.asStateFlow()
    private val _playlistDesc = MutableStateFlow<String?>(null)
    val playlistDesc = _playlistDesc.asStateFlow()

    /** 弹层刷新总是清空旧内容重新加载。 */
    fun refreshPlaylistItems(listCode: String) {
        _playlistStateFlow.value = PageState.Loading
        _playlistDesc.value = null
        loadPlaylistItems(listCode, page = 1, refresh = true)
    }

    fun loadMorePlaylistItems(listCode: String) {
        val current = _playlistStateFlow.value
        if (!current.canLoadMore) return
        val paged = current.dataOrNull ?: return
        loadPlaylistItems(listCode, page = paged.page + 1, refresh = false)
    }

    fun goToPlaylistPage(page: Int, listCode: String) {
        if (_playlistStateFlow.value.isBusy) return
        _playlistStateFlow.value = PageState.Loading
        loadPlaylistItems(listCode, page = page, refresh = true)
    }

    private fun loadPlaylistItems(listCode: String, page: Int, refresh: Boolean) {
        if (listCode.isBlank()) return
        val current = _playlistStateFlow.value
        if (current.isBusy) return
        val cached = current.dataOrNull
        if (current !is PageState.Loading) {
            _playlistStateFlow.value = when {
                cached == null -> PageState.Loading
                refresh -> PageState.Success(cached, isRefreshing = true)
                else -> PageState.Success(cached, isNextPageLoading = true)
            }
        }
        viewModelScope.launch {
            NetworkRepo.getMyPlayListItems(page, listCode).collect { state ->
                Log.i("getPlaylistItems", "page:$page state:$state")
                when (state) {
                    is PageState.Success -> {
                        val info = state.info
                        _playlistDesc.value = info.desc
                        val base = if (refresh) emptyList() else cached?.items?.hanimeInfo.orEmpty()
                        val merged = (base + info.hanimeInfo).distinctBy(HanimeInfo::videoCode)
                        publishPlaylistItems(
                            items = MyListItems(merged, info.desc, info.csrfToken, info.maxPage),
                            page = page,
                            hasMore = merged.size > base.size,
                        )
                    }

                    // 越界页码：仓库发 Empty / NoMoreData，这一页没有数据
                    PageState.Empty, PageState.NoMoreData -> {
                        val kept = if (refresh) MyListItems(emptyList()) else cached?.items ?: MyListItems(emptyList())
                        publishPlaylistItems(items = kept, page = page, hasMore = false)
                    }

                    is PageState.Error -> _playlistStateFlow.value = PageState.Error(state.throwable, cached)
                    // 仓库的 Loading 不透传
                    else -> Unit
                }
            }
        }
    }

    // 空页不计入已加载页数
    private fun publishPlaylistItems(items: MyListItems<HanimeInfo>, page: Int, hasMore: Boolean) {
        _playlistStateFlow.value = PageState.Success(
            PagedList(
                items = items,
                page = if (hasMore) page else (page - 1).coerceAtLeast(1),
                totalPages = items.maxPage,
                hasMore = hasMore,
            )
        )
    }

    fun clearPlaylistItems() {
        _playlistStateFlow.value = PageState.Loading
    }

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

    // ---------- 动作结果 ----------

    private val _deleteFromPlaylistFlow = MutableSharedFlow<PageState<Int>>()
    val deleteFromPlaylistFlow = _deleteFromPlaylistFlow.asSharedFlow()

    // 从清单里移除某视频
    fun deleteFromPlaylist(itemId: String, position: Int) {
        viewModelScope.launch {
            NetworkRepo.deleteMyListItems(itemId, position, csrfToken).collect {
                _deleteFromPlaylistFlow.emit(it)
                if (it is PageState.Success) {
                    _playlistStateFlow.update { state ->
                        if (state !is PageState.Success) return@update state
                        val items = state.info.items.hanimeInfo.toMutableList()
                        if (position in items.indices) items.removeAt(position)
                        state.copy(info = state.info.copy(items = state.info.items.copy(hanimeInfo = items)))
                    }
                }
            }
        }
    }

    private val _modifyPlaylistFlow = MutableSharedFlow<PageState<ModifiedPlaylistArgs>>()
    val modifyPlaylistFlow = _modifyPlaylistFlow.asSharedFlow()
    // 编辑 Playlist
    fun modifyPlaylist(listCode: String, title: String, desc: String, delete: Boolean) {
        Log.i("modify_playlist", "$listCode,$title,$desc")
        viewModelScope.launch {
            NetworkRepo.modifyPlaylist(listCode, title, desc, delete, csrfToken).collect {
                _modifyPlaylistFlow.emit(it)
                if (delete) clearPlaylistItems()
            }
        }
    }

    private val _createPlaylistFlow = MutableSharedFlow<PageState<Unit>>()
    val createPlaylistFlow = _createPlaylistFlow.asSharedFlow()

    // 创建 Playlist
    fun createPlaylist(title: String, description: String) {
        viewModelScope.launch {
            NetworkRepo.createPlaylist(EMPTY_STRING, title, description, csrfToken).collect {
                _createPlaylistFlow.emit(it)
            }
        }
    }
}
