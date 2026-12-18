package com.yenaly.han1meviewer.worker

import android.annotation.SuppressLint
import android.app.Notification
import android.content.ContentResolver
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExperimentalWorkRequestBuilderApi
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.toBitmap
import com.yenaly.han1meviewer.constant.DOWNLOAD_NOTIFICATION_CHANNEL
import com.yenaly.han1meviewer.constant.EMPTY_STRING
import com.yenaly.han1meviewer.constant.FirebaseConstants
import com.yenaly.han1meviewer.util.file.HFileManager
import com.yenaly.han1meviewer.util.file.HFileManager.createVideoName
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.network.ServiceCreator
import com.yenaly.han1meviewer.logic.state.DownloadState
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.util.analytics.HAnalytics
import com.yenaly.han1meviewer.util.file.SafFileManager
import com.yenaly.han1meviewer.util.net.await
import com.yenaly.han1meviewer.util.file.createFileIfNotExists
import com.yenaly.han1meviewer.util.file.saveTo
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.internal.closeQuietly
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * 一次下载实际读写的目标。
 *
 * [uriString] 是数据库里保存的、也是实际创建出来的文档 URI：[safUri] 非空表示 SAF，
 * 否则 [file] 为普通文件。续传必须使用这里已有的 URI，不能按标题重新拼名字。
 */
private data class DownloadTarget(
    val uriString: String,
    val safUri: Uri?,
    val file: File?,
)

private fun downloadTargetFromStoredUri(raw: String): DownloadTarget {
    val uri = raw.toUri()
    return if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
        DownloadTarget(raw, uri, null)
    } else {
        DownloadTarget(raw, null, File(uri.path ?: raw))
    }
}

/**
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2022/08/06 006 11:42
 */
@HiltWorker
class HanimeDownloadWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams), WorkerMixin {

    data class Args(
        val quality: String?,
        val downloadUrl: String?,
        val videoType: String?,
        val hanimeName: String,
        val videoCode: String,
        val coverUrl: String,
        /**
         * 目标下载分组，为 null 时使用默认分组（未分组）。
         */
        val groupId: Int? = null,
    ) {
        companion object {
            fun fromEntity(entity: HanimeDownloadEntity): Args {
                return Args(
                    quality = entity.quality,
                    downloadUrl = entity.videoUrl,
                    videoType = entity.suffix,
                    hanimeName = entity.title,
                    videoCode = entity.videoCode,
                    coverUrl = entity.coverUrl,
                    groupId = entity.groupId,
                )
            }
        }
    }

    companion object {
        const val TAG = "HanimeDownloadWorker"

        const val RESPONSE_INTERVAL = 500L

        const val BACKOFF_DELAY = 10_000L

        private const val MAX_STREAM_RETRY_COUNT = 3
        private const val MAX_WORK_RETRY_COUNT = 3

        const val FAST_PATH_CANCEL = "fast_path_cancel"
        const val DELETE = "delete"
        const val QUALITY = "quality"
        const val DOWNLOAD_URL = "download_url"
        const val VIDEO_TYPE = "video_type"
        const val HANIME_NAME = "hanime_name"
        const val VIDEO_CODE = "video_code"
        const val COVER_URL = "cover_url"
        const val GROUP_ID = "group_id"
        const val NO_GROUP_ID = -1
        const val REDOWNLOAD = "redownload"
        const val IN_WAITING_QUEUE = "in_waiting_queue"
        // const val RELEASE_DATE = "release_date"
        // const val COVER_DOWNLOAD = "cover_download"

        const val PROGRESS = "progress"
        // const val FAILED_REASON = "failed_reason"

        private val CONTENT_RANGE_LENGTH_REGEX = Regex("/([0-9]+)$")

        /**
         * 方便统一管理下载 Worker 的创建
         */
        @OptIn(ExperimentalWorkRequestBuilderApi::class)
        inline fun build(
            constraintsRequired: Boolean = true,
            action: OneTimeWorkRequest.Builder.() -> Unit = {}
        ): OneTimeWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresStorageNotLow(true)
                .build()
            return OneTimeWorkRequestBuilder<HanimeDownloadWorker>()
                .addTag(TAG)
                .let { builder ->
                    if (constraintsRequired) {
                        builder.setConstraints(constraints)
                    } else {
                        builder
                    }
                }.setBackoffCriteria(
                    BackoffPolicy.LINEAR,
                    BACKOFF_DELAY, TimeUnit.MILLISECONDS
                // 系统中断也退避，给 Manager 留出检测 FGS 超时并暂停任务的窗口
                ).setBackoffForSystemInterruptions()
                    .apply(action).build()
        }

        fun getRunningWorkInfoCount(context: Context): Flow<Int> {
            return WorkManager.getInstance(context)
                .getWorkInfosByTagFlow(TAG)
                .map { workInfos ->
                    workInfos.count {
                        it.state == WorkInfo.State.RUNNING
                    }
                }.distinctUntilChanged()
        }

        // 进程内登记每个视频名下正在运行的 Worker 数。Manager 取消任务后据此等它真正结束，
        // 避免旧 Worker 的收尾（终态写库）落到同名新任务启动之后
        private val runningCounts = ConcurrentHashMap<String, AtomicInteger>()

        internal fun isWorkerRunning(videoCode: String): Boolean =
            (runningCounts[videoCode]?.get() ?: 0) > 0
    }

    private val notificationManager = NotificationManagerCompat.from(context)

    private val hanimeName by inputData(HANIME_NAME, EMPTY_STRING)
    private val downloadUrl by inputData(DOWNLOAD_URL, EMPTY_STRING)
    private val videoType by inputData(VIDEO_TYPE, HFileManager.DEF_VIDEO_TYPE)
    private val quality by inputData(QUALITY, EMPTY_STRING)
    private val videoCode by inputData(VIDEO_CODE, EMPTY_STRING)
    private val coverUrl by inputData(COVER_URL, EMPTY_STRING)
    private val groupId by inputData(GROUP_ID, NO_GROUP_ID)

    private val fastPathCancel by inputData(FAST_PATH_CANCEL, false)
    private val shouldDelete by inputData(DELETE, false)
    private val shouldRedownload by inputData(REDOWNLOAD, false)
    private val isInWaitingQueue by inputData(IN_WAITING_QUEUE, false)

    private val downloadId = Random.nextInt()

    private val mainScope = CoroutineScope(Dispatchers.Main.immediate)

    override suspend fun doWork(): Result {
        Log.i(
            TAG,
            "▶ Worker 开始：videoCode=$videoCode, quality=$quality, redownload=$shouldRedownload, " +
                    "waiting=$isInWaitingQueue, delete=$shouldDelete, attempt=$runAttemptCount"
        )
        if (fastPathCancel) return Result.success()
        val running = runningCounts.computeIfAbsent(videoCode) { AtomicInteger() }
        running.incrementAndGet()
        try {
            // 占位/删除任务只做短暂操作，无需前台服务，避免 FGS 启停重叠
            if (!shouldDelete && !isInWaitingQueue) {
                setForeground(createForegroundInfo())
            }
            val result = download()
            Log.i(TAG, "■ Worker 结束：videoCode=$videoCode, result=$result")
            return result
        } finally {
            running.decrementAndGet()
        }
    }

    /**
     * 新建视频文件（SAF 优先，否则普通文件）。文件名只使用 videoCode / 清晰度，见 [DownloadFileNames]。
     */
    private fun createNewDownloadTarget(): DownloadTarget? {
        val fileName = createVideoName(videoCode, quality, videoType)
        SafFileManager.getDownloadVideoFileUri(context, videoCode, fileName)?.let { uri ->
            return DownloadTarget(uri.toString(), uri, null)
        }
        val file = HFileManager.getDownloadVideoFile(
            context = context,
            videoCode = videoCode,
            quality = quality,
            suffix = videoType,
        )
        if (!file.createFileIfNotExists()) return null
        return DownloadTarget(file.toUri().toString(), null, file)
    }

    private suspend fun createNewRaf(): HanimeDownloadEntity? {
        return withContext(Dispatchers.IO) {
            var raf: RandomAccessFile? = null
            var target: DownloadTarget? = null
            try {
                target = createNewDownloadTarget()
                if (target == null) {
                    Log.e(TAG, "❌ 无法创建下载文件：videoCode=$videoCode")
                    return@withContext null
                }
                Log.i(TAG, "下载文件：${target.uriString}")
                raf = target.file?.let { RandomAccessFile(it, "rwd") }

                val len = fetchContentLength()
                if (len == null) {
                    Log.e(TAG, "❌ 文件长度获取失败：videoCode=$videoCode, url=${downloadUrl.take(80)}...")
                    SafFileManager.cleanupFailedDownload(
                        context, videoCode, target.file?.name.orEmpty(), target.safUri
                    )
                    return@withContext null
                }
                Log.i(TAG, "文件长度获取成功：videoCode=$videoCode, length=$len")
                if (len > 0) {
                    // 创建数据库记录
                    val entity = HanimeDownloadEntity(
                        groupId = groupId.takeIf { it > 0 } ?: DownloadGroupEntity.DEFAULT_GROUP_ID,
                        coverUrl = coverUrl,
                        coverUri = null,
                        title = hanimeName,
                        addDate = System.currentTimeMillis(),
                        videoCode = videoCode,
                        videoUri = target.uriString,
                        quality = quality,
                        videoUrl = downloadUrl,
                        length = len,
                        downloadedLength = 0,
                        state = DownloadState.Queued
                    )
                    DatabaseRepo.HanimeDownload.insert(entity)
                    Log.i(TAG, "📥 实体入库：videoCode=$videoCode, quality=$quality, length=$len")
                    // 预写入长度（只有 File 支持）
                    raf?.setLength(len)
                    return@withContext entity
                }
            } catch (e: Exception) {
                if (e is CancellationException || e.isStoppedCancellation() || e.isRetryableNetworkError()) {
                    throw e
                }
                e.printStackTrace()
                SafFileManager.cleanupFailedDownload(
                    context, videoCode, target?.file?.name.orEmpty(), target?.safUri
                )
            } finally {
                raf?.closeQuietly()
            }
            null
        }
    }

    private suspend fun fetchContentLength(): Long? {
        requestContentLength(useHead = true)?.let { return it }
        return requestContentLength(useHead = false)
    }

    private suspend fun requestContentLength(useHead: Boolean): Long? {
        val requestBuilder = Request.Builder().url(downloadUrl)
        val request = if (useHead) {
            requestBuilder.head().build()
        } else {
            requestBuilder.header("Range", "bytes=0-0").get().build()
        }
        return try {
            ServiceCreator.downloadClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@use null
                if (useHead) {
                    response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }
                        ?: response.contentLengthFromContentRange()
                } else {
                    // #683: 服务器忽略 Range 请求头时会返回 200，此时 Content-Length 即完整大小；
                    // 206 时 Content-Length 只有分片大小（恒为 1），必须解析 Content-Range。
                    if (response.code == 200) {
                        response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }
                    } else {
                        response.contentLengthFromContentRange()
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.isRetryableNetworkError()) throw e
            null
        }
    }

    private fun Response.contentLengthFromContentRange(): Long? {
        return header("Content-Range")
            ?.let { CONTENT_RANGE_LENGTH_REGEX.find(it)?.groupValues?.getOrNull(1) }
            ?.toLongOrNull()
            ?.takeIf { it > 0 }
    }

    private suspend fun download(): Result {
        return withContext(Dispatchers.IO) {
            if (!shouldDelete && !isInWaitingQueue) {
                // 一启动就置为"下载中"：点开始后界面立即响应，不必等 SAF 目录操作完成
                DatabaseRepo.HanimeDownload.updateState(videoCode, quality, DownloadState.Downloading)
            }
            // 删除任务。重下载的旧目录已在入队前清掉（见 VideoRouteActions），这里不再删，
            // 否则会把入队后补写的 info.json 一并删掉
            if (shouldDelete) {
                SafFileManager.deleteDownloadVideoFolder(context, videoCode)
                DatabaseRepo.HanimeDownload.delete(videoCode)
                logDownloadResult("deleted")
                return@withContext Result.success()
            }
            var entity = try {
                DatabaseRepo.HanimeDownload.find(videoCode, quality) ?: run {
                    createNewRaf()
                    DatabaseRepo.HanimeDownload.find(videoCode, quality)
                        ?: return@withContext run {
                            Log.d(TAG, "entity is null, create new raf failed")
                            val reason = context.getString(R.string.download_error_file_info)
                            logDownloadResult("failure", "file_info")
                            showFailureNotification(reason)
                            mainScope.launch {
                                GlobalToasts.show(
                                    context.getString(R.string.download_task_failed_s_reason_s, hanimeName, reason),
                                    level = GlobalToasts.ToastLevel.ERROR,
                                )
                            }
                            Result.failure(workDataOf(DownloadState.STATE to DownloadState.Failed.mask))
                        }
                }
            } catch (e: Exception) {
                if (e.isRetryableNetworkError() && runAttemptCount < MAX_WORK_RETRY_COUNT) {
                    DatabaseRepo.HanimeDownload.updateState(videoCode, quality, DownloadState.Queued)
                    return@withContext Result.retry()
                }
                throw e
            }

            // 自动分组：影片已存在于下载库时，同样把分组更新为目标分组
            val targetGroupId = groupId.takeIf { it > 0 }
            if (targetGroupId != null && entity.groupId != targetGroupId) {
                entity = entity.copy(groupId = targetGroupId)
                DatabaseRepo.HanimeDownload.update(entity)
            }

            if (entity.downloadedLength >= entity.length && entity.length > 0) {
                Log.i(TAG, "已是完成状态，直接返回：videoCode=$videoCode, ${entity.downloadedLength}/${entity.length}")
                DatabaseRepo.HanimeDownload.updateState(videoCode, quality, DownloadState.Finished)
                showSuccessNotification()
                logDownloadResult("finished")
                return@withContext Result.success(
                    workDataOf(DownloadState.STATE to DownloadState.Finished.mask)
                )
            }

            Log.i(
                TAG,
                "实体就绪：videoCode=$videoCode, state=${entity.state}, " +
                        "downloaded=${entity.downloadedLength}/${entity.length}, " +
                        "hasCover=${entity.coverUri != null}"
            )

            // 目标文件以数据库里的实际 URI 为准。
            // 旧版本使用标题拼文件名，Provider 截断后同一标题再查找/创建会得到不同文档；
            // 续传时若重新按文件名创建，就会写进新文档而数据库还指着旧文档。
            // 只有占位实体（videoUri 为空）才新建文件，并立刻把实际返回的 URI 落库。
            val target = entity.videoUri.takeIf { it.isNotBlank() }
                ?.let { downloadTargetFromStoredUri(it) }
                ?: createNewDownloadTarget()?.also { created ->
                    entity = entity.copy(videoUri = created.uriString)
                    DatabaseRepo.HanimeDownload.updateVideoUri(videoCode, quality, created.uriString)
                    Log.i(TAG, "已记录实际下载文件 URI：videoCode=$videoCode, uri=${created.uriString}")
                }
            if (target == null) {
                Log.e(TAG, "❌ 无法创建或定位下载文件：videoCode=$videoCode")
                val reason = context.getString(R.string.download_error_file_info)
                logDownloadResult("failure", "file_target")
                showFailureNotification(reason)
                mainScope.launch {
                    GlobalToasts.show(
                        context.getString(R.string.download_task_failed_s_reason_s, hanimeName, reason),
                        level = GlobalToasts.ToastLevel.ERROR,
                    )
                }
                return@withContext Result.failure(
                    workDataOf(DownloadState.STATE to DownloadState.Failed.mask)
                )
            }
            val safUri = target.safUri
            val file = target.file

            // UI 层占位入库的实体 length=0，此处补全真实长度
            if (entity.length <= 0) {
                val len = fetchContentLength()
                if (len == null || len <= 0) {
                    Log.e(TAG, "❌ 占位实体长度补全失败：videoCode=$videoCode")
                    SafFileManager.cleanupFailedDownload(
                        context, videoCode, file?.name.orEmpty(), safUri
                    )
                    DatabaseRepo.HanimeDownload.delete(videoCode, quality)
                    logDownloadResult("failure", "placeholder_len")
                    return@withContext Result.failure(
                        workDataOf(DownloadState.STATE to DownloadState.Failed.mask)
                    )
                }
                entity = entity.copy(
                    length = len,
                    // 上面已经把实际下载 URI 写进 entity / 数据库
                    videoUri = target.uriString,
                )
                DatabaseRepo.HanimeDownload.update(entity)
                Log.i(TAG, "占位实体长度已补全：videoCode=$videoCode, length=$len")
            }

            if (entity.downloadedLength < 0 || entity.downloadedLength > entity.length) {
                Log.w(TAG, "断点异常，重置为 0：videoCode=$videoCode, ${entity.downloadedLength}/${entity.length}")
                entity = entity.copy(downloadedLength = 0, state = DownloadState.Queued)
                DatabaseRepo.HanimeDownload.update(entity)
            }

            if (entity.coverUri == null) {
                updateCoverImage(entity)
            }
            if (isInWaitingQueue) {
                Log.i(TAG, "等待队列占位路径，仅入库不下载：videoCode=$videoCode")
                DatabaseRepo.HanimeDownload.updateState(videoCode, quality, DownloadState.Queued)
                logDownloadResult("queued")
                return@withContext Result.success()
            }

            var downloadedLength = entity.downloadedLength
            val needRange = downloadedLength > 0
            var raf: RandomAccessFile? = null
            var safPfd: ParcelFileDescriptor? = null
            var safChannel: FileChannel? = null
            var response: Response? = null
            var body: ResponseBody? = null
            var bodyStream: InputStream? = null

            var result: Result = Result.failure(
                workDataOf(DownloadState.STATE to DownloadState.Failed.mask)
            )
            var shouldRetry = false
            // 被取消；以及取消时记录仍是"下载中"，即不是经 Manager 停止的（见 finally）
            var cancelled = false
            var stoppedBySystem = false

            try {
                // 进入下载前置为"下载中"（进度写入只更新长度）。启动时已写过一次，这里再写一次，
                // 以防被取消的旧 Worker 的收尾恰好落在那之后
                DatabaseRepo.HanimeDownload.updateState(videoCode, quality, DownloadState.Downloading)

                if (safUri != null) {
                    safPfd = context.contentResolver.openFileDescriptor(safUri, "rw")
                    safChannel = safPfd?.fileDescriptor?.let { FileOutputStream(it).channel }
                        ?: throw IOException("Open SAF file failed")
                    if (downloadedLength > safChannel.size()) {
                        downloadedLength = safChannel.size()
                    }
                    safChannel.position(downloadedLength)
                } else {
                    raf = RandomAccessFile(requireNotNull(file), "rwd")
                    if (needRange) raf.seek(downloadedLength)
                }
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var delayTime = 0L
                var retryCount = 0

                while (downloadedLength < entity.length) {
                    val requestNeedRange = downloadedLength > 0
                    val requestBuilder = Request.Builder().url(downloadUrl).get()
                    if (requestNeedRange) requestBuilder.header("Range", "bytes=$downloadedLength-")
                    val request = requestBuilder.build()
                    response = ServiceCreator.downloadClient.newCall(request).await()
                    Log.i(
                        TAG,
                        "HTTP 响应：videoCode=$videoCode, code=${response.code}, " +
                                "断点=$downloadedLength/${entity.length}" + if (requestNeedRange) "（Range）" else "（从头）"
                    )

                    // #683: 服务器不支持断点续传时，按 RFC 9110 会忽略 Range 请求头，
                    // 直接返回 200 和完整文件内容。此时应放弃断点、从头写入该响应，
                    // 而不是判定为失败（否则每次重试都会以同样方式失败）。
                    if (requestNeedRange && response.code == 200) {
                        Log.i(TAG, "download: server ignored Range header (200), restart from beginning")
                        logDownloadResult("restart", "range_ignored")
                        downloadedLength = 0
                        raf?.seek(0L)
                        safChannel?.position(0L)
                    }
                    // #683: 断点已不可满足（如服务器上文件发生了变化），同样放弃断点，
                    // 重发不带 Range 的请求，自动从头重新下载。
                    else if (requestNeedRange && response.code == 416) {
                        Log.i(TAG, "download: 416 Range Not Satisfiable, restart from beginning")
                        logDownloadResult("restart", "range_not_satisfiable")
                        downloadedLength = 0
                        raf?.seek(0L)
                        safChannel?.position(0L)
                        response.closeQuietly()
                        response = null
                        continue
                    }

                    val canWrite = if (requestNeedRange) {
                        response.code == 206 || response.code == 200
                    } else response.isSuccessful
                    if (!canWrite) {
                        val reason = response.toDownloadErrorMessage()
                        logDownloadResult("failure", "http_${response.code}")
                        showFailureNotification(reason)
                        mainScope.launch {
                            GlobalToasts.show(context.getString(R.string.download_task_failed_s_reason_s, hanimeName, reason), level = GlobalToasts.ToastLevel.ERROR)
                        }
                        result = Result.failure(workDataOf(DownloadState.STATE to DownloadState.Failed.mask))
                        return@withContext result
                    }

                    body = response.body
                    val responseBody = body
                    bodyStream = responseBody.byteStream()
                    var len: Int = bodyStream.read(buffer)

                    try {
                        while (len != -1) {
                            if (raf != null) {
                                raf.write(buffer, 0, len)
                            } else safChannel?.writeFully(buffer, len)
                            downloadedLength += len

                            if (System.currentTimeMillis() - delayTime > RESPONSE_INTERVAL) {
                                val progress = (downloadedLength * 100 / entity.length).coerceAtMost(100)
                                setProgress(workDataOf(PROGRESS to progress.toInt()))
                                updateDownloadNotification(progress.toInt())
                                DatabaseRepo.HanimeDownload.updateProgress(videoCode, quality, downloadedLength)
                                delayTime = System.currentTimeMillis()
                            }
                            len = bodyStream.read(buffer)
                        }
                    } catch (e: IOException) {
                        if (!e.isStreamResetCancel() || retryCount >= MAX_STREAM_RETRY_COUNT) {
                            throw e
                        }
                        retryCount++
                        response.closeQuietly()
                        body.closeQuietly()
                        bodyStream.closeQuietly()
                        response = null
                        body = null
                        bodyStream = null
                        continue
                    }

                    break
                }

                if (downloadedLength < entity.length) {
                    throw IOException("Download incomplete: $downloadedLength/${entity.length}")
                }

                Log.i(TAG, "✅ 下载写入完成：videoCode=$videoCode, $downloadedLength/${entity.length}")
                showSuccessNotification()
                logDownloadResult("finished")
                result = Result.success(
                    workDataOf(DownloadState.STATE to DownloadState.Finished.mask)
                )

            } catch (e: Exception) {
                result = if (e is CancellationException || e.isStoppedCancellation()) {
                    // 是否弹"已暂停"提示在 finally 里按停止来源决定
                    cancelled = true
                    cancelDownloadNotification()
                    logDownloadResult("paused", e.javaClass.simpleName)
                    Result.success(
                        workDataOf(DownloadState.STATE to DownloadState.Paused.mask)
                    )
                } else if (e.isRetryableNetworkError() && runAttemptCount < MAX_WORK_RETRY_COUNT) {
                    val reason = e.toDownloadErrorMessage()
                    logDownloadResult("retry", e.javaClass.simpleName)
                    showRetryNotification(reason)
                    mainScope.launch {
                        GlobalToasts.show(context.getString(R.string.download_task_retrying_s_reason_s, hanimeName, reason), level = GlobalToasts.ToastLevel.WARNING)
                    }
                    shouldRetry = true
                    Result.retry()
                } else {
                    val reason = e.toDownloadErrorMessage()
                    logDownloadResult("failure", e.javaClass.simpleName)
                    showFailureNotification(reason)
                    e.printStackTrace()
                    mainScope.launch {
                        GlobalToasts.show(context.getString(R.string.download_task_failed_s_reason_s, hanimeName, reason), level = GlobalToasts.ToastLevel.ERROR)
                    }
                    Result.failure(
                        workDataOf(DownloadState.STATE to DownloadState.Failed.mask)
                    )
                }
            } finally {
                val state = DownloadState.from(
                    result.outputData.getInt(DownloadState.STATE, DownloadState.Unknown.mask)
                )
                // 协程被取消时 suspend 调用会立即抛 CancellationException，
                // 必须用 NonCancellable 保护终态写库，否则实体可能永远停留在
                // Queued/Downloading（文件其实已下完，界面上却显示卡在队列中）
                withContext(NonCancellable) {
                    val finalState = if (shouldRetry) DownloadState.Queued else state
                    // 被取消：经 Manager 停止的任务，意图（已暂停 / 排队中）已先行写入，这里不覆盖。
                    // 记录仍是"下载中"说明不是经 Manager 停止的（断网等系统停止、被同名新任务替换），按排队处理
                    val written = if (cancelled) {
                        stoppedBySystem = DatabaseRepo.HanimeDownload.finishState(
                            videoCode, quality, DownloadState.Queued, downloadedLength,
                            expectedState = DownloadState.Downloading
                        )
                        if (stoppedBySystem) "Queued（非 Manager 停止）" else "$state（意图已由 Manager 写入）"
                    } else {
                        DatabaseRepo.HanimeDownload.finishState(videoCode, quality, finalState, downloadedLength)
                        finalState.toString()
                    }
                    Log.i(
                        TAG,
                        "💾 终态落库：videoCode=$videoCode, state=$written, " +
                                "downloaded=$downloadedLength/${entity.length}"
                    )
                    // 系统停止不是用户操作，不提示"已暂停"
                    if (cancelled && !stoppedBySystem) {
                        mainScope.launch { GlobalToasts.show(context.getString(R.string.download_error_cancelled), level = GlobalToasts.ToastLevel.INFO) }
                    }
                }
                raf?.closeQuietly()
                safChannel?.closeQuietly()
                safPfd?.closeQuietly()
                response?.closeQuietly()
                body?.closeQuietly()
                bodyStream?.closeQuietly()
            }
            return@withContext result
        }
    }

    private fun IOException.isStreamResetCancel(): Boolean {
        return message?.contains("stream was reset: CANCEL", ignoreCase = true) == true
    }

    /**
     * 下载任务结果埋点。
     *
     * @param state finished / failure / retry / paused / queued / deleted / restart
     * @param reason 失败/重试原因摘要（异常类名或 http_状态码），便于聚合
     */
    private fun logDownloadResult(state: String, reason: String? = null) {
        HAnalytics.logEvent(
            FirebaseConstants.EVENT_DOWNLOAD_RESULT,
            FirebaseConstants.PARAM_VIDEO_CODE to videoCode,
            FirebaseConstants.PARAM_QUALITY to quality,
            FirebaseConstants.PARAM_RESULT to state,
            FirebaseConstants.PARAM_REASON to reason,
        )
    }

    private fun Exception.isStoppedCancellation(): Boolean {
        return isStopped && this is IOException && message.equals("Canceled", ignoreCase = true)
    }

    private fun Exception.isRetryableNetworkError(): Boolean {
        return this is UnknownHostException ||
                this is SocketTimeoutException ||
                this is ConnectException ||
                this is SocketException ||
                (this is IOException && message.equals("Canceled", ignoreCase = true).not())
    }

    private fun Exception.toDownloadErrorMessage(): String {
        return when (this) {
            is UnknownHostException -> context.getString(R.string.download_error_dns)
            is SocketTimeoutException -> context.getString(R.string.download_error_timeout)
            is ConnectException -> context.getString(R.string.download_error_connect)
            is SocketException -> context.getString(R.string.download_error_network)
            is IOException -> {
                val rawMessage = message.orEmpty()
                when {
                    rawMessage.contains("No space", ignoreCase = true) ||
                            rawMessage.contains("Permission", ignoreCase = true) ||
                            rawMessage.contains("Open SAF file failed", ignoreCase = true) -> {
                        context.getString(R.string.download_error_storage)
                    }
                    rawMessage.contains("Download incomplete", ignoreCase = true) -> {
                        context.getString(R.string.download_error_network)
                    }
                    else -> context.getString(R.string.download_error_network)
                }
            }
            else -> localizedMessage?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.unknown_download_error)
        }
    }

    private fun Response.toDownloadErrorMessage(): String {
        return when (code) {
            in 500..599 -> context.getString(R.string.download_error_network)
            // 401/403/404 通常是下载链接已失效（如签名过期），不再误报为「不支持断点续传」
            401, 403, 404 -> context.getString(R.string.download_error_link_invalid)
            else -> message.takeIf { it.isNotBlank() } ?: context.getString(R.string.unknown_download_error)
        }
    }

    private fun FileChannel.writeFully(buffer: ByteArray, length: Int) {
        val byteBuffer = ByteBuffer.wrap(buffer, 0, length)
        while (byteBuffer.hasRemaining()) {
            write(byteBuffer)
        }
    }

    private fun CoroutineScope.updateCoverImage(entity: HanimeDownloadEntity) {
        launch {
            val imgRes = SingletonImageLoader.get(context).execute(
                ImageRequest.Builder(context).data(entity.coverUrl).build()
            )
            val [os, uri] = SafFileManager.openOutputStreamForCover(
                context, entity.videoCode
            )
            val isSuccess = os?.use { out -> imgRes.image?.toBitmap()?.saveTo(out) == true } ?: false
            if (isSuccess && uri != null) {
                val coverUriStr = uri.toString()
                withContext(Dispatchers.IO) {
                    // 必须只更新 coverUri 字段：此处 entity 是封面开始下载前的旧快照，
                    // 整行 update 会把期间已变化的状态（state/downloadedLength）冲掉
                    DatabaseRepo.HanimeDownload.updateCoverUri(
                        entity.videoCode, entity.quality, coverUriStr
                    )
                }
                entity.coverUri = coverUriStr
            }
        }
    }

    private fun createDownloadNotification(progress: Int = 0): Notification {
        return NotificationCompat.Builder(context, DOWNLOAD_NOTIFICATION_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher_new)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentTitle(context.getString(R.string.downloading_s, hanimeName))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentText("$progress%")
            .setProgress(100, progress, false)
            .build()
    }

    private fun cancelDownloadNotification() {
        notificationManager.cancel(downloadId)
    }

    @SuppressLint("MissingPermission")
    private fun updateDownloadNotification(progress: Int) {
        notificationManager.notify(downloadId, createDownloadNotification(progress))
    }

    private fun createForegroundInfo(progress: Int = 0): ForegroundInfo {
        val notification = createDownloadNotification(progress)
        return ForegroundInfo(
            downloadId, notification,
            // #issue-34: 這裡的參數是為了讓 Android 14 以上的系統可以正常顯示前景通知
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else 0
        )
    }

    @SuppressLint("MissingPermission")
    private fun showSuccessNotification() {
        notificationManager.notify(
            downloadId, NotificationCompat.Builder(context, DOWNLOAD_NOTIFICATION_CHANNEL)
                .setSmallIcon(R.drawable.ic_baseline_check_circle_24)
                .setContentTitle(context.getString(R.string.download_task_completed))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentText(context.getString(R.string.download_completed_s, hanimeName))
                .build()
        )
    }

    @SuppressLint("MissingPermission")
    private fun showFileExistsFailureNotification(fileName: String) {
        notificationManager.notify(
            downloadId, NotificationCompat.Builder(context, DOWNLOAD_NOTIFICATION_CHANNEL)
                .setSmallIcon(R.drawable.ic_baseline_cancel_24)
                .setContentTitle(context.getString(R.string.this_data_exists))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentText(context.getString(R.string.download_failed_s_exists, fileName))
                .build()
        )
    }

    @SuppressLint("MissingPermission")
    private fun showFailureNotification(errMsg: String? = null) {
        notificationManager.notify(
            downloadId, NotificationCompat.Builder(context, DOWNLOAD_NOTIFICATION_CHANNEL)
                .setSmallIcon(R.drawable.ic_baseline_cancel_24)
                .setContentTitle(context.getString(R.string.download_task_failed))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentText(
                    context.getString(
                        R.string.download_task_failed_s_reason_s,
                        hanimeName, errMsg ?: context.getString(R.string.unknown_download_error)
                    )
                )
                .build()
        )
    }

    @SuppressLint("MissingPermission")
    private fun showRetryNotification(reason: String) {
        notificationManager.notify(
            downloadId, NotificationCompat.Builder(context, DOWNLOAD_NOTIFICATION_CHANNEL)
                .setSmallIcon(R.drawable.ic_baseline_download_24)
                .setContentTitle(context.getString(R.string.download_task_retrying))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentText(
                    context.getString(
                        R.string.download_task_retrying_s_reason_s,
                        hanimeName, reason
                    )
                )
                .build()
        )
    }
}
