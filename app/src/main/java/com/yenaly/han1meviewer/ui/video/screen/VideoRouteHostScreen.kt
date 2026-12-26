package com.yenaly.han1meviewer.ui.video.screen

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Log
import android.util.Rational
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.app.ShareCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.core.layout.WindowSizeClass
import com.google.firebase.Firebase
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.analytics
import com.google.firebase.analytics.logEvent
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.base.PermissionRequester
import com.yenaly.han1meviewer.constant.FirebaseConstants
import com.yenaly.han1meviewer.constant.HanimeConstants
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.entity.HKeyframeEntity
import com.yenaly.han1meviewer.logic.entity.WatchHistoryEntity
import com.yenaly.han1meviewer.logic.exception.ParseException
import com.yenaly.han1meviewer.logic.filter.ContentFilter
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.logic.model.SearchOption
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.activity.MainActivity
import com.yenaly.han1meviewer.ui.comment.viewmodel.CommentViewModel
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.dialog.PermissionSettingsDialog
import com.yenaly.han1meviewer.ui.component.dialog.TextInputDialog
import com.yenaly.han1meviewer.ui.component.dialog.TextInputField
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.component.filter.BlockedVideoDetailOverlay
import com.yenaly.han1meviewer.ui.component.filter.rememberContentFilter
import com.yenaly.han1meviewer.ui.navigation.VideoRoute
import com.yenaly.han1meviewer.ui.player.HanimePlayerController
import com.yenaly.han1meviewer.ui.player.PlayerState
import com.yenaly.han1meviewer.ui.player.PlayerUtils
import com.yenaly.han1meviewer.ui.player.VideoPageHost
import com.yenaly.han1meviewer.ui.player.kernel.KernelType
import com.yenaly.han1meviewer.ui.player.surface.rememberMovablePlayerSurface
import com.yenaly.han1meviewer.ui.player.video.HanimeVideoPlayer
import com.yenaly.han1meviewer.ui.player.video.PlayerVersionOption
import com.yenaly.han1meviewer.ui.video.viewmodel.VideoViewModel
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.util.clip.copyToClipboard
import com.yenaly.han1meviewer.util.ext.browse
import com.yenaly.han1meviewer.util.ext.checkBadGuy
import com.yenaly.han1meviewer.util.file.loadAssetAs
import com.yenaly.han1meviewer.util.getHanimeVideoLink
import com.yenaly.han1meviewer.util.ui.OrientationManager
import com.yenaly.han1meviewer.util.ui.OrientationManager.ScreenOrientation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

private const val TAG = "VideoRouteHostScreen"

/** 播放页宿主的对话框状态；同一时刻只会出现一个。 */
private sealed interface HostDialog {
    data class AddKeyframe(val positionMs: Long, val title: String) : HostDialog
    data class EditKeyframe(val keyframe: HKeyframeEntity.Keyframe) : HostDialog
    data class DeleteKeyframe(val keyframe: HKeyframeEntity.Keyframe) : HostDialog
    data object DownloadPermission : HostDialog
}


/**
 * 播放页宿主（纯 Compose）。
 *
 * 取代旧版基于 View 体系的 `VideoRouteShell`（CoordinatorLayout + AppBarLayout +
 * CollapsingToolbarLayout）与 `HJzvdStd` 播放器：
 * - 播放器经 [rememberMovablePlayerSurface] 在「折叠头部小窗 / 平板分栏 / 全屏覆盖层」间移动；
 * - 全屏为 Compose 树内覆盖层（视频页无底部导航，页面级覆盖即可全屏），
 *   配合 [WindowInsetsControllerCompat] 隐藏系统栏与方向锁定；
 * - PiP、观看历史、自动连播、重力自动全屏等页面级逻辑自旧版等价迁移。
 */
@Composable
fun VideoRouteHostScreen(
    activity: MainActivity,
    route: VideoRoute,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val viewModel: VideoViewModel = hiltViewModel()
    val commentViewModel: CommentViewModel = hiltViewModel()
    val hostUiState by viewModel.videoHostUiStateFlow.collectAsStateWithLifecycle()
    val hanimeVideo by viewModel.hanimeVideoFlow.collectAsStateWithLifecycle()
    val relatedItems = hanimeVideo?.relatedHanimes.orEmpty()
    val contentFilter = rememberContentFilter()

    val genres by produceState(
        initialValue = emptyList(),
        key1 = Preferences.baseUrl,
    ) {
        // 资产 JSON 读取 + 解析移到 IO：避免在组合期间占用主线程
        value = withContext(Dispatchers.IO) {
            loadAssetAs<List<SearchOption>>(
                if (Preferences.baseUrl == HanimeConstants.HANIME_URL[3]) {
                    "search_options/genre_av.json"
                } else {
                    "search_options/genre.json"
                }
            ).orEmpty()
        }
    }
    val stringLongPressShare = remember(activity) {
        activity.getString(R.string.long_press_share_to_copy)
    }
    val useLargeVideoLayout = currentWindowAdaptiveInfoV2()
        .windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)

    val fromDownload = route.videoCode == "-1" || route.localUri != null

    var checkedQuality by remember(route.videoCode, route.localUri) {
        mutableStateOf<String?>(null)
    }
    var pendingDownloadPrompt by remember(route.videoCode, route.localUri) {
        mutableStateOf<DownloadPromptState?>(null)
    }
    var videoTitle by remember(route.videoCode, route.localUri) { mutableStateOf<String?>(null) }
    var unsubscribeArtist by remember { mutableStateOf<HanimeVideo.Artist?>(null) }
    // 页面级对话框互斥，用一个 sealed 状态代替一组布尔
    var dialog by remember { mutableStateOf<HostDialog?>(null) }

    // ---------------- 播放器核心 ----------------

    val kernelType = remember { KernelType.fromString(Preferences.switchPlayerKernel) }
    val controller = remember(route.videoCode, route.localUri) {
        HanimePlayerController(activity, kernelType)
    }
    val playerUiState by controller.uiState.collectAsStateWithLifecycle()

    // Nav3 转场期间新旧视频页同时组合且旧页生命周期不降级（不会自动暂停），
    // 双播放器并存会引发声音重叠与内核竞态：本页一旦不是返回栈顶立即暂停
    val navigatorState = runCatching { activity.navigator.state }.getOrNull()
    val isBackStackTop = navigatorState?.let { st ->
        st.backStacks[st.topLevelRoute]?.lastOrNull() == route
    } ?: true
    LaunchedEffect(isBackStackTop, playerUiState.state) {
        if (!isBackStackTop && playerUiState.state == PlayerState.PLAYING) {
            controller.pause()
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }

    /** 关键帧实体（倒计时与列表弹窗数据源）。 */
    var keyframeEntity by remember(route.videoCode) { mutableStateOf<HKeyframeEntity?>(null) }

    /** 可移动的视频 Surface。 */
    val playerSurface = rememberMovablePlayerSurface(controller)

    /** 是否全屏。 */
    var isFullscreen by remember { mutableStateOf(false) }

    /** 是否处于 PiP。 */
    val isInPipMode = hostUiState.isInPipMode

    /** 内嵌播放器的外框，用作全屏转场起点。 */
    var playerWindowBounds by remember {
        mutableStateOf(Rect(Offset.Zero, Offset.Zero))
    }

    // PiP 从实际画面进入，排除紧凑窗口两侧的黑边。
    var pipSourceRect by remember(controller) { mutableStateOf<android.graphics.Rect?>(null) }

    /** 进入全屏前的窗口亮度（退出时恢复）。 */
    var brightnessBackup by remember { mutableFloatStateOf(-1f) }

    /** 重力自动全屏防抖时间戳。 */
    var lastAutoFullscreenTime by remember { mutableLongStateOf(0L) }

    // ---------------- 全屏切换过渡 ----------------
    //
    // 覆盖层从小窗矩形（playerWindowBounds）
    // 扩展/收缩到全屏；动画期间小窗槽位保持黑色占位，surface 由 movableContent
    // 留在覆盖层，动画结束后才归还小窗，避免画面闪跳。进度只在 graphicsLayer
    //（draw 阶段）读取，不引发逐帧重组。

    /** 全屏过渡进度：0 = 小窗矩形，1 = 全屏。 */
    val fullscreenAnim = remember { Animatable(0f) }

    /** 覆盖层是否在组合中（含退出动画期间；结束后才移除）。 */
    var fullscreenOverlayVisible by remember { mutableStateOf(false) }

    LaunchedEffect(isFullscreen, isInPipMode) {
        when {
            isInPipMode -> {
                fullscreenOverlayVisible = false
                fullscreenAnim.snapTo(0f)
            }

            isFullscreen -> {
                fullscreenOverlayVisible = true
                fullscreenAnim.snapTo(0f)
                fullscreenAnim.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
            }

            else -> {
                // 只有覆盖层真展示过才播放退出动画
                if (fullscreenOverlayVisible) {
                    fullscreenAnim.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
                }
                fullscreenOverlayVisible = false
            }
        }
    }

    /**
     * 全屏覆盖层是否应顶替小窗槽位：进入/退出动画全程为 true——
     * 小窗槽位在覆盖层彻底消失前保持黑色占位。
     */
    val showFullscreenOverlay = fullscreenOverlayVisible && !isInPipMode

    fun enterFullscreen() {
        if (isFullscreen) return
        isFullscreen = true
        val window = activity.window
        brightnessBackup = window.attributes.screenBrightness
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        // 竖屏视频全屏时保持竖屏（对齐旧版 lockOrientation(PORTRAIT) 行为）
        activity.requestedOrientation = if (controller.isPortraitVideo) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    fun exitFullscreen() {
        if (!isFullscreen) return
        isFullscreen = false
        val window = activity.window
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.show(WindowInsetsCompat.Type.systemBars())
        // 恢复进入全屏前的亮度（手势调节可能改动过）
        window.attributes = window.attributes.apply {
            screenBrightness = brightnessBackup.coerceAtLeast(-1f)
        }
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    BackHandler(enabled = isFullscreen) {
        exitFullscreen()
    }

    // ---------------- 重力自动全屏 ----------------

    val orientationManager = remember(activity) {
        OrientationManager(activity) { orientation ->
            val state = playerUiState.state
            if (!useLargeVideoLayout &&
                (state == PlayerState.PLAYING || state == PlayerState.PAUSED) &&
                !controller.isPortraitVideo
            ) {
                if (orientation.isLandscape && !isFullscreen &&
                    System.currentTimeMillis() - lastAutoFullscreenTime > 2_000
                ) {
                    lastAutoFullscreenTime = System.currentTimeMillis()
                    enterFullscreen()
                } else if (orientation == ScreenOrientation.PORTRAIT && isFullscreen) {
                    exitFullscreen()
                }
            }
        }
    }

    // ---------------- PiP ----------------

    /** PiP 是否允许（与 MainActivity.onUserLeaveHint 读取同一偏好）。
     *  每次重组直接读取（SharedPreferences 首次加载后在内存），设置页改动后不会残留旧值。 */
    val pipAllowed = Preferences.allowPipMode

    /** PiP 是否满足进入条件（仅播放中；暂停/停止/播完等非播放状态一律不进 PiP，issue #684）。 */
    val pipEligible = playerUiState.state == PlayerState.PLAYING

    /**
     * PiP 窗口宽高比：按视频实际比例（PiP 支持范围外时收敛到边界），
     * 未知时回落 16:9——窗口形状与视频一致，配合 sourceRectHint 才能无缝。
     */
    fun pipAspectRatio(): Rational {
        val w = playerUiState.videoWidth
        val h = playerUiState.videoHeight
        val ratio = if (w > 0 && h > 0) {
            (w.toFloat() / h).coerceIn(0.41841f, 2.39f)
        } else {
            16f / 9f
        }
        return Rational((ratio * 10_000).roundToInt(), 10_000)
    }

    /**
     * 统一构建 PiP 参数（进入/更新/autoEnter 共用）：
     * - 宽高比按视频实际比例，避免窗口形状跳变；
     * - [includeSourceHint] 携带 sourceRectHint（进入动画从小窗矩形起）；
     * - S+ 上按 [eligible] 设置 autoEnterEnabled——手势上滑回主页时
     *   系统直接把播放器动画进 PiP，全程无缝。
     */
    fun buildPipParams(includeSourceHint: Boolean, eligible: Boolean): PictureInPictureParams {
        val intent = PendingIntent.getBroadcast(
            activity,
            0,
            Intent(MainActivity.ACTION_TOGGLE_PLAY).setPackage(activity.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val icon = if (controller.isPlaying) {
            Icon.createWithResource(activity, R.drawable.ic_pip_pause_24)
        } else {
            Icon.createWithResource(activity, R.drawable.ic_pip_play_arrow_24)
        }
        val action = RemoteAction(
            icon,
            activity.getString(R.string.play_pause),
            activity.getString(R.string.play_pause),
            intent,
        )
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(pipAspectRatio())
            .setActions(listOf(action))
        if (includeSourceHint) pipSourceRect?.let(builder::setSourceRectHint)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(eligible && pipAllowed)
        }
        return builder.build()
    }

    // 播放状态/视频尺寸/全屏态/PiP 模式变化时刷新 PiP 参数——autoEnter 依赖
    // 最近一次 setPictureInPictureParams。关键：isInPipMode 也作为键——
    // 从 PiP 展开回来时必须重设（PiP 期间 updatePipAction 刷新过按钮，
    // 否则 autoEnter=false 的旧参数会留驻系统，导致第二次回桌面不再进 PiP）
    LaunchedEffect(
        pipEligible,
        playerUiState.videoWidth,
        playerUiState.videoHeight,
        isFullscreen,
        pipAllowed,
        isInPipMode,
        isBackStackTop,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isInPipMode && isBackStackTop) {
            runCatching {
                activity.setPictureInPictureParams(buildPipParams(true, pipEligible))
            }.onFailure { Log.w(TAG, "Setting PiP autoEnter params failed", it) }
            if (pipEligible && pipAllowed) {
                // 手势期间合并系统调用，停止滚动后仍会送达最后一个矩形。
                snapshotFlow { pipSourceRect }.filterNotNull().conflate().collect { rect ->
                    runCatching {
                        activity.setPictureInPictureParams(
                            PictureInPictureParams.Builder().setSourceRectHint(rect).build()
                        )
                    }.onFailure { Log.w(TAG, "Updating PiP source rect failed", it) }
                    delay(80.milliseconds)
                }
            }
        }
    }

    // 离开播放页时必须显式关闭 autoEnter（issue #684）：
    // setPictureInPictureParams 登记在 Activity 级、留驻系统，不会随本页销毁而失效。
    // 若不清除，只要本页播放/暂停过一次，之后从 App 任意页面回桌面，
    // 系统都会把已 release 的播放器塞进 PiP 小窗（黑屏死窗口）。
    DisposableEffect(activity) {
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    activity.setPictureInPictureParams(
                        PictureInPictureParams.Builder()
                            .setAutoEnterEnabled(false)
                            .build()
                    )
                }.onFailure { Log.w(TAG, "Clearing PiP autoEnter params failed", it) }
            }
        }
    }

    fun updatePipAction() {
        if (!activity.isInPictureInPictureMode) return
        // 刷新播放/暂停按钮；保留 sourceRectHint 与 autoEnter（展开回 app 后
        // 系统仍用这套参数，重置 autoEnter 会让下一次回桌面进不了 PiP）
        runCatching { activity.setPictureInPictureParams(buildPipParams(true, pipEligible)) }
            .onFailure { Log.w(TAG, "Updating PiP actions failed", it) }
    }

    // PiP 小窗按钮图标随播放状态同步——播完/出错/音频焦点丢失等
    // 非按钮路径的状态变化也要刷新 RemoteAction 图标
    LaunchedEffect(isInPipMode, playerUiState.state) {
        if (isInPipMode) updatePipAction()
    }

    val pageHost = remember(activity, controller, viewModel) {
        object : VideoPageHost {
            override fun showCommentBadge(count: Int) {
                viewModel.setCommentBadgeCount(count)
            }

            override fun shouldEnterPip(): Boolean {
                return controller.isActiveForPip
            }

            override fun enterPipMode() {
                activity.enterPictureInPictureMode(
                    buildPipParams(
                        includeSourceHint = true,
                        eligible = true
                    )
                )
            }

            override fun onPipModeChanged(isInPip: Boolean) {
                viewModel.setPipMode(isInPip, route.videoCode)
                if (isInPip) {
                    updatePipAction()
                }
            }

            override fun togglePlayPause() {
                controller.togglePlayPause()
                updatePipAction()
            }
        }
    }

    DisposableEffect(activity, pageHost) {
        activity.registerCurrentVideoHost(pageHost)
        onDispose {
            // 条件注销：旧页销毁不能覆盖新页的注册（否则 PiP 事件无人接收）
            activity.unregisterVideoHost(pageHost)
            viewModel.setPipMode(false, route.videoCode)
        }
    }

    // ---------------- 媒体加载与进度恢复 ----------------

    val currentOnNoVideoUrl by rememberUpdatedState {
        GlobalToasts.show(
            activity.getString(R.string.fail_to_get_video_link),
            level = GlobalToasts.ToastLevel.ERROR,
        )
        activity.browse(getHanimeVideoLink(route.videoCode))
    }

    // 被覆盖的页面不预加载（避免其内核抢占全局 mpv、毒化可见页）
    val currentIsBackStackTop by rememberUpdatedState(isBackStackTop)

    LaunchedEffect(route.videoCode, route.localUri, fromDownload) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.CREATED) {
            viewModel.hanimeVideoStateFlow.collect { state ->
                when (state) {
                    PageState.NoMoreData, PageState.Empty -> Unit
                    is PageState.Error -> {
                        state.throwable.localizedMessage?.let {
                            GlobalToasts.show(it, level = GlobalToasts.ToastLevel.ERROR)
                        }
                        if (state.throwable is ParseException) {
                            activity.browse(getHanimeVideoLink(route.videoCode))
                        }
                    }

                    is PageState.Loading -> Unit

                    is PageState.Success -> {
                        videoTitle = state.info.title
                        val keywordFilter = ContentFilter.from(
                            AppDataStore.settings.snapshot.contentFilter
                        )
                        val blockedByKeyword = keywordFilter.matchesTitle(state.info.title) ||
                                keywordFilter.matchesTitle(state.info.chineseTitle) ||
                                keywordFilter.matchesTags(state.info.tags)
                        val history = DatabaseRepo.WatchHistory.findBy(route.videoCode)
                        controller.setMedia(
                            title = state.info.title,
                            videoUrls = state.info.videoUrls,
                            savedProgressMs = history?.progress ?: 0L,
                            posterUrl = state.info.coverUrl,
                        )
                        if (!fromDownload && !blockedByKeyword) {
                            // 标签 / 类型 / 作者 / 时长随观看记录落库，供年度总结统计「年度标签」等
                            val version =
                                state.info.currentVersion ?: state.info.versions.firstOrNull()
                            viewModel.insertWatchHistory(
                                WatchHistoryEntity(
                                    state.info.coverUrl,
                                    state.info.title,
                                    state.info.uploadTimeMillis,
                                    Clock.System.now().toEpochMilliseconds(),
                                    route.videoCode,
                                    tags = state.info.tags.joinToString(",").ifBlank { null },
                                    genre = state.info.artist?.genre?.ifBlank { null },
                                    artist = state.info.artist?.name?.ifBlank { null },
                                    durationMs = WatchHistoryEntity.durationTextToMillis(version?.durationText),
                                )
                            )
                        }
                        // 自动播放：播放列表「下一集」必播；普通进入详情页由设置决定。
                        // 被覆盖的页面不自动播放（与预加载同理，避免其内核抢占全局 mpv）。
                        val autoPlay = !blockedByKeyword && (route.autoPlay ||
                                (Preferences.autoPlayOnEnter && currentIsBackStackTop)
                                )
                        if (autoPlay) {
                            controller.startVideo()
                        } else if (currentIsBackStackTop && !blockedByKeyword) {
                            // URL 就绪即预加载：预缓冲 + 回填时长，点播放秒开
                            controller.preload()
                        }
                    }

                    is PageState.Empty -> {
                        GlobalToasts.show(
                            activity.getString(R.string.video_might_not_exist),
                            level = GlobalToasts.ToastLevel.ERROR,
                        )
                    }
                }
            }
        }
    }

    LaunchedEffect(route.videoCode, controller) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.CREATED) {
            viewModel.observeKeyframe(route.videoCode).collect {
                keyframeEntity = it
            }
        }
    }

    // 同影片版本切换（通常版 / 全裸版…）：模型里的 videoUrls 是唯一事实来源，
    // 播放器跟随换源（保留进度）。首次加载时它与 setMedia 拿到的映射相同，
    // switchVideoUrls 内部判等后直接返回，不会重复起播。
    LaunchedEffect(controller, hanimeVideo?.videoUrls) {
        hanimeVideo?.videoUrls?.let(controller::switchVideoUrls)
    }

    /** 版本切换入口数据（仅多版本影片非空）；顺序与 [HanimeVideo.versions] 一致。 */
    val versionOptions = hanimeVideo?.versions.orEmpty().map {
        PlayerVersionOption(title = it.title, durationText = it.durationText)
    }
    val currentVersionIndex =
        hanimeVideo?.versions.orEmpty().indexOfFirst { it.key == hanimeVideo?.currentVersionKey }
            .coerceAtLeast(0)

    // ---------------- 播放状态联动（滚动锁定 / 已看 / 自动连播） ----------------

    fun markWatchedIfReachedThreshold() {
        if (fromDownload) return
        val duration = controller.durationMs
        val position = controller.currentPositionMs
        if (duration > 0 && position * 100 >= duration * Preferences.watchedProgressThreshold) {
            scope.launch {
                DatabaseRepo.WatchHistory.markWatched(route.videoCode)
            }
        }
    }

    fun autoPlayNextIfEnabled() {
        if (fromDownload || !Preferences.autoPlayNext) return
        val playlist = viewModel.hanimeVideoFlow.value?.playlist ?: return
        val videos = playlist.inPlaybackOrder(Preferences.reverseSeriesOrder).video
        val currentIndex = videos.indexOfFirst { it.videoCode == route.videoCode }
        if (currentIndex < 0) return
        val next = videos.getOrNull(currentIndex + 1) ?: return
        if (isFullscreen) {
            exitFullscreen()
        }
        // 替换栈顶视频页（对应 Navigation 2 时代的 popUpTo(current){inclusive=true}）
        activity.navigator.replaceTop(VideoRoute(next.videoCode, autoPlay = true))
    }

    LaunchedEffect(controller) {
        controller.uiState.collect { state ->
            if (state.state == PlayerState.COMPLETED) {
                markWatchedIfReachedThreshold()
                autoPlayNextIfEnabled()
            }
        }
    }

    // ---------------- 生命周期（进度保存 / 后台暂停） ----------------

    DisposableEffect(lifecycleOwner, activity, controller, route.videoCode) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    val progress = controller.currentPositionMs
                    scope.launch {
                        DatabaseRepo.WatchHistory.updateProgress(route.videoCode, progress)
                    }
                    markWatchedIfReachedThreshold()
                }

                Lifecycle.Event.ON_STOP -> {
                    // 息屏/切后台：只暂停播放，保持全屏状态——
                    // 解锁/回前台后仍处于全屏，不退回小窗
                    if (!activity.isInPictureInPictureMode) {
                        controller.pause()
                    }
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(orientationManager)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(orientationManager)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // ---------------- 其它数据流 ----------------

    LaunchedEffect(route.videoCode, route.localUri) {
        checkedQuality = null
        pendingDownloadPrompt = null
        videoTitle = null
        // 签名校验涉及 PackageManager binder 调用与证书摘要计算，移出主线程
        withContext(Dispatchers.Default) {
            checkBadGuy(activity, R.raw.akarin)
        }
        viewModel.getHanimeVideo(route.videoCode, route.localUri)
    }

    // 写操作结果统一以 Effect 发出，页面只负责展示
    UiEffectHost(effects = viewModel.effects)
    // 评论的点赞 / 发送反馈由 CommentViewModel 发出，这里一并收集。
    // 新评论已由 CommentViewModel 本地插入，角标跟着 +1；响应里的 comment_count 实测不是总数（会返回 2），不能直接用
    UiEffectHost(effects = commentViewModel.effects) { effect ->
        if (effect is UiEffect.CommentPosted && effect.counted) {
            viewModel.setCommentBadgeCount(viewModel.commentBadgeCount.value + 1)
        }
    }

    val actions = remember(activity, scope, viewModel, genres, controller) {
        VideoRouteActions(
            context = activity,
            scope = scope,
            viewModel = viewModel,
            videoCode = route.videoCode,
            genres = genres,
            requestStoragePermission = { onGranted, onDenied, onPermanentlyDenied ->
                (activity as PermissionRequester).requestStoragePermission(
                    onGranted = onGranted,
                    onDenied = onDenied,
                    onPermanentlyDenied = onPermanentlyDenied,
                )
            },
            onPendingDownloadPromptChange = { pendingDownloadPrompt = it },
            getCheckedQuality = { checkedQuality },
            setCheckedQuality = { checkedQuality = it },
            getCurrentVideoUrl = { controller.currentVideoUrl },
            onStoragePermissionDenied = { activity.navigator.goBack() },
            onRequestUnsubscribeConfirm = { artist -> unsubscribeArtist = artist },
            onRequestDownloadPermissionSettings = { dialog = HostDialog.DownloadPermission },
        )
    }

    // ---------------- 播放器层 ----------------

    /** 页面视频信息是否仍在加载（加载期间中键显示 loading，不触发跳浏览器兜底）。 */
    val videoInfoLoading =
        viewModel.hanimeVideoStateFlow.collectAsStateWithLifecycle().value is PageState.Loading

    /** 播放器槽位：surface + 控件整体，可被放置在折叠头部 / 分栏左栏 / 全屏覆盖层。 */
    @Composable
    fun PlayerSlot(modifier: Modifier, fullscreen: Boolean, maxRenderSize: IntSize? = null) {
        HanimeVideoPlayer(
            controller = controller,
            playerSurface = { surfaceModifier ->
                playerSurface(
                    surfaceModifier.onGloballyPositioned {
                        val bounds = it.boundsInWindow()
                        pipSourceRect = if (bounds.isEmpty) null else android.graphics.Rect(
                            bounds.left.roundToInt(), bounds.top.roundToInt(),
                            bounds.right.roundToInt(), bounds.bottom.roundToInt(),
                        )
                    },
                    maxRenderSize,
                )
            },
            isFullscreen = fullscreen,
            keyframeEntity = keyframeEntity,
            modifier = if (fullscreen) modifier else modifier.onGloballyPositioned {
                playerWindowBounds = it.boundsInRoot()
            },
            videoInfoLoading = videoInfoLoading,
            onBack = {
                if (fullscreen) exitFullscreen()
                else activity.onBackPressedDispatcher.onBackPressed()
            },
            onGoHome = {
                // 清空返回栈、让主页回到栈顶。MainActivity 是 singleTask，
                // 直接 startActivity 只会触发 onNewIntent 而不会清栈，按钮会显得无响应。
                // Navigation 3：切到 Home 栈并修剪到栈底；其他 Tab 状态保留。
                activity.navigator.goHome()
            },
            onToggleFullscreen = {
                if (fullscreen) exitFullscreen() else enterFullscreen()
            },
            onNoVideoUrl = { currentOnNoVideoUrl() },
            versionOptions = versionOptions,
            currentVersionIndex = currentVersionIndex,
            onSwitchVersion = { index ->
                hanimeVideo?.versions?.getOrNull(index)?.let { viewModel.switchVersion(it.key) }
            },
            onAddHKeyframeAt = { positionMs ->
                if (!controller.isPlaying) {
                    dialog = HostDialog.AddKeyframe(positionMs, videoTitle ?: "Untitled")
                } else {
                    GlobalToasts.show(
                        activity.getString(R.string.pause_then_long_press),
                        level = GlobalToasts.ToastLevel.WARNING,
                    )
                }
            },
            onEditKeyframe = { keyframe -> dialog = HostDialog.EditKeyframe(keyframe) },
            onDeleteKeyframe = { keyframe -> dialog = HostDialog.DeleteKeyframe(keyframe) },
        )
    }

    // ---------------- 布局 ----------------

    val configuration = LocalConfiguration.current
    val isTabletLandscape =
        useLargeVideoLayout && configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val showSplitLayout = isTabletLandscape && !isInPipMode
    val relatedAsTab = !fromDownload && Preferences.relatedVideoAsTab

    var isSidePaneCollapsed by rememberSaveable { mutableStateOf(false) }

    // 简介底部是否内嵌相关影片
    LaunchedEffect(relatedAsTab, showSplitLayout) {
        viewModel.setHideRelatedInIntro(relatedAsTab || showSplitLayout)
    }

    val videoRatio = if (playerUiState.videoWidth > 0 && playerUiState.videoHeight > 0) {
        playerUiState.videoWidth.toFloat() / playerUiState.videoHeight
    } else {
        0f
    }
    val playbackLocksHeader = when (playerUiState.state) {
        PlayerState.PREPARING, PlayerState.BUFFERING, PlayerState.PLAYING -> true
        else -> false
    }

    /** 折叠展开状态持久化（跨越阈值时才上报）。 */
    var lastReportedExpanded by remember { mutableStateOf(true) }

    val detailBlockedTagMatches = remember(hanimeVideo, contentFilter) {
        hanimeVideo?.let { contentFilter.matchingTags(it.tags) }.orEmpty()
    }
    val detailBlockedMessageRes = remember(hanimeVideo, contentFilter, detailBlockedTagMatches) {
        hanimeVideo?.let { video ->
            when {
                contentFilter.matchesTitle(video.title) ||
                        contentFilter.matchesTitle(video.chineseTitle) -> R.string.keyword_blocked_title

                detailBlockedTagMatches.isNotEmpty() -> R.string.keyword_blocked_tag
                else -> null
            }
        }
    }
    LaunchedEffect(detailBlockedMessageRes, controller) {
        if (detailBlockedMessageRes != null) {
            if (isFullscreen) exitFullscreen()
            controller.pause()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (detailBlockedMessageRes != null) {
                        if (contentFilter.hideBlocked) {
                            Modifier.clearAndSetSemantics { }
                        } else {
                            Modifier
                                .blur(16.dp)
                                .clearAndSetSemantics { }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            when {
                // PiP：仅保留视频画面，无控件
                isInPipMode -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                    ) {
                        playerSurface(Modifier.fillMaxSize(), null)
                    }
                }

                // 手机/竖屏：折叠头部 + tabs（让出状态栏高度，对齐旧版 shell 的 fitsSystemWindows）
                !showSplitLayout -> {
                    WindowedVideoHeader(
                        videoRatio = videoRatio,
                        playbackLocksHeader = playbackLocksHeader,
                        initialCollapsed = !viewModel.isAppBarExpanded,
                        onCollapseRatioChange = { ratio ->
                            val expanded = ratio < 0.5f
                            if (expanded != lastReportedExpanded) {
                                lastReportedExpanded = expanded
                                viewModel.setAppBarExpanded(expanded)
                            }
                        },
                        headerContent = { maxRenderSize ->
                            if (showFullscreenOverlay) {
                                // 播放器已移至全屏覆盖层（含切换动画期间），占位避免高度塌陷
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black)
                                )
                            } else {
                                PlayerSlot(
                                    Modifier.fillMaxSize(),
                                    fullscreen = false,
                                    maxRenderSize = maxRenderSize
                                )
                            }
                        },
                        content = {
                            VideoTabsHost(
                                activity = activity,
                                videoCode = route.videoCode,
                                localUri = route.localUri,
                                videoState = viewModel.hanimeVideoStateFlow.collectAsStateWithLifecycle().value,
                                viewModel = viewModel,
                                commentViewModel = commentViewModel,
                                commentId = route.commentId,
                                replyId = route.replyId,
                                fromDownload = fromDownload,
                                pendingDownloadPrompt = pendingDownloadPrompt,
                                actions = actions,
                                stringLongPressShare = stringLongPressShare,
                                pageHost = pageHost,
                                onCheckedQualityChange = { checkedQuality = it },
                                onPendingDownloadPromptChange = { pendingDownloadPrompt = it },
                                onDownloadPermissionDialogRequest = {
                                    dialog = HostDialog.DownloadPermission
                                },
                            )
                        },
                    )
                }

                // 平板横屏分栏
                else -> {
                    val indicatorWidth = 28.dp
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding(),
                    ) {
                        val sideWidth by animateDpAsState(
                            targetValue = if (isSidePaneCollapsed) indicatorWidth else maxWidth * 0.38f,
                            animationSpec = tween(durationMillis = 300),
                            label = "sideTabsWidth",
                        )
                        Row(modifier = Modifier.fillMaxSize()) {
                            if (relatedAsTab) {
                                // 左栏仅播放器，垂直居中
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(Color.Black),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (showFullscreenOverlay) {
                                        Box(modifier = Modifier.fillMaxWidth())
                                    } else {
                                        PlayerSlot(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(
                                                    if (videoRatio > 0f) {
                                                        Modifier.aspectRatio(
                                                            videoRatio,
                                                            matchHeightConstraintsFirst = videoRatio < 1f,
                                                        )
                                                    } else {
                                                        Modifier
                                                    }
                                                ),
                                            fullscreen = false,
                                        )
                                    }
                                }
                            } else {
                                // 左栏：播放器（可折叠头部）+ 相关影片列表——暂停时与手机
                                // 折叠布局的横屏视频一致：上滑先折叠播放器，播放中锁定展开
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                ) {
                                    // 展开态高度：宽按比例、不超过面板高的 65%；
                                    // 比例未知时用 16:9 占位——否则未起播或竖屏视频
                                    // 会把播放器撑满面板，相关影片被挤出屏幕无法滚动
                                    val playerRatio = videoRatio.takeIf { it > 0f } ?: (16f / 9f)
                                    val expandedPlayerHeightPx = with(LocalDensity.current) {
                                        minOf(maxWidth / playerRatio, maxHeight * 0.65f).roundToPx()
                                    }
                                    VideoCollapsingHeader(
                                        headerHeightPx = expandedPlayerHeightPx,
                                        scrollEnabled = !playbackLocksHeader,
                                        initialCollapsed = !viewModel.isAppBarExpanded,
                                        onCollapseRatioChange = { ratio ->
                                            val expanded = ratio < 0.5f
                                            if (expanded != lastReportedExpanded) {
                                                lastReportedExpanded = expanded
                                                viewModel.setAppBarExpanded(expanded)
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                        headerContent = {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black),
                                            ) {
                                                if (showFullscreenOverlay) {
                                                    // 播放器已移至全屏覆盖层（含切换动画期间），占位避免高度塌陷
                                                    Box(modifier = Modifier.fillMaxSize())
                                                } else {
                                                    PlayerSlot(
                                                        modifier = Modifier.fillMaxSize(),
                                                        fullscreen = false,
                                                    )
                                                }
                                            }
                                        },
                                        content = {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .verticalScroll(rememberScrollState()),
                                            ) {
                                                if (relatedItems.isNotEmpty()) {
                                                    RelatedVideosSection(
                                                        videos = relatedItems,
                                                        onOpenVideo = { item ->
                                                            activity.navigateToVideoDetail(item.videoCode)
                                                        },
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .width(sideWidth)
                                    .fillMaxHeight(),
                            ) {
                                RelatedCollapseIndicator(
                                    collapsed = isSidePaneCollapsed,
                                    onClick = { isSidePaneCollapsed = !isSidePaneCollapsed },
                                    modifier = Modifier
                                        .width(indicatorWidth)
                                        .fillMaxHeight(),
                                )
                                if (!isSidePaneCollapsed) {
                                    VideoTabsHost(
                                        activity = activity,
                                        videoCode = route.videoCode,
                                        localUri = route.localUri,
                                        videoState = viewModel.hanimeVideoStateFlow.collectAsStateWithLifecycle().value,
                                        viewModel = viewModel,
                                        commentViewModel = commentViewModel,
                                        commentId = route.commentId,
                                        replyId = route.replyId,
                                        fromDownload = fromDownload,
                                        pendingDownloadPrompt = pendingDownloadPrompt,
                                        actions = actions,
                                        stringLongPressShare = stringLongPressShare,
                                        pageHost = pageHost,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                        onCheckedQualityChange = { checkedQuality = it },
                                        onPendingDownloadPromptChange = {
                                            pendingDownloadPrompt = it
                                        },
                                        onDownloadPermissionDialogRequest = {
                                            dialog = HostDialog.DownloadPermission
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 全屏覆盖层（后声明，天然覆盖其它内容）。
            // 过渡：从小窗矩形扩展到全屏（退出反向收缩），进度仅在 draw 阶段读取；
            // 若记录的小窗外框不在当前屏内
            // （如全屏同时发生了旋转）则退化为纯淡入淡出。
            if (showFullscreenOverlay) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = fullscreenAnim.value
                            val b = playerWindowBounds
                            val rectValid = b.width > 0 && b.height > 0 &&
                                    b.right <= size.width && b.bottom <= size.height
                            val sx0 = if (rectValid) b.width / size.width else 1f
                            val sy0 = if (rectValid) b.height / size.height else 1f
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = lerp(sx0, 1f, p)
                            scaleY = lerp(sy0, 1f, p)
                            translationX = if (rectValid) lerp(b.left, 0f, p) else 0f
                            translationY = if (rectValid) lerp(b.top, 0f, p) else 0f
                            // 快速淡入（前 1/4 达到不透明），退出时接近收完才淡出，
                            // 与黑色占位衔接避免闪烁
                            alpha = (p * 4f).coerceIn(0f, 1f)
                        }
                        .background(Color.Black),
                ) {
                    PlayerSlot(modifier = Modifier.fillMaxSize(), fullscreen = true)
                }
            }
        }

        if (detailBlockedMessageRes != null) {
            val blockedReason = if (detailBlockedMessageRes == R.string.keyword_blocked_tag) {
                stringResource(
                    detailBlockedMessageRes,
                    detailBlockedTagMatches.joinToString(
                        separator = stringResource(R.string.keyword_blocked_tag_separator)
                    ),
                )
            } else {
                stringResource(detailBlockedMessageRes)
            }
            BlockedVideoDetailOverlay(
                reason = blockedReason,
                blurred = !contentFilter.hideBlocked,
                onBack = { activity.onBackPressedDispatcher.onBackPressed() },
            )
        }
    }

    // ---------------- 对话框 ----------------

    unsubscribeArtist?.let { artist ->
        ConfirmDialog(
            visible = true,
            title = activity.getString(R.string.unsubscribe_artist),
            message = activity.getString(R.string.sure_to_unsubscribe),
            confirmText = activity.getString(R.string.sure),
            dismissText = activity.getString(R.string.no),
            onConfirm = {
                unsubscribeArtist = null
                actions.confirmUnsubscribe(artist)
            },
            onDismiss = { unsubscribeArtist = null },
        )
    }

    (dialog as? HostDialog.EditKeyframe)?.let { state ->
        val keyframe = state.keyframe
        TextInputDialog(
            visible = true,
            title = activity.getString(R.string.modify_h_keyframe),
            fields = listOf(
                TextInputField(
                    label = activity.getString(R.string.position_ms),
                    initialValue = keyframe.position.toString(),
                    keyboardType = KeyboardType.Number,
                    inputFilter = { it.isDigit() },
                ),
                TextInputField(
                    label = activity.getString(R.string.prompt),
                    initialValue = keyframe.prompt.orEmpty(),
                ),
            ),
            confirmText = activity.getString(R.string.confirm),
            dismissText = activity.getString(R.string.cancel),
            onConfirm = { values ->
                val pos = values.getOrElse(0) { keyframe.position.toString() }
                    .toLongOrNull() ?: keyframe.position
                val prompt = values.getOrElse(1) { keyframe.prompt.orEmpty() }
                viewModel.modifyHKeyframe(
                    route.videoCode,
                    keyframe,
                    HKeyframeEntity.Keyframe(position = pos, prompt = prompt),
                )
                dialog = null
            },
            onDismiss = { dialog = null },
        )
    }

    (dialog as? HostDialog.DeleteKeyframe)?.let { state ->
        ConfirmDialog(
            visible = true,
            title = activity.getString(R.string.sure_to_delete),
            message = PlayerUtils
                .stringForTime(state.keyframe.position),
            confirmText = activity.getString(R.string.confirm),
            dismissText = activity.getString(R.string.cancel),
            onConfirm = {
                viewModel.removeHKeyframe(route.videoCode, state.keyframe)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
    }

    PermissionSettingsDialog(
        visible = dialog == HostDialog.DownloadPermission,
        onDismiss = {
            dialog = null
            activity.navigator.goBack()
        },
        onConfirm = {
            dialog = null
            actions.goToDownloadPermissionSettings()
        },
    )

    (dialog as? HostDialog.AddKeyframe)?.let { (positionMs, title) ->
        ConfirmDialog(
            visible = true,
            title = activity.getString(R.string.add_to_h_keyframe),
            message = buildString {
                appendLine(activity.getString(R.string.sure_to_add_to_h_keyframe))
                append(activity.getString(R.string.current_position_d_ms, positionMs))
            },
            confirmText = activity.getString(R.string.confirm),
            dismissText = activity.getString(R.string.cancel),
            onConfirm = {
                viewModel.appendHKeyframe(
                    keyframeEntity,
                    route.videoCode,
                    title,
                    HKeyframeEntity.Keyframe(position = positionMs, prompt = null),
                )
                Firebase.analytics.logEvent(FirebaseAnalytics.Event.SELECT_CONTENT) {
                    param(FirebaseAnalytics.Param.ITEM_ID, FirebaseConstants.H_KEYFRAMES)
                    param(FirebaseAnalytics.Param.CONTENT_TYPE, FirebaseConstants.H_KEYFRAMES)
                }
                dialog = null
            },
            onDismiss = { dialog = null },
        )
    }
}

/** 单栏竖屏视频随内容滚动，播放时保留 16:9 小窗，暂停后可继续收起。 */
@Composable
private fun WindowedVideoHeader(
    videoRatio: Float,
    playbackLocksHeader: Boolean,
    initialCollapsed: Boolean,
    onCollapseRatioChange: (Float) -> Unit,
    headerContent: @Composable (IntSize) -> Unit,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val density = LocalDensity.current
        val windowSize = LocalWindowInfo.current.containerSize
        val compactHeight = maxWidth * (9f / 16f)
        val expandedHeight = minOf(
            if (videoRatio > 0f) maxWidth / videoRatio else maxOf(250.dp, compactHeight),
            maxHeight * 0.6f,
        )
        val orientation = LocalConfiguration.current.orientation
        val pinPortraitVideo = orientation == Configuration.ORIENTATION_PORTRAIT &&
                videoRatio > 0f && videoRatio < 1f
        val collapsedHeight = if (pinPortraitVideo) minOf(compactHeight, expandedHeight) else 0.dp

        // 首次读到视频比例时平滑调整上下限；窗口改变时直接使用新尺寸，拖动仍由头部逐帧测量。
        val [expandedPx, collapsedPx] = key(constraints, density.density, orientation) {
            val spec = tween<Dp>(durationMillis = 180)
            val expanded by animateDpAsState(expandedHeight, spec, label = "expandedPlayerHeight")
            val collapsed by animateDpAsState(
                collapsedHeight,
                spec,
                label = "collapsedPlayerHeight"
            )
            with(density) { expanded.roundToPx() to collapsed.roundToPx() }
        }
        VideoCollapsingHeader(
            headerHeightPx = expandedPx,
            collapsedHeightPx = collapsedPx,
            allowHideCompactHeader = pinPortraitVideo && !playbackLocksHeader,
            scrollEnabled = pinPortraitVideo || !playbackLocksHeader,
            initialCollapsed = initialCollapsed,
            onCollapseRatioChange = onCollapseRatioChange,
            headerContent = {
                // 系统栏切换只影响可见区域，暂停首帧仍使用同一块原生画布。
                headerContent(IntSize(windowSize.width, (windowSize.height * 0.6f).roundToInt()))
            },
            content = content,
        )
    }
}

/**
 * tabs 内容宿主：封装 [VideoRouteContent] 在分栏与折叠布局间的公共调用。
 */
@Composable
private fun VideoTabsHost(
    activity: MainActivity,
    videoCode: String,
    localUri: String?,
    videoState: PageState<*>,
    viewModel: VideoViewModel,
    commentViewModel: CommentViewModel,
    commentId: String?,
    replyId: String?,
    fromDownload: Boolean,
    pendingDownloadPrompt: DownloadPromptState?,
    actions: VideoRouteActions,
    stringLongPressShare: String,
    pageHost: VideoPageHost,
    modifier: Modifier = Modifier,
    onCheckedQualityChange: (String?) -> Unit,
    onPendingDownloadPromptChange: (DownloadPromptState?) -> Unit,
    onDownloadPermissionDialogRequest: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    Box(modifier = modifier) {
        VideoRouteContent(
            videoCode = videoCode,
            videoState = videoState,
            videoViewModel = viewModel,
            commentViewModel = commentViewModel,
            commentId = commentId,
            replyId = replyId,
            fromDownload = fromDownload,
            pendingDownloadPrompt = pendingDownloadPrompt,
            onPendingDownloadPromptChange = onPendingDownloadPromptChange,
            onRetry = { viewModel.getHanimeVideo(videoCode, localUri) },
            onOpenVideo = { item -> activity.navigateToVideoDetail(item.videoCode) },
            onOpenArtist = actions::openArtistSearch,
            onNavigateToSearch = actions::openTagSearch,
            onToggleSubscribe = actions::toggleArtistSubscription,
            onToggleFavorite = actions::toggleFavorite,
            onRateVideo = actions::rateVideo,
            onManageMyList = actions::updateMyListSelection,
            onQuickCheckIn = { record -> viewModel.quickCheckIn(videoCode, record) },
            onPrepareDownload = { quality, video ->
                onCheckedQualityChange(quality)
                video?.let(actions::startDownloadFlow)
            },
            onConfirmDownloadPrompt = { video, autoGroupName ->
                video?.let {
                    actions.confirmPendingDownload(it, pendingDownloadPrompt, autoGroupName)
                }
            },
            onRequestOpenOfficialDownloadPage = actions::openOfficialDownloadPage,
            onRequestOpenDownloadPermissionSettings = onDownloadPermissionDialogRequest,
            onOpenWebPage = actions::openVideoWebPage,
            onOpenExternalPlayer = actions::openVideoInExternalPlayer,
            onOpenOriginalComic = actions::openOriginalComic,
            onOpenShare = { content, title ->
                ShareCompat.IntentBuilder(activity)
                    .setType("text/plain")
                    .setText(content)
                    .setChooserTitle(title)
                    .startChooser()
            },
            onCopyText = {
                it.copyToClipboard()
                GlobalToasts.show(
                    activity.getString(R.string.copy_to_clipboard),
                    level = GlobalToasts.ToastLevel.INFO,
                )
            },
            onIntroductionLinkClick = actions::openIntroductionLink,
            stringLongPressShare = stringLongPressShare,
            pageHost = pageHost,
        )
    }
}

/**
 * 分栏右栏折叠指示条。
 */
@Composable
private fun RelatedCollapseIndicator(
    collapsed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clickable(onClick = onClick)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (collapsed) {
                Icons.AutoMirrored.Filled.KeyboardArrowLeft
            } else {
                Icons.AutoMirrored.Filled.KeyboardArrowRight
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)),
        )
    }
}
