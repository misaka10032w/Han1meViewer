package com.yenaly.han1meviewer.worker

import android.content.Context
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.google.common.util.concurrent.FutureCallback
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.cache.HCacheManager
import com.yenaly.han1meviewer.logic.dao.DownloadDatabase
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.model.HanimeLink
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.logic.state.DownloadState
import com.yenaly.han1meviewer.util.ext.applicationContext
import com.yenaly.han1meviewer.util.net.runSuspendCatching
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration.Companion.milliseconds

/**
 * 优化后的下载管理器，利用 Channel 和 Semaphore 限制并发下载数，
 * 通过轮询 WorkManager 的任务状态等待完成并释放许可。
 */
object HanimeDownloadManager {

    private const val TAG = "HanimeDownloadManager"

    const val MAX_CONCURRENT_DOWNLOAD_DEF = 2

    /** 轮询 WorkManager 任务状态的间隔 */
    private const val WORK_COMPLETION_POLL_INTERVAL_MS = 5_000L

    /** 任务异常终止（DB 未终态化）后的自动重排次数上限，超过则标记失败，防止死循环 */
    private const val MAX_ANOMALY_RELAUNCH = 3

    /** 停止任务时等待旧 Worker 真正结束的最长时间与轮询间隔 */
    private const val STOP_WAIT_TIMEOUT_MS = 5_000L
    private const val STOP_POLL_INTERVAL_MS = 50L

    // 注意：必须声明在 maxConcurrentDownloadCount 之前——
    // 其 setter 会 trySend，而 init 块按声明顺序执行
    private val downloadChannel = Channel<DownloadMsg>(capacity = Channel.UNLIMITED)

    var maxConcurrentDownloadCount = 0
        set(value) {
            field = if (value > 0) value else Int.MAX_VALUE
            // 如果更新并发数，重新创建 semaphore
            semaphore = Semaphore(field)
            // 并发数变化（尤其是调大）后立即尝试推进等待队列，
            // 否则要等到下一个活跃任务完成才会有任务被拉起
            downloadChannel.trySend(DownloadMsg.ProcessNext)
        }

    // 若在类加载时就取值，仅引用本对象都会抛 ExceptionInInitializerError，让崩溃页进程自己先崩掉
    private val workManager: WorkManager by lazy { WorkManager.getInstance(applicationContext) }

    // 信号量限制同时下载的任务数量
    private var semaphore: Semaphore = Semaphore(1)

    init {
        // 用 Preferences 里的值初始化，保证 0 会被转换成 Int.MAX_VALUE
        maxConcurrentDownloadCount = Preferences.downloadCountLimit
    }

    // Channel 内部状态：保存正在下载任务与等待队列
    private val activeDownloads = linkedMapOf<String, HanimeDownloadWorker.Args>()
    private val waitingQueue = ArrayDeque<HanimeDownloadWorker.Args>()

    // 每次登记的代号。守护协程的清理只移除"自己那一次"的登记：同一视频暂停后很快重新开始时，
    // 旧协程的清理（最长滞后一个轮询周期）会晚于新登记，按视频号盲删会让新任务脱离调度、无法暂停
    private val activationIds = mutableMapOf<String, Long>()
    private var nextActivationId = 0L

    private fun register(args: HanimeDownloadWorker.Args): Long {
        val id = ++nextActivationId
        activationIds[args.videoCode] = id
        activeDownloads[args.videoCode] = args
        return id
    }

    /** 用户主动停止 / 删除时调用：移除登记并使代号失效，旧守护协程不再对账 */
    private fun deregister(videoCode: String): HanimeDownloadWorker.Args? {
        activationIds.remove(videoCode)
        return activeDownloads.remove(videoCode)
    }

    /** 只有登记仍属于该次代号时才移除；已被新一轮登记接管则返回 false */
    private fun unregister(videoCode: String, activationId: Long): Boolean {
        if (activationIds[videoCode] != activationId) return false
        activationIds.remove(videoCode)
        activeDownloads.remove(videoCode)
        return true
    }

    // 任务异常终止后的重排次数（videoCode -> 次数），用于防止病态任务无限重排
    private val anomalyRelaunchCounts = mutableMapOf<String, Int>()

    // 协程 Scope，用于管理 channel 与任务协程
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Channel 消息类型
    private sealed class DownloadMsg {
        /**
         * 添加下载任务
         */
        data class Add(
            val args: HanimeDownloadWorker.Args,
            val redownload: Boolean = false,
            val waiting: Boolean = false,
            val state: DownloadState = DownloadState.Unknown,
            /** 已存在于 WorkManager 的任务 */
            val existingWorkId: String? = null,
        ) : DownloadMsg()

        /**
         * 恢复下载任务（暂停 => 下载）
         */
        data class Resume(val args: HanimeDownloadWorker.Args) : DownloadMsg()

        /**
         * 停止下载任务
         */
        data class Stop(val args: HanimeDownloadWorker.Args) : DownloadMsg()

        /**
         * 全部暂停。
         *
         * 必须与 Stop 分开处理：逐个 Stop 会在每条消息后继续推进等待队列，
         * 导致刚暂停的任务又把排队任务启动起来。
         */
        data class PauseAll(val entities: List<HanimeDownloadEntity>) : DownloadMsg()

        /**
         * 删除下载任务
         */
        data class Delete(val args: HanimeDownloadWorker.Args) : DownloadMsg()

        /**
         * 处理下一个任务
         */
        data object ProcessNext : DownloadMsg()
    }

    init {
        scope.launch {
            for (msg in downloadChannel) {
                when (msg) {
                    is DownloadMsg.Add -> {
                        if (msg.args.videoCode in activeDownloads) {
                            Log.d(TAG, "任务已存在：${msg.args.videoCode}")
                        } else if (waitingQueue.any { it.videoCode == msg.args.videoCode }) {
                            Log.d(TAG, "任务已在等待队列：${msg.args.videoCode}")
                        } else if (msg.existingWorkId != null) {
                            Log.i(
                                TAG,
                                "接管已有 WorkManager 任务：videoCode=${msg.args.videoCode}, " +
                                        "workId=${msg.existingWorkId}"
                            )
                            launchDownload(
                                msg.args,
                                redownload = false,
                                waiting = false,
                                existingWorkId = msg.existingWorkId,
                            )
                        } else {
                            // Paused/Finished/Failed 的任务不参与自动调度
                            val schedulable = msg.state != DownloadState.Paused &&
                                    msg.state != DownloadState.Finished &&
                                    msg.state != DownloadState.Failed
                            if (activeDownloads.size < maxConcurrentDownloadCount && schedulable) {
                                Log.d(TAG, "添加任务：${msg.args.videoCode}")
                                launchDownload(msg.args, msg.redownload, msg.waiting)
                            } else {
                                Log.d(TAG, "任务已满，加入等待队列：${msg.args.videoCode}")
                                when (msg.state) {
                                    DownloadState.Downloading -> {
                                        // 之前为 Downloading 的优先级更高
                                        waitingQueue.addFirst(msg.args)
                                        enqueueWaitingWork(msg.args, msg.redownload)
                                    }

                                    DownloadState.Queued, DownloadState.Unknown -> {
                                        waitingQueue.addLast(msg.args)
                                        enqueueWaitingWork(msg.args, msg.redownload)
                                    }

                                    else -> Unit
                                }
                            }
                        }
                    }

                    is DownloadMsg.Resume -> {
                        if (msg.args.videoCode in activeDownloads) {
                            Log.d(TAG, "任务已在下载中，无需恢复：${msg.args.videoCode}")
                        } else {
                            waitingQueue.removeIf { it.videoCode == msg.args.videoCode }
                            Log.d(TAG, "恢复任务：${msg.args.videoCode}")
                            // 如果 active 已满，则暂停一个任务，加入等待队列
                            while (activeDownloads.size >= maxConcurrentDownloadCount && activeDownloads.isNotEmpty()) {
                                val [videoCode, task] = activeDownloads.entries.first()
                                deregister(videoCode)
                                stopWork(task, DownloadState.Queued)
                                waitingQueue.addLast(task)
                                Log.d(TAG, "任务已满，暂停任务：$videoCode")
                            }
                            launchDownload(msg.args, redownload = false, waiting = false)
                        }
                    }

                    is DownloadMsg.Stop -> {
                        val wasActive = deregister(msg.args.videoCode) != null
                        val wasWaiting = waitingQueue.removeIf { it.videoCode == msg.args.videoCode }
                        Log.d(TAG, "停止任务：${msg.args.videoCode}（正在下载=$wasActive, 等待队列=$wasWaiting）")
                        // 不在调度表里时也按视频号取消一次，兜底脱离调度的后台任务
                        stopWork(msg.args, DownloadState.Paused)
                        if (wasActive || wasWaiting) processNext()
                    }

                    is DownloadMsg.PauseAll -> pauseAllTasks(msg.entities)

                    is DownloadMsg.Delete -> {
                        if (deregister(msg.args.videoCode) != null) {
                            Log.d(TAG, "从正在下载列表中删除任务：${msg.args.videoCode}")
                        } else {
                            waitingQueue.removeIf { it.videoCode == msg.args.videoCode }
                            Log.d(TAG, "从等待队列中删除任务：${msg.args.videoCode}")
                        }
                        deleteWork(msg.args)
                        processNext()
                    }

                    DownloadMsg.ProcessNext -> processNext()
                }

                // 自愈：每处理完一条消息都尝试推进等待队列。
                // 否则一旦出现"槽位被误占/无人触发 ProcessNext"的情况（比如历史版本的
                // 观察者泄漏），等待队列里的任务会在有空位时也永远无人启动。
                if (waitingQueue.isNotEmpty()) processNext()
            }
        }
    }

    /**
     * 初始化，加载所有正在下载的任务
     */
    suspend fun init() {
        Log.d(TAG, "init")
        val allDownloading =
            DownloadDatabase.instance.hanimeDownloadDao.loadAllDownloadingHanimeOnce()
        allDownloading.forEach { entity ->
            val args = HanimeDownloadWorker.Args.fromEntity(entity)
            // 接管 WorkManager 已恢复的任务，避免 REPLACE 打断正在停止的前台服务
            val schedulable = entity.state != DownloadState.Paused &&
                    entity.state != DownloadState.Failed
            val workInfos = if (schedulable) {
                runSuspendCatching {
                    workManager.getWorkInfosForUniqueWork(entity.videoCode).awaitFuture()
                }
                    .onFailure { Log.w(TAG, "查询已有任务失败：${entity.videoCode}", it) }
                    .getOrNull()
            } else null
            val activeWork = workInfos?.lastOrNull { !it.state.isFinished }
            val activeStoppedByFgsTimeout =
                activeWork?.stopReason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT
            val historyStoppedByFgsTimeout = workInfos?.any {
                it.state.isFinished &&
                        it.stopReason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT
            } == true
            if (activeStoppedByFgsTimeout ||
                (activeWork == null && historyStoppedByFgsTimeout)
            ) {
                // 上次因 FGS 超时被停止：暂停并阻止自动恢复，等待用户手动恢复
                val paused = DatabaseRepo.HanimeDownload.finishState(
                    entity.videoCode,
                    entity.quality,
                    DownloadState.Paused,
                    entity.downloadedLength,
                    expectedState = entity.state,
                )
                Log.w(
                    TAG,
                    "上次任务因前台服务超时被停止，不再自动恢复：videoCode=${entity.videoCode}, " +
                            "paused=$paused"
                )
                cancelWorkForFgsTimeout(entity.videoCode)
                return@forEach
            }
            if (activeWork != null) {
                Log.i(
                    TAG,
                    "发现已有任务：videoCode=${entity.videoCode}, workId=${activeWork.id}, " +
                            "state=${activeWork.state}"
                )
                downloadChannel.send(
                    DownloadMsg.Add(
                        args,
                        state = entity.state,
                        existingWorkId = activeWork.id.toString(),
                    )
                )
            } else {
                downloadChannel.send(DownloadMsg.Add(args, state = entity.state))
            }
        }
    }

    /**
     * 添加下载任务
     */
    fun addTask(
        args: HanimeDownloadWorker.Args,
        redownload: Boolean = false, waiting: Boolean = false
    ) {
        scope.launch { downloadChannel.send(DownloadMsg.Add(args, redownload, waiting)) }
    }

    /**
     * 将已解析的下载源加入队列，并立即写入占位记录、在后台补写 info.json。
     *
     * 单视频与批量入队共用这一流程，避免两处任务字段、占位记录或元数据写入顺序漂移。
     * 注意：必须先入队再写元数据，SAF 写 info.json 可能很慢，不能挡在加入队列之前。
     */
    suspend fun enqueueResolvedVideo(
        context: Context,
        videoCode: String,
        videoData: HanimeVideo,
        quality: String?,
        link: HanimeLink?,
        groupId: Int? = null,
        redownload: Boolean = false,
    ) {
        addTask(
            HanimeDownloadWorker.Args(
                quality = quality,
                downloadUrl = link?.link,
                videoType = link?.suffix,
                hanimeName = videoData.title,
                videoCode = videoCode,
                coverUrl = videoData.coverUrl,
                groupId = groupId,
            ),
            redownload = redownload,
        )
        Log.d(TAG, "已提交下载队列（addTask）：videoCode=$videoCode, quality=$quality")

        // 占位入库：列表读 DB，而 Worker 要等慢速 SAF 目录创建/探测完成后才会入库。
        // length=0 的占位由 Worker 的“长度补全”分支更新为真实值。
        if (DatabaseRepo.HanimeDownload.find(videoCode, quality.orEmpty()) == null) {
            DatabaseRepo.HanimeDownload.insert(
                HanimeDownloadEntity(
                    groupId = groupId ?: DownloadGroupEntity.DEFAULT_GROUP_ID,
                    coverUrl = videoData.coverUrl,
                    coverUri = null,
                    title = videoData.title,
                    addDate = System.currentTimeMillis(),
                    videoCode = videoCode,
                    videoUri = "",
                    quality = quality.orEmpty(),
                    videoUrl = link?.link.orEmpty(),
                    length = 0,
                    downloadedLength = 0,
                    state = DownloadState.Unknown,
                )
            )
            Log.d(TAG, "占位实体已入库（length 待 Worker 补全）：videoCode=$videoCode")
        }

        // 后台补写 info.json（应用级作用域，页面退出不影响）
        HCacheManager.saveHanimeVideoInfoDetached(context, videoCode, videoData)
    }

    /**
     * 恢复下载任务
     */
    fun resumeTask(entity: HanimeDownloadEntity) {
        val args = HanimeDownloadWorker.Args.fromEntity(entity)
        scope.launch { downloadChannel.send(DownloadMsg.Resume(args)) }
    }

    /**
     * 停止下载任务
     */
    fun stopTask(entity: HanimeDownloadEntity) {
        val args = HanimeDownloadWorker.Args.fromEntity(entity)
        scope.launch { downloadChannel.send(DownloadMsg.Stop(args)) }
    }

    /**
     * 暂停所有正在下载和等待中的任务。
     *
     * 排队任务不在 [activeDownloads] 里，不能只对 UI 中状态为 Downloading 的行调用 [stopTask]：
     * 它们必须从 [waitingQueue] 一并移除并落库为 Paused，否则后续删除或单任务停止触发的
     * [processNext] 仍会把它们启动。整个操作作为一条消息串行执行，处理完成前不会推进队列。
     */
    fun pauseAll(entities: List<HanimeDownloadEntity>) {
        scope.launch { downloadChannel.send(DownloadMsg.PauseAll(entities)) }
    }

    /**
     * 删除下载任务
     */
    fun deleteTask(entity: HanimeDownloadEntity) {
        val args = HanimeDownloadWorker.Args.fromEntity(entity)
        scope.launch { downloadChannel.send(DownloadMsg.Delete(args)) }
    }

    /**
     * 处理等待队列中的下一个任务
     */
    private fun processNext() {
        Log.d(TAG, "processNext")
        while (activeDownloads.size < maxConcurrentDownloadCount && waitingQueue.isNotEmpty()) {
            val next = waitingQueue.removeFirst()
            launchDownload(next, redownload = false, waiting = false)
        }
    }

    /**
     * 在消息循环内一次性暂停全部可调度任务。
     *
     * [entities] 是 UI 当前看到的未完成任务，用于兜底暂停已经脱离调度表但仍处于
     * Downloading/Queued/Unknown 的记录。仅暂停这三种状态，不能把 Failed 改成 Paused。
     */
    private suspend fun pauseAllTasks(entities: List<HanimeDownloadEntity>) {
        val targets = linkedMapOf<String, HanimeDownloadWorker.Args>()
        val schedulableStates = setOf(
            DownloadState.Downloading,
            DownloadState.Queued,
            DownloadState.Unknown,
        )

        activeDownloads.forEach { [videoCode, args] -> targets[videoCode] = args }
        waitingQueue.forEach { args -> targets.putIfAbsent(args.videoCode, args) }
        entities.forEach { entity ->
            // UI 传来的状态可能已经过期：必须读数据库当前值并做条件更新，
            // 防止任务恰好完成时被旧快照覆盖成 Paused。
            val current = DatabaseRepo.HanimeDownload.find(entity.videoCode, entity.quality)
                ?: return@forEach
            if (current.state !in schedulableStates) return@forEach
            val updated = DatabaseRepo.HanimeDownload.updateStateIf(
                entity.videoCode,
                entity.quality,
                DownloadState.Paused,
                expectedState = current.state,
            )
            if (updated == 0) return@forEach
            targets.putIfAbsent(entity.videoCode, HanimeDownloadWorker.Args.fromEntity(entity))
        }

        // 先让所有登记失效并清空队列，再逐个取消 Worker。
        // 这样取消过程中完成的任务不会通过 finally 重新入队或触发 processNext 拉起其他任务。
        val activeCount = activeDownloads.size
        activeDownloads.keys.toList().forEach { deregister(it) }
        waitingQueue.clear()
        targets.values.forEach { args -> stopWork(args, DownloadState.Paused) }

        Log.i(TAG, "全部暂停完成：共处理 ${targets.size} 个可调度任务，其中活跃任务 $activeCount 个")
    }

    /**
     * 启动下载任务，采用 semaphore 限制并发数，并等待任务完成后自动释放许可
     */
    private fun launchDownload(
        args: HanimeDownloadWorker.Args,
        redownload: Boolean,
        waiting: Boolean,
        existingWorkId: String? = null,
    ) {
        // 占位路径（只入库不下载）不占用调度表
        val activationId: Long? = if (waiting) null else register(args)
        scope.launch {
            // 如果当前处于等待状态，则直接启动任务。目的就是为了添加到列表，但不下载
            if (waiting) {
                Log.d(TAG, "launchDownload (waiting): ${args.videoCode}")
                markQueued(args)
            } else {
                var fgsTimedOut = false
                try {
                    val finishedInfo = if (existingWorkId != null) {
                        Log.d(
                            TAG,
                            "launchDownload (adopt): ${args.videoCode}, workId=$existingWorkId"
                        )
                        awaitWorkCompletion(args.videoCode, existingWorkId)
                    } else {
                        semaphore.withPermit {
                            // 等待并发许可期间可能已被暂停、删除或由新一轮任务接管。
                            // 此时激活号已失效，不能在拿到许可后继续启动新的 Worker。
                            if (activationId == null || activationIds[args.videoCode] != activationId) {
                                Log.d(TAG, "任务等待并发许可期间已取消：${args.videoCode}")
                                return@withPermit null
                            }
                            Log.d(TAG, "launchDownload (start): ${args.videoCode}")
                            val workId = startWork(args, redownload)
                            Log.d(TAG, "WorkManager 已入队：videoCode=${args.videoCode}, workId=$workId, redownload=$redownload")
                            awaitWorkCompletion(args.videoCode, workId)
                        }
                    }
                    fgsTimedOut =
                        finishedInfo?.stopReason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT
                    if (fgsTimedOut) {
                        Log.w(
                            TAG,
                            "前台服务超时被系统停止：videoCode=${args.videoCode}, " +
                                    "workId=${finishedInfo?.id}, stopReason=${finishedInfo?.stopReason}"
                        )
                    }
                } catch (e: CancellationException) {
                    // 本协程被取消才真正向上抛（finally 仍会清理槽位）
                    currentCoroutineContext().ensureActive()
                    Log.e(TAG, "launchDownload 异常：${args.videoCode}", e)
                } catch (t: Throwable) {
                    // startWork / 等待过程中的意外异常不能让槽位永久泄漏
                    Log.e(TAG, "launchDownload 异常：${args.videoCode}", t)
                } finally {
                    // 只清理属于自己的登记：已被新一轮登记接管时，收尾与对账都由新一轮负责
                    val owned = activationId != null && unregister(args.videoCode, activationId)
                    Log.d(TAG, "launchDownload (end): ${args.videoCode}" + if (owned) "" else "（已由新一轮登记接管，不对账）")
                    if (owned) withContext(NonCancellable) {
                        val entity = DatabaseRepo.HanimeDownload.find(
                            args.videoCode, args.quality.orEmpty()
                        )
                        if (fgsTimedOut) {
                            // FGS 配额耗尽/超时后暂停任务并取消重试，避免立即再次启动前台服务
                            if (entity != null && (
                                        entity.state == DownloadState.Queued ||
                                        entity.state == DownloadState.Downloading ||
                                        entity.state == DownloadState.Unknown
                                        )
                            ) {
                                val paused = DatabaseRepo.HanimeDownload.finishState(
                                    args.videoCode,
                                    args.quality.orEmpty(),
                                    DownloadState.Paused,
                                    entity.downloadedLength,
                                    expectedState = entity.state,
                                )
                                Log.i(
                                    TAG,
                                    "前台服务超时，任务已置为暂停：videoCode=${args.videoCode}, " +
                                            "paused=$paused, state=${entity.state}"
                                )
                            }
                            anomalyRelaunchCounts.remove(args.videoCode)
                            cancelWorkForFgsTimeout(args.videoCode)
                        } else if (entity != null && (
                                    entity.state == DownloadState.Queued ||
                                    entity.state == DownloadState.Downloading ||
                                    entity.state == DownloadState.Unknown
                                    )
                        ) {
                            val count = anomalyRelaunchCounts.merge(args.videoCode, 1, Int::plus) ?: 1
                            if (count <= MAX_ANOMALY_RELAUNCH) {
                                Log.w(
                                    TAG,
                                    "任务异常终止（state=${entity.state}），重新入队：${args.videoCode} ($count/$MAX_ANOMALY_RELAUNCH)"
                                )
                                downloadChannel.trySend(DownloadMsg.Add(args, state = entity.state))
                            } else {
                                Log.e(TAG, "任务反复异常终止，标记为失败：${args.videoCode}")
                                anomalyRelaunchCounts.remove(args.videoCode)
                                DatabaseRepo.HanimeDownload.updateState(
                                    args.videoCode, args.quality.orEmpty(), DownloadState.Failed
                                )
                            }
                        } else {
                            anomalyRelaunchCounts.remove(args.videoCode)
                        }
                    }
                    downloadChannel.trySend(DownloadMsg.ProcessNext)
                }
            }
        }
    }

    /**
     * 开启下载任务
     */
    private suspend fun startWork(
        args: HanimeDownloadWorker.Args,
        redownload: Boolean = false,
        waiting: Boolean = false,
        delete: Boolean = false
    ): String {
        val request = HanimeDownloadWorker.build(constraintsRequired = !delete) {
            setInputData(
                workDataOf(
                    HanimeDownloadWorker.QUALITY to args.quality,
                    HanimeDownloadWorker.DOWNLOAD_URL to args.downloadUrl,
                    HanimeDownloadWorker.VIDEO_TYPE to args.videoType,
                    HanimeDownloadWorker.HANIME_NAME to args.hanimeName,
                    HanimeDownloadWorker.VIDEO_CODE to args.videoCode,
                    HanimeDownloadWorker.COVER_URL to args.coverUrl,
                    HanimeDownloadWorker.GROUP_ID to (args.groupId ?: HanimeDownloadWorker.NO_GROUP_ID),
                    HanimeDownloadWorker.REDOWNLOAD to redownload,
                    HanimeDownloadWorker.IN_WAITING_QUEUE to waiting,
                    HanimeDownloadWorker.DELETE to delete
                )
            )
        }
        // 删除需替换同名任务；普通启动/恢复用 KEEP，避免取消仍在运行的 Worker
        val policy = if (delete) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        workManager.beginUniqueWork(args.videoCode, policy, request).enqueue().await()
        val active = runSuspendCatching {
            findActiveWork(args.videoCode)
        }.onFailure {
            Log.w(TAG, "入队后查询任务失败：${args.videoCode}", it)
        }.getOrNull()
        if (active != null && active.id != request.id) {
            Log.i(
                TAG,
                "已有同名任务，接管而不是替换：videoCode=${args.videoCode}, " +
                        "workId=${active.id}, state=${active.state}"
            )
        }
        return (active?.id ?: request.id).toString()
    }

    /**
     * 停止任务：先写意图（[state]）再取消，并在 Worker 真正结束后再写一次。
     * Worker 被取消时的终态只在记录仍是"下载中"时写入，覆盖不了这里写下的意图；
     * 取消后补写一次，是因为 Worker 启动时会把状态置为"下载中"，它可能恰好抢在取消生效前写了这一笔。
     */
    private suspend fun stopWork(args: HanimeDownloadWorker.Args, state: DownloadState) {
        markState(args, state)
        runSuspendCatching {
            workManager.cancelUniqueWork(args.videoCode).await()
            awaitWorkerStopped(args.videoCode)
            Log.d(TAG, "stopWork (cancelUniqueWork)：${args.videoCode}")
        }.onFailure { t -> // 上述方法可能无法取消任务
            t.printStackTrace()
        }
        markState(args, state)
    }

    /** 等待该视频名下的 Worker 真正结束，避免它的收尾落到同名新任务启动之后；超时则不再等待 */
    private suspend fun awaitWorkerStopped(videoCode: String) {
        // 按次数计时，不受系统时间被修改的影响
        repeat((STOP_WAIT_TIMEOUT_MS / STOP_POLL_INTERVAL_MS).toInt()) {
            if (!HanimeDownloadWorker.isWorkerRunning(videoCode)) return
            delay(STOP_POLL_INTERVAL_MS.milliseconds)
        }
        if (HanimeDownloadWorker.isWorkerRunning(videoCode)) {
            Log.w(TAG, "等待旧 Worker 结束超时：$videoCode")
        }
    }

    /** 写入目标状态；已完成的任务不回退 */
    private suspend fun markState(args: HanimeDownloadWorker.Args, state: DownloadState) {
        val entity = DatabaseRepo.HanimeDownload.find(args.videoCode, args.quality.orEmpty()) ?: return
        if (entity.state != DownloadState.Finished) {
            DatabaseRepo.HanimeDownload.updateState(args.videoCode, args.quality.orEmpty(), state)
        }
    }

    private suspend fun markQueued(args: HanimeDownloadWorker.Args) {
        DatabaseRepo.HanimeDownload.updateState(
            args.videoCode, args.quality.orEmpty(), DownloadState.Queued
        )
    }

    private suspend fun enqueueWaitingWork(
        args: HanimeDownloadWorker.Args,
        redownload: Boolean = false
    ) {
        val entity = DatabaseRepo.HanimeDownload.find(args.videoCode, args.quality.orEmpty())
        if (entity == null) {
            Log.d(TAG, "入库占位 work 已入队（waiting=true）：videoCode=${args.videoCode}")
            startWork(args, redownload = redownload, waiting = true)
        } else {
            Log.d(TAG, "占位 work 无需创建（DB 已有记录），仅标记 Queued：videoCode=${args.videoCode}")
            DatabaseRepo.HanimeDownload.updateState(args.videoCode, args.quality.orEmpty(), DownloadState.Queued)
        }
    }

    /**
     * 删除下载任务
     *
     * 删除操作交给 WorkManager 处理
     */
    private suspend fun deleteWork(args: HanimeDownloadWorker.Args) = startWork(args, delete = true)

    /**
     * 等待指定 work 结束。
     *
     * 旧实现用 LiveData observeForever 按 workId 过滤 unique work 列表，存在两个问题：
     * 1. work 被 REPLACE（同名重新入队）或被清理后，旧的 workId 从 unique name
     *    列表里永远消失，观察者永远匹配不到，协程永久挂起，信号量许可和
     *    activeDownloads 槽位被永久占用（僵尸槽位），等待队列再也无法推进；
     * 2. 观察依赖 Room InvalidationTracker 的推送，一旦漏推同样挂死。
     *
     * 改为轮询 WorkManager 真值：任务结束（含 CANCELLED）或 workId 消失
     * （被替换/删除，原 work 不可能继续下载）都视为结束，不会永久挂起。
     */
    private suspend fun awaitWorkCompletion(videoCode: String, workId: String): WorkInfo? {
        while (true) {
            val infos = try {
                workManager.getWorkInfosForUniqueWork(videoCode).awaitFuture()
            } catch (e: CancellationException) {
                // 只有"本协程"被取消才向上抛；future 自身被取消（少见）
                // 在 JVM 上同样是 CancellationException，需区分，否则任务会脱离管理
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "awaitWorkCompletion future 被取消：$videoCode")
                null
            } catch (t: Throwable) {
                // 查询失败（瞬时 binder 异常等）不视为结束，下轮重试
                Log.w(TAG, "awaitWorkCompletion 查询失败：$videoCode, ${t.message}")
                null
            }
            if (infos != null) {
                val info = infos.firstOrNull { it.id.toString() == workId }
                if (info != null &&
                    info.stopReason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT
                ) {
                    // FGS 超时后 WorkManager 可能仍为 ENQUEUED，提前交给 finally 暂停并取消重试
                    Log.w(
                        TAG,
                        "任务被前台服务超时中断：$videoCode " +
                                "(state=${info.state}, stopReason=${info.stopReason})"
                    )
                    return info
                }
                if (info == null || info.state.isFinished) {
                    Log.d(
                        TAG,
                        "任务结束：$videoCode (state=${info?.state}, stopReason=${info?.stopReason})"
                    )
                    return info
                }
            }
            delay(WORK_COMPLETION_POLL_INTERVAL_MS.milliseconds)
        }
    }

    /** 当前仍在队列/执行中的任务 */
    private suspend fun findActiveWork(videoCode: String): WorkInfo? =
        workManager.getWorkInfosForUniqueWork(videoCode).awaitFuture()
            .lastOrNull { !it.state.isFinished }

    /** 取消 FGS 超时任务的自动重试 */
    private suspend fun cancelWorkForFgsTimeout(videoCode: String) {
        runSuspendCatching {
            workManager.cancelUniqueWork(videoCode).await()
        }.onFailure {
            Log.w(TAG, "取消失败任务的重试失败：$videoCode", it)
        }.onSuccess {
            Log.i(TAG, "已取消前台服务超时任务的重试：$videoCode")
        }
    }

    /**
     * 挂起等待 ListenableFuture 完成。
     *
     * 用 Futures.addCallback 而非 addListener+get()：
     * 回调只在 future 完成后触发、直接把值/异常传给协程，
     * 全程无任何潜在阻塞调用（IDE 也不会再报
     * "Possibly blocking call in non-blocking context"）。
     * 直接执行器下，回调运行在完成 future 的线程上。
     */
    private suspend fun <T> ListenableFuture<T>.awaitFuture(): T =
        suspendCancellableCoroutine { cont ->
            Futures.addCallback(
                this,
                object : FutureCallback<T> {
                    override fun onSuccess(result: T) {
                        cont.resume(result)
                    }

                    override fun onFailure(t: Throwable) {
                        cont.resumeWithException(t)
                    }
                },
            ) { it.run() }
            cont.invokeOnCancellation { cancel(false) }
        }
}
