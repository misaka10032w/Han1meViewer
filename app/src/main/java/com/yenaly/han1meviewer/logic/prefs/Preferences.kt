package com.yenaly.han1meviewer.logic.prefs

import com.yenaly.han1meviewer.base.AppFontScale
import com.yenaly.han1meviewer.logic.network.interceptor.SpeedLimitInterceptor
import com.yenaly.han1meviewer.util.net.CookieString
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * 设置的只读门面：每个 getter 读 [AppDataStore] 的同步快照，供 ~300 处调用点与拦截器 / 启动期同步读取使用。
 * 写入一律走 `AppDataStore.settings.update / set`，不要在这里加可写属性。
 */
object Preferences {
    private val s get() = AppDataStore.settings.snapshot
    private val session: SessionState get() = AppDataStore.session.snapshot

    // app 相關

    val isAlreadyLogin: Boolean
        get() = session.isLoggedIn

    val savedUserId: String
        get() = session.userId

    /** 保存的string格式的登入cookie */
    val loginCookie: CookieString
        get() = CookieString(session.loginCookie)

    val cloudFlareCookie: CookieString
        get() = CookieString(session.cloudFlareCookie)

    val usageNoticeAccepted: Boolean
        get() = s.misc.usageNoticeAccepted

    /** 最近一次读取并处理过的剪贴板内容，避免同一段文本重复弹打开链接提示。 */
    val lastHandledClipboard: String
        get() = s.misc.lastHandledClipboard

    /** 公告上次关闭时间，24 小时内不再自动弹出。 */
    val announcementDismissTime: Long
        get() = s.misc.announcementDismissTime

    // 更新 相關

    val updateNodeId: String
        get() = s.update.nodeId

    val lastUpdatePopupTime: Long
        get() = s.update.lastPopupTime

    val updatePopupIntervalDays: Int
        get() = s.update.popupIntervalDays

    val useCIUpdateChannel: Boolean
        get() = s.update.useCiUpdateChannel

    // Check if show update dialog.
    val isUpdateDialogVisible: Boolean
        get() {
            val now = Clock.System.now()
            val lastCheckTime = Instant.fromEpochSeconds(lastUpdatePopupTime)
            val interval = updatePopupIntervalDays
            return now > lastCheckTime + interval.days
        }

    // 設定 相關

    val allowPipMode: Boolean
        get() = s.player.allowPipMode

    val switchPlayerKernel: String
        get() = s.player.switchPlayerKernel

    val showBottomProgress: Boolean
        get() = s.player.showBottomProgress

    val playerSpeed: Float
        get() = s.player.playerSpeed

    val slideSensitivity: Int
        get() = s.player.slideSensitivity

    val longPressSpeedTime: Float
        get() = s.player.longPressSpeedTimes

    val videoLanguage: String
        get() = s.player.videoLanguage

    val videoQuality: String
        get() = s.player.videoQuality

    val showPlayedIndicator: Boolean
        get() = s.player.showPlayedIndicator

    val watchedProgressThreshold: Int
        get() = s.player.watchedProgressThreshold

    val autoPlayNext: Boolean
        get() = s.player.autoPlayNext

    val reverseSeriesOrder: Boolean
        get() = s.player.reverseSeriesOrder

    /**
     * 播放頁中「相關影片」是否作為跟隨在簡介、評論之後的獨立標籤頁顯示。
     */
    val relatedVideoAsTab: Boolean
        get() = s.player.relatedVideoAsTab

    val allowResumePlayback: Boolean
        get() = s.player.allowResumePlayback

    /** 进入视频详情页后是否自动开始播放。 */
    val autoPlayOnEnter: Boolean
        get() = s.player.autoPlayOnEnter

    val disableMobileDataWarning: Boolean
        get() = s.player.disableMobileDataWarning

    val searchPagination: Boolean
        get() = s.home.searchPagination

    val searchGridColumnsConfig: SearchGridColumnsConfig
        get() = s.home.searchGridColumns

    val horizontalCardCountConfig: HorizontalCardCountConfig
        get() = s.home.horizontalCardCount

    val searchArtistIgnoreVideoType: Boolean
        get() = s.home.searchArtistIgnoreVideoType

    val disableComments: Boolean
        get() = s.home.disableComments

    /** 启动时是否要求系统锁屏认证。 */
    val useLockScreen: Boolean
        get() = s.home.useLockScreen

    val fakeLauncherIcon: String
        get() = s.misc.fakeLauncherIcon

    // 外觀

    val useDarkMode: String
        get() = s.appearance.darkMode

    val themeColor: String?
        get() = s.appearance.themeColor

    val pureBlackDarkMode: Boolean
        get() = s.appearance.pureBlack

    val appLanguage: String
        get() = s.appearance.language

    val appFontScale: AppFontScale
        get() = AppFontScale.fromKey(s.appearance.fontScale)

    /** 「显示大小」兼容模式：保证逻辑宽度不小于 [com.yenaly.han1meviewer.base.AppDisplayDensity.MIN_LOGICAL_WIDTH_DP]。 */
    val ignoreSystemDisplaySize: Boolean
        get() = s.appearance.ignoreSystemDisplaySize

    /** 手机版面下底部导航栏是否随滚动收起。 */
    val autoHideBottomNavBar: Boolean
        get() = s.appearance.autoHideBottomNavBar

    // 網路

    val baseUrl: String
        get() = s.network.baseUrl

    /** 用户实际配置的站点地址（未经 baseUrl 的派生，保留原始路径），用于站点域名轮换时原样换域名。 */
    val userConfiguredSiteUrl: String
        get() = s.network.userConfiguredUrl

    val homeUrl: String
        get() = s.network.homeUrl

    val domainName: String
        get() = s.network.domainName

    val selectedBaseUrl: String
        get() = s.network.selectedBaseUrl

    val useCustomMirrorSite: Boolean
        get() = s.network.useCustomMirrorSite

    val customMirrorSite: String
        get() = s.network.customMirrorSite

    val appendCustomMirrorPath: Boolean
        get() = s.network.appendCustomMirrorPath

    val useBuiltInHosts: Boolean
        get() = s.network.useBuiltInHosts

    val useBackupMediaCdn: Boolean
        get() = s.network.useBackupMediaCdn

    val customHostsData: String
        get() = s.network.customHostsData

    val useDoH: Boolean
        get() = s.network.useDoH

    val dohPreset: String
        get() = s.network.dohPreset

    val dohCustomUrl: String
        get() = s.network.dohCustomUrl

    val dohBootstrapIps: String
        get() = s.network.dohBootstrapIps

    val dohTimeoutSeconds: Int
        get() = s.network.dohTimeoutSeconds

    val proxyType: Int
        get() = s.network.proxyType

    val proxyIp: String
        get() = s.network.proxyIp

    val proxyPort: Int
        get() = s.network.proxyPort

    // 關鍵H幀 相關

    /** 倒计时提醒提前量，毫秒。 */
    val whenCountdownRemind: Int
        get() = s.hKeyframe.countdownRemindSec * 1_000

    val showCommentWhenCountdown: Boolean
        get() = s.hKeyframe.showCommentWhenCountdown

    val hKeyframesEnable: Boolean
        get() = s.hKeyframe.enabled

    val sharedHKeyframesEnable: Boolean
        get() = s.hKeyframe.sharedEnabled

    val sharedHKeyframesUseFirst: Boolean
        get() = s.hKeyframe.sharedUseFirst

    // MPV

    val mpvProfile: String
        get() = s.mpv.profile

    val enableGPUNextRenderer: Boolean
        get() = s.mpv.gpuNextRenderer

    val mpvInterpolation: Boolean
        get() = s.mpv.interpolation

    val mpvDeband: Boolean
        get() = s.mpv.deband

    val mpvFramedrop: Boolean
        get() = s.mpv.framedrop

    val mpvHwdec: String
        get() = s.mpv.hwdec

    val mpvCacheSecs: Int
        get() = s.mpv.cacheSecs

    val mpvTlsVerify: Boolean
        get() = s.mpv.tlsVerify

    val mpvNetworkTimeout: Int
        get() = s.mpv.networkTimeout

    val customMpvParams: String
        get() = s.mpv.customParams

    // 隐私 相關

    val isAnalyticsEnabled: Boolean
        get() = s.misc.analyticsEnabled

    val disablePredictiveBack: Boolean
        get() = s.misc.disablePredictiveBack

    val showExitConfirm: Boolean
        get() = s.misc.exitConfirm

    // 下载 相關

    val downloadCountLimit: Int
        get() = s.download.countLimit

    /** 限速档位下标，见 [com.yenaly.han1meviewer.logic.network.interceptor.SpeedLimitInterceptor.Companion.SPEED_BYTES] */
    val downloadSpeedLimitIndex: Int
        get() = s.download.speedLimitIndex

    val collapseDownloadedGroup: Boolean
        get() = s.download.collapseDownloadedGroup

    val downloadAutoGroup: Boolean
        get() = s.download.autoGroup

    val downloadGroupNameFromSeriesName: Boolean
        get() = s.download.groupNameFromSeriesName

    /** 未选择过时跟随[視頻標題語言][videoLanguage]。 */
    val downloadGroupNameTraditional: Boolean
        get() = s.download.groupNameTraditional ?: (videoLanguage == "zht")

    val isUsePrivateStorage: Boolean
        get() = s.download.usePrivateStorage

    val safDownloadPath: String?
        get() = s.download.safTreeUri

    /** 对应关系详见 [com.yenaly.han1meviewer.logic.network.interceptor.SpeedLimitInterceptor.Companion.SPEED_BYTES] */
    val downloadSpeedLimit: Long
        get() = SpeedLimitInterceptor.SPEED_BYTES[s.download.speedLimitIndex]
}