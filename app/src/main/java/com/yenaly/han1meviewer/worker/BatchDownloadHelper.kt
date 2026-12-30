package com.yenaly.han1meviewer.worker

import android.content.Context
import android.util.Log
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.cache.HCacheManager
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.logic.state.DownloadState
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.component.dialog.GlobalDialogs
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds

/**
 * 批量将选中的视频解析并加入现有 [HanimeDownloadManager] 下载队列。
 *
 * 使用应用级协程作用域，即使用户退出当前页面也会继续完成入队。
 * 每次仅串行解析一个视频，并附带轻微间隔以降低请求压力；实际下载并发数仍由
 * [HanimeDownloadManager] 的信号量与队列控制。
 *
 * 通知权限应由调用方在进入本函数前于 UI 协程中请求，避免在后台线程持有 Activity Context。
 */
object BatchDownloadHelper {

    private const val TAG = "BatchDownloadHelper"

    /** 自动选择当前视频最高可用清晰度 */
    const val QUALITY_HIGHEST = "auto"

    /** 串行解析每个视频详情页之间的间隔（毫秒） */
    private const val RESOLVE_INTERVAL_MS = 350L

    data class EnqueueProgress(
        val current: Int,
        val total: Int,
        val queued: Int,
        val skipped: Int,
        val failed: Int,
        val isFinished: Boolean = false,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isRunning = AtomicBoolean(false)

    private val _progress = MutableStateFlow<EnqueueProgress?>(null)
    val progress: StateFlow<EnqueueProgress?> = _progress.asStateFlow()

    /**
     * 批量解析并入队。
     *
     * @param context Android Context（会立即取 applicationContext 避免泄漏）
     * @param items 待下载的视频列表
     * @param preferredQuality 目标清晰度（如 `1080P`、`720P`）；传 [QUALITY_HIGHEST] 时取最高可用画质，
     * 固定画质缺失时仅向下回退到不高于目标的最高可用画质，没有合适画质则跳过该视频
     * @param autoGroupName 可选的目标下载分组名（如系列名或播放清单名）；为空白时不分组
     */
    fun enqueueVideos(
        context: Context,
        items: List<HanimeInfo>,
        preferredQuality: String = QUALITY_HIGHEST,
        autoGroupName: String? = null,
    ) {
        val appContext = context.applicationContext
        val uniqueItems = items.distinctBy { it.videoCode }
        if (uniqueItems.isEmpty()) {
            GlobalToasts.show(
                appContext.getString(R.string.batch_download_no_selection),
                level = GlobalToasts.ToastLevel.INFO,
            )
            return
        }
        if (!isRunning.compareAndSet(false, true)) {
            GlobalToasts.show(
                appContext.getString(R.string.batch_download_already_running),
                level = GlobalToasts.ToastLevel.INFO,
            )
            return
        }

        scope.launch {
            var queued = 0
            var skipped = 0
            var failed = 0
            val total = uniqueItems.size
            try {
                _progress.value = EnqueueProgress(
                    current = 0,
                    total = total,
                    queued = 0,
                    skipped = 0,
                    failed = 0,
                )
                withContext(Dispatchers.Main) {
                    GlobalDialogs.show(
                        GlobalDialogs.BatchEnqueueRequest(
                            title = appContext.getString(R.string.batch_download_enqueuing_title),
                        )
                    )
                }

                // 延迟到第一个真正可入队的视频再解析/创建分组，避免全部跳过或失败时留下空分组。
                var groupResolved = false
                var targetGroupId: Int? = null
                uniqueItems.forEachIndexed { index, item ->
                    _progress.value = EnqueueProgress(
                        current = index,
                        total = total,
                        queued = queued,
                        skipped = skipped,
                        failed = failed,
                    )
                    val videoCode = item.videoCode
                    try {
                        // 已存在下载记录（下载中/排队中/已完成/暂停）则跳过，避免重复任务
                        if (DatabaseRepo.HanimeDownload.find(videoCode) != null) {
                            skipped++
                            Log.d(TAG, "跳过已存在下载记录：$videoCode")
                            return@forEachIndexed
                        }

                        val result = NetworkRepo.getHanimeVideo(videoCode)
                            .first { it !is PageState.Loading }

                        val videoData = when (result) {
                            is PageState.Success -> result.info
                            else -> {
                                failed++
                                Log.w(TAG, "获取视频详情失败：$videoCode, state=$result")
                                return@forEachIndexed
                            }
                        }

                        val resolvedQuality = resolveQuality(videoData, preferredQuality)
                        if (resolvedQuality == null) {
                            skipped++
                            Log.w(TAG, "视频无满足画质条件的下载链接：$videoCode (preferred=$preferredQuality)")
                            return@forEachIndexed
                        }
                        val link = videoData.videoUrls[resolvedQuality]
                        if (link == null || link.link.isBlank()) {
                            failed++
                            Log.w(TAG, "视频无可用下载链接：$videoCode")
                            return@forEachIndexed
                        }

                        if (!groupResolved) {
                            targetGroupId = resolveGroupId(autoGroupName)
                            groupResolved = true
                        }

                        HanimeDownloadManager.addTask(
                            HanimeDownloadWorker.Args(
                                quality = resolvedQuality,
                                downloadUrl = link.link,
                                videoType = link.suffix,
                                hanimeName = videoData.title,
                                videoCode = videoCode,
                                coverUrl = videoData.coverUrl,
                                groupId = targetGroupId,
                            ),
                            redownload = false,
                        )

                        // 与单视频下载保持一致：先插入占位记录，让下载管理页立即展示
                        if (DatabaseRepo.HanimeDownload.find(videoCode, resolvedQuality) == null) {
                            DatabaseRepo.HanimeDownload.insert(
                                HanimeDownloadEntity(
                                    groupId = targetGroupId ?: DownloadGroupEntity.DEFAULT_GROUP_ID,
                                    coverUrl = videoData.coverUrl,
                                    coverUri = null,
                                    title = videoData.title,
                                    addDate = System.currentTimeMillis(),
                                    videoCode = videoCode,
                                    videoUri = "",
                                    quality = resolvedQuality,
                                    videoUrl = link.link,
                                    length = 0,
                                    downloadedLength = 0,
                                    state = DownloadState.Unknown,
                                )
                            )
                        }

                        HCacheManager.saveHanimeVideoInfoDetached(appContext, videoCode, videoData)
                        queued++
                        Log.d(TAG, "已批量入队：$videoCode ($resolvedQuality)")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        failed++
                        Log.e(TAG, "批量入队异常：$videoCode", t)
                    } finally {
                        // 每条（包括跳过/失败的提前返回）处理完都刷新一次，
                        // 让弹窗中的进度与计数在同一次状态更新中保持一致。
                        _progress.value = EnqueueProgress(
                            current = index + 1,
                            total = total,
                            queued = queued,
                            skipped = skipped,
                            failed = failed,
                        )
                    }

                    if (index < total - 1) {
                        delay(RESOLVE_INTERVAL_MS.milliseconds)
                    }
                }

                _progress.value = EnqueueProgress(
                    current = total,
                    total = total,
                    queued = queued,
                    skipped = skipped,
                    failed = failed,
                    isFinished = true,
                )
            } catch (e: CancellationException) {
                _progress.value = null
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "批量入队异常终止", t)
                _progress.value = EnqueueProgress(
                    current = total,
                    total = total,
                    queued = queued,
                    skipped = skipped,
                    failed = failed + (total - queued - skipped - failed).coerceAtLeast(0),
                    isFinished = true,
                )
            } finally {
                isRunning.set(false)
            }
        }
    }

    /**
     * 解析或创建目标下载分组（与单视频下载自动分组逻辑保持一致）。
     */
    private suspend fun resolveGroupId(autoGroupName: String?): Int? {
        val groupName = autoGroupName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val existing = DatabaseRepo.HanimeDownload.findGroupByName(groupName)
        return existing?.id ?: DatabaseRepo.HanimeDownload.createNewGroup(groupName).toInt()
    }

    /**
     * 解析目标清晰度。
     *
     * - [QUALITY_HIGHEST]：`videoUrls` 已按高度降序排列，直接取第一个键（最高可用画质）。
     * - 固定画质：优先精确匹配；若缺失则仅向下回退至不超过目标高度的最高可用画质，
     *   避免在用户选择低画质时意外下载更高画质（如 4K）。若无满足条件的画质则返回 null。
     */
    private fun resolveQuality(videoData: HanimeVideo, preferredQuality: String): String? {
        if (videoData.videoUrls.isEmpty()) return null
        if (preferredQuality == QUALITY_HIGHEST) {
            return videoData.videoUrls.keys.firstOrNull()
        }
        if (videoData.videoUrls.containsKey(preferredQuality)) {
            return preferredQuality
        }
        val targetHeight = parseQualityHeight(preferredQuality) ?: return null
        return videoData.videoUrls.keys.firstOrNull { key ->
            val height = parseQualityHeight(key)
            height != null && height <= targetHeight
        }
    }

    private fun parseQualityHeight(quality: String): Int? = when (quality.trim().uppercase()) {
        "4K", "UHD" -> 2160
        "8K" -> 4320
        else -> quality.trim().uppercase()
            .removeSuffix("P")
            .takeWhile { it.isDigit() }
            .toIntOrNull()
            ?.takeIf { it > 0 }
    }
}
