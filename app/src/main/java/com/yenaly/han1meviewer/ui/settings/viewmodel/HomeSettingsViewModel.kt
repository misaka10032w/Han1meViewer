package com.yenaly.han1meviewer.ui.settings.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.BackupManager
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.navigation.settings.generateClearCacheSummary
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.util.file.folderSize
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 首页/外观设置页里需要 IO 的操作：备份导出 / 导入、清理缓存。
 * 结果以 [com.yenaly.han1meviewer.ui.viewmodel.UiEffect] 发给页面，页面只负责展示与重建。
 */
@HiltViewModel
class HomeSettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {

    sealed interface Effect : UiEffect {
        /** 备份已导入，页面需重建以应用新设置 */
        data object BackupImported : Effect
    }

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<UiEffect> = _effects.asSharedFlow()

    private val _cacheSize = MutableStateFlow(-1L)
    /** 缓存目录大小；-1 表示尚未统计。 */
    val cacheSize: StateFlow<Long> = _cacheSize.asStateFlow()
    private val _cacheSummary = MutableStateFlow("")
    val cacheSummary: StateFlow<String> = _cacheSummary.asStateFlow()

    init {
        refreshCacheSummary()
    }

    fun refreshCacheSummary() {
        viewModelScope.launch(Dispatchers.IO) {
            val size = context.cacheDir?.folderSize ?: 0L
            _cacheSize.value = size
            _cacheSummary.value = generateClearCacheSummary(context, size).toString()
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { BackupManager.exportTo(context, uri) }
                .onSuccess { _effects.tryEmit(UiEffect.Toast(R.string.backup_export_success, GlobalToasts.ToastLevel.SUCCESS)) }
                .onFailure { _effects.tryEmit(UiEffect.Toast(R.string.backup_export_failed, GlobalToasts.ToastLevel.ERROR)) }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { BackupManager.importFrom(context, uri) }
                .onSuccess {
                    _effects.tryEmit(UiEffect.Toast(R.string.backup_import_success, GlobalToasts.ToastLevel.SUCCESS))
                    _effects.emit(Effect.BackupImported)
                }
                .onFailure { _effects.tryEmit(UiEffect.Toast(R.string.backup_import_failed, GlobalToasts.ToastLevel.ERROR)) }
        }
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val success = context.cacheDir?.deleteRecursively() == true
            refreshCacheSummary()
            _effects.tryEmit(
                UiEffect.Toast(
                    if (success) R.string.clear_success else R.string.clear_failed,
                    if (success) GlobalToasts.ToastLevel.SUCCESS else GlobalToasts.ToastLevel.ERROR,
                )
            )
        }
    }
}