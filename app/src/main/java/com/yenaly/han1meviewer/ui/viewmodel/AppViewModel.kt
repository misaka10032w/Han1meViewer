package com.yenaly.han1meviewer.ui.viewmodel

import android.util.Log
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.google.firebase.Firebase
import com.google.firebase.crashlytics.crashlytics
import com.google.firebase.crashlytics.setCustomKeys
import com.yenaly.han1meviewer.FirebaseConstants
import com.yenaly.han1meviewer.Preferences
import com.yenaly.han1meviewer.base.BaseViewModel
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.github.Latest
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.util.application
import com.yenaly.han1meviewer.worker.HUpdateWorker
import com.yenaly.han1meviewer.worker.HanimeDownloadManager
import com.yenaly.han1meviewer.worker.HanimeDownloadWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2024/03/29 029 18:00
 */
object AppViewModel : BaseViewModel(application) {

    /**
     * csrfToken 全局唯一，只需要在首页拉起或点击视频页时更新一下就可以了
     */
    var csrfToken: String? = null

    private val _versionFlow = MutableStateFlow<PageState<Latest?>>(PageState.Loading)
    val versionFlow = _versionFlow.asStateFlow()

    private val _pendingUpdateDialog = MutableSharedFlow<Latest>(extraBufferCapacity = 1)
    val pendingUpdateDialog = _pendingUpdateDialog.asSharedFlow()

    val runningWorkInfoCountFlow = MutableStateFlow(0)

    init {
        // 取消，防止每次启动都有残留的更新任务
        WorkManager.getInstance(application).pruneWork()

        viewModelScope.launch(Dispatchers.IO) {
            HanimeDownloadManager.init()
        }

        viewModelScope.launch(Dispatchers.Main) {
            AppDataStore.session.isLoggedIn.collect { isLogin ->
                Log.d("LoginState", "isLogin: $isLogin")
                Firebase.crashlytics.setCustomKeys {
                    key(FirebaseConstants.LOGIN_STATE, isLogin)
                }
            }
        }

        viewModelScope.launch(Dispatchers.Main) {
            HUpdateWorker.collectOutput(application)
        }

        viewModelScope.launch(Dispatchers.IO) {
            HanimeDownloadWorker.getRunningWorkInfoCount(application).collect { count ->
                Log.d(HanimeDownloadWorker.TAG, "getRunningWorkInfoCount: $count")
                runningWorkInfoCountFlow.value = count
                Firebase.crashlytics.setCustomKeys {
                    key(FirebaseConstants.RUNNING_DOWNLOAD_WORK_COUNT, count)
                }
            }
        }
    }

    fun showUpdateDialogIfAvailable() {
        val state = _versionFlow.value
        if (state is PageState.Success) {
            state.info?.let { latest ->
                viewModelScope.launch { _pendingUpdateDialog.emit(latest) }
            }
        }
    }

    fun getLatestVersion(forceCheck: Boolean = true, delayMillis: Long = 0, forceShow: Boolean = false) {
        viewModelScope.launch {
            delay(delayMillis.milliseconds)
            getLatestVersionSuspend(forceCheck, forceShow)
        }
    }

    private suspend fun getLatestVersionSuspend(forceCheck: Boolean = true, forceShow: Boolean = false) {
        // 仓库不发 Loading，加载态由这里持有，设置页据此显示“正在检查更新”
        _versionFlow.value = PageState.Loading
        NetworkRepo.getLatestVersion(forceCheck).collect {
            _versionFlow.value = it
            if (it is PageState.Success && (forceShow || Preferences.isUpdateDialogVisible)) {
                it.info?.let { info -> _pendingUpdateDialog.emit(info) }
            }
        }
    }
}