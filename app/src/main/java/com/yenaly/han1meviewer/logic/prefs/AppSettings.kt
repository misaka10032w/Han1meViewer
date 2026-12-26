package com.yenaly.han1meviewer.logic.prefs

import androidx.core.net.toUri
import com.yenaly.han1meviewer.constant.HanimeConstants
import com.yenaly.han1meviewer.base.AppDisplayDensity
import com.yenaly.han1meviewer.base.AppFontScale
import com.yenaly.han1meviewer.logic.network.HProxySelector
import com.yenaly.han1meviewer.logic.network.interceptor.SpeedLimitInterceptor
import com.yenaly.han1meviewer.ui.player.PlayerDefaults
import com.yenaly.han1meviewer.ui.player.kernel.KernelType
import com.yenaly.han1meviewer.worker.HanimeDownloadManager
import kotlinx.serialization.Serializable

/**
 * 应用设置快照（Serialization DataStore，文件 app_settings.json）。
 * 按设置页分组；新增字段必须给默认值，改名用 @SerialName 保留旧名。
 */
@Serializable
data class AppSettings(
    val network: NetworkSettings = NetworkSettings(),
    val player: PlayerSettings = PlayerSettings(),
    val mpv: MpvSettings = MpvSettings(),
    val download: DownloadSettings = DownloadSettings(),
    val appearance: AppearanceSettings = AppearanceSettings(),
    val hKeyframe: HKeyframeSettings = HKeyframeSettings(),
    val home: HomeSettings = HomeSettings(),
    val update: UpdateSettings = UpdateSettings(),
    val misc: MiscSettings = MiscSettings(),
)

@Serializable
data class NetworkSettings(
    val domainName: String = HanimeConstants.HANIME_URL[0],
    val selectedBaseUrl: String = HanimeConstants.HANIME_URL[0],
    val useCustomMirrorSite: Boolean = false,
    val customMirrorSite: String = "",
    val appendCustomMirrorPath: Boolean = true,
    val useBuiltInHosts: Boolean = false,
    val useBackupMediaCdn: Boolean = false,
    val customHostsData: String = "",
    val useDoH: Boolean = false,
    val dohPreset: String = "alidns",
    val dohCustomUrl: String = "",
    val dohBootstrapIps: String = "",
    val dohTimeoutSeconds: Int = 10,
    val proxyType: Int = HProxySelector.TYPE_SYSTEM,
    val proxyIp: String = "",
    val proxyPort: Int = -1,
) {
    /** 启用自定义镜像站时以镜像站为基准，否则用当前域名；保证以 `/` 结尾。 */
    val baseUrl: String
        get() {
            if (useCustomMirrorSite && customMirrorSite.isNotBlank()) {
                val url = if (appendCustomMirrorPath) customMirrorSite else customMirrorSite.toRootUrl()
                return url.toRetrofitBaseUrl()
            }
            return domainName
        }

    val homeUrl: String
        get() = if (useCustomMirrorSite && customMirrorSite.isNotBlank()) customMirrorSite else baseUrl

    /**
     * 用户实际配置的站点地址：启用自定义镜像站时为 [customMirrorSite]，否则为 [domainName]。
     * 与 [baseUrl] 的区别是未经派生——[baseUrl] 可能已按 [appendCustomMirrorPath] 去掉路径、补了结尾斜杠，
     */
    val userConfiguredUrl: String
        get() = if (useCustomMirrorSite && customMirrorSite.isNotBlank()) customMirrorSite else domainName

    private fun String.toRetrofitBaseUrl(): String = if (endsWith('/')) this else "$this/"

    private fun String.toRootUrl(): String {
        val uri = toUri()
        return "${uri.scheme}://${uri.encodedAuthority}"
    }
}

@Serializable
data class PlayerSettings(
    val switchPlayerKernel: String = KernelType.ExoPlayer.name,
    val showBottomProgress: Boolean = true,
    val playerSpeed: Float = PlayerDefaults.DEF_SPEED,
    val slideSensitivity: Int = PlayerDefaults.DEF_PROGRESS_SLIDE_SENSITIVITY,
    val longPressSpeedTimes: Float = PlayerDefaults.DEF_LONG_PRESS_SPEED_TIMES,
    val videoLanguage: String = "zhs",
    val videoQuality: String = "1080P",
    val showPlayedIndicator: Boolean = true,
    val watchedProgressThreshold: Int = 90,
    val autoPlayNext: Boolean = false,
    val reverseSeriesOrder: Boolean = false,
    val relatedVideoAsTab: Boolean = false,
    val allowPipMode: Boolean = true,
    val allowResumePlayback: Boolean = true,
    /** 进入视频详情页后是否自动开始播放（关闭时只预加载，等待用户点播放）。 */
    val autoPlayOnEnter: Boolean = false,
    val disableMobileDataWarning: Boolean = false,
)

@Serializable
data class MpvSettings(
    val profile: String = "fast",
    val gpuNextRenderer: Boolean = false,
    val interpolation: Boolean = false,
    val deband: Boolean = true,
    val framedrop: Boolean = true,
    val hwdec: String = "Auto",
    val cacheSecs: Int = 60,
    val tlsVerify: Boolean = true,
    val networkTimeout: Int = 10,
    val customParams: String = "",
)

@Serializable
data class DownloadSettings(
    val countLimit: Int = HanimeDownloadManager.MAX_CONCURRENT_DOWNLOAD_DEF,
    /** 对应 [SpeedLimitInterceptor.SPEED_BYTES] 下标 */
    val speedLimitIndex: Int = SpeedLimitInterceptor.NO_LIMIT_INDEX,
    val usePrivateStorage: Boolean = true,
    val safTreeUri: String? = null,
    val autoGroup: Boolean = true,
    val groupNameFromSeriesName: Boolean = false,
    /** null 表示跟随视频标题语言 */
    val groupNameTraditional: Boolean? = null,
    val collapseDownloadedGroup: Boolean = false,
)

@Serializable
data class AppearanceSettings(
    val darkMode: String = "always_off",
    val themeColor: String? = null,
    val pureBlack: Boolean = false,
    val language: String = "system",
    val fontScale: String = AppFontScale.DEFAULT.key,
    val ignoreSystemDisplaySize: Boolean = AppDisplayDensity.DEFAULT_ENABLED,
    /** 手机版面下底部导航栏是否随滚动收起；关闭后始终显示。 */
    val autoHideBottomNavBar: Boolean = false,
)

@Serializable
data class HKeyframeSettings(
    val enabled: Boolean = true,
    val sharedEnabled: Boolean = true,
    val sharedUseFirst: Boolean = false,
    val countdownRemindSec: Int = PlayerDefaults.DEF_COUNTDOWN_SEC,
    val showCommentWhenCountdown: Boolean = false,
)

@Serializable
data class HomeSettings(
    val searchGridColumns: SearchGridColumnsConfig = SearchGridColumnsConfig(),
    val horizontalCardCount: HorizontalCardCountConfig = HorizontalCardCountConfig(),
    val categoryOrder: String? = null,
    val categoryHidden: String? = null,
    val searchPagination: Boolean = false,
    val searchArtistIgnoreVideoType: Boolean = false,
    val disableComments: Boolean = false,
    val useLockScreen: Boolean = false,
)

@Serializable
data class UpdateSettings(
    val useCiUpdateChannel: Boolean = false,
    val popupIntervalDays: Int = 0,
    val lastPopupTime: Long = 0L,
    val nodeId: String = "",
)

@Serializable
data class MiscSettings(
    val usageNoticeAccepted: Boolean = false,
    val lastHandledClipboard: String = "",
    val fakeLauncherIcon: String = "com.yenaly.han1meviewer.LauncherAliasDefault",
    val analyticsEnabled: Boolean = true,
    val exitConfirm: Boolean = true,
    val disablePredictiveBack: Boolean = false,
    val announcementDismissTime: Long = 0L,
    /** 年度总结启动引导最近一次弹出的日期（yyyy-MM-dd），每天最多提示一次。 */
    val yearReviewPromptDate: String = "",
)
