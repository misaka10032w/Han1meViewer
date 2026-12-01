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
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.firebase.Firebase
import com.google.firebase.analytics.analytics
import com.yenaly.han1meviewer.BuildConfig
import com.yenaly.han1meviewer.constant.HA1_GITHUB_FORUM_URL
import com.yenaly.han1meviewer.constant.HA1_GITHUB_ISSUE_URL
import com.yenaly.han1meviewer.app.HanimeApplication
import com.yenaly.han1meviewer.constant.HanimeConstants
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.base.AppFontScale
import com.yenaly.han1meviewer.base.AppLocale
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.activity.MainActivity
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.home.model.defaultHomeCategoryPreferenceItems
import com.yenaly.han1meviewer.ui.home.model.hiddenHomeCategoryKeys
import com.yenaly.han1meviewer.ui.home.model.homeCategoryOrder
import com.yenaly.han1meviewer.ui.home.model.saveHomeCategoryPreferences
import com.yenaly.han1meviewer.util.ext.runAfterUiSettles
import com.yenaly.han1meviewer.ui.settings.screen.HomeSettingsScreen
import com.yenaly.han1meviewer.ui.component.dialog.LicenseDialog
import com.yenaly.han1meviewer.ui.navigation.settings.SettingsCategory
import com.yenaly.han1meviewer.ui.navigation.settings.isDeviceSecureCompat
import com.yenaly.han1meviewer.ui.navigation.settings.isPipPermissionGranted
import com.yenaly.han1meviewer.ui.navigation.settings.openPipPermissionSettings
import com.yenaly.han1meviewer.ui.navigation.settings.toIntervalDaysPrettyString
import com.yenaly.han1meviewer.ui.settings.model.HomeSettingsUiState
import com.yenaly.han1meviewer.ui.theme.ThemeColorPreset
import com.yenaly.han1meviewer.ui.settings.viewmodel.HomeSettingsViewModel
import com.yenaly.han1meviewer.util.ext.ActivityManager
import com.yenaly.han1meviewer.util.ui.ThemeUtils
import com.yenaly.han1meviewer.util.ext.browse

@SuppressLint("LocalContextGetResourceValueCall")
@OptIn(ExperimentalMaterial3Api::class)
/** 本页对话框互斥，用一个 sealed 状态代替一组布尔 */
private sealed interface HomeSettingsDialog {
    data object ClearCacheConfirm : HomeSettingsDialog
    data object LicenseScreen : HomeSettingsDialog
    data object RestartConfirm : HomeSettingsDialog
    data object Analytics : HomeSettingsDialog
    data object LauncherPicker : HomeSettingsDialog
}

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

        else -> Unit
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val versionState by activity.appSession.versionFlow.collectAsStateWithLifecycle()
    val settings by AppDataStore.settings.state.collectAsStateWithLifecycle()
    val viewModel: HomeSettingsViewModel = hiltViewModel()
    // 本页对话框互斥，用一个 sealed 状态代替一组布尔
    var dialog by remember { mutableStateOf<HomeSettingsDialog?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }

    val requestPipAlert = stringResource(R.string.request_pip_alert)
    val notSetSysLock = stringResource(R.string.not_set_sys_lock)
    val cacheEmpty = stringResource(R.string.cache_empty)
    val fakeIconHint = stringResource(R.string.fake_icon_hint)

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
                iconRes = R.drawable.ic_launcher_new,
                alias = "com.yenaly.han1meviewer.LauncherAliasDefault",
            ),
            LauncherItem(
                name = fakeNameCalc,
                iconRes = R.drawable.ic_launcher_calc,
                alias = "com.yenaly.han1meviewer.LauncherFakeCalc",
            ),
            LauncherItem(
                name = fakeNameCornhub,
                iconRes = R.drawable.ic_launcher_cornhub,
                alias = "com.yenaly.han1meviewer.LauncherFakeCornhub",
            ),
            LauncherItem(
                name = fakeNameXXT,
                iconRes = R.drawable.ic_launcher_xxt,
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
                // 优先展示具体原因，拿不到才回退到笼统的「检查更新失败，点击重试」
                state.throwable.message?.takeIf { it.isNotBlank() }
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
            if (value != Preferences.videoLanguage) {
                AppDataStore.settings.set { it.copy(player = it.player.copy(videoLanguage = value)) }
                dialog = HomeSettingsDialog.RestartConfirm
            }
        },
        onVideoQualityChange = { value ->
            AppDataStore.settings.set { it.copy(player = it.player.copy(videoQuality = value)) }
            GlobalToasts.show(context.getString(R.string.success_value, value), level = GlobalToasts.ToastLevel.SUCCESS)
        },
        onDarkModeChange = { value ->
            if (value != Preferences.useDarkMode) {
                AppDataStore.settings.set { it.copy(appearance = it.appearance.copy(darkMode = value)) }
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
                AppDataStore.settings.set { it.copy(player = it.player.copy(allowPipMode = false)) }
                return@HomeSettingsScreen
            }
            AppDataStore.settings.set { it.copy(player = it.player.copy(allowPipMode = enabled)) }
        },
        onAllowResumePlaybackChange = { enabled ->
            AppDataStore.settings.set { it.copy(player = it.player.copy(allowResumePlayback = enabled)) }
        },
        onShowPlayedIndicatorChange = { enabled ->
            AppDataStore.settings.set { it.copy(player = it.player.copy(showPlayedIndicator = enabled)) }
        },
        onWatchedProgressThresholdChange = { threshold ->
            AppDataStore.settings.set { it.copy(player = it.player.copy(watchedProgressThreshold = threshold)) }
        },
        onSearchPaginationChange = { enabled ->
            AppDataStore.settings.set { it.copy(home = it.home.copy(searchPagination = enabled)) }
        },
        onRelatedVideoAsTabChange = { enabled ->
            AppDataStore.settings.set { it.copy(player = it.player.copy(relatedVideoAsTab = enabled)) }
        },
        onSearchArtistIgnoreVideoTypeChange = { enabled ->
            AppDataStore.settings.set { it.copy(home = it.home.copy(searchArtistIgnoreVideoType = enabled)) }
        },
        onDisableMobileDataWarningChange = { enabled ->
            AppDataStore.settings.set { it.copy(player = it.player.copy(disableMobileDataWarning = enabled)) }
        },
        onDisablePredictiveBackChange = { enabled ->
            AppDataStore.settings.set { it.copy(misc = it.misc.copy(disablePredictiveBack = enabled)) }
        },
        onShowExitConfirmChange = { enabled ->
            AppDataStore.settings.set { it.copy(misc = it.misc.copy(exitConfirm = enabled)) }
        },
        onDisableCommentsChange = { enabled ->
            AppDataStore.settings.set { it.copy(home = it.home.copy(disableComments = enabled)) }
        },
        onSearchGridColumnsConfigChange = { config ->
            AppDataStore.settings.set { it.copy(home = it.home.copy(searchGridColumns = config)) }
        },
        onHorizontalCardCountConfigChange = { config ->
            AppDataStore.settings.set { it.copy(home = it.home.copy(horizontalCardCount = config)) }
        },
        onThemeColorChange = { key ->
            AppDataStore.settings.set { it.copy(appearance = it.appearance.copy(themeColor = key)) }
        },
        onPureBlackDarkModeChange = { enabled ->
            if (enabled != Preferences.pureBlackDarkMode) {
                AppDataStore.settings.set { it.copy(appearance = it.appearance.copy(pureBlack = enabled)) }
            }
        },
        onHomeCategoryPreferencesChange = { order, hiddenKeys ->
            saveHomeCategoryPreferences(order, hiddenKeys)
        },
        onUseCIUpdateChannelChange = { value ->
            AppDataStore.settings.set { it.copy(update = it.update.copy(useCiUpdateChannel = value)) }
            activity.appSession.getLatestVersion()
        },
        onUseAnalyticsChange = { value ->
            if (!value) {
                dialog = HomeSettingsDialog.Analytics
                return@HomeSettingsScreen
            }
            AppDataStore.settings.set { it.copy(misc = it.misc.copy(analyticsEnabled = true)) }
            Firebase.analytics.setAnalyticsCollectionEnabled(true)
        },
        onUseLockScreenChange = { value ->
            if (value && !isDeviceSecureCompat(context)) {
                GlobalToasts.show(notSetSysLock, level = GlobalToasts.ToastLevel.WARNING)
                return@HomeSettingsScreen
            }
            AppDataStore.settings.set { it.copy(home = it.home.copy(useLockScreen = value)) }
        },
        onOpenPlayerSettings = onNavigateToPlayerSettings,
        onOpenAppLanguageSettings = { value ->
            if (Preferences.appLanguage != value) {
                AppDataStore.settings.set { it.copy(appearance = it.appearance.copy(language = value)) }
                // MainActivity 声明了 locale|layoutDirection，AppCompat / 框架会
                // 原地更新 Resources，不再重建 Activity。
                AppLocale.applyAppLanguage(value)
            }
        },
        onAppFontScaleChange = { key ->
            val pref = AppFontScale.fromKey(key)
            if (pref != Preferences.appFontScale) {
                AppDataStore.settings.set { it.copy(appearance = it.appearance.copy(fontScale = pref.key)) }
            }
        },
        onIgnoreSystemDisplaySizeChange = { enabled ->
            if (enabled != Preferences.ignoreSystemDisplaySize) {
                AppDataStore.settings.set { it.copy(appearance = it.appearance.copy(ignoreSystemDisplaySize = enabled)) }
            }
        },
        onCheckUpdate = {
            val currentVersion = versionState
            if (currentVersion is PageState.Success && currentVersion.info != null) {
                activity.appSession.showUpdateDialogIfAvailable()
            } else {
                activity.appSession.getLatestVersion(forceShow = true)
            }
        },
        onUpdatePopupIntervalDaysChange = { days ->
            AppDataStore.settings.set { it.copy(update = it.update.copy(popupIntervalDays = days)) }
        },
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
        // 点外部不能算"拒绝"
        ConfirmDialog(
            visible = true,
            title = stringResource(R.string.about_analytics),
            message = null,
            confirmText = stringResource(R.string.ok),
            dismissText = stringResource(R.string.deny),
            cancelable = false,
            content = { Text(text = analyticsMessage) },
            onConfirm = { dialog = null },
            onDismiss = {
                AppDataStore.settings.set { it.copy(misc = it.misc.copy(analyticsEnabled = false)) }
                Firebase.analytics.setAnalyticsCollectionEnabled(false)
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
                                AppDataStore.settings.set { it.copy(misc = it.misc.copy(fakeLauncherIcon = item.alias)) }
                                (context.applicationContext as? HanimeApplication)?.switchLauncher(
                                    item.alias
                                )
                                GlobalToasts.show(fakeIconHint, level = GlobalToasts.ToastLevel.INFO)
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
    context: Context,
    launcherItems: List<LauncherItem>,
    updateSummary: String,
    cacheSummary: String,
): HomeSettingsUiState {
    val currentAlias = Preferences.fakeLauncherIcon
    val currentItem = launcherItems.find { it.alias == currentAlias } ?: launcherItems.first()
    val videoLanguageLabel = when (Preferences.videoLanguage) {
        "zht" -> context.getString(R.string.traditional_chinese)
        "zhs" -> context.getString(R.string.simplified_chinese)
        else -> Preferences.videoLanguage
    }
    val darkModeLabel = when (Preferences.useDarkMode) {
        "follow_system" -> context.getString(R.string.follow_system)
        "always_off" -> context.getString(R.string.always_off)
        "always_on" -> context.getString(R.string.always_on)
        else -> Preferences.useDarkMode
    }
    val appLanguageValue = Preferences.appLanguage
    val appLanguageLabel = when (appLanguageValue) {
        "system" -> context.getString(R.string.follow_system)
        "zh-rCN" -> context.getString(R.string.simplified_chinese)
        "zh" -> context.getString(R.string.traditional_chinese)
        "ja" -> context.getString(R.string.japanese_lang)
        "en" -> context.getString(R.string.english_lang)
        else -> appLanguageValue
    }
    val searchGridColumnsConfig = Preferences.searchGridColumnsConfig
    val horizontalCardCountConfig = Preferences.horizontalCardCountConfig
    return HomeSettingsUiState(
        videoLanguage = Preferences.videoLanguage,
        videoLanguageLabel = videoLanguageLabel,
        defaultVideoQuality = Preferences.videoQuality,
        darkMode = Preferences.useDarkMode,
        darkModeLabel = darkModeLabel,
        appLanguage = appLanguageValue,
        appLanguageLabel = appLanguageLabel,
        appFontScaleKey = Preferences.appFontScale.key,
        appFontScaleLabel = context.getString(Preferences.appFontScale.displayNameRes),
        ignoreSystemDisplaySize = Preferences.ignoreSystemDisplaySize,
        allowPipMode = Preferences.allowPipMode,
        allowResumePlayback = Preferences.allowResumePlayback,
        showPlayedIndicator = Preferences.showPlayedIndicator,
        watchedProgressThreshold = Preferences.watchedProgressThreshold,
        searchPagination = Preferences.searchPagination,
        relatedVideoAsTab = Preferences.relatedVideoAsTab,
        searchArtistIgnoreVideoType = Preferences.searchArtistIgnoreVideoType,
        disableMobileDataWarning = Preferences.disableMobileDataWarning,
        disablePredictiveBack = Preferences.disablePredictiveBack,
        showExitConfirm = Preferences.showExitConfirm,
        disableComments = Preferences.disableComments,
        collapseDownloadedGroup = Preferences.collapseDownloadedGroup,
        useCIUpdateChannel = Preferences.useCIUpdateChannel,
        useAnalytics = Preferences.isAnalyticsEnabled,
        useLockScreen = Preferences.useLockScreen,
        fakeLauncherIconName = currentItem.name,
        updateSummary = updateSummary,
        cacheSummary = cacheSummary,
        versionSummary = context.getString(
            R.string.current_version,
            "v${BuildConfig.VERSION_NAME}"
        ),
        updatePopupIntervalSummary = toIntervalDaysPrettyString(
            context,
            Preferences.updatePopupIntervalDays
        ),
        updatePopupIntervalDays = Preferences.updatePopupIntervalDays,
        dynamicColorEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        themeColorKey = Preferences.themeColor ?: ThemeColorPreset.DEFAULT.key,
        themeColorName = context.getString(ThemeColorPreset.fromKey(Preferences.themeColor).displayNameRes),
        pureBlackDarkMode = Preferences.pureBlackDarkMode,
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
        useAvHomeCategoryTitles = Preferences.baseUrl == HanimeConstants.HANIME_URL[3],
    )
}
