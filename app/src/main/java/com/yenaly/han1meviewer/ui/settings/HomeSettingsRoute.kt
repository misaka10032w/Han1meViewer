package com.yenaly.han1meviewer.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.BuildConfig
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.base.AppFontScale
import com.yenaly.han1meviewer.base.AppLocale
import com.yenaly.han1meviewer.constant.HA1_GITHUB_FORUM_URL
import com.yenaly.han1meviewer.constant.HA1_GITHUB_ISSUE_URL
import com.yenaly.han1meviewer.constant.HanimeConstants
import com.yenaly.han1meviewer.logic.network.HUpdater
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.activity.MainActivity
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.dialog.DialogBody
import com.yenaly.han1meviewer.ui.component.dialog.LicenseDialog
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.home.model.defaultHomeCategoryPreferenceItems
import com.yenaly.han1meviewer.ui.home.model.hiddenHomeCategoryKeys
import com.yenaly.han1meviewer.ui.home.model.homeCategoryOrder
import com.yenaly.han1meviewer.ui.navigation.settings.SettingsCategory
import com.yenaly.han1meviewer.ui.navigation.settings.isDeviceSecureCompat
import com.yenaly.han1meviewer.ui.navigation.settings.isPipPermissionGranted
import com.yenaly.han1meviewer.ui.navigation.settings.openPipPermissionSettings
import com.yenaly.han1meviewer.ui.navigation.settings.toIntervalDaysPrettyString
import com.yenaly.han1meviewer.ui.settings.model.HomeSettingsUiState
import com.yenaly.han1meviewer.ui.settings.screen.HomeSettingsScreen
import com.yenaly.han1meviewer.ui.settings.viewmodel.HomeSettingsViewModel
import com.yenaly.han1meviewer.ui.theme.ThemeColorPreset
import com.yenaly.han1meviewer.util.ext.ActivityManager
import com.yenaly.han1meviewer.util.ext.browse
import com.yenaly.han1meviewer.util.ext.runAfterUiSettles
import com.yenaly.han1meviewer.util.ui.ThemeUtils

/** 本页对话框互斥，用一个 sealed 状态代替一组布尔 */
private sealed interface HomeSettingsDialog {
    data object ClearCacheConfirm : HomeSettingsDialog
    data object LicenseScreen : HomeSettingsDialog
    data object RestartConfirm : HomeSettingsDialog
    data object Analytics : HomeSettingsDialog
    data object LauncherPicker : HomeSettingsDialog
}

@SuppressLint("LocalContextGetResourceValueCall")
@Composable
fun SettingsCategoryRouteScreen(
    category: SettingsCategory,
    activity: MainActivity,
    onNavigateToPlayerSettings: () -> Unit,
    onNavigateToHKeyframes: () -> Unit,
    onNavigateToSharedHKeyframes: () -> Unit,
    onNavigateToAboutPage: () -> Unit,
) {
    when (category) {
        SettingsCategory.Network -> {
            NetworkSettingsRouteScreen()
            return
        }

        SettingsCategory.Download -> {
            DownloadSettingsRouteScreen(activity = activity)
            return
        }

        SettingsCategory.Keyframes -> {
            HKeyframeSettingsRouteScreen(
                onNavigateToHKeyframes = onNavigateToHKeyframes,
                onNavigateToSharedHKeyframes = onNavigateToSharedHKeyframes,
            )
            return
        }

        SettingsCategory.ContentFilter -> {
            ContentFilterSettingsRouteScreen()
            return
        }

        else -> Unit
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val versionState by activity.appSession.versionFlow.collectAsStateWithLifecycle()
    val viewModel: HomeSettingsViewModel = hiltViewModel()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    // 本页对话框互斥，用一个 sealed 状态代替一组布尔
    var dialog by remember { mutableStateOf<HomeSettingsDialog?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }

    val requestPipAlert = stringResource(R.string.request_pip_alert)
    val notSetSysLock = stringResource(R.string.not_set_sys_lock)
    val cacheEmpty = stringResource(R.string.cache_empty)

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        viewModel.exportBackup(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        pendingImportUri = uri
    }

    val hanimeAppName = stringResource(R.string.hanime_app_name)
    val fakeNameCalc = stringResource(R.string.app_name_fake_calc)
    val fakeNameCornhub = stringResource(R.string.app_name_fake_cornhub)
    val fakeNameXXT = stringResource(R.string.app_name_fake_xxt)

    val launcherItems = remember(context) {
        listOf(
            LauncherItem(
                name = hanimeAppName,
                iconRes = R.drawable.ic_launcher_preview_new,
                alias = "com.yenaly.han1meviewer.LauncherAliasDefault",
            ),
            LauncherItem(
                name = fakeNameCalc,
                iconRes = R.drawable.ic_launcher_preview_calc,
                alias = "com.yenaly.han1meviewer.LauncherFakeCalc",
            ),
            LauncherItem(
                name = fakeNameCornhub,
                iconRes = R.drawable.ic_launcher_preview_cornhub,
                alias = "com.yenaly.han1meviewer.LauncherFakeCornhub",
            ),
            LauncherItem(
                name = fakeNameXXT,
                iconRes = R.drawable.ic_launcher_preview_xxt,
                alias = "com.yenaly.han1meviewer.LauncherFakeXxt",
            ),
        )
    }

    val cacheSummary by viewModel.cacheSummary.collectAsStateWithLifecycle()

    UiEffectHost(effects = viewModel.effects) { effect ->
        if (effect is HomeSettingsViewModel.Effect.BackupImported) activity.recreate()
    }

    val updateSummary = remember(versionState, context) {
        // 注意：versionState 是委托属性，只能在这里取一次快照，无法智能转换
        when (val state = versionState) {
            is PageState.Error -> {
                // 更新模块会把「限额耗尽 / 密钥失效 / 网络异常」等具体原因带在异常里，
                // 优先展示本地化后的可读原因；GitHub 原始响应体只写入诊断日志，
                // 不在界面上原样展示，拿不到分类信息才回退到异常原文/通用文案
                HUpdater.errorMessage(state.throwable)
                    ?.takeIf { it.isNotBlank() }
                    ?.toString()
                    ?: state.throwable.message?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.check_update_failed)
            }

            is PageState.Loading -> context.getString(R.string.checking_update)

            is PageState.Success -> {
                val info = state.info
                if (info == null) {
                    context.getString(R.string.already_latest_update)
                } else {
                    context.getString(R.string.check_update_success, info.version)
                }
            }

            else -> context.getString(R.string.check_update_failed)
        }
    }
    val uiState = remember(settings, updateSummary, cacheSummary, launcherItems, context) {
        buildHomeSettingsUiState(
            settings = settings,
            context = context,
            launcherItems = launcherItems,
            updateSummary = updateSummary,
            cacheSummary = cacheSummary,
        )
    }

    HomeSettingsScreen(
        category = category,
        state = uiState,
        onVideoLanguageChange = { value ->
            if (viewModel.setVideoLanguage(value)) {
                dialog = HomeSettingsDialog.RestartConfirm
            }
        },
        onVideoQualityChange = viewModel::setVideoQuality,
        onDarkModeChange = { value ->
            if (viewModel.setDarkMode(value)) {
                // MainActivity 已声明 uiMode，AppCompat 会原地更新资源而不是重建；
                // 先等待弹窗关闭再切换，避免切换瞬间压在弹窗动画上
                coroutineScope.runAfterUiSettles {
                    ThemeUtils.applyDarkModeFromPreferences(context)
                }
            }
        },
        onAllowPipModeChange = { enabled ->
            if (enabled && !isPipPermissionGranted(context)) {
                GlobalToasts.show(requestPipAlert, level = GlobalToasts.ToastLevel.WARNING)
                openPipPermissionSettings(context)
                viewModel.setAllowPipMode(false)
                return@HomeSettingsScreen
            }
            viewModel.setAllowPipMode(enabled)
        },
        onAllowResumePlaybackChange = viewModel::setAllowResumePlayback,
        onAutoPlayOnEnterChange = viewModel::setAutoPlayOnEnter,
        onShowPlayedIndicatorChange = viewModel::setShowPlayedIndicator,
        onWatchedProgressThresholdChange = viewModel::setWatchedProgressThreshold,
        onSearchPaginationChange = viewModel::setSearchPagination,
        onRelatedVideoAsTabChange = viewModel::setRelatedVideoAsTab,
        onSearchArtistIgnoreVideoTypeChange = viewModel::setSearchArtistIgnoreVideoType,
        onDisableMobileDataWarningChange = viewModel::setDisableMobileDataWarning,
        onDisablePredictiveBackChange = viewModel::setDisablePredictiveBack,
        onShowExitConfirmChange = viewModel::setShowExitConfirm,
        onDisableCommentsChange = viewModel::setDisableComments,
        onSearchGridColumnsConfigChange = viewModel::setSearchGridColumns,
        onHorizontalCardCountConfigChange = viewModel::setHorizontalCardCount,
        onThemeColorChange = viewModel::setThemeColor,
        onPureBlackDarkModeChange = viewModel::setPureBlackDarkMode,
        onHomeCategoryPreferencesChange = viewModel::setHomeCategoryPreferences,
        onUseCIUpdateChannelChange = viewModel::setUseCiUpdateChannel,
        onUseAnalyticsChange = { value ->
            if (!value) {
                dialog = HomeSettingsDialog.Analytics
                return@HomeSettingsScreen
            }
            viewModel.setAnalyticsEnabled(true)
        },
        onUseLockScreenChange = { value ->
            if (value && !isDeviceSecureCompat(context)) {
                GlobalToasts.show(notSetSysLock, level = GlobalToasts.ToastLevel.WARNING)
                return@HomeSettingsScreen
            }
            viewModel.setUseLockScreen(value)
        },
        onOpenPlayerSettings = onNavigateToPlayerSettings,
        onOpenAppLanguageSettings = { value ->
            if (viewModel.setAppLanguage(value)) {
                // MainActivity 声明了 locale|layoutDirection，AppCompat / 框架会
                // 原地更新 Resources，不再重建 Activity。
                AppLocale.applyAppLanguage(value)
            }
        },
        onAppFontScaleChange = { key ->
            viewModel.setAppFontScale(AppFontScale.fromKey(key))
        },
        onIgnoreSystemDisplaySizeChange = viewModel::setIgnoreSystemDisplaySize,
        onAutoHideBottomNavBarChange = viewModel::setAutoHideBottomNavBar,
        onCheckUpdate = {
            when (val currentVersion = versionState) {
                is PageState.Loading -> Unit
                is PageState.Success if currentVersion.info != null -> {
                    activity.appSession.showUpdateDialogIfAvailable()
                }

                else -> activity.appSession.getLatestVersion(forceShow = true)
            }
        },
        onUpdatePopupIntervalDaysChange = viewModel::setUpdatePopupIntervalDays,
        onOpenFakeLauncherIcon = { dialog = HomeSettingsDialog.LauncherPicker },
        onOpenOpenSourceLicense = { dialog = HomeSettingsDialog.LicenseScreen },
        onOpenAboutPage = onNavigateToAboutPage,
        onClearCache = {
            if (viewModel.cacheSize.value == 0L) {
                GlobalToasts.show(cacheEmpty, level = GlobalToasts.ToastLevel.INFO)
                return@HomeSettingsScreen
            }
            dialog = HomeSettingsDialog.ClearCacheConfirm
        },
        onExportBackup = {
            exportLauncher.launch("Han1meViewer-backup-${System.currentTimeMillis()}.json")
        },
        onImportBackup = {
            importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
        },
        onSubmitBug = { context.browse(HA1_GITHUB_ISSUE_URL) },
        onOpenForum = { context.browse(HA1_GITHUB_FORUM_URL) },
    )

    ConfirmDialog(
        visible = pendingImportUri != null,
        title = stringResource(R.string.backup_import_title),
        message = stringResource(R.string.backup_import_confirm_message),
        confirmText = stringResource(R.string.confirm),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            val uri = pendingImportUri ?: return@ConfirmDialog
            pendingImportUri = null
            viewModel.importBackup(uri)
        },
        onDismiss = { pendingImportUri = null },
    )

    ConfirmDialog(
        visible = dialog == HomeSettingsDialog.ClearCacheConfirm,
        title = stringResource(R.string.sure_to_clear),
        message = stringResource(R.string.sure_to_clear_cache),
        confirmText = stringResource(R.string.confirm),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            dialog = null
            viewModel.clearCache()
        },
        onDismiss = { dialog = null },
    )

    if (dialog == HomeSettingsDialog.LicenseScreen) {
        LicenseDialog(
            onDismiss = { dialog = null }
        )
    }

    if (dialog == HomeSettingsDialog.Analytics) {
        val analyticsHtml = stringResource(R.string.about_analytics_summary)
        val analyticsMessage = remember(analyticsHtml) {
            AnnotatedString.fromHtml(analyticsHtml)
        }

        val windowHeightPx = LocalWindowInfo.current.containerSize.height
        // 点外部不能算"拒绝"
        ConfirmDialog(
            visible = true,
            title = stringResource(R.string.about_analytics),
            message = null,
            confirmText = stringResource(R.string.ok),
            dismissText = stringResource(R.string.deny),
            cancelable = false,
            content = { DialogBody(windowHeightPx) { Text(text = analyticsMessage) } },
            onConfirm = { dialog = null },
            onDismiss = {
                viewModel.setAnalyticsEnabled(false)
                dialog = null
            },
        )
    }

    ConfirmDialog(
        visible = dialog == HomeSettingsDialog.RestartConfirm,
        title = stringResource(R.string.attention),
        message = stringResource(R.string.restart_needed),
        confirmText = stringResource(R.string.confirm),
        dismissText = stringResource(R.string.cancel),
        cancelable = false,
        onConfirm = {
            dialog = null
            coroutineScope.runAfterUiSettles {
                ActivityManager.restart(killProcess = true)
            }
        },
        onDismiss = { dialog = null },
    )

    if (dialog == HomeSettingsDialog.LauncherPicker) {
        Dialog(
            onDismissRequest = { dialog = null },
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(R.string.fake_app_icon),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    launcherItems.forEach { item ->
                        TextButton(
                            onClick = {
                                viewModel.setFakeLauncherIcon(item.alias)
                                dialog = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    painter = painterResource(item.iconRes),
                                    contentDescription = null,
                                    tint = Color.Unspecified,
                                    modifier = Modifier.size(30.dp),
                                )
                                Text(item.name)
                            }
                        }
                    }
                }
            }
        }
    }

}

private data class LauncherItem(
    val name: String,
    @param:DrawableRes val iconRes: Int,
    val alias: String,
)

private fun buildHomeSettingsUiState(
    settings: AppSettings,
    context: Context,
    launcherItems: List<LauncherItem>,
    updateSummary: String,
    cacheSummary: String,
): HomeSettingsUiState {
    val player = settings.player
    val appearance = settings.appearance
    val home = settings.home
    val misc = settings.misc
    val update = settings.update
    val currentItem =
        launcherItems.find { it.alias == misc.fakeLauncherIcon } ?: launcherItems.first()
    val videoLanguageLabel = when (player.videoLanguage) {
        "zht" -> context.getString(R.string.traditional_chinese)
        "zhs" -> context.getString(R.string.simplified_chinese)
        else -> player.videoLanguage
    }
    val darkModeLabel = when (appearance.darkMode) {
        "follow_system" -> context.getString(R.string.follow_system)
        "always_off" -> context.getString(R.string.always_off)
        "always_on" -> context.getString(R.string.always_on)
        else -> appearance.darkMode
    }
    val appLanguageLabel = when (appearance.language) {
        "system" -> context.getString(R.string.follow_system)
        "zh-rCN" -> context.getString(R.string.simplified_chinese)
        "zh" -> context.getString(R.string.traditional_chinese)
        "ja" -> context.getString(R.string.japanese_lang)
        "en" -> context.getString(R.string.english_lang)
        else -> appearance.language
    }
    val fontScale = AppFontScale.fromKey(appearance.fontScale)
    val themeColor = ThemeColorPreset.fromKey(appearance.themeColor)
    val searchGridColumnsConfig = home.searchGridColumns
    val horizontalCardCountConfig = home.horizontalCardCount
    return HomeSettingsUiState(
        videoLanguage = player.videoLanguage,
        videoLanguageLabel = videoLanguageLabel,
        defaultVideoQuality = player.videoQuality,
        darkMode = appearance.darkMode,
        darkModeLabel = darkModeLabel,
        appLanguage = appearance.language,
        appLanguageLabel = appLanguageLabel,
        appFontScaleKey = fontScale.key,
        appFontScaleLabel = context.getString(fontScale.displayNameRes),
        ignoreSystemDisplaySize = appearance.ignoreSystemDisplaySize,
        autoHideBottomNavBar = appearance.autoHideBottomNavBar,
        allowPipMode = player.allowPipMode,
        allowResumePlayback = player.allowResumePlayback,
        autoPlayOnEnter = player.autoPlayOnEnter,
        showPlayedIndicator = player.showPlayedIndicator,
        watchedProgressThreshold = player.watchedProgressThreshold,
        searchPagination = home.searchPagination,
        relatedVideoAsTab = player.relatedVideoAsTab,
        searchArtistIgnoreVideoType = home.searchArtistIgnoreVideoType,
        disableMobileDataWarning = player.disableMobileDataWarning,
        disablePredictiveBack = misc.disablePredictiveBack,
        showExitConfirm = misc.exitConfirm,
        disableComments = home.disableComments,
        collapseDownloadedGroup = settings.download.collapseDownloadedGroup,
        useCIUpdateChannel = update.useCiUpdateChannel,
        useAnalytics = misc.analyticsEnabled,
        useLockScreen = home.useLockScreen,
        fakeLauncherIconName = currentItem.name,
        updateSummary = updateSummary,
        cacheSummary = cacheSummary,
        versionSummary = context.getString(
            R.string.current_version,
            "v${BuildConfig.VERSION_NAME}"
        ),
        updatePopupIntervalSummary = toIntervalDaysPrettyString(
            context,
            update.popupIntervalDays
        ),
        updatePopupIntervalDays = update.popupIntervalDays,
        dynamicColorEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        themeColorKey = appearance.themeColor ?: ThemeColorPreset.DEFAULT.key,
        themeColorName = context.getString(themeColor.displayNameRes),
        pureBlackDarkMode = appearance.pureBlack,
        searchGridColumnsSummary = listOf(
            searchGridColumnsConfig.compactColumns,
            searchGridColumnsConfig.mediumColumns,
            searchGridColumnsConfig.expandedColumns,
            searchGridColumnsConfig.largeColumns,
        ).joinToString(" / "),
        searchGridColumnsConfig = searchGridColumnsConfig,
        horizontalCardCountSummary = listOf(
            horizontalCardCountConfig.narrowCount,
            horizontalCardCountConfig.compactCount,
            horizontalCardCountConfig.mediumCount,
            horizontalCardCountConfig.expandedCount,
        ).joinToString(" / "),
        horizontalCardCountConfig = horizontalCardCountConfig,
        homeCategoryItems = defaultHomeCategoryPreferenceItems,
        homeCategoryOrder = homeCategoryOrder,
        hiddenHomeCategoryKeys = hiddenHomeCategoryKeys,
        useAvHomeCategoryTitles = settings.network.baseUrl == HanimeConstants.HANIME_URL[3],
    )
}
