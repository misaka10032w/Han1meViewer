package com.yenaly.han1meviewer.ui.player.kernel

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import androidx.core.net.toUri
import com.yenaly.han1meviewer.BuildConfig
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.constant.USER_AGENT
import com.yenaly.han1meviewer.logic.network.HProxySelector
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.player.PlayerErrorReason
import com.yenaly.han1meviewer.util.ui.AnimeShaders
import com.yenaly.han1meviewer.util.ui.AnimeShaders.getCert
import `is`.xyz.mpv.MPVLib
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * 基于 libmpv 的播放内核。
 *
 * 自旧版 `MpvMediaKernel`（JZVD `JZMediaInterface` 实现）迁移而来，保留其全部能力：
 * - 完整的 mpv 选项配置（渲染器、硬解、插帧、缓存、丢帧、deband、TLS、代理等）；
 * - 用户自定义 mpv 参数（`;` 分隔、`#` 注释）；
 * - Anime4K 超分 shader 动态加载；
 * - 本地文件经 `fd://` 播放（content/file URI → ParcelFileDescriptor detach）；
 * - surface 尺寸同步（`android-surface-size`）。
 *
 * ### 线程模型
 * 所有方法在主线程调用；MPV 事件从 mpv 内部线程回调，经 [mainHandler] 切回主线程。
 */
class MpvKernel(
    private val context: Context,
) : PlayerKernel {

    companion object {
        private const val TAG = "MpvKernel"

        /** END_FILE 位置启发式的容差（秒）：距结尾不足该值视为自然播完。 */
        private const val END_OF_FILE_TOLERANCE_SEC = 2.0

        /**
         * 进程级 [MPVLib] 的当前持有代次：MPVLib 是静态单例，多页内核共存时
         * 只有最新持有者的 [release] 才允许执行全局破坏命令（`vo=null` 等），
         * 否则会毒化正在使用的页面（画面死掉、只剩声音）。
         */
        private val mpvGeneration = AtomicLong(0)

        /** 尚未 release 的内核实例；新内核 claim 时通知旧内核"退位"。 */
        private val liveKernels = Collections.synchronizedList(arrayListOf<MpvKernel>())

        /** mpv 控制线程：同步属性写在核心繁忙时会阻塞（足以 ANR），统一串行移出主线程。 */
        private val mpvControlThread = Executors.newSingleThreadExecutor { r ->
            Thread(r, "mpv-control").apply { priority = Thread.NORM_PRIORITY + 1 }
        }
    }

    init {
        liveKernels.add(this)
    }

    /** 本内核持有全局 mpv 的代次；0 表示从未使用过（release 跳过全局命令）。 */
    private var myGeneration = 0L

    /** 本内核是否已真正下发过 loadfile（占用全局播放器）。 */
    private var hasIssuedLoad = false

    /** 是否已被更新代次的内核取代（取代后不再接收全局事件）。 */
    private var superseded = false

    /** 声明本内核接管全局 mpv（prepare 时调用；仅挂 surface 不算占用）。 */
    private fun claimMpvOwnership() {
        myGeneration = mpvGeneration.incrementAndGet()
        // 退位通知：更早的内核摘掉 observer，避免把新内核的事件误当自己的
        synchronized(liveKernels) {
            for (k in liveKernels) {
                if (k !== this && k.myGeneration < myGeneration) k.onSuperseded()
            }
        }
    }

    /** 被更新内核取代：停止接收全局事件（幂等）。 */
    private fun onSuperseded() {
        if (superseded) return
        superseded = true
        MPVLib.removeObserver(mpvEventObserver)
    }

    /** 释放时是否该执行全局破坏命令：最新持有者且确实下发过 loadfile。 */
    private val shouldTearDownGlobalMpv: Boolean
        get() = hasIssuedLoad && myGeneration > 0 && myGeneration == mpvGeneration.get()

    override val type = KernelType.MpvPlayer

    override var listener: KernelListener? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    /** 非持有者仅缓存本页的 surface，prepare 接管后再挂到全局 mpv。 */
    private var currentSurface: Surface? = null

    @Volatile
    private var requestedSurfaceSize: String? = null

    /** surface 未就绪时延迟加载的文件路径与请求。 */
    private var pendingPath: String? = null
    private var pendingRequest: MediaRequest? = null

    /** 当前请求是否指向本地文件：失败时用于区分网络错误与文件损坏。 */
    @Volatile
    private var sourceIsLocal = false

    /** 打开媒体地址失败时的原因（[prepareUri] 写入，[prepare] 上报）。 */
    private var prepareFailureReason: PlayerErrorReason? = null

    private val certFile = getCert(context)

    /** mpv 事件观察者回调里持续刷新的缓存值（mpv 事件线程写，主线程读）。 */
    @Volatile
    private var mpvTimePos = 0.0

    @Volatile
    private var mpvCacheDuration = 0.0

    @Volatile
    private var mpvDuration = 0.0

    /**
     * 内核 pause 属性最新值（事件线程写，主线程读）。语义是「核心处于暂停」
     * （用户暂停、预加载暂停加载都算）。事件分类用它而非同步 getProperty——
     * 同步读在 vo 重配风暴时会阻塞主线程到 ANR。
     */
    @Volatile
    private var corePaused = false

    // ---------------- 卡顿看门狗 ----------------
    //
    // mpv 配置了 cache-pause=no（不因缓存耗尽暂停），缓存耗尽/断网时
    // paused-for-cache 不会置位、time-pos 停走但没有任何事件可映射——
    // UI 会停留在「播放中」。看门狗在文件加载完成后周期检查：
    // 非用户暂停但 time-pos 连续 [STALL_THRESHOLD_MS] 未前进 → onBuffering，
    // 恢复前进 → onPlaying。

    /** time-pos 距上次前进的毫秒数超过该值视为卡顿。 */
    private val STALL_THRESHOLD_MS = 3000L

    /** 解码器缓存低于该秒数才与「位置不前进」共同判定为网络类卡顿。 */
    private val STALL_CACHE_EMPTY_SEC = 1.0

    @Volatile
    private var lastTimePosAtMs = 0L

    /**
     * 连续停滞判死窗口：窗口内播放位置净前进不足 [STALL_TO_ERROR_MIN_ADVANCE_SEC]
     * 且非用户暂停 → 判定播放已死。mpv 断网后无限重连（自定义 reconnect 参数等）
     * 不出 END_FILE 时，重连期间的 time-pos 微动会不断骗过「最近有前进」检测，
     * 这里用窗口净前进量兜底，保证 UI 不会无限停留在播放中/缓冲中。
     */
    private val STALL_TO_ERROR_WINDOW_MS = 20_000L
    private val STALL_TO_ERROR_MIN_ADVANCE_SEC = 0.5

    private var stallCheckpointAtMs = 0L

    @Volatile
    private var stallCheckpointPos = 0.0

    private var stallReported = false

    private val stallWatchdog = object : Runnable {
        override fun run() {
            if (!fileActive) return
            val now = android.os.SystemClock.elapsedRealtime()
            when {
                corePaused -> {
                    // 暂停下 time-pos 本就不动，不视为卡顿
                    stallReported = false
                    stallCheckpointAtMs = now
                    stallCheckpointPos = mpvTimePos
                }

                now - lastTimePosAtMs > STALL_THRESHOLD_MS && mpvCacheDuration < STALL_CACHE_EMPTY_SEC -> {
                    // 双条件：位置不前进 + 解码器缓存近空。time-pos 属性事件有
                    // 节流（慢解码时可能数秒不发），仅凭「无事件」会误报卡顿；
                    // 缓存近空才说明是网络/读取类停顿。
                    if (!stallReported) {
                        stallReported = true
                        Log.w(TAG, "playback stalled (no advance, cache empty), report BUFFERING")
                        listener?.onBuffering()
                    }
                    // 卡顿贯穿整个窗口且播放位置没有净前进 → 判死
                    if (now - stallCheckpointAtMs >= STALL_TO_ERROR_WINDOW_MS) {
                        val advanced = mpvTimePos - stallCheckpointPos
                        if (advanced < STALL_TO_ERROR_MIN_ADVANCE_SEC) {
                            fileActive = false
                            Log.e(
                                TAG,
                                "playback dead: only ${advanced}s advanced in " +
                                        "${STALL_TO_ERROR_WINDOW_MS / 1000}s, report ERROR",
                            )
                            stopStallWatchdog()
                            listener?.onError(
                                IllegalStateException("playback stalled"),
                                if (sourceIsLocal) PlayerErrorReason.FILE_CORRUPTED
                                else PlayerErrorReason.NETWORK,
                            )
                            return
                        }
                        stallCheckpointAtMs = now
                        stallCheckpointPos = mpvTimePos
                    }
                }

                stallReported -> {
                    stallReported = false
                    stallCheckpointAtMs = now
                    stallCheckpointPos = mpvTimePos
                    Log.i(TAG, "playback resumed after stall")
                    listener?.onPlaying()
                }
            }
            mainHandler.postDelayed(this, 1000)
        }
    }

    private fun startStallWatchdog() {
        mainHandler.removeCallbacks(stallWatchdog)
        stallReported = false
        val now = android.os.SystemClock.elapsedRealtime()
        lastTimePosAtMs = now
        stallCheckpointAtMs = now
        stallCheckpointPos = mpvTimePos
        mainHandler.postDelayed(stallWatchdog, 1000)
    }

    private fun stopStallWatchdog() {
        mainHandler.removeCallbacks(stallWatchdog)
    }

    // ---------------- 准备超时 ----------------
    //
    // mpv 对打不开的流可能无限重连（用户自定义 reconnect 参数、较长
    // network-timeout 等），FILE_LOADED 永远不来，UI 停留在 PREPARING 转圈。
    // network-timeout + 15s 仍未加载完成即报错。

    private val prepareTimeout = Runnable {
        if (pendingLoad) {
            pendingLoad = false
            Log.e(TAG, "prepare timeout, report ERROR")
            listener?.onError(
                IllegalStateException("prepare timeout"),
                PlayerErrorReason.TIMEOUT,
            )
        }
    }

    private fun schedulePrepareTimeout() {
        cancelPrepareTimeout()
        val timeoutMs = Preferences.mpvNetworkTimeout.coerceAtLeast(10) * 1000L + 15_000L
        mainHandler.postDelayed(prepareTimeout, timeoutMs)
    }

    private fun cancelPrepareTimeout() {
        mainHandler.removeCallbacks(prepareTimeout)
    }

    /** 本地文件播放用的 PFD（fd://）。 */
    private var currentPfd: ParcelFileDescriptor? = null
    private var detachFd: Int? = null
    private var pfdFilePath = false

    /** 上报过尺寸的缓存（video-params 观察回调用）。 */
    private var reportedVideoWidth = 0
    private var reportedVideoHeight = 0
    private var lastReportedSizeW = 0
    private var lastReportedSizeH = 0

    /**
     * END_FILE 归类用的加载状态（mpv 事件线程写，主线程读）：
     * - [pendingLoad]：START_FILE 后、FILE_LOADED 前——期间 END_FILE = 本次加载失败；
     * - [fileActive]：FILE_LOADED 后——END_FILE = 正常播完；
     * - 两者皆否：[release] 里 `loadfile ""` 产生的伪 END_FILE，忽略——
     *   mpv 事件异步，它可能在下一个内核 addObserver 之后才送达。
     */
    @Volatile
    private var pendingLoad = false

    @Volatile
    private var fileActive = false

    override val videoWidth: Int
        get() = MPVLib.getPropertyInt("video-params/w") ?: 0

    override val videoHeight: Int
        get() = MPVLib.getPropertyInt("video-params/h") ?: 0

    /** mpv 选项，随用户设置（[Preferences]）构建。 */
    private val mpvOptions: Map<String, String>
        get() = buildMap {
            // 视频输出驱动：GPU 渲染（支持 GLSL 滤镜/Anime4K/插帧）
            if (Preferences.enableGPUNextRenderer) {
                put("vo", "gpu-next")
            } else {
                put("vo", "gpu")
            }

            // 预设模式：fast（性能优先，画质略低；可改为 gpu-hq 追求高画质）
            put("profile", when (Preferences.mpvProfile) {
                "gpu-hq" -> "gpu-hq"
                "fast" -> "fast"
                else -> "default"
            })

            // 解码方式：选择合适的解码器（mediacodec/mediacodec-copy）
            put("hwdec", when (Preferences.mpvHwdec) {
                "Auto" -> "auto"
                "HW" -> "mediacodec-copy"
                "HW+" -> "mediacodec"
                "SW" -> "no"
                // FFmpeg 以 --disable-vulkan 编译，历史保存的 Vulkan/Vulkan+ 值回落到自动选择。
                else -> "auto"
            })

            // 日志等级：fatal → error → warn → info → status → verbose → debug → trace
            put("msg-level", "all=" + if (BuildConfig.DEBUG) "debug" else "warn")

            // 插帧设置：关闭时也要写回默认值，否则全局 mpv 实例会保留上一次的选项。
            val interpolation = Preferences.mpvInterpolation
            put("interpolation", if (interpolation) "yes" else "no")
            if (interpolation) {
                put("tscale", "oversample")       // 时间插值算法
                put("video-sync", "display-resample") // 同步刷新率
            } else {
                put("video-sync", "audio")
            }

            // 缓存与性能
            put("cache", "yes")                   // 启用解复用缓存
            put("cache-secs", Preferences.mpvCacheSecs.toString()) // 预缓存秒数
            put("vd-lavc-threads", Runtime.getRuntime().availableProcessors().toString())
            if (Preferences.mpvFramedrop) {
                put("framedrop", "vo")            // GPU 繁忙时允许丢帧（保持音画同步，避免卡顿）
            } else {
                put("framedrop", "no")
            }

            put("deband", if (Preferences.mpvDeband) "yes" else "no") // 去色带
            put("cache-pause", "no")              // 缓存时是否暂停播放
            put("network-timeout", Preferences.mpvNetworkTimeout.toString()) // 请求超时

            put("tls-ca-file", certFile)          // 为播放器指定根证书文件，解决 tls-verify 播放失败问题
            put("tls-verify", if (Preferences.mpvTlsVerify) "no" else "yes")

            // 单独为 MPV 播放器配置代理，因为它不走 ProxySelector，也不支持 socks 代理。
            // http-proxy 必须每次都写：切换到直连/系统代理/SOCKS 时显式写空串清除旧值。
            val proxyIp = Preferences.proxyIp
            val proxyPort = Preferences.proxyPort
            val useHttpProxy = Preferences.proxyType == HProxySelector.TYPE_HTTP &&
                    proxyIp.isNotBlank() && proxyPort != -1
            put(
                "http-proxy",
                if (useHttpProxy) "http://$proxyIp:$proxyPort" else "",
            )
            put("user-agent", USER_AGENT)
        }

    /** mpv 需要持续观察的属性。 */
    private val observedProperties = listOf(
        "time-pos" to MPVLib.mpvFormat.MPV_FORMAT_DOUBLE,        // 当前播放时间（秒，带小数）
        "duration" to MPVLib.mpvFormat.MPV_FORMAT_DOUBLE,        // 视频总时长（秒）
        "pause" to MPVLib.mpvFormat.MPV_FORMAT_FLAG,             // 是否暂停
        "playback-active" to MPVLib.mpvFormat.MPV_FORMAT_FLAG,   // 播放是否处于活动状态
        "video-params/w" to MPVLib.mpvFormat.MPV_FORMAT_INT64,   // 视频宽度（像素）
        "video-params/h" to MPVLib.mpvFormat.MPV_FORMAT_INT64,   // 视频高度（像素）
        "demuxer-cache-duration" to MPVLib.mpvFormat.MPV_FORMAT_DOUBLE,
        "paused-for-cache" to MPVLib.mpvFormat.MPV_FORMAT_FLAG,  // 缓存耗尽暂停（→ BUFFERING）
    )

    /** 解析用户自定义 mpv 参数（`;` 分隔、`#` 注释、`key,value` 形式）。 */
    private fun parseCustomMpvParams(): LinkedHashMap<String, String> {
        val map = linkedMapOf<String, String>()
        Preferences.customMpvParams.split(";").forEach { entry ->
            val trimmedEntry = entry.trim()
            if (trimmedEntry.isEmpty() || trimmedEntry.startsWith("#")) return@forEach
            val parts = trimmedEntry.split(",", limit = 2)
            if (parts.size == 2) {
                val key = parts[0].trim()
                val value = parts[1].trim()
                // ytdl hook 在 Android 上会 fork 子进程并可能触发 fdsan；不允许自定义参数重新启用。
                if (key.equals("ytdl", ignoreCase = true)) return@forEach
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    map[key] = value
                }
            }
        }
        return map
    }

    private fun init() {
        mpvOptions.forEach { (key, value) ->
            Log.i("MPV_config", "$key,$value")
            MPVLib.setOptionString(key, value)
        }
        try {
            parseCustomMpvParams().forEach { (key, value) ->
                Log.i("MPV_config", "custom: $key,$value")
                MPVLib.setOptionString(key, value)
            }
        } catch (e: Exception) {
            GlobalToasts.show(e.message.orEmpty(), level = GlobalToasts.ToastLevel.ERROR)
        }
        observedProperties.forEach { [name, type] ->
            MPVLib.observeProperty(name, type)
        }
        MPVLib.addObserver(mpvEventObserver)
    }

    /** 网络地址直接播放；本地 file/content URI 转 `fd://`。 */
    private fun prepareUri(uri: Uri): String? {
        prepareFailureReason = null
        return when (uri.scheme) {
            "http", "https" -> uri.toString()

            "file", "content" -> {
                try {
                    currentPfd = context.contentResolver.openFileDescriptor(uri, "r")
                    detachFd = currentPfd?.detachFd()
                    Log.d(TAG, "Detached FD = $detachFd")
                    pfdFilePath = true
                    if (detachFd != null) "fd://$detachFd" else null
                } catch (e: SecurityException) {
                    Log.e(TAG, "No permission to open local file: $uri", e)
                    prepareFailureReason = PlayerErrorReason.PERMISSION_DENIED
                    null
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to open local file: $uri", e)
                    prepareFailureReason = PlayerErrorReason.FILE_NOT_FOUND
                    null
                }
            }

            else -> {
                Log.e(TAG, "Unsupported URI scheme: ${uri.scheme}")
                prepareFailureReason = PlayerErrorReason.SOURCE_UNAVAILABLE
                null
            }
        }
    }

    /** 释放本地文件播放占用的 PFD。 */
    private fun releaseCurrentPfd(from: String? = null) {
        if (!pfdFilePath) return
        try {
            currentPfd?.let {
                Log.i(TAG, "Closing currentPfd: $it")
                it.close()
            }
            detachFd?.let { fd ->
                Log.i(TAG, "Closing detachFd: $fd")
                try {
                    ParcelFileDescriptor.adoptFd(fd).close()
                } catch (e: Exception) {
                    Log.w(TAG, "detachFd $fd already closed or invalid", e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing PFD", e)
        } finally {
            currentPfd = null
            detachFd = null
            mainHandler.postDelayed({
                Log.i(TAG, "${from ?: "releaseCurrentPfd"} completed. PFD cleared.")
            }, 200)
        }
    }

    override fun prepare(request: MediaRequest) {
        claimMpvOwnership()
        currentSurface?.let { MPVLib.attachSurface(it) }
        init()
        if (request.url.isEmpty()) {
            Log.e(TAG, "视频链接为空")
            listener?.onError(null, PlayerErrorReason.SOURCE_UNAVAILABLE)
            return
        }
        Log.i(TAG, "URL Link = ${request.url}")
        MPVLib.setOptionString("force-window", "yes")

        val uri = request.url.toUri()
        val scheme = uri.scheme?.lowercase()
        sourceIsLocal = scheme == "file" || scheme == "content"
        val path = prepareUri(uri)
        if (path == null) {
            val reason = prepareFailureReason ?: PlayerErrorReason.SOURCE_UNAVAILABLE
            Log.e(TAG, "Cannot prepare media source: ${request.url} ($reason)")
            listener?.onError(null, reason)
            return
        }
        applyHttpHeaders(request.headers)
        if (currentSurface != null) {
            loadFile(path, request)
        } else {
            // surface 未就绪：延迟到 setSurface 后再 loadfile，
            // 否则 vo 初始化会因 WinID 无效直接原生崩溃（原版 JZVD 靠
            // 「surface available 后才 prepare」的时序保证这一点）。
            pendingPath = path
            pendingRequest = request
        }
        listener?.onPreparing()
    }

    /**
     * 把 [MediaRequest.headers] 映射为 mpv 的 `http-header-fields`（`Field: value`，逗号分隔）。
     *
     * 镜像站影片 CDN 校验 Referer 防盗链，缺失时返回占位影片的 HLS 清单而非真正的 MP4；
     * 与 ExoPlayer 内核共用同一份 headers，两个内核行为一致。
     * `User-Agent` 已由专用的 `user-agent` 选项设置，这里跳过以免重复。
     */
    private fun applyHttpHeaders(headers: Map<String, String>) {
        val fields = headers.entries
            .filterNot { it.key.equals("User-Agent", ignoreCase = true) }
            .joinToString(",") { "${it.key}: ${it.value}" }
        // 空值也必须写入：mpv 是进程级单例，否则上一次请求的 Referer 等头会残留。
        MPVLib.setOptionString("http-header-fields", fields)
    }

    private fun loadFile(path: String, request: MediaRequest) {
        hasIssuedLoad = true
        // pause 属性跨 loadfile 保留：正常起播须显式恢复，预加载（startPaused）保持暂停
        MPVLib.setPropertyBoolean("pause", request.startPaused)
        // --start 每次加载都生效、跨 loadfile 残留：无起播位置必须显式清除，
        // 否则新视频会被 seek 到上一个视频的位置（超时长则无法播放）
        if (request.startPositionMs > 0) {
            MPVLib.setOptionString("start", (request.startPositionMs / 1000.0).toString())
        } else {
            MPVLib.setOptionString("start", "none")
        }
        MPVLib.setPropertyDouble("speed", request.speed.toDouble())
        schedulePrepareTimeout()
        MPVLib.command(arrayOf("loadfile", path))
        // loop-file 同样跨 loadfile 残留，随每次加载重置
        setLooping(request.looping)
    }

    override fun start() {
        MPVLib.setPropertyBoolean("pause", false)
        // 已加载文件解除暂停不发 PLAYBACK_RESTART，须主动上报 onPlaying，
        // 否则 UI 停在 BUFFERING 转圈（控制器侧幂等）
        if (fileActive) listener?.onPlaying()
    }

    override fun pause() {
        MPVLib.setPropertyBoolean("pause", true)
    }

    override fun seekTo(positionMs: Long) {
        Log.i(TAG, "seekTo: ${positionMs / 1000.0}")
        MPVLib.command(arrayOf("seek", (positionMs / 1000.0).toString(), "absolute", "exact"))
    }

    override fun setSpeed(speed: Float) {
        MPVLib.setPropertyDouble("speed", speed.toDouble())
    }

    override fun setLooping(looping: Boolean) {
        MPVLib.setPropertyString("loop-file", if (looping) "inf" else "no")
    }

    override fun setSurface(surface: Surface?) {
        currentSurface = surface
        if (myGeneration == 0L || myGeneration != mpvGeneration.get()) return
        if (surface != null) {
            MPVLib.attachSurface(surface)
            // surface 迟到：补上被延迟的 loadfile
            val path = pendingPath
            val request = pendingRequest
            if (path != null && request != null) {
                pendingPath = null
                pendingRequest = null
                loadFile(path, request)
            }
        } else {
            MPVLib.detachSurface()
        }
    }

    override fun onSurfaceSizeChanged(width: Int, height: Int) {
        val generation = myGeneration
        if (generation == 0L || generation != mpvGeneration.get() || width <= 0 || height <= 0) return
        val size = "${width}x$height"
        if (requestedSurfaceSize == size) return
        requestedSurfaceSize = size
        // 只应用当前内核最近请求的尺寸，丢弃切页、重试前排队的旧请求。
        mpvControlThread.execute {
            if (generation == mpvGeneration.get() && requestedSurfaceSize == size) {
                MPVLib.setPropertyString("android-surface-size", size)
            }
        }
    }

    override val isPlaying: Boolean
        // 属性读取失败(null)时保守判定为「未播放」：
        // setSpeedIndex 等调用方依赖 !isPlaying 补暂停，误报 true 会导致
        // 暂停中的视频切倍速后意外开播；误报 false 仅多一次无害的 pause()。
        get() = MPVLib.getPropertyBoolean("pause") == false

    // 位置与时长走观察者缓存（事件线程直写）：进度 ticker 每 100ms 在主线程读，
    // 同步 JNI 属性读取在 vo 重配风暴时会阻塞核心导致 ANR
    override val currentPositionMs: Long
        get() = (mpvTimePos * 1000).toLong()

    override val durationMs: Long
        get() = (mpvDuration * 1000).toLong()

    private fun clearSuperResolution() {
        MPVLib.command(arrayOf("change-list", "glsl-shaders", "clr", ""))
    }

    override fun setSuperResolution(index: Int) {
        if (index != 0) {
            val cmd = arrayOf(
                "change-list", "glsl-shaders", "set",
                AnimeShaders.getShader(context, index),
            )
            MPVLib.command(cmd)
        } else {
            clearSuperResolution()
        }
    }

    override fun release() {
        requestedSurfaceSize = null
        stopStallWatchdog()
        cancelPrepareTimeout()
        fileActive = false
        pendingLoad = false
        // 仅最新持有者且下发过 loadfile 才执行全局破坏命令，避免毒化
        // 其他页面的播放（vo=null 纯音频等）；自身资源始终清理
        if (shouldTearDownGlobalMpv) {
            clearSuperResolution()
            MPVLib.setPropertyBoolean("pause", true)
            MPVLib.command(arrayOf("loadfile", "", "replace"))
            MPVLib.setPropertyString("vo", "null")
            MPVLib.setOptionString("force-window", "no")
            MPVLib.detachSurface()
        } else {
            Log.i(TAG, "release: skip global teardown (gen=$myGeneration, loaded=$hasIssuedLoad)")
        }
        synchronized(liveKernels) { liveKernels.remove(this) }
        if (!superseded) {
            MPVLib.removeObserver(mpvEventObserver)
        }
        mainHandler.postDelayed({ releaseCurrentPfd("mpv-release") }, 200)
        currentSurface = null
        myGeneration = 0L
        pendingPath = null
        pendingRequest = null
        listener = null
    }

    private val mpvEventObserver = object : MPVLib.EventObserver {

        override fun eventProperty(property: String) = Unit

        override fun eventProperty(property: String, value: Long) {
            // video-params/w|h（INT64）：两值都就绪且变化时上报尺寸，
            // 供播放器高度自适应与 isPortraitVideo（全屏方向锁定）使用
            when (property) {
                "video-params/w" -> reportedVideoWidth = value.toInt()
                "video-params/h" -> reportedVideoHeight = value.toInt()
            }
            val w = reportedVideoWidth
            val h = reportedVideoHeight
            if (w > 0 && h > 0 && (w != lastReportedSizeW || h != lastReportedSizeH)) {
                lastReportedSizeW = w
                lastReportedSizeH = h
                mainHandler.post { listener?.onVideoSizeChanged(w, h) }
            }
        }

        override fun eventProperty(property: String, value: Boolean) {
            when (property) {
                // 事件线程直写缓存（禁止主线程同步读属性，见 corePaused 注释）
                "pause" -> corePaused = value

                // 缓存恢复需核对未暂停：预加载暂停加载时缓存就绪也会置 false，
                // 不能据此上报 onPlaying（cache-pause=no 时不触发）
                "paused-for-cache" -> mainHandler.post {
                    if (value) {
                        listener?.onBuffering()
                    } else if (!corePaused) {
                        listener?.onPlaying()
                    }
                }
            }
        }

        override fun eventProperty(property: String, value: String) = Unit

        // tag 版 MPVLib 接口新增的重载（本应用不观察 MPVNode 属性）
        override fun eventProperty(property: String, value: `is`.xyz.mpv.MPVNode) = Unit

        override fun eventProperty(property: String, value: Double) {
            when (property) {
                "time-pos" -> {
                    mpvTimePos = value
                    // 看门狗心跳：播放位置仍在前进
                    lastTimePosAtMs = android.os.SystemClock.elapsedRealtime()
                }
                "demuxer-cache-duration" -> mpvCacheDuration = value
                "duration" -> mpvDuration = value
            }
            if (mpvDuration > 0) {
                val bufferedTime = (mpvTimePos + mpvCacheDuration).coerceAtMost(mpvDuration)
                val bufferPercent = ((bufferedTime / mpvDuration) * 100).toInt()
                mainHandler.post { listener?.onBufferedUpdate(bufferPercent) }
            }
        }

        override fun event(eventId: Int) {
            mainHandler.post {
                when (eventId) {
                    MPVLib.mpvEventId.MPV_EVENT_START_FILE -> {
                        // 文件开始加载
                        mpvTimePos = 0.0
                        mpvCacheDuration = 0.0
                        mpvDuration = 0.0
                        pendingLoad = true
                        fileActive = false
                        stopStallWatchdog()
                        listener?.onPreparing()
                    }

                    MPVLib.mpvEventId.MPV_EVENT_FILE_LOADED -> {
                        // 文件加载成功（起播位置与倍速已在 loadFile 应用）
                        pendingLoad = false
                        fileActive = true
                        cancelPrepareTimeout()
                        startStallWatchdog()
                        listener?.onPrepared()
                    }

                    MPVLib.mpvEventId.MPV_EVENT_PLAYBACK_RESTART -> {
                        if (fileActive) listener?.onVideoFrameReady()
                        // 暂停态也会发 RESTART（预加载初始化、暂停 seek、vo 重配）：
                        // 暂停中视为就绪，只有真正在播才上报 onPlaying
                        if (corePaused) {
                            listener?.onPrepared()
                        } else {
                            // 播放（重新）开始
                            listener?.onPlaying()
                        }
                    }

                    MPVLib.mpvEventId.MPV_EVENT_END_FILE -> {
                        stopStallWatchdog()
                        cancelPrepareTimeout()
                        when {
                            // 本次加载未走完 FILE_LOADED：加载失败（网络错误等）
                            pendingLoad -> {
                                pendingLoad = false
                                releaseCurrentPfd("MPV_EVENT_END_FILE(error)")
                                listener?.onError(
                                    null,
                                    if (sourceIsLocal) PlayerErrorReason.FILE_CORRUPTED
                                    else PlayerErrorReason.NETWORK,
                                )
                            }

                            fileActive -> {
                                fileActive = false
                                // 位置启发式区分「自然播完」与「中途断流」：
                                // mpv 的 END_FILE 不携带原因（观察者只给事件 ID），
                                // 断网/读流失败也会走这里——距结尾还很远即视为错误。
                                val reachedEnd = mpvDuration <= 0.0 ||
                                        mpvTimePos >= mpvDuration - END_OF_FILE_TOLERANCE_SEC
                                if (reachedEnd) {
                                    releaseCurrentPfd("MPV_EVENT_END_FILE")
                                    listener?.onCompleted()
                                } else {
                                    Log.e(
                                        TAG,
                                        "stream ended at ${mpvTimePos}s / ${mpvDuration}s, treat as error",
                                    )
                                    releaseCurrentPfd("MPV_EVENT_END_FILE(interrupted)")
                                    listener?.onError(
                                        null,
                                        if (sourceIsLocal) PlayerErrorReason.FILE_CORRUPTED
                                        else PlayerErrorReason.NETWORK,
                                    )
                                }
                            }

                            // 两者皆否：release() 里 loadfile "" 的伪事件
                            // （异步送达可能晚于下一个内核的 addObserver），忽略
                            else -> Log.i(TAG, "ignore stale END_FILE (no active load)")
                        }
                    }

                    MPVLib.mpvEventId.MPV_EVENT_SHUTDOWN -> {
                        Log.e(TAG, "event: $eventId")
                    }
                }
            }
        }
    }
}
