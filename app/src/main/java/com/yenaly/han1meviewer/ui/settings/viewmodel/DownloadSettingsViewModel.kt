package com.yenaly.han1meviewer.ui.settings.viewmodel

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.ui.viewmodel.emitSuccess
import com.yenaly.han1meviewer.util.file.SafFileManager
import com.yenaly.han1meviewer.worker.HanimeDownloadManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject

/** 下载设置页：界面只传值；改并发数、切换存储位置这类带副作用的写入都在这里。 */
@HiltViewModel
class DownloadSettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = AppDataStore.settings.state

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    fun setCountLimit(value: Int) {
        AppDataStore.settings.set { it.copy(download = it.download.copy(countLimit = value)) }
        // 管理器持有自己的并发上限，不同步的话新值不生效
        HanimeDownloadManager.maxConcurrentDownloadCount = value
    }

    fun setSpeedLimitIndex(index: Int) =
        AppDataStore.settings.set { it.copy(download = it.download.copy(speedLimitIndex = index)) }

    fun setAutoGroup(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(download = it.download.copy(autoGroup = enabled)) }

    fun setCollapseDownloadedGroup(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(download = it.download.copy(collapseDownloadedGroup = enabled)) }

    /** 使用用户选定的 SAF 目录：取得持久授权并记下路径，同时切到公共存储模式。 */
    fun useSafDirectory(data: Intent?) {
        val uri = data?.data ?: return
        SafFileManager.persistUriPermission(context, data)
        AppDataStore.settings.set { it.copy(download = it.download.copy(usePrivateStorage = false)) }
        _effects.tryEmit(
            UiEffect.Toast(R.string.directory_saved, GlobalToasts.ToastLevel.SUCCESS, formatArgs = listOf(uri.toString()))
        )
    }

    /** 恢复为应用私有目录。 */
    fun restoreDefaultPath() {
        AppDataStore.settings.set { it.copy(download = it.download.copy(usePrivateStorage = true, safTreeUri = null)) }
        _effects.emitSuccess(R.string.default_path_restored)
    }
}