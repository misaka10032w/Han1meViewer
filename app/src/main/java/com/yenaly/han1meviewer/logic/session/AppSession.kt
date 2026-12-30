package com.yenaly.han1meviewer.logic.session

import android.content.Context
import android.util.Log
import androidx.work.WorkManager
import androidx.work.await
import com.google.firebase.Firebase
import com.google.firebase.crashlytics.crashlytics
import com.google.firebase.crashlytics.setCustomKeys
import com.yenaly.han1meviewer.constant.FirebaseConstants
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.prefs.isMainProcess
import com.yenaly.han1meviewer.di.ApplicationScope
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.github.Latest
import com.yenaly.han1meviewer.logic.prefs.SessionStore
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.worker.HUpdateWorker
import com.yenaly.han1meviewer.worker.HanimeDownloadManager
import com.yenaly.han1meviewer.worker.HanimeDownloadWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

/**
 * 进程级状态：csrfToken、更新检查、后台下载任务数。需要 csrf 的 ViewModel 构造注入本类。
 */
@Singleton
class AppSession @Inject constructor(
    @ApplicationContext private val context: Context,
    sessionStore: SessionStore,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    private val _csrfToken = MutableStateFlow<String?>(null)

    /** 全局唯一，首页拉起或视频页加载时更新 */
    val csrfToken: StateFlow<String?> = _csrfToken.asStateFlow()

    private val _runningWorkInfoCountFlow = MutableStateFlow(0)
    val runningWorkInfoCountFlow: StateFlow<Int> = _runningWorkInfoCountFlow.asStateFlow()

    fun updateCsrfToken(token: String?) {
        _csrfToken.value = token
    }

    /**
     * 服务端判定登录态失效：立即清掉 csrfToken，并清空本地登录态与 cookie。
     * 令牌随后也会随登录态收集器再清一次，这里先清是为了保证之后的请求不再带旧令牌。
     */
    fun onSessionExpired() {
        _csrfToken.value = null
        logout()
    }

    private val _versionFlow = MutableStateFlow<PageState<Latest?>>(PageState.Loading)
    val versionFlow: StateFlow<PageState<Latest?>> = _versionFlow.asStateFlow()

    private var latestVersionJob: Job? = null

    private val _pendingUpdateDialog = MutableSharedFlow<Latest>(extraBufferCapacity = 1)
    val pendingUpdateDialog = _pendingUpdateDialog.asSharedFlow()

    init {
        // 保护crashX，防止其也崩溃
        if (context.isMainProcess()) {
            // 本类在 Application 字段注入期间被构造，而 WorkManager 按需初始化会读取同一阶段的 hiltWorkerFactory；
            // 推迟到当前主线程消息（整个 onCreate 注入）之后再触碰 WorkManager
            scope.launch(Dispatchers.Main) {
                // 先 init 读取 FGS 超时记录，再 prune；并等 prune 完再收集旧更新结果
                val downloadInit = scope.launch(Dispatchers.IO) {
                    HanimeDownloadManager.init()
                    workManager.pruneWork().await()
                }

                scope.launch {
                    sessionStore.isLoggedIn.collect { isLogin ->
                        Log.d("LoginState", "isLogin: $isLogin")
                        if (!isLogin) _csrfToken.value = null
                        Firebase.crashlytics.setCustomKeys {
                            key(FirebaseConstants.LOGIN_STATE, isLogin)
                        }
                    }
                }

                scope.launch {
                    downloadInit.join()
                    HUpdateWorker.collectOutput(context)
                }

                scope.launch(Dispatchers.IO) {
                    HanimeDownloadWorker.getRunningWorkInfoCount(context).collect { count ->
                        Log.d(HanimeDownloadWorker.TAG, "getRunningWorkInfoCount: $count")
                        _runningWorkInfoCountFlow.value = count
                        Firebase.crashlytics.setCustomKeys {
                            key(FirebaseConstants.RUNNING_DOWNLOAD_WORK_COUNT, count)
                        }
                    }
                }
            }
        }
    }

    fun showUpdateDialogIfAvailable() {
        val state = _versionFlow.value
        if (state is PageState.Success) {
            state.info?.let { latest ->
                scope.launch { _pendingUpdateDialog.emit(latest) }
            }
        }
    }

    fun getLatestVersion(forceCheck: Boolean = true, delayMillis: Long = 0, forceShow: Boolean = false) {
        latestVersionJob?.cancel()
        // 先同步切到 Loading：设置页依赖它展示「检查更新中…」，
        // 否则重新检查期间会继续显示上一次的结果或错误，看起来像没有发起检查。
        _versionFlow.value = PageState.Loading
        latestVersionJob = scope.launch {
            delay(delayMillis.milliseconds)
            NetworkRepo.getLatestVersion(forceCheck).collect {
                _versionFlow.value = it
                if (it is PageState.Success && (forceShow || Preferences.isUpdateDialogVisible)) {
                    it.info?.let { info -> _pendingUpdateDialog.emit(info) }
                }
            }
        }
    }
}
