package com.yenaly.han1meviewer.ui.settings.screen

import android.os.Parcelable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.logic.prefs.HorizontalCardCountConfig
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.model.HanimeResolution
import com.yenaly.han1meviewer.logic.prefs.SearchGridColumnsConfig
import com.yenaly.han1meviewer.base.AppFontScale
import com.yenaly.han1meviewer.ui.component.dialog.ChoiceDialog
import com.yenaly.han1meviewer.ui.component.settings.SettingNavigationItem
import com.yenaly.han1meviewer.ui.component.settings.SettingSliderItem
import com.yenaly.han1meviewer.ui.component.settings.SettingSwitchItem
import com.yenaly.han1meviewer.ui.component.settings.SettingsGroupTitle
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyColumn
import com.yenaly.han1meviewer.ui.navigation.settings.SettingsCategory
import com.yenaly.han1meviewer.ui.settings.model.HomeSettingsUiState
import com.yenaly.han1meviewer.ui.theme.ThemeColorPreset
import kotlinx.parcelize.Parcelize

private enum class HomeSettingsChoiceDialog {
    VideoLanguage,
    VideoQuality,
    DarkMode,
    AppLanguage,
    AppFontScale,
    ThemeColor,
}

/**
 * 单个设置分类的详情内容。
 *
 * 手机和双栏模式的右侧面板共用该页面，仅根据 [category] 展示对应设置项。
 */
/** 首页外观设置的编辑对话框互斥，可随配置变更保存 */
@Parcelize
private sealed interface HomeEditDialog : Parcelable {
    @Parcelize data object SearchGridColumns : HomeEditDialog
    @Parcelize data object HorizontalCardCount : HomeEditDialog
    @Parcelize data object HomeCategory : HomeEditDialog
}

@Composable
fun HomeSettingsScreen(
    category: SettingsCategory,
    state: HomeSettingsUiState,
    onVideoLanguageChange: (String) -> Unit,
    onVideoQualityChange: (String) -> Unit,
    onDarkModeChange: (String) -> Unit,
    onAllowPipModeChange: (Boolean) -> Unit,
    onAllowResumePlaybackChange: (Boolean) -> Unit,
    onAutoPlayOnEnterChange: (Boolean) -> Unit,
    onShowPlayedIndicatorChange: (Boolean) -> Unit,
    onWatchedProgressThresholdChange: (Int) -> Unit,
    onSearchPaginationChange: (Boolean) -> Unit,
    onRelatedVideoAsTabChange: (Boolean) -> Unit,
    onSearchArtistIgnoreVideoTypeChange: (Boolean) -> Unit,
    onDisableMobileDataWarningChange: (Boolean) -> Unit,
    onDisablePredictiveBackChange: (Boolean) -> Unit,
    onShowExitConfirmChange: (Boolean) -> Unit,
    onDisableCommentsChange: (Boolean) -> Unit,
    onSearchGridColumnsConfigChange: (SearchGridColumnsConfig) -> Unit,
    onHorizontalCardCountConfigChange: (HorizontalCardCountConfig) -> Unit,
    onUseCIUpdateChannelChange: (Boolean) -> Unit,
    onUseAnalyticsChange: (Boolean) -> Unit,
    onUseLockScreenChange: (Boolean) -> Unit,
    onThemeColorChange: (String) -> Unit,
    onPureBlackDarkModeChange: (Boolean) -> Unit,
    onHomeCategoryPreferencesChange: (List<String>, Set<String>) -> Unit,
    onOpenPlayerSettings: () -> Unit,
    onOpenAppLanguageSettings: (String) -> Unit,
    onAppFontScaleChange: (String) -> Unit,
    onIgnoreSystemDisplaySizeChange: (Boolean) -> Unit,
    onAutoHideBottomNavBarChange: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onUpdatePopupIntervalDaysChange: (Int) -> Unit,
    onOpenFakeLauncherIcon: () -> Unit,
    onOpenOpenSourceLicense: () -> Unit,
    onOpenAboutPage: () -> Unit,
    onClearCache: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onSubmitBug: () -> Unit,
    onOpenForum: () -> Unit,
) {
    var activeDialog by rememberSaveable { mutableStateOf<HomeSettingsChoiceDialog?>(null) }
    // 首页外观设置的编辑对话框互斥，可随配置变更保存
    var dialog by rememberSaveable { mutableStateOf<HomeEditDialog?>(null) }

    ChoiceDialog(
        visible = activeDialog == HomeSettingsChoiceDialog.VideoLanguage,
        title = stringResource(R.string.video_language),
        options = listOf(
            stringResource(R.string.traditional_chinese) to "zht",
            stringResource(R.string.simplified_chinese) to "zhs",
        ),
        selectedValue = state.videoLanguage,
        onDismiss = { activeDialog = null },
        onSelect = {
            activeDialog = null
            onVideoLanguageChange(it)
        },
    )

    ChoiceDialog(
        visible = activeDialog == HomeSettingsChoiceDialog.VideoQuality,
        title = stringResource(R.string.default_video_quilty),
        options = HanimeResolution.QUALITY_OPTIONS.map { it to it },
        selectedValue = state.defaultVideoQuality,
        onDismiss = { activeDialog = null },
        onSelect = {
            activeDialog = null
            onVideoQualityChange(it)
        },
    )

    ChoiceDialog(
        visible = activeDialog == HomeSettingsChoiceDialog.DarkMode,
        title = stringResource(R.string.dark_theme),
        options = listOf(
            stringResource(R.string.follow_system) to "follow_system",
            stringResource(R.string.always_off) to "always_off",
            stringResource(R.string.always_on) to "always_on",
        ),
        selectedValue = state.darkMode,
        onDismiss = { activeDialog = null },
        onSelect = {
            activeDialog = null
            onDarkModeChange(it)
        },
    )

    ChoiceDialog(
        visible = activeDialog == HomeSettingsChoiceDialog.AppLanguage,
        title = stringResource(R.string.app_lang),
        options = listOf(
            stringResource(R.string.follow_system) to "system",
            stringResource(R.string.simplified_chinese) to "zh-rCN",
            stringResource(R.string.traditional_chinese) to "zh",
            stringResource(R.string.japanese_lang) to "ja",
            stringResource(R.string.english_lang) to "en",
        ),
        selectedValue = state.appLanguage,
        onDismiss = { activeDialog = null },
        onSelect = {
            activeDialog = null
            onOpenAppLanguageSettings(it)
        },
    )

    ChoiceDialog(
        visible = activeDialog == HomeSettingsChoiceDialog.AppFontScale,
        title = stringResource(R.string.app_font_scale),
        options = AppFontScale.entries.map { scale ->
            stringResource(scale.displayNameRes) to scale.key
        },
        selectedValue = state.appFontScaleKey,
        onDismiss = { activeDialog = null },
        onSelect = {
            activeDialog = null
            onAppFontScaleChange(it)
        },
    )

    ThemeColorPresetDialog(
        visible = activeDialog == HomeSettingsChoiceDialog.ThemeColor,
        presets = ThemeColorPreset.entries
            .filter { state.dynamicColorEnabled || it != ThemeColorPreset.SYSTEM },
        selectedKey = state.themeColorKey,
        onDismiss = { activeDialog = null },
        onSelect = {
            activeDialog = null
            onThemeColorChange(it)
        },
    )

    if (dialog == HomeEditDialog.SearchGridColumns) {
        SearchGridColumnsDialog(
            initialConfig = state.searchGridColumnsConfig,
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                onSearchGridColumnsConfigChange(it)
            },
        )
    }

    if (dialog == HomeEditDialog.HorizontalCardCount) {
        HorizontalCardCountDialog(
            initialConfig = state.horizontalCardCountConfig,
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                onHorizontalCardCountConfigChange(it)
            },
        )
    }

    if (dialog == HomeEditDialog.HomeCategory) {
        HomeCategoryLayoutDialog(
            state = state,
            onDismiss = { dialog = null },
            onConfirm = { order, hiddenKeys ->
                dialog = null
                onHomeCategoryPreferencesChange(order, hiddenKeys)
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        when (category) {
            SettingsCategory.Appearance -> {
                item { SettingsGroupTitle(stringResource(R.string.theme)) }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.dark_theme),
                        valueText = state.darkModeLabel,
                        iconRes = R.drawable.ic_baseline_moon_24,
                        onClick = { activeDialog = HomeSettingsChoiceDialog.DarkMode },
                    )
                }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.theme_color),
                        valueText = state.themeColorName,
                        iconRes = R.drawable.ic_baseline_theme_24,
                        onClick = { activeDialog = HomeSettingsChoiceDialog.ThemeColor },
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.pure_black_dark_mode),
                        summary = stringResource(R.string.pure_black_dark_mode_summary),
                        checked = state.pureBlackDarkMode,
                        iconRes = R.drawable.ic_baseline_contrast_24,
                        onCheckedChange = onPureBlackDarkModeChange,
                    )
                }

                item { SettingsGroupTitle(stringResource(R.string.settings_group_interface)) }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.app_font_scale),
                        summary = stringResource(R.string.app_font_scale_summary),
                        valueText = state.appFontScaleLabel,
                        iconRes = R.drawable.baseline_format_size_24,
                        onClick = { activeDialog = HomeSettingsChoiceDialog.AppFontScale },
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.ignore_system_display_size),
                        summary = stringResource(R.string.ignore_system_display_size_summary),
                        checked = state.ignoreSystemDisplaySize,
                        iconRes = R.drawable.baseline_aspect_ratio_24,
                        onCheckedChange = onIgnoreSystemDisplaySizeChange,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.auto_hide_bottom_nav_bar),
                        summary = stringResource(R.string.auto_hide_bottom_nav_bar_summary),
                        checked = state.autoHideBottomNavBar,
                        iconRes = R.drawable.baseline_bottom_nav_bar_24,
                        onCheckedChange = onAutoHideBottomNavBarChange,
                    )
                }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.home_category_layout),
                        summary = stringResource(
                            R.string.home_category_layout_summary,
                            state.homeCategoryItems.size - state.hiddenHomeCategoryKeys.size,
                            state.homeCategoryItems.size,
                        ),
                        iconRes = R.drawable.baseline_sort_24,
                        onClick = { dialog = HomeEditDialog.HomeCategory },
                    )
                }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.search_grid_columns_title),
                        summary = stringResource(R.string.search_grid_columns_summary),
                        valueText = state.searchGridColumnsSummary,
                        iconRes = R.drawable.baseline_grid_24,
                        onClick = { dialog = HomeEditDialog.SearchGridColumns },
                    )
                }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.horizontal_card_count_title),
                        summary = stringResource(R.string.horizontal_card_count_summary),
                        valueText = state.horizontalCardCountSummary,
                        iconRes = R.drawable.baseline_row_24,
                        onClick = { dialog = HomeEditDialog.HorizontalCardCount },
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.search_pagination),
                        summary = stringResource(R.string.search_pagination_summary),
                        checked = state.searchPagination,
                        iconRes = R.drawable.baseline_paging_24,
                        onCheckedChange = onSearchPaginationChange,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.related_video_as_tab),
                        summary = stringResource(R.string.related_video_as_tab_summary),
                        checked = state.relatedVideoAsTab,
                        iconRes = R.drawable.ic_baseline_list_24,
                        onCheckedChange = onRelatedVideoAsTabChange,
                    )
                }

                item { SettingsGroupTitle(stringResource(R.string.settings_group_app)) }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.app_lang),
                        summary = stringResource(R.string.app_lang_sum),
                        valueText = state.appLanguageLabel,
                        iconRes = R.drawable.ic_setting_lang,
                        onClick = { activeDialog = HomeSettingsChoiceDialog.AppLanguage },
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.show_exit_confirm),
                        summary = stringResource(R.string.show_exit_confirm_summary),
                        checked = state.showExitConfirm,
                        iconRes = R.drawable.ic_baseline_close_24,
                        onCheckedChange = onShowExitConfirmChange,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.disable_predictive_back_title),
                        summary = stringResource(R.string.disable_predictive_back_summary),
                        checked = state.disablePredictiveBack,
                        iconRes = R.drawable.ic_baseline_arrow_back_24,
                        onCheckedChange = onDisablePredictiveBackChange,
                    )
                }
            }

            SettingsCategory.Playback -> {
                item { SettingsGroupTitle(stringResource(R.string.video)) }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.video_language),
                        valueText = state.videoLanguageLabel,
                        iconRes = R.drawable.baseline_simp_to_trad_24,
                        onClick = { activeDialog = HomeSettingsChoiceDialog.VideoLanguage },
                    )
                }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.default_video_quilty),
                        valueText = state.defaultVideoQuality,
                        iconRes = R.drawable.ic_video_quilty,
                        onClick = { activeDialog = HomeSettingsChoiceDialog.VideoQuality },
                    )
                }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.player_settings),
                        iconRes = R.drawable.ic_baseline_play_circle_outline_24,
                        onClick = onOpenPlayerSettings,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.allow_pip_title),
                        summary = stringResource(R.string.allow_pip_disc),
                        checked = state.allowPipMode,
                        iconRes = R.drawable.ic_pip_mode,
                        onCheckedChange = onAllowPipModeChange,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.resume_playback_title),
                        summary = stringResource(R.string.resume_playback_summary),
                        checked = state.allowResumePlayback,
                        iconRes = R.drawable.ic_baseline_skip_24,
                        onCheckedChange = onAllowResumePlaybackChange,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.auto_play_on_enter_title),
                        summary = stringResource(R.string.auto_play_on_enter_summary),
                        checked = state.autoPlayOnEnter,
                        iconRes = R.drawable.ic_baseline_play_arrow_24,
                        onCheckedChange = onAutoPlayOnEnterChange,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.show_played_indicator),
                        summary = stringResource(R.string.show_played_indicator_summary),
                        checked = state.showPlayedIndicator,
                        iconRes = R.drawable.ic_baseline_history_24,
                        onCheckedChange = onShowPlayedIndicatorChange,
                    )
                }
                item {
                    SettingSliderItem(
                        title = stringResource(R.string.watched_progress_threshold),
                        summary = stringResource(
                            R.string.watched_progress_threshold_summary,
                            state.watchedProgressThreshold,
                        ),
                        value = state.watchedProgressThreshold,
                        valueRange = 0..100,
                        step = 10,
                        iconRes = R.drawable.baseline_flag_24,
                        onValueChange = onWatchedProgressThresholdChange,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.search_artist_ignore_video_type),
                        summary = stringResource(R.string.search_artist_ignore_video_type_summary),
                        checked = state.searchArtistIgnoreVideoType,
                        iconRes = R.drawable.baseline_prohibit_24,
                        onCheckedChange = onSearchArtistIgnoreVideoTypeChange,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.disable_mobile_data_warning),
                        summary = stringResource(R.string.disable_mobile_data_warning_summary),
                        checked = state.disableMobileDataWarning,
                        iconRes = R.drawable.baseline_mobile_data_24,
                        onCheckedChange = onDisableMobileDataWarningChange,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.disable_comments_title),
                        summary = stringResource(R.string.disable_comments_sum),
                        checked = state.disableComments,
                        iconRes = R.drawable.ic_comments,
                        onCheckedChange = onDisableCommentsChange,
                    )
                }
            }

            // 网络、下载和关键帧直接展示对应设置页，不再经过重复的聚合页。
            SettingsCategory.Network,
            SettingsCategory.Download,
            SettingsCategory.Keyframes -> Unit

            SettingsCategory.Privacy -> {
                item { SettingsGroupTitle(stringResource(R.string.privacy)) }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.analytics_title),
                        summary = stringResource(R.string.analytics_summary),
                        checked = state.useAnalytics,
                        iconRes = R.drawable.baseline_data_usage_24,
                        onCheckedChange = onUseAnalyticsChange,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.use_lock_screen),
                        summary = stringResource(R.string.use_lock_screen_sum),
                        checked = state.useLockScreen,
                        iconRes = R.drawable.ic_setting_applock,
                        onCheckedChange = onUseLockScreenChange,
                    )
                }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.fake_app_icon),
                        summary = stringResource(R.string.select_fake_icon),
                        valueText = state.fakeLauncherIconName,
                        iconRes = R.drawable.ic_baseline_mask,
                        onClick = onOpenFakeLauncherIcon,
                    )
                }
            }

            SettingsCategory.Data -> {
                item { SettingsGroupTitle(stringResource(R.string.settings_group_backup)) }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.backup_export_title),
                        summary = stringResource(R.string.backup_export_summary),
                        iconRes = R.drawable.baseline_backup_24,
                        onClick = onExportBackup,
                    )
                }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.backup_import_title),
                        summary = stringResource(R.string.backup_import_summary),
                        iconRes = R.drawable.baseline_restore_24,
                        onClick = onImportBackup,
                    )
                }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.clear_cache),
                        summary = state.cacheSummary,
                        iconRes = R.drawable.ic_baseline_clear_all_24,
                        onClick = onClearCache,
                    )
                }
            }

            SettingsCategory.About -> {
                item { SettingsGroupTitle(stringResource(R.string.update)) }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.check_update),
                        summary = state.updateSummary,
                        iconRes = R.drawable.ic_baseline_update_24,
                        onClick = onCheckUpdate,
                    )
                }
                item {
                    SettingSwitchItem(
                        title = stringResource(R.string.use_ci_update_channel),
                        checked = state.useCIUpdateChannel,
                        iconRes = R.drawable.ic_setting_ci,
                        onCheckedChange = onUseCIUpdateChannelChange,
                    )
                }
                item {
                    SettingSliderItem(
                        title = stringResource(R.string.update_popup_interval_days),
                        summary = state.updatePopupIntervalSummary,
                        value = state.updatePopupIntervalDays,
                        valueRange = 0..30,
                        iconRes = R.drawable.ic_clock,
                        onValueChange = onUpdatePopupIntervalDaysChange,
                    )
                }

                item { SettingsGroupTitle(stringResource(R.string.settings_group_feedback)) }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.submit_bug),
                        summary = stringResource(R.string.submit_bug_summary),
                        iconRes = R.drawable.baseline_bug_report_24,
                        onClick = onSubmitBug,
                    )
                }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.forum),
                        summary = stringResource(R.string.forum_summary),
                        iconRes = R.drawable.baseline_forum_24,
                        onClick = onOpenForum,
                    )
                }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.open_source_license),
                        iconRes = R.drawable.ic_oss,
                        onClick = onOpenOpenSourceLicense,
                    )
                }

                item { SettingsGroupTitle(stringResource(R.string.settings_group_version)) }
                item {
                    SettingNavigationItem(
                        title = stringResource(R.string.about),
                        summary = state.versionSummary,
                        iconRes = R.drawable.ic_baseline_info_24,
                        onClick = onOpenAboutPage,
                    )
                }
            }
        }
    }
}

