package com.yenaly.han1meviewer.ui.comment.history

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.UserCommentHistoryFilter
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.viewmodel.PagedListLoader
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.ui.viewmodel.emitRefreshResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

@HiltViewModel
class UserCommentHistoryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _filter = MutableStateFlow(UserCommentHistoryFilter.ALL)
    val filter = _filter.asStateFlow()

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    private var currentFilter = UserCommentHistoryFilter.ALL

    private val loader = PagedListLoader.ofItems(
        scope = viewModelScope,
        key = { it.stableKey },
        fetch = { page ->
            val userId = Preferences.savedUserId
            if (userId.isBlank()) {
                flowOf(PageState.Error(IllegalStateException(context.getString(R.string.not_logged_in_currently))))
            } else {
                NetworkRepo.getUserCommentHistory(userId, currentFilter, page)
            }
        },
        items = { it.items },
        wrap = { accumulated, incoming -> incoming.copy(items = accumulated) },
        totalPages = { it.totalPages },
        hasMore = { incoming, added -> incoming.hasMore && added },
        onUserRefreshFinished = { _effects.emitRefreshResult(it) },
    )

    val state = loader.state

    init {
        refresh()
    }

    fun setFilter(filter: UserCommentHistoryFilter) {
        if (filter == currentFilter) return
        currentFilter = filter
        _filter.value = filter
        // 网站换筛选条件后从第一页开始；丢弃旧筛选下的累计数据，避免短暂拼错列表。
        loader.refresh(keepCache = false)
    }

    fun refresh() {
        loader.refresh(keepCache = true)
    }

    fun loadMore() {
        loader.loadMore()
    }
}
