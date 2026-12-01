package com.yenaly.han1meviewer.worker

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import androidx.core.net.toFile
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.Firebase
import com.google.firebase.crashlytics.crashlytics
import com.yenaly.han1meviewer.constant.EMPTY_STRING
import com.yenaly.han1meviewer.constant.FILE_PROVIDER_AUTHORITY
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.constant.UPDATE_NOTIFICATION_CHANNEL
import com.yenaly.han1meviewer.logic.model.github.Latest
import com.yenaly.han1meviewer.logic.network.HUpdater
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.logic.network.installApkPackage
import com.yenaly.han1meviewer.util.net.runSuspendCatching
import com.yenaly.han1meviewer.logic.network.updateFile
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import java.util.Locale
import kotlin.random.Random

/**
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2024/03/22 022 21:27
 */
@HiltWorker
class HUpdateWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams), WorkerMixin {
    companion object {
        const val TAG = "HUpdateWorker"

        const val DOWNLOAD_LINK = "download_link"
        const val NODE_ID = "node_id"
        const val UPDATE_APK = "update_apk"

        /**
         * This function is used to enqueue a download task
         */
        fun enqueue(context: Context, latest: Latest) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val data = workDataOf(
                DOWNLOAD_LINK to latest.downloadLink,
                NODE_ID to latest.nodeId,
            )
            val req = OneTimeWorkRequestBuilder<HUpdateWorker>()
                .addTag(TAG)
                .setConstraints(constraints)
                .setInputData(data)
                .build()
            WorkManager.getInstance(context)
                .beginUniqueWork(TAG, ExistingWorkPolicy.REPLACE, req)
                .enqueue()
        }

        /**
         * This function is used to collect the output of the download task
         */
        suspend fun collectOutput(context: Context) = WorkManager.getInstance(context)
            .getWorkInfosByTagFlow(TAG)
            .collect { workInfos ->
                // 只有一個！
                val workInfo = workInfos.firstOrNull()
                workInfo?.let {
                    when (it.state) {
                        WorkInfo.State.SUCCEEDED -> {
                            val apkPath = it.outputData.getString(UPDATE_APK)
                            val file = apkPath?.toUri()?.toFile()
                            file?.let { context.installApkPackage(file) }
                        }

                        WorkInfo.State.FAILED -> {
                            GlobalToasts.show(context.getString(R.string.update_failed), level = GlobalToasts.ToastLevel.ERROR)
                        }

                        else -> Unit
                    }
                }
            }
    }

    private val notificationManager = NotificationManagerCompat.from(context)

    private val downloadLink by inputData(DOWNLOAD_LINK, EMPTY_STRING)
    private val nodeId by inputData(NODE_ID, EMPTY_STRING)
    private val downloadId = Random.nextInt()

    override suspend fun doWork(): Result {
        val foregroundInfo = createForegroundInfo()
        setForeground(foregroundInfo)
        showDownloadNotification()
        with(HUpdater) {
            val file = context.updateFile.apply { delete() }
            val inject = runSuspendCatching {
                file.injectUpdate(downloadLink) { progress, fileSize, downloadedSize ->
                    updateNotification(progress, fileSize, downloadedSize)
                }
            }
            val error = inject.exceptionOrNull()
            if (error == null) {
                val outputData = workDataOf(UPDATE_APK to file.toUri().toString())
                AppDataStore.settings.update { it.copy(update = it.update.copy(nodeId = nodeId)) }
                cancelDownloadNotification()
                showInstallNotification(file)
                return Result.success(outputData)
            }

            // 具体原因（限额耗尽/密钥失效/Artifact 过期/网络异常）已经有明确分类：
            // 日志与 Crashlytics 里保留完整诊断（状态码 + 响应体片段），
            // 通告栏里只放翻译好的具体原因
            error.printStackTrace()
            val diagnostic = HUpdater.errorDetail(error)
            Firebase.crashlytics.recordException(
                if (diagnostic != null) IllegalStateException(diagnostic, error) else error
            )
            file.delete()
            cancelDownloadNotification()
            showFailureNotification(error)
            return Result.failure()
        }
    }

    private fun createNotification(progress: Int = 0, fileSizeMB: String = "0", downloadedSizeMB: String = "0", isPending: Boolean = true): Notification {
        return NotificationCompat.Builder(context, UPDATE_NOTIFICATION_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher_new)
            .setOngoing(true)
            .setContentTitle(
                context.getString(
                    R.string.downloading_update_percent, progress
                ) + " ($downloadedSizeMB MB / $fileSizeMB MB)"
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setProgress(100, progress, isPending)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun showDownloadNotification() {
        notificationManager.notify(downloadId, createNotification(isPending = true))
    }

    private var lastNotifyTime = 0L  // 节流，通知更新太快Android会抛异常
    @SuppressLint("MissingPermission")
    private fun updateNotification(progress: Int, fileSize: Long, downloadedSize: Long) {
        val now = System.currentTimeMillis()
        if (progress == 100 || now - lastNotifyTime > 1000) {
            lastNotifyTime = now
            val fileSizeMB = String.format(Locale.US, "%.2f", fileSize.toDouble() / (1024 * 1024))
            val downloadedSizeMB = String.format(Locale.US, "%.2f", downloadedSize.toDouble() / (1024 * 1024))
            notificationManager.notify(
                downloadId,
                createNotification(
                    progress,
                    fileSizeMB,
                    downloadedSizeMB,
                    false
                )
            )
        }
    }

    private fun createForegroundInfo(progress: Int = 0): ForegroundInfo {
        return ForegroundInfo(
            downloadId,
            createNotification(progress, isPending = true),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else 0
        )
    }

    private fun cancelDownloadNotification() {
        notificationManager.cancel(downloadId)
    }

    @SuppressLint("MissingPermission")
    private fun showInstallNotification(file: File) {
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            val uri = FileProvider.getUriForFile(
                context,
                FILE_PROVIDER_AUTHORITY,
                file
            )
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, 0, installIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, UPDATE_NOTIFICATION_CHANNEL)
            .setContentTitle(context.getString(R.string.download_complete))
            .setContentText(context.getString(R.string.click_to_install_update))
            .setSmallIcon(R.mipmap.ic_launcher_new)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(
                NotificationCompat.Action.Builder(
                    R.mipmap.ic_launcher_new,
                    context.getString(R.string.install),
                    pendingIntent
                ).build()
            )
            .build()
        notificationManager.notify(downloadId + 1, notification)
    }

    @SuppressLint("MissingPermission")
    private fun showFailureNotification(error: Throwable? = null) {
        // 优先展示分类后的具体原因（限额耗尽 / 密钥失效 / 网络异常…），
        // 没有分类信息时才退回通用文案
        val reason = HUpdater.errorMessage(error)?.takeIf { it.isNotBlank() }
        val notification = NotificationCompat.Builder(context, UPDATE_NOTIFICATION_CHANNEL)
            .setContentTitle(context.getString(R.string.update_download_failed))
            .setContentText(
                reason ?: error?.localizedMessage?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.update_download_failed_unknown)
            )
            .setSmallIcon(R.mipmap.ic_launcher_new)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        notificationManager.notify(downloadId + 2, notification)
    }
}
