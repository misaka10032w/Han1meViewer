package com.yenaly.han1meviewer.ui.settings.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.analytics.analytics
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.app.HanimeApplication
import com.yenaly.han1meviewer.base.AppFontScale
import com.yenaly.han1meviewer.logic.BackupManager
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import com.yenaly.han1meviewer.logic.prefs.HorizontalCardCountConfig
import com.yenaly.han1meviewer.logic.prefs.SearchGridColumnsConfig
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.home.model.saveHomeCategoryPreferences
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
 * 首页 / 外观设置页：各设置的写入（连同随之发生的副作用），以及需要 IO 的备份导出 / 导入、清理缓存。
 * 结果以 [UiEffect] 发给页面，页面只负责展示与重建。
 */
@HiltViewModel
class HomeSettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appSession: AppSession,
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

    val settings: StateFlow<AppSettings> = AppDataStore.settings.state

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

    // ---------- 设置写入：界面只传值 ----------

    fun setAllowPipMode(enabled: Boolean) =
        updateSettings { it.copy(player = it.player.copy(allowPipMode = enabled)) }

    fun setAllowResumePlayback(enabled: Boolean) =
        updateSettings { it.copy(player = it.player.copy(allowResumePlayback = enabled)) }

    fun setAutoPlayOnEnter(enabled: Boolean) =
        updateSettings { it.copy(player = it.player.copy(autoPlayOnEnter = enabled)) }

    fun setShowPlayedIndicator(enabled: Boolean) =
        updateSettings { it.copy(player = it.player.copy(showPlayedIndicator = enabled)) }

    fun setWatchedProgressThreshold(threshold: Int) =
        updateSettings { it.copy(player = it.player.copy(watchedProgressThreshold = threshold)) }

    fun setSearchPagination(enabled: Boolean) =
        updateSettings { it.copy(home = it.home.copy(searchPagination = enabled)) }

    fun setRelatedVideoAsTab(enabled: Boolean) =
        updateSettings { it.copy(player = it.player.copy(relatedVideoAsTab = enabled)) }

    fun setSearchArtistIgnoreVideoType(enabled: Boolean) =
        updateSettings { it.copy(home = it.home.copy(searchArtistIgnoreVideoType = enabled)) }

    fun setDisableMobileDataWarning(enabled: Boolean) =
        updateSettings { it.copy(player = it.player.copy(disableMobileDataWarning = enabled)) }

    fun setDisablePredictiveBack(enabled: Boolean) =
        updateSettings { it.copy(misc = it.misc.copy(disablePredictiveBack = enabled)) }

    fun setShowExitConfirm(enabled: Boolean) =
        updateSettings { it.copy(misc = it.misc.copy(exitConfirm = enabled)) }

    fun setDisableComments(enabled: Boolean) =
        updateSettings { it.copy(home = it.home.copy(disableComments = enabled)) }

    fun setSearchGridColumns(config: SearchGridColumnsConfig) =
        updateSettings { it.copy(home = it.home.copy(searchGridColumns = config)) }

    fun setHorizontalCardCount(config: HorizontalCardCountConfig) =
        updateSettings { it.copy(home = it.home.copy(horizontalCardCount = config)) }

    fun setThemeColor(key: String) =
        updateSettings { it.copy(appearance = it.appearance.copy(themeColor = key)) }

    fun setUpdatePopupIntervalDays(days: Int) =
        updateSettings { it.copy(update = it.update.copy(popupIntervalDays = days)) }

    fun setUseLockScreen(enabled: Boolean) =
        updateSettings { it.copy(home = it.home.copy(useLockScreen = enabled)) }

    /** 首页分类顺序与隐藏项的保存规则与首页的分类编辑共用，实现在 ui/home/model。 */
    fun setHomeCategoryPreferences(order: List<String>, hiddenKeys: Set<String>) =
        saveHomeCategoryPreferences(order, hiddenKeys)

    // 以下几项只在值有变化时写入，返回是否写了：页面据此决定要不要提示重启、切换主题或语言。

    fun setVideoLanguage(value: String) = updateIfChanged({ it.player.videoLanguage }, value) {
        it.copy(player = it.player.copy(videoLanguage = value))
    }

    fun setDarkMode(value: String) = updateIfChanged({ it.appearance.darkMode }, value) {
        it.copy(appearance = it.appearance.copy(darkMode = value))
    }

    fun setAppLanguage(value: String) = updateIfChanged({ it.appearance.language }, value) {
        it.copy(appearance = it.appearance.copy(language = value))
    }

    fun setAppFontScale(scale: AppFontScale) =
        updateIfChanged({ AppFontScale.fromKey(it.appearance.fontScale) }, scale) {
            it.copy(appearance = it.appearance.copy(fontScale = scale.key))
        }

    fun setIgnoreSystemDisplaySize(enabled: Boolean) =
        updateIfChanged({ it.appearance.ignoreSystemDisplaySize }, enabled) {
            it.copy(appearance = it.appearance.copy(ignoreSystemDisplaySize = enabled))
        }

    fun setAutoHideBottomNavBar(enabled: Boolean) =
        updateIfChanged({ it.appearance.autoHideBottomNavBar }, enabled) {
            it.copy(appearance = it.appearance.copy(autoHideBottomNavBar = enabled))
        }

    fun setPureBlackDarkMode(enabled: Boolean) = updateIfChanged({ it.appearance.pureBlack }, enabled) {
        it.copy(appearance = it.appearance.copy(pureBlack = enabled))
    }

    // ---------- 带副作用的写入 ----------

    fun setVideoQuality(value: String) {
        updateSettings { it.copy(player = it.player.copy(videoQuality = value)) }
        _effects.tryEmit(UiEffect.Toast(R.string.success_value, GlobalToasts.ToastLevel.SUCCESS, formatArgs = listOf(value)))
    }

    fun setUseCiUpdateChannel(value: Boolean) {
        updateSettings { it.copy(update = it.update.copy(useCiUpdateChannel = value)) }
        appSession.getLatestVersion()
    }

    fun setAnalyticsEnabled(enabled: Boolean) {
        updateSettings { it.copy(misc = it.misc.copy(analyticsEnabled = enabled)) }
        Firebase.analytics.setAnalyticsCollectionEnabled(enabled)
    }

    fun setFakeLauncherIcon(alias: String) {
        updateSettings { it.copy(misc = it.misc.copy(fakeLauncherIcon = alias)) }
        (context as? HanimeApplication)?.switchLauncher(alias)
        _effects.tryEmit(UiEffect.Toast(R.string.fake_icon_hint, GlobalToasts.ToastLevel.INFO))
    }

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        AppDataStore.settings.set(transform)
    }

    /** 用当前快照比较；DataStore 的写入是异步的，同一轮连续调用时以快照为准。 */
    private fun updateIfChanged(
        current: (AppSettings) -> Any?,
        value: Any?,
        transform: (AppSettings) -> AppSettings,
    ): Boolean {
        if (current(AppDataStore.settings.snapshot) == value) return false
        updateSettings(transform)
        return true
    }
}