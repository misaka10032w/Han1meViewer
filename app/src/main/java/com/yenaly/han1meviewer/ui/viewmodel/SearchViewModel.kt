package com.yenaly.han1meviewer.ui.viewmodel

import android.app.Application
import android.os.Parcelable
import android.util.Log
import android.util.SparseArray
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.google.firebase.analytics.FirebaseAnalytics
import com.yenaly.han1meviewer.FirebaseConstants
import com.yenaly.han1meviewer.HanimeConstants.HANIME_URL
import com.yenaly.han1meviewer.Preferences
import com.yenaly.han1meviewer.base.BaseViewModel
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.DatabaseRepo.HanimeAdvancedSearchRepo.toSearchOptionSet
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.entity.HanimeAdvancedSearchHistoryEntity
import com.yenaly.han1meviewer.logic.entity.SearchHistoryEntity
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.HanimeSearchResult
import com.yenaly.han1meviewer.logic.model.SearchOption
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.util.HAnalytics
import com.yenaly.han1meviewer.util.loadAssetAs
import com.yenaly.han1meviewer.util.unsafeLazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * @project Hanime1
 * @author Yenaly Liew
 * @time 2022/06/13 013 22:29
 */
class SearchViewModel(
    application: Application,
    private val state: SavedStateHandle
) : BaseViewModel(application) {

    var query: String?
        get() = state["query"]
        set(value) { state["query"] = value }

    var genre: String?
        get() = state["genre"]
        set(value) { state["genre"] = value }

    var sort: String?
        get() = state["sort"]
        set(value) { state["sort"] = value }

    var year: Int?
        get() = state["year"]
        set(value) { state["year"] = value }

    var month: Int?
        get() = state["month"]
        set(value) { state["month"] = value }

    var approxTime: String?
        get() = state["approxTime"]
        set(value) { state["approxTime"] = value }

    var broad: Boolean
        get() = state["broad"] ?: false
        set(value) { state["broad"] = value }

    /**
     * 搜索结果中是否隐藏已观看的视频（由搜索结果页右侧按钮切换）。
     */
    var hideWatched: Boolean
        get() = state["hideWatched"] ?: false
        set(value) { state["hideWatched"] = value }

    var duration: String?
        get() = state["duration"]
        set(value) { state["duration"] = value }

    var gridFirstVisibleItemIndex: Int
        get() = state["gridFirstVisibleItemIndex"] ?: 0
        set(value) {
            state["gridFirstVisibleItemIndex"] = value
        }

    var gridFirstVisibleItemScrollOffset: Int
        get() = state["gridFirstVisibleItemScrollOffset"] ?: 0
        set(value) {
            state["gridFirstVisibleItemScrollOffset"] = value
        }

    var tagMap = SparseArray<Set<SearchOption>>()
    var brandMap = SparseArray<Set<SearchOption>>()

    val genres by unsafeLazy {
        loadAssetAs<List<SearchOption>>(if (Preferences.baseUrl == HANIME_URL[3]) "search_options/genre_av.json" else "search_options/genre.json").orEmpty()
    }

    val tags by unsafeLazy {
        loadAssetAs<Map<String, List<SearchOption>>>("search_options/tags.json").orEmpty()
    }

    val brands by unsafeLazy {
        loadAssetAs<List<SearchOption>>("search_options/brands.json").orEmpty()
    }

    val sortOptions by unsafeLazy {
        loadAssetAs<List<SearchOption>>("search_options/sort_option.json").orEmpty()
    }

    val durations by unsafeLazy {
        loadAssetAs<List<SearchOption>>("search_options/duration.json").orEmpty()
    }
    val timeList by unsafeLazy {
        loadAssetAs<List<SearchOption>>("search_options/release_date.json").orEmpty()
    }

    private val _searchStateFlow =
        MutableStateFlow<PageState<PagedList<HanimeSearchResult>>>(PageState.Loading)
    val searchStateFlow = _searchStateFlow.asStateFlow()

    // 上一次请求的参数指纹：参数相同视为下拉刷新（保留结果），否则视为新搜索（清空重载）
    private var lastRequestKey: String? = null
    var recyclerViewState: Parcelable? = null

    fun clearHanimeSearchResult() {
        _searchStateFlow.value = PageState.Loading
    }

    fun resetSearchUiState() {
        query = null
        genre = null
        sort = null
        year = null
        month = null
        approxTime = null
        broad = false
        duration = null
        tagMap.clear()
        brandMap.clear()
        recyclerViewState = null
        gridFirstVisibleItemIndex = 0
        gridFirstVisibleItemScrollOffset = 0
        _searchStateFlow.value = PageState.Loading
    }

    fun getHanimeSearchResult(
        page: Int, query: String?, genre: String?,
        sort: String?, broad: Boolean, date: String?,
        duration: String?, tags: Set<String>, brands: Set<String>,
    ) {
        val requestKey = listOf(query, genre, sort, broad, date, duration, tags, brands).toString()
        val sameRequest = requestKey == lastRequestKey
        lastRequestKey = requestKey
        val cached = _searchStateFlow.value.dataOrNull
        val replace = page == 1 || Preferences.searchPagination
        // 同参数重搜 + 已有结果 = 用户下拉刷新，结束后要给反馈
        val userRefresh = page == 1 && sameRequest && cached != null
        _searchStateFlow.value = when {
            cached == null || (page == 1 && !sameRequest) -> PageState.Loading
            page == 1 -> PageState.Success(cached, isRefreshing = true)
            else -> PageState.Success(cached, isNextPageLoading = true)
        }
        viewModelScope.launch {
            // 搜索行为埋点：使用 GA4 标准 search 事件，便于后台漏斗/搜索词报告
            val hasAdvancedFilters = genre != null || sort != null || date != null ||
                    duration != null || tags.isNotEmpty() || brands.isNotEmpty() || broad
            HAnalytics.logEvent(
                FirebaseAnalytics.Event.SEARCH,
                FirebaseAnalytics.Param.SEARCH_TERM to (query ?: ""),
                FirebaseConstants.PARAM_SEARCH_TYPE to if (hasAdvancedFilters) "advanced" else "simple",
                FirebaseConstants.PARAM_PAGE to page,
                FirebaseConstants.PARAM_BROAD to broad,
                FirebaseConstants.PARAM_GENRE to genre,
                FirebaseConstants.PARAM_SORT to sort,
                FirebaseConstants.PARAM_DURATION to duration,
                FirebaseConstants.PARAM_TAG_COUNT to tags.size,
                FirebaseConstants.PARAM_BRAND_COUNT to brands.size,
            )
            NetworkRepo.getHanimeSearchResult(
                page, query, genre,
                sort, broad, date,
                duration, tags, brands
            ).collect { state ->
                when (state) {
                    is PageState.Success -> {
                        HAnalytics.logEvent(
                            FirebaseAnalytics.Event.VIEW_SEARCH_RESULTS,
                            FirebaseAnalytics.Param.SEARCH_TERM to (query ?: ""),
                            FirebaseConstants.PARAM_PAGE to page,
                            FirebaseConstants.PARAM_RESULT_COUNT to state.info.list.size,
                            FirebaseConstants.PARAM_TOTAL_PAGES to state.info.totalPages,
                        )
                        // 无论是否显示“已观看”角标，都查询已观看状态，
                        // 这样搜索结果页的“隐藏已观看”过滤始终可用。
                        val watchedCodes = withContext(Dispatchers.IO) {
                            DatabaseRepo.WatchHistory.getWatched(state.info.list.map { it.videoCode }).toSet()
                        }
                        val incoming = state.info.list.map { it.copy(watched = it.videoCode in watchedCodes) }
                        val base = if (replace) emptyList() else cached?.items?.list.orEmpty()
                        val merged = (base + incoming).distinctBy(HanimeInfo::videoCode)
                        publish(
                            items = HanimeSearchResult(merged, state.info.totalPages),
                            page = page,
                            totalPages = state.info.totalPages,
                            hasMore = merged.size > base.size,
                        )
                        if (userRefresh) toastRefreshResult(success = true)
                    }

                    // 越界页码：仓库发 Empty / NoMoreData，这一页没有数据
                    PageState.Empty, PageState.NoMoreData -> {
                        val kept = if (replace) HanimeSearchResult(emptyList(), 1) else cached?.items ?: HanimeSearchResult(emptyList(), 1)
                        publish(items = kept, page = page, totalPages = kept.totalPages, hasMore = false)
                        if (userRefresh) toastRefreshResult(success = true)
                    }

                    is PageState.Error -> {
                        _searchStateFlow.value = PageState.Error(state.throwable, cached)
                        if (userRefresh) toastRefreshResult(success = false)
                    }
                    // 仓库的 Loading 不透传
                    else -> Unit
                }
            }
        }
    }

    // 空页不计入已加载页数
    private fun publish(items: HanimeSearchResult, page: Int, totalPages: Int, hasMore: Boolean) {
        _searchStateFlow.value = PageState.Success(
            PagedList(
                items = items,
                page = if (hasMore) page else (page - 1).coerceAtLeast(if (items.list.isEmpty()) 0 else 1),
                totalPages = totalPages,
                hasMore = hasMore,
            )
        )
    }

    fun insertSearchHistory(history: SearchHistoryEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.SearchHistory.insert(history)
            Log.d("insert_search_hty", "$history DONE!")
        }
    }

    fun getSearchDate(): String? {
        return when {
            approxTime != null -> approxTime
            year != null -> listOfNotNull(
                year?.let { "$it 年" },
                month?.let { "$it 月" }
            ).joinToString(" ")
            else -> null
        }
    }

    fun insertAdvancedSearchHistory(
        query: String?, genre: String?,
        sort: String?, broad: Boolean, date: String?,
        duration: String?, tags: Set<SearchOption>, brands: Set<SearchOption>,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val histories = DatabaseRepo.HanimeAdvancedSearchRepo.getSearchHistories(limit = 10)
                .first()

            val isDuplicate = histories.any { history ->
                history.query == query &&
                        history.genre == genre &&
                        history.sort == sort &&
                        history.broad == broad &&
                        history.date == date &&
                        history.duration == duration &&
                        history.tags?.toSearchOptionSet() == tags &&
                        history.brands?.toSearchOptionSet() == brands
            }

            if (!isDuplicate) {
                DatabaseRepo.HanimeAdvancedSearchRepo.saveSearch(
                    query = query,
                    genre = genre,
                    sort = sort,
                    broad = broad,
                    date = date,
                    duration = duration,
                    tags = tags,
                    brands = brands,
                )
                return@launch
            }
            Log.i("insertAdvancedSearchHistory","记录重复！")

        }
    }

    fun deleteSearchHistory(history: SearchHistoryEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.SearchHistory.delete(history)
            Log.d("delete_search_hty", "$history DONE!")
        }
    }

    @JvmOverloads
    fun loadAllSearchHistories(keyword: String? = null) =
        DatabaseRepo.SearchHistory.loadAll(keyword).flowOn(Dispatchers.IO)

    fun deleteSearchHistoryByKeyword(query: String) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.SearchHistory.deleteByKeyword(query)
            Log.d("delete_search_hty", "$query DONE!")
        }
    }
    val refreshTriggerFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    fun triggerNewSearch() {
        clearHanimeSearchResult()
        refreshTriggerFlow.tryEmit(Unit)
    }
    fun restoreSearchMap(history: HanimeAdvancedSearchHistoryEntity) {
        with(this) {
            query = history.query
            genre = history.genre
            sort = history.sort
            broad = history.broad == true
            duration = history.duration

            restoreDate(this, history.date)

            tagMap.clear()
            brandMap.clear()

            history.tags?.takeIf { it.isNotBlank() }?.let { tagsString ->
                val tagOptions = tagsString.toSearchOptionSet()
                tagMap.put(0, tagOptions)
            }

            history.brands?.takeIf { it.isNotBlank() }?.let { brandsString ->
                val brandOptions = brandsString.toSearchOptionSet()
                brandMap.put(0, brandOptions)
            }
        }
    }
    private fun restoreDate(viewModel: SearchViewModel, date: String?) {
        if (date.isNullOrBlank()) {
            viewModel.year = null
            viewModel.month = null
            viewModel.approxTime = null
            return
        }

        if (date.contains("過去")) {
            viewModel.approxTime = date
            viewModel.year = null
            viewModel.month = null
        } else {
            viewModel.approxTime = null
            val regex = """(\d+)\s*年(?:\s*(\d+)\s*月)?""".toRegex()
            val match = regex.find(date)
            if (match != null) {
                val (y, m) = match.destructured
                viewModel.year = y.toIntOrNull()
                viewModel.month = m.toIntOrNull()
            } else {
                viewModel.year = null
                viewModel.month = null
            }
        }
    }
}
