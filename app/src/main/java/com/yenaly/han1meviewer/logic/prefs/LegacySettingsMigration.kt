package com.yenaly.han1meviewer.logic.prefs

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.datastore.core.DataMigration
import com.yenaly.han1meviewer.HorizontalCardCountConfig
import com.yenaly.han1meviewer.SearchGridColumnsConfig
import java.io.File

/**
 * 旧 SharedPreferences 键名。只在首次迁移与旧版备份导入时使用，业务代码不再接触字符串键。
 *
 * 旧数据分散在三个文件：`<packageName>`（登录态、cookie、更新弹窗时间、剪贴板去重）、
 * `<packageName>_preferences`（其余全部）、`setting_pref`（公告关闭时间）。
 */
internal object LegacyKeys {
    // <packageName>
    const val ALREADY_LOGIN = "already_login"
    const val LOGIN_COOKIE = "cookie"
    const val CLOUDFLARE_COOKIE = "cf_cookie"
    const val UPDATE_NODE_ID = "update_node_id"
    const val LAST_HANDLED_CLIPBOARD = "last_handled_clipboard"
    const val LAST_UPDATE_POPUP_TIME = "last_update_popup_time"

    // setting_pref
    const val LAST_DISMISS_TIME = "last_dismiss_time"

    // <packageName>_preferences
    const val VIDEO_LANGUAGE = "video_language"
    const val DEFAULT_VIDEO_QUALITY = "default_video_quality"
    const val SHOW_PLAYED_INDICATOR = "show_played_indicator"
    const val WATCHED_PROGRESS_THRESHOLD = "watched_progress_threshold"
    const val AUTO_PLAY_NEXT = "auto_play_next"
    const val RELATED_VIDEO_AS_TAB = "related_video_as_tab"
    const val SEARCH_PAGINATION = "search_pagination"
    const val UPDATE_POPUP_INTERVAL_DAYS = "update_popup_interval_days"
    const val USE_CI_UPDATE_CHANNEL = "use_ci_update_channel"
    const val USE_ANALYTICS = "use_analytics"
    const val FAKE_LAUNCHER_ICON = "pref_fake_launcher_icon"
    const val USE_DARK_MODE = "use_dark_mode"
    const val APP_LANGUAGE = "app_language"
    const val THEME_COLOR = "theme_color"
    const val PURE_BLACK_DARK_MODE = "pure_black_dark_mode"
    const val ALLOW_RESUME_PLAYBACK = "allow_resume_playback"
    const val ALLOW_PIP_MODE = "allow_pip_mode"
    const val SEARCH_ARTIST_IGNORE_VIDEO_TYPE = "search_artist_ignore_video_type"
    const val DISABLE_MOBILE_DATA_WARNING = "disable_mobile_data_warning"
    const val COLLAPSE_DOWNLOADED_GROUP = "collapse_downloaded_group"
    const val DOWNLOAD_AUTO_GROUP = "download_auto_group"
    const val DOWNLOAD_GROUP_NAME_FROM_SERIES_NAME = "download_group_name_from_series_name"
    const val DOWNLOAD_GROUP_TRADITIONAL = "download_group_traditional"
    const val DISABLE_PREDICTIVE_BACK = "disable_predictive_back"
    const val SHOW_EXIT_CONFIRM = "show_exit_confirm"
    const val SEARCH_GRID_COLUMNS_COMPACT = "search_grid_columns_compact"
    const val SEARCH_GRID_COLUMNS_MEDIUM = "search_grid_columns_medium"
    const val SEARCH_GRID_COLUMNS_EXPANDED = "search_grid_columns_expanded"
    const val SEARCH_GRID_COLUMNS_LARGE = "search_grid_columns_large"
    const val HORIZONTAL_CARD_COUNT_NARROW = "horizontal_card_count_narrow"
    const val HORIZONTAL_CARD_COUNT_COMPACT = "horizontal_card_count_compact"
    const val HORIZONTAL_CARD_COUNT_MEDIUM = "horizontal_card_count_medium"
    const val HORIZONTAL_CARD_COUNT_EXPANDED = "horizontal_card_count_expanded"
    const val HOME_CATEGORY_ORDER = "home_category_order"
    const val HOME_CATEGORY_HIDDEN = "home_category_hidden"
    const val APP_FONT_SCALE = "app_font_scale"
    const val IGNORE_SYSTEM_DISPLAY_SIZE = "ignore_system_display_size"
    const val SHOW_BOTTOM_PROGRESS = "show_bottom_progress"
    const val SWITCH_PLAYER_KERNEL = "switch_player_kernel"
    const val PLAYER_SPEED = "player_speed"
    const val SLIDE_SENSITIVITY = "slide_sensitivity"
    const val LONG_PRESS_SPEED_TIMES = "long_press_speed_times"
    const val DOMAIN_NAME = "domain_name"
    const val SELECTED_BASE_URL = "selectedBaseUrl"
    const val USE_CUSTOM_MIRROR_SITE = "use_custom_mirror_site"
    const val CUSTOM_MIRROR_SITE = "custom_mirror_site"
    const val APPEND_CUSTOM_MIRROR_PATH = "append_custom_mirror_path"
    const val USE_BUILT_IN_HOSTS = "use_built_in_hosts"
    const val USE_BACKUP_MEDIA_CDN = "use_backup_media_cdn"
    const val CUSTOM_HOSTS_DATA = "custom_hosts_data"
    const val USE_DOH = "use_doh"
    const val DOH_PRESET = "doh_preset"
    const val DOH_CUSTOM_URL = "doh_custom_url"
    const val DOH_BOOTSTRAP_IPS = "doh_bootstrap_ips"
    const val DOH_TIMEOUT_SECONDS = "doh_timeout_seconds"
    const val PROXY_TYPE = "proxy_type"
    const val PROXY_IP = "proxy_ip"
    const val PROXY_PORT = "proxy_port"
    const val DOWNLOAD_COUNT_LIMIT = "download_count_limit"
    const val DOWNLOAD_SPEED_LIMIT = "download_speed_limit"
    const val USE_PRIVATE_STORAGE = "use_private_storage"
    const val SAF_TREE_URI = "saf_download_path"
    const val WHEN_COUNTDOWN_REMIND = "when_countdown_remind"
    const val SHOW_COMMENT_WHEN_COUNTDOWN = "show_comment_when_countdown"
    const val H_KEYFRAMES_ENABLE = "h_keyframes_enable"
    const val SHARED_H_KEYFRAMES_ENABLE = "shared_h_keyframes_enable"
    const val SHARED_H_KEYFRAMES_USE_FIRST = "shared_h_keyframes_use_first"
    const val MPV_PROFILE = "mpv_profile"
    const val ENABLE_GPU_NEXT_RENDERER = "mpv_gpu_next_render"
    const val MPV_INTERPOLATION = "mpv_interpolation"
    const val MPV_DEBAND = "mpv_deband"
    const val MPV_FRAMEDROP = "mpv_framedrop"
    const val MPV_HWDEC = "mpv_hwdecx"
    const val MPV_CACHE_SECS = "mpv_cache_secs"
    const val MPV_TLS_VERIFY = "mpv_tls_verify"
    const val MPV_NETWORK_TIMEOUT = "mpv_network_timeout"
    const val CUSTOM_PARAMS = "mpv_custom_parameters"
    const val USAGE_NOTICE_ACCEPTED = "usage_notice_accepted"
    const val SAVED_USER_ID = "saved_user_id"
    const val DISABLE_COMMENTS = "disable_comments"
    const val USE_LOCK_SCREEN = "use_lock_screen"
}

/** 旧键值的只读来源：SharedPreferences（迁移）或备份文件里的键值表（导入）。类型不符视为不存在。 */
internal interface LegacyReader {
    fun str(key: String): String?
    fun bool(key: String): Boolean?
    fun int(key: String): Int?
    fun long(key: String): Long?
}

internal class SharedPreferencesReader(private val sp: SharedPreferences) : LegacyReader {
    override fun str(key: String) = runCatching { sp.getString(key, null) }.getOrNull()
    override fun bool(key: String) = runCatching { if (sp.contains(key)) sp.getBoolean(key, false) else null }.getOrNull()
    override fun int(key: String) = runCatching { if (sp.contains(key)) sp.getInt(key, 0) else null }.getOrNull()
    override fun long(key: String) = runCatching { if (sp.contains(key)) sp.getLong(key, 0L) else null }.getOrNull()
}

internal class MapReader(private val map: Map<String, Any?>) : LegacyReader {
    override fun str(key: String) = map[key] as? String
    override fun bool(key: String) = map[key] as? Boolean
    override fun int(key: String) = when (val v = map[key]) {
        is Int -> v
        is Long -> v.toInt()
        else -> null
    }

    override fun long(key: String) = when (val v = map[key]) {
        is Long -> v
        is Int -> v.toLong()
        else -> null
    }
}

private class FirstNonNullReader(private val readers: List<LegacyReader>) : LegacyReader {
    override fun str(key: String) = readers.firstNotNullOfOrNull { it.str(key) }
    override fun bool(key: String) = readers.firstNotNullOfOrNull { it.bool(key) }
    override fun int(key: String) = readers.firstNotNullOfOrNull { it.int(key) }
    override fun long(key: String) = readers.firstNotNullOfOrNull { it.long(key) }
}

private val LEGACY_FILE_NAMES: (Context) -> List<String> = { ctx ->
    listOf(ctx.packageName, "${ctx.packageName}_preferences", "setting_pref")
}

private fun legacyFileExists(context: Context): Boolean {
    val dir = File(context.dataDir, "shared_prefs")
    return LEGACY_FILE_NAMES(context).any { File(dir, "$it.xml").exists() }
}

private fun legacyReader(context: Context): LegacyReader = FirstNonNullReader(
    LEGACY_FILE_NAMES(context).map { SharedPreferencesReader(context.getSharedPreferences(it, Context.MODE_PRIVATE)) }
)

private fun deleteLegacyFiles(context: Context) {
    LEGACY_FILE_NAMES(context).forEach { name ->
        if (!context.deleteSharedPreferences(name)) {
            Log.w("LegacySettingsMigration", "旧 SharedPreferences 文件未删除: $name")
        }
    }
}

/**
 * 两个 store 都加载（迁移）完成后统一调用，由 [AppDataStore] 负责；
 * 不在各自的 cleanUp 里删：惰性初始化的顺序不确定，先迁完的删掉文件会让后迁的丢数据。
 * [migrationSucceeded] 为 false（首读失败，"就绪"的只是默认值）时保留旧文件，下次启动再迁。
 */
internal fun cleanUpLegacyFiles(context: Context, migrationSucceeded: () -> Boolean) {
    if (legacyFileExists(context) && migrationSucceeded()) deleteLegacyFiles(context)
}

/**
 * 首次启动把旧 SharedPreferences 迁到 DataStore；键位映射同时供旧版备份导入复用。
 * 只在 [dataFile] 尚不存在时迁移：若上次清理 SP 失败，不能再用旧值覆盖用户之后改过的设置。
 */
class LegacySettingsMigration(private val context: Context, private val dataFile: File) : DataMigration<AppSettings> {
    override suspend fun shouldMigrate(currentData: AppSettings) =
        !dataFile.exists() && legacyFileExists(context)

    override suspend fun migrate(currentData: AppSettings) = currentData.applyLegacy(legacyReader(context))
    override suspend fun cleanUp() = Unit
}

class LegacySessionMigration(private val context: Context, private val dataFile: File) : DataMigration<SessionState> {
    override suspend fun shouldMigrate(currentData: SessionState) =
        !dataFile.exists() && legacyFileExists(context)

    override suspend fun migrate(currentData: SessionState) = currentData.applyLegacy(legacyReader(context))
    override suspend fun cleanUp() = Unit
}

/** 把旧键值叠加到当前设置上（只覆盖存在的键）。旧版备份导入复用同一张映射。 */
internal fun AppSettings.applyLegacy(r: LegacyReader): AppSettings = copy(
    network = network.copy(
        domainName = r.str(LegacyKeys.DOMAIN_NAME) ?: network.domainName,
        selectedBaseUrl = r.str(LegacyKeys.SELECTED_BASE_URL) ?: network.selectedBaseUrl,
        useCustomMirrorSite = r.bool(LegacyKeys.USE_CUSTOM_MIRROR_SITE) ?: network.useCustomMirrorSite,
        customMirrorSite = r.str(LegacyKeys.CUSTOM_MIRROR_SITE) ?: network.customMirrorSite,
        appendCustomMirrorPath = r.bool(LegacyKeys.APPEND_CUSTOM_MIRROR_PATH) ?: network.appendCustomMirrorPath,
        useBuiltInHosts = r.bool(LegacyKeys.USE_BUILT_IN_HOSTS) ?: network.useBuiltInHosts,
        useBackupMediaCdn = r.bool(LegacyKeys.USE_BACKUP_MEDIA_CDN) ?: network.useBackupMediaCdn,
        customHostsData = r.str(LegacyKeys.CUSTOM_HOSTS_DATA) ?: network.customHostsData,
        useDoH = r.bool(LegacyKeys.USE_DOH) ?: network.useDoH,
        dohPreset = r.str(LegacyKeys.DOH_PRESET) ?: network.dohPreset,
        dohCustomUrl = r.str(LegacyKeys.DOH_CUSTOM_URL) ?: network.dohCustomUrl,
        dohBootstrapIps = r.str(LegacyKeys.DOH_BOOTSTRAP_IPS) ?: network.dohBootstrapIps,
        dohTimeoutSeconds = r.int(LegacyKeys.DOH_TIMEOUT_SECONDS) ?: network.dohTimeoutSeconds,
        proxyType = r.int(LegacyKeys.PROXY_TYPE) ?: network.proxyType,
        proxyIp = r.str(LegacyKeys.PROXY_IP) ?: network.proxyIp,
        proxyPort = r.int(LegacyKeys.PROXY_PORT) ?: network.proxyPort,
    ),
    player = player.copy(
        switchPlayerKernel = r.str(LegacyKeys.SWITCH_PLAYER_KERNEL) ?: player.switchPlayerKernel,
        showBottomProgress = r.bool(LegacyKeys.SHOW_BOTTOM_PROGRESS) ?: player.showBottomProgress,
        // 旧版以字符串存浮点
        playerSpeed = r.str(LegacyKeys.PLAYER_SPEED)?.toFloatOrNull() ?: player.playerSpeed,
        slideSensitivity = r.int(LegacyKeys.SLIDE_SENSITIVITY) ?: player.slideSensitivity,
        longPressSpeedTimes = r.str(LegacyKeys.LONG_PRESS_SPEED_TIMES)?.toFloatOrNull() ?: player.longPressSpeedTimes,
        videoLanguage = r.str(LegacyKeys.VIDEO_LANGUAGE) ?: player.videoLanguage,
        videoQuality = r.str(LegacyKeys.DEFAULT_VIDEO_QUALITY) ?: player.videoQuality,
        showPlayedIndicator = r.bool(LegacyKeys.SHOW_PLAYED_INDICATOR) ?: player.showPlayedIndicator,
        watchedProgressThreshold = r.int(LegacyKeys.WATCHED_PROGRESS_THRESHOLD) ?: player.watchedProgressThreshold,
        autoPlayNext = r.bool(LegacyKeys.AUTO_PLAY_NEXT) ?: player.autoPlayNext,
        relatedVideoAsTab = r.bool(LegacyKeys.RELATED_VIDEO_AS_TAB) ?: player.relatedVideoAsTab,
        allowPipMode = r.bool(LegacyKeys.ALLOW_PIP_MODE) ?: player.allowPipMode,
        allowResumePlayback = r.bool(LegacyKeys.ALLOW_RESUME_PLAYBACK) ?: player.allowResumePlayback,
        disableMobileDataWarning = r.bool(LegacyKeys.DISABLE_MOBILE_DATA_WARNING) ?: player.disableMobileDataWarning,
    ),
    mpv = mpv.copy(
        profile = r.str(LegacyKeys.MPV_PROFILE) ?: mpv.profile,
        gpuNextRenderer = r.bool(LegacyKeys.ENABLE_GPU_NEXT_RENDERER) ?: mpv.gpuNextRenderer,
        interpolation = r.bool(LegacyKeys.MPV_INTERPOLATION) ?: mpv.interpolation,
        deband = r.bool(LegacyKeys.MPV_DEBAND) ?: mpv.deband,
        framedrop = r.bool(LegacyKeys.MPV_FRAMEDROP) ?: mpv.framedrop,
        hwdec = r.str(LegacyKeys.MPV_HWDEC) ?: mpv.hwdec,
        cacheSecs = r.int(LegacyKeys.MPV_CACHE_SECS) ?: mpv.cacheSecs,
        tlsVerify = r.bool(LegacyKeys.MPV_TLS_VERIFY) ?: mpv.tlsVerify,
        networkTimeout = r.int(LegacyKeys.MPV_NETWORK_TIMEOUT) ?: mpv.networkTimeout,
        customParams = r.str(LegacyKeys.CUSTOM_PARAMS) ?: mpv.customParams,
    ),
    download = download.copy(
        countLimit = r.int(LegacyKeys.DOWNLOAD_COUNT_LIMIT) ?: download.countLimit,
        speedLimitIndex = r.int(LegacyKeys.DOWNLOAD_SPEED_LIMIT) ?: download.speedLimitIndex,
        usePrivateStorage = r.bool(LegacyKeys.USE_PRIVATE_STORAGE) ?: download.usePrivateStorage,
        safTreeUri = r.str(LegacyKeys.SAF_TREE_URI) ?: download.safTreeUri,
        autoGroup = r.bool(LegacyKeys.DOWNLOAD_AUTO_GROUP) ?: download.autoGroup,
        groupNameFromSeriesName = r.bool(LegacyKeys.DOWNLOAD_GROUP_NAME_FROM_SERIES_NAME) ?: download.groupNameFromSeriesName,
        groupNameTraditional = r.bool(LegacyKeys.DOWNLOAD_GROUP_TRADITIONAL) ?: download.groupNameTraditional,
        collapseDownloadedGroup = r.bool(LegacyKeys.COLLAPSE_DOWNLOADED_GROUP) ?: download.collapseDownloadedGroup,
    ),
    appearance = appearance.copy(
        darkMode = r.str(LegacyKeys.USE_DARK_MODE) ?: appearance.darkMode,
        themeColor = r.str(LegacyKeys.THEME_COLOR) ?: appearance.themeColor,
        pureBlack = r.bool(LegacyKeys.PURE_BLACK_DARK_MODE) ?: appearance.pureBlack,
        language = r.str(LegacyKeys.APP_LANGUAGE) ?: appearance.language,
        fontScale = r.str(LegacyKeys.APP_FONT_SCALE) ?: appearance.fontScale,
        ignoreSystemDisplaySize = r.bool(LegacyKeys.IGNORE_SYSTEM_DISPLAY_SIZE) ?: appearance.ignoreSystemDisplaySize,
    ),
    hKeyframe = hKeyframe.copy(
        enabled = r.bool(LegacyKeys.H_KEYFRAMES_ENABLE) ?: hKeyframe.enabled,
        sharedEnabled = r.bool(LegacyKeys.SHARED_H_KEYFRAMES_ENABLE) ?: hKeyframe.sharedEnabled,
        sharedUseFirst = r.bool(LegacyKeys.SHARED_H_KEYFRAMES_USE_FIRST) ?: hKeyframe.sharedUseFirst,
        countdownRemindSec = r.int(LegacyKeys.WHEN_COUNTDOWN_REMIND) ?: hKeyframe.countdownRemindSec,
        showCommentWhenCountdown = r.bool(LegacyKeys.SHOW_COMMENT_WHEN_COUNTDOWN) ?: hKeyframe.showCommentWhenCountdown,
    ),
    home = home.copy(
        searchGridColumns = SearchGridColumnsConfig(
            compactColumns = r.int(LegacyKeys.SEARCH_GRID_COLUMNS_COMPACT) ?: home.searchGridColumns.compactColumns,
            mediumColumns = r.int(LegacyKeys.SEARCH_GRID_COLUMNS_MEDIUM) ?: home.searchGridColumns.mediumColumns,
            expandedColumns = r.int(LegacyKeys.SEARCH_GRID_COLUMNS_EXPANDED) ?: home.searchGridColumns.expandedColumns,
            largeColumns = r.int(LegacyKeys.SEARCH_GRID_COLUMNS_LARGE) ?: home.searchGridColumns.largeColumns,
        ),
        horizontalCardCount = HorizontalCardCountConfig(
            narrowCount = r.str(LegacyKeys.HORIZONTAL_CARD_COUNT_NARROW)?.toFloatOrNull() ?: home.horizontalCardCount.narrowCount,
            compactCount = r.str(LegacyKeys.HORIZONTAL_CARD_COUNT_COMPACT)?.toFloatOrNull() ?: home.horizontalCardCount.compactCount,
            mediumCount = r.str(LegacyKeys.HORIZONTAL_CARD_COUNT_MEDIUM)?.toFloatOrNull() ?: home.horizontalCardCount.mediumCount,
            expandedCount = r.str(LegacyKeys.HORIZONTAL_CARD_COUNT_EXPANDED)?.toFloatOrNull() ?: home.horizontalCardCount.expandedCount,
        ),
        categoryOrder = r.str(LegacyKeys.HOME_CATEGORY_ORDER) ?: home.categoryOrder,
        categoryHidden = r.str(LegacyKeys.HOME_CATEGORY_HIDDEN) ?: home.categoryHidden,
        searchPagination = r.bool(LegacyKeys.SEARCH_PAGINATION) ?: home.searchPagination,
        searchArtistIgnoreVideoType = r.bool(LegacyKeys.SEARCH_ARTIST_IGNORE_VIDEO_TYPE) ?: home.searchArtistIgnoreVideoType,
        disableComments = r.bool(LegacyKeys.DISABLE_COMMENTS) ?: home.disableComments,
        useLockScreen = r.bool(LegacyKeys.USE_LOCK_SCREEN) ?: home.useLockScreen,
    ),
    update = update.copy(
        useCiUpdateChannel = r.bool(LegacyKeys.USE_CI_UPDATE_CHANNEL) ?: update.useCiUpdateChannel,
        popupIntervalDays = r.int(LegacyKeys.UPDATE_POPUP_INTERVAL_DAYS) ?: update.popupIntervalDays,
        lastPopupTime = r.long(LegacyKeys.LAST_UPDATE_POPUP_TIME) ?: update.lastPopupTime,
        nodeId = r.str(LegacyKeys.UPDATE_NODE_ID) ?: update.nodeId,
    ),
    misc = misc.copy(
        usageNoticeAccepted = r.bool(LegacyKeys.USAGE_NOTICE_ACCEPTED) ?: misc.usageNoticeAccepted,
        lastHandledClipboard = r.str(LegacyKeys.LAST_HANDLED_CLIPBOARD) ?: misc.lastHandledClipboard,
        fakeLauncherIcon = r.str(LegacyKeys.FAKE_LAUNCHER_ICON) ?: misc.fakeLauncherIcon,
        analyticsEnabled = r.bool(LegacyKeys.USE_ANALYTICS) ?: misc.analyticsEnabled,
        exitConfirm = r.bool(LegacyKeys.SHOW_EXIT_CONFIRM) ?: misc.exitConfirm,
        disablePredictiveBack = r.bool(LegacyKeys.DISABLE_PREDICTIVE_BACK) ?: misc.disablePredictiveBack,
        announcementDismissTime = r.long(LegacyKeys.LAST_DISMISS_TIME) ?: misc.announcementDismissTime,
    ),
)

internal fun SessionState.applyLegacy(r: LegacyReader): SessionState = copy(
    isLoggedIn = r.bool(LegacyKeys.ALREADY_LOGIN) ?: isLoggedIn,
    userId = r.str(LegacyKeys.SAVED_USER_ID) ?: userId,
    loginCookie = r.str(LegacyKeys.LOGIN_COOKIE) ?: loginCookie,
    cloudFlareCookie = r.str(LegacyKeys.CLOUDFLARE_COOKIE) ?: cloudFlareCookie,
)
