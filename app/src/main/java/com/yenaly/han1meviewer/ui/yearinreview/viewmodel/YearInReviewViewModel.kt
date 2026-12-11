package com.yenaly.han1meviewer.ui.yearinreview.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.constant.FirebaseConstants
import android.util.Log
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.ui.yearinreview.CoverLinkRefresher
import com.yenaly.han1meviewer.ui.yearinreview.CoverRefreshOutcome
import com.yenaly.han1meviewer.ui.yearinreview.YearInReviewCalculator
import com.yenaly.han1meviewer.ui.yearinreview.YearInReviewSeason
import com.yenaly.han1meviewer.ui.yearinreview.model.YearInReviewInput
import com.yenaly.han1meviewer.ui.yearinreview.model.YearInReviewReport
import com.yenaly.han1meviewer.ui.yearinreview.model.YearInReviewUiState
import com.yenaly.han1meviewer.ui.yearinreview.model.coverUrlOf
import com.yenaly.han1meviewer.ui.yearinreview.model.withRefreshedCovers
import com.yenaly.han1meviewer.ui.yearinreview.model.buildYearInReviewPages
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.util.analytics.HAnalytics
import com.yenaly.han1meviewer.util.net.CoverUrls
import com.yenaly.han1meviewer.util.ext.applicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * 年度总结 ViewModel：并行读取本机各张表，交给 [YearInReviewCalculator] 计算后暴露页面状态。
 *
 * 全部数据来自本机，不走网络；埋点只记录「打开了年度总结 / 切换了年份」，不带任何统计数值。
 */
@HiltViewModel
class YearInReviewViewModel @Inject constructor() : ViewModel() {

    private val zone: ZoneId = ZoneId.systemDefault()
    private val today: LocalDate = LocalDate.now()

    private val _uiState = MutableStateFlow<YearInReviewUiState>(YearInReviewUiState.Loading)
    val uiState: StateFlow<YearInReviewUiState> = _uiState.asStateFlow()

    /** 可切换的年份：安装年 ～ 今年，按年份倒序。 */
    private val _availableYears = MutableStateFlow<List<Int>>(emptyList())
    val availableYears: StateFlow<List<Int>> = _availableYears.asStateFlow()

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<UiEffect> = _effects.asSharedFlow()

    /** 封面续链：只服务于本页用到的封面资源。 */
    private val coverRefresher = CoverLinkRefresher()

    private companion object {
        const val TAG = "YearInReview"
    }

    init {
        HAnalytics.logEvent(FirebaseConstants.EVENT_YEAR_IN_REVIEW_OPEN)
        load(YearInReviewSeason.defaultReportYear(today))
    }

    fun load(year: Int) {
        _uiState.update { YearInReviewUiState.Loading }
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) { compute(year) }
            val years = report.installDate?.let { (today.year downTo it.year).toList() }
                ?: (today.year downTo today.year - 3).toList()
            _availableYears.value = years
            _uiState.value = if (report.isEmpty) {
                YearInReviewUiState.Empty(year)
            } else {
                YearInReviewUiState.Ready(report, buildYearInReviewPages(report))
            }
        }
    }

    /**
     * 封面加载失败（CDN 返回 410）时由页面回调。
     *
     * 只有令牌确实已过期才去影片页换新地址并原地刷新；未过期时的失败不是令牌问题（站点返回的还是
     * 同一个令牌），刷新没有意义，留给图片组件自身的重试和下次进入页面（失败响应不会被缓存）。
     * 近期已尝试过的影片由续链器去重，不会反复请求。
     */
    fun refreshCover(videoCode: String) {
        val current = _uiState.value as? YearInReviewUiState.Ready ?: return
        val staleUrl = current.report.coverUrlOf(videoCode) ?: return
        val now = System.currentTimeMillis()
        if (!CoverUrls.isExpired(staleUrl, now)) return
        viewModelScope.launch {
            val outcome = coverRefresher.refresh(videoCode, staleUrl, now)
            logRefreshFailures(listOf(videoCode to outcome))
            if (outcome.url == staleUrl) return@launch
            val latest = _uiState.value as? YearInReviewUiState.Ready ?: return@launch
            _uiState.value = YearInReviewUiState.Ready(
                report = latest.report.withRefreshedCovers(mapOf(videoCode to outcome.url)),
                pages = latest.pages,
            )
        }
    }

    /** 只记录真正失败的续链（带原因）；命中冷却的重复回调不记录。 */
    private fun logRefreshFailures(outcomes: List<Pair<String, CoverRefreshOutcome>>) {
        val failures = outcomes.mapNotNull { [code, outcome] -> outcome.error?.let { "$code -> $it" } }
        if (failures.isNotEmpty()) Log.w(TAG, "cover refresh failed: ${failures.joinToString("; ")}")
    }

    fun switchYear(year: Int) {
        val current = (_uiState.value as? YearInReviewUiState.Ready)?.report?.year
        val currentEmpty = (_uiState.value as? YearInReviewUiState.Empty)?.year
        if (year == current || year == currentEmpty) return
        HAnalytics.logEvent(FirebaseConstants.EVENT_YEAR_IN_REVIEW_YEAR, FirebaseConstants.PARAM_YEAR to year)
        load(year)
    }

    fun logShared() {
        HAnalytics.logEvent(FirebaseConstants.EVENT_YEAR_IN_REVIEW_SHARE)
    }

    private suspend fun compute(year: Int): YearInReviewReport = coroutineScope {
        val installTime = runCatching {
            applicationContext.packageManager
                .getPackageInfo(applicationContext.packageName, 0).firstInstallTime
        }.getOrDefault(0L)

        val watch = async { DatabaseRepo.WatchHistory.getAll() }
        val checkIns = async { DatabaseRepo.CheckInRecord.getAllRecords() }
        val sideDishes = async { DatabaseRepo.CheckInRecord.getAllSideDishes() }
        val downloads = async { DatabaseRepo.HanimeDownload.dao.getAll() }
        val keyframes = async { DatabaseRepo.HKeyframe.getAll() }
        val advanced = async { DatabaseRepo.HanimeAdvancedSearchRepo.getAllOnce() }
        val searches = async { DatabaseRepo.SearchHistory.getAllOnce() }

        val input = YearInReviewInput(
            year = year,
            zone = zone,
            today = today,
            firstInstallTimeMillis = installTime,
            watchHistory = watch.await(),
            checkInRecords = checkIns.await(),
            sideDishes = sideDishes.await().associateBy { it.videoCode },
            downloads = downloads.await(),
            keyframes = keyframes.await(),
            advancedSearches = advanced.await(),
            searches = searches.await(),
        )
        withContext(Dispatchers.Default) { YearInReviewCalculator.calculate(input) }
    }
}
