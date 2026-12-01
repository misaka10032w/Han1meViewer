package com.yenaly.han1meviewer.ui.search.viewmodel

import android.util.Log
import android.util.SparseArray
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.analytics.FirebaseAnalytics
import com.yenaly.han1meviewer.constant.FirebaseConstants
import com.yenaly.han1meviewer.constant.HanimeConstants
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.DatabaseRepo.HanimeAdvancedSearchRepo.toSearchOptionSet
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.entity.HanimeAdvancedSearchHistoryEntity
import com.yenaly.han1meviewer.logic.entity.SearchHistoryEntity
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.HanimeSearchResult
import com.yenaly.han1meviewer.logic.model.SearchOption
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.ui.viewmodel.PagedListLoader
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.util.analytics.HAnalytics
import com.yenaly.han1meviewer.util.file.loadAssetAs
import com.yenaly.han1meviewer.util.ext.unsafeLazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * @project Hanime1
 * @author Yenaly Liew
 * @time 2022/06/13 013 22:29
 */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val state: SavedStateHandle
) : ViewModel() {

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

    /** 搜索结果中是否隐藏已观看的视频（由搜索结果页右侧按钮切换）。 */
    val hideWatched: StateFlow<Boolean> = state.getStateFlow("hideWatched", false)

    fun setHideWatched(value: Boolean) {
        state["hideWatched"] = value
    }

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
        loadAssetAs<List<SearchOption>>(if (Preferences.baseUrl == HanimeConstants.HANIME_URL[3]) "search_options/genre_av.json" else "search_options/genre.json").orEmpty()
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

    /** 本次请求的参数快照；fetch 与埋点从这里取，不依赖方法参数。 */
    private data class SearchRequest(
        val query: String?, val genre: String?, val sort: String?, val broad: Boolean,
        val date: String?, val duration: String?, val tags: Set<String>, val brands: Set<String>,
    ) {
        val key: String get() = listOf(query, genre, sort, broad, date, duration, tags, brands).toString()
    }

    // 上一次请求的参数指纹：参数相同视为下拉刷新（保留结果），否则视为新搜索（清空重载）
    private var lastRequestKey: String? = null
    private var currentRequest: SearchRequest? = null

    private val searchLoader = PagedListLoader.ofItems(
        scope = viewModelScope,
        key = HanimeInfo::videoCode,
        fetch = { page ->
            val request = currentRequest
            if (request == null) {
                emptyFlow()
            } else {
                NetworkRepo.getHanimeSearchResult(
                    page, request.query, request.genre, request.sort, request.broad,
                    request.date, request.duration, request.tags, request.brands,
                ).map { state ->
                    // 无论是否显示“已观看”角标，都查询已观看状态，这样“隐藏已观看”过滤始终可用。
                    if (state !is PageState.Success) {
                        state
                    } else {
                        val watchedCodes = DatabaseRepo.WatchHistory.getWatched(state.info.list.map { it.videoCode }).toSet()
                        state.copy(info = state.info.copy(list = state.info.list.map { it.copy(watched = it.videoCode in watchedCodes) }))
                    }
                }.flowOn(Dispatchers.IO)
            }
        },
        items = { it.list },
        wrap = { accumulated, incoming -> HanimeSearchResult(accumulated, incoming.totalPages) },
        totalPages = { it.totalPages },
        onPageLoaded = { page, info ->
            HAnalytics.logEvent(
                FirebaseAnalytics.Event.VIEW_SEARCH_RESULTS,
                FirebaseAnalytics.Param.SEARCH_TERM to (currentRequest?.query ?: ""),
                FirebaseConstants.PARAM_PAGE to page,
                FirebaseConstants.PARAM_RESULT_COUNT to info.list.size,
                FirebaseConstants.PARAM_TOTAL_PAGES to info.totalPages,
            )
        },
    )

    val searchStateFlow: StateFlow<PageState<PagedList<HanimeSearchResult>>> = searchLoader.state

    fun clearHanimeSearchResult() = searchLoader.clear()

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
        gridFirstVisibleItemIndex = 0
        gridFirstVisibleItemScrollOffset = 0
        searchLoader.clear()
    }

    fun getHanimeSearchResult(
        page: Int, query: String?, genre: String?,
        sort: String?, broad: Boolean, date: String?,
        duration: String?, tags: Set<String>, brands: Set<String>,
    ) {
        val request = SearchRequest(query, genre, sort, broad, date, duration, tags, brands)
        val sameRequest = request.key == lastRequestKey
        lastRequestKey = request.key
        currentRequest = request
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
        when {
            page == 1 -> searchLoader.refresh(keepCache = sameRequest)
            // 分页模式翻页：保留旧页可见，加载完成后整体替换
            Preferences.searchPagination -> searchLoader.goToPage(page, keepVisible = true)
            else -> searchLoader.loadMore()
        }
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
    /** 一次性 UI 效果：新搜索已由 VM 发起，页面只需同步输入框并回到顶部。 */
    sealed interface SearchEffect : UiEffect {
        data object NewSearchStarted : SearchEffect
    }

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<UiEffect> = _effects.asSharedFlow()

    /** 高级搜索面板触发：由 VM 直接用当前条件发起首页请求，不再经页面转一圈。 */
    fun triggerNewSearch() {
        getHanimeSearchResult(1, query, genre, sort, broad, getSearchDate(), duration, tagFlatten(tagMap), brandFlatten(brandMap))
        _effects.tryEmit(SearchEffect.NewSearchStarted)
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
    fun flattenTags(): Set<String> = tagFlatten(tagMap)
    fun flattenBrands(): Set<String> = brandFlatten(brandMap)

    private fun tagFlatten(map: SparseArray<Set<SearchOption>>): Set<String> {
        val r = mutableSetOf<String>(); for (i in 0 until map.size()) {
            map.valueAt(i).mapNotNullTo(r) { it.searchKey }
        }; return r
    }

    private fun brandFlatten(map: SparseArray<Set<SearchOption>>): Set<String> =
        tagFlatten(map)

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