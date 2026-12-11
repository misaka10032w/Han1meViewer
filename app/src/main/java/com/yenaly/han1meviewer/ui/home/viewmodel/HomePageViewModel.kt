package com.yenaly.han1meviewer.ui.home.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.AnnouncementRepo
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.entity.WatchHistoryEntity
import com.yenaly.han1meviewer.logic.exception.LoginStateExpiredException
import com.yenaly.han1meviewer.logic.model.Announcement
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.home.model.HomeData
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.ui.viewmodel.emitRefreshResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

@HiltViewModel
class HomePageViewModel @Inject constructor(private val appSession: AppSession) : ViewModel() {

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    val settings: StateFlow<AppSettings> = AppDataStore.settings.state

    /** 更新弹窗弹出时记下时间，配合弹窗间隔决定下次是否再弹。 */
    fun markUpdatePopupShown() {
        viewModelScope.launch {
            AppDataStore.settings.update {
                it.copy(update = it.update.copy(lastPopupTime = Clock.System.now().epochSeconds))
            }
        }
    }

    fun acceptUsageNotice() =
        AppDataStore.settings.set { it.copy(misc = it.misc.copy(usageNoticeAccepted = true)) }

    /** 年度总结启动引导弹出时记下日期，同一天内不再重复弹出。 */
    fun markYearReviewPromptShown() = AppDataStore.settings.set {
        it.copy(misc = it.misc.copy(yearReviewPromptDate = java.time.LocalDate.now().toString()))
    }

    private val _homePageFlow = MutableStateFlow<PageState<HomeData>>(PageState.Loading)
    val homePageFlow = _homePageFlow.asStateFlow()

    private var homePageJob: Job? = null

    init {
        viewModelScope.launch {
            // 初始化默认已下载分组，防止[FOREIGN KEY constraint failed]
            DatabaseRepo.HanimeDownload.insertDefaultGroup()
        }
    }

    fun getHomePage(isRefresh: Boolean = false){
        homePageJob?.cancel()
        homePageJob = viewModelScope.launch {
            val current = _homePageFlow.value
            // 已有数据时的刷新是用户主动触发的，结束后要给反馈
            val userRefresh = isRefresh && (current is PageState.Success || current is PageState.Error && current.cachedInfo != null)
            if (isRefresh && current is PageState.Success) {
                _homePageFlow.value = current.copy(isRefreshing = true)
            } else if (isRefresh && current is PageState.Error && current.cachedInfo != null) {
                _homePageFlow.value = PageState.Success(info = current.cachedInfo, isRefreshing = true)
            } else if (!isRefresh && current !is PageState.Success){
                _homePageFlow.value = PageState.Loading
            }
            val announcementsDeferred = async(Dispatchers.IO) {
                withTimeoutOrNull(ANNOUNCEMENTS_TIMEOUT_MILLIS.milliseconds) {
                    fetchAnnouncementsFromFirebase()
                }.orEmpty()
            }
            NetworkRepo.getHomePage().collect { networkState ->
                when (networkState){
                    PageState.NoMoreData, PageState.Empty -> Unit
                    is PageState.Error -> {
                        announcementsDeferred.cancel()
                        if (networkState.throwable is LoginStateExpiredException) {
                            appSession.onSessionExpired()
                            _effects.tryEmit(
                                UiEffect.Message(
                                    text = networkState.throwable.message,
                                    fallbackResId = R.string.login_state_expired,
                                    level = GlobalToasts.ToastLevel.WARNING,
                                )
                            )
                        }
                        val previousData = (_homePageFlow.value as? PageState.Success)?.info
                        _homePageFlow.value = PageState.Error(networkState.throwable, cachedInfo = previousData)
                        if (userRefresh) _effects.emitRefreshResult(false)
                    }
                    is PageState.Success -> {
                        val currentAnnouncements = announcementsDeferred.await()
                        appSession.updateCsrfToken(networkState.info.csrfToken)
                        networkState.info.userId.takeIf { it.isNotEmpty() }?.let { userId ->
                            AppDataStore.session.set { it.copy(userId = userId) }
                        }
                        val homeData =
                            HomeData(page = networkState.info, announcements = currentAnnouncements)
                        _homePageFlow.value = PageState.Success(info = homeData, isRefreshing = false)
                        if (userRefresh) _effects.emitRefreshResult(true)
                    }
                    is PageState.Loading -> { }
                }
            }
        }
    }
    private suspend fun fetchAnnouncementsFromFirebase(): List<Announcement> =
        AnnouncementRepo.fetchActiveAnnouncements()

    private companion object {
        const val ANNOUNCEMENTS_TIMEOUT_MILLIS = 5_000L
    }

    fun dismissAnnouncements(){
        AppDataStore.settings.set {
            it.copy(misc = it.misc.copy(announcementDismissTime = System.currentTimeMillis()))
        }
        val current = _homePageFlow.value
        if (current is PageState.Success) {
            _homePageFlow.value = current.copy(info = current.info.copy(announcements = emptyList()))
        }
    }

    fun deleteWatchHistory(history: WatchHistoryEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.WatchHistory.delete(history)
            Log.d("delete_watch_hty", "$history DONE!")
        }
    }

    fun deleteAllWatchHistories() {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.WatchHistory.deleteAll()
            Log.d("del_all_watch_hty", "DONE!")
        }
    }

    fun loadAllWatchHistories() =
        DatabaseRepo.WatchHistory.loadAll()
            .catch { e -> e.printStackTrace() }
            .flowOn(Dispatchers.IO)
}