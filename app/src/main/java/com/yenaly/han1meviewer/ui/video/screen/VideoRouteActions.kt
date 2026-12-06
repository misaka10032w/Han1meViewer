package com.yenaly.han1meviewer.ui.video.screen

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.core.net.toUri
import com.yenaly.han1meviewer.constant.FirebaseConstants
import com.yenaly.han1meviewer.logic.model.HAdvancedSearch
import com.yenaly.han1meviewer.logic.cache.HCacheManager
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.util.getHanimeVideoDownloadLink
import com.yenaly.han1meviewer.util.getHanimeVideoLink
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.logic.model.SearchOption
import com.yenaly.han1meviewer.logic.state.DownloadState
import com.yenaly.han1meviewer.ui.activity.MainActivity
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.navigation.SearchRoute
import com.yenaly.han1meviewer.ui.video.viewmodel.VideoViewModel
import com.yenaly.han1meviewer.util.analytics.HAnalytics
import com.yenaly.han1meviewer.util.ext.browse
import com.yenaly.han1meviewer.util.clip.copyToClipboard
import com.yenaly.han1meviewer.util.file.SafFileManager
import com.yenaly.han1meviewer.util.net.requestPostNotificationPermission
import com.yenaly.han1meviewer.worker.HanimeDownloadManager
import com.yenaly.han1meviewer.worker.HanimeDownloadWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.Serializable
import kotlin.collections.get

private const val TAG = "HanimeDownload"

class VideoRouteActions(
    private val context: Context,
    private val scope: CoroutineScope,
    private val viewModel: VideoViewModel,
    private val videoCode: String,
    private val genres: List<SearchOption>,
    private val requestStoragePermission: (
        onGranted: () -> Unit,
        onDenied: () -> Unit,
        onPermanentlyDenied: () -> Unit,
    ) -> Unit,
    private val onPendingDownloadPromptChange: (DownloadPromptState?) -> Unit,
    private val getCheckedQuality: () -> String?,
    private val setCheckedQuality: (String?) -> Unit,
    /**
     * 播放器当前清晰度的直链（外部播放器用）。
     *
     * 取的是用户正在看的清晰度/版本，而不是下载时选中的那一档；播放器未就绪时为 null。
     */
    private val getCurrentVideoUrl: () -> String?,
    private val onStoragePermissionDenied: () -> Unit,
    private val onRequestUnsubscribeConfirm: (HanimeVideo.Artist) -> Unit,
    private val onRequestDownloadPermissionSettings: () -> Unit,
) {
    fun openArtistSearch(artist: HanimeVideo.Artist) {
        val searchKey = genres.firstOrNull { option ->
            option.lang?.let { lang ->
                artist.genre == lang.zhrCN ||
                        artist.genre == lang.zhrTW ||
                        artist.genre == lang.en
            } == true
        }?.searchKey ?: ""
        val map = buildMap<HAdvancedSearch, Serializable> {
            put(HAdvancedSearch.QUERY, artist.name)
            if (searchKey.isNotEmpty() && !Preferences.searchArtistIgnoreVideoType) {
                put(HAdvancedSearch.GENRE, searchKey)
            }
        }
        val bundleMap = HashMap<String, Serializable>().apply {
            map.forEach { (key, value) -> put(key.name, value) }
        }
        val routeMap = bundleMap.mapValues { it.value.toString() }
        (context as? MainActivity)?.navigator?.navigateSafely(
            SearchRoute(query = artist.name, advancedSearchJson = Json.encodeToString(routeMap))
        )
    }

    fun openTagSearch(tag: String) {
        (context as? MainActivity)?.navigator?.navigateSafely(SearchRoute(query = tag))
    }

    fun toggleArtistSubscription(artist: HanimeVideo.Artist) {
        val post = artist.post ?: return
        if (!Preferences.isAlreadyLogin) {
            GlobalToasts.show(context.getString(R.string.login_first), level = GlobalToasts.ToastLevel.WARNING)
            return
        }
        if (artist.isSubscribed) {
            onRequestUnsubscribeConfirm(artist)
        } else {
            viewModel.subscribeArtist(post.userId, post.artistId)
        }
    }

    fun confirmUnsubscribe(artist: HanimeVideo.Artist) {
        val post = artist.post ?: return
        viewModel.unsubscribeArtist(post.userId, post.artistId)
    }

    fun toggleFavorite(video: HanimeVideo) {
        if (!Preferences.isAlreadyLogin) {
            GlobalToasts.show(context.getString(R.string.login_first), level = GlobalToasts.ToastLevel.WARNING)
            return
        }
        if (video.isFav) {
            viewModel.removeFromFavVideo(videoCode, video.currentUserId)
        } else {
            viewModel.addToFavVideo(videoCode, video.currentUserId)
        }
    }

    fun rateVideo(video: HanimeVideo, isPositive: Boolean) {
        if (!Preferences.isAlreadyLogin) {
            GlobalToasts.show(context.getString(R.string.login_first), level = GlobalToasts.ToastLevel.WARNING)
            return
        }
        viewModel.rateVideo(videoCode, video, isPositive)
    }

    fun updateMyListSelection(
        myList: HanimeVideo.MyList?,
        selectedStates: List<Boolean>,
    ) {
        if (!Preferences.isAlreadyLogin || myList == null || myList.myListInfo.isEmpty()) {
            GlobalToasts.show(context.getString(R.string.login_first), level = GlobalToasts.ToastLevel.WARNING)
            return
        }
        myList.myListInfo.forEachIndexed { index, info ->
            val newChecked = selectedStates.getOrNull(index) ?: return@forEachIndexed
            if (info.isSelected != newChecked) {
                viewModel.modifyMyList(
                    listCode = info.code,
                    videoCode = videoCode,
                    isChecked = newChecked,
                    position = index,
                )
            }
        }
    }

    fun openIntroductionLink(link: String) {
        try {
            context.browse(link)
        } catch (_: Exception) {
            link.copyToClipboard()
            GlobalToasts.show(context.getString(R.string.copy_to_clipboard), level = GlobalToasts.ToastLevel.INFO)
        }
    }

    fun openOriginalComic(comicLink: String) {
        try {
            context.browse(comicLink)
        } catch (_: Exception) {
            GlobalToasts.show(context.getString(R.string.fault_prompt), level = GlobalToasts.ToastLevel.ERROR)
        }
    }

    fun openVideoWebPage() {
        context.browse(getHanimeVideoLink(videoCode))
    }

    /**
     * 用外部播放器打开当前播放源的视频直链。
     *
     * 直链在点击时才读取：用户可能刚切换过清晰度或版本，控制器里的当前源才是要交出去的
     * 那一个。用系统选择器而不是直接 startActivity，避免「外部播放器」被默认交给浏览器；
     * 设备上没有任何能处理视频的应用时给个提示，不做静默失败。
     */
    fun openVideoInExternalPlayer() {
        val url = getCurrentVideoUrl()
        if (url.isNullOrBlank()) {
            GlobalToasts.show(
                context.getString(R.string.no_video_links_found),
                level = GlobalToasts.ToastLevel.WARNING,
            )
            return
        }
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(url.toUri(), "video/*")
        }
        try {
            context.startActivity(
                Intent.createChooser(view, context.getString(R.string.ext_player))
            )
        } catch (_: ActivityNotFoundException) {
            GlobalToasts.show(
                context.getString(R.string.action_not_support),
                level = GlobalToasts.ToastLevel.WARNING,
            )
        }
    }

    fun openOfficialDownloadPage() {
        context.browse(getHanimeVideoDownloadLink(videoCode))
    }

    fun startDownloadFlow(videoData: HanimeVideo) {
        if (videoData.videoUrls.isEmpty()) {
            GlobalToasts.show(context.getString(R.string.no_video_links_found), level = GlobalToasts.ToastLevel.WARNING)
            return
        }
        requestStoragePermission(
            {
                scope.launch {
                    val downloaded = viewModel.findDownloadedHanime(videoCode)
                    val newQuality = getCheckedQuality() ?: return@launch
                    onPendingDownloadPromptChange(
                        DownloadPromptState(newQuality = newQuality, oldQuality = downloaded?.quality)
                    )
                }
            },
            {
                GlobalToasts.show(context.getString(R.string.storage_permission_denied_toast), level = GlobalToasts.ToastLevel.WARNING)
                onStoragePermissionDenied()
            },
            { openDownloadPermissionSettings() },
        )
    }

    fun confirmPendingDownload(
        videoData: HanimeVideo,
        pendingDownloadPrompt: DownloadPromptState?,
        autoGroupName: String? = null,
    ) {
        val redownload = pendingDownloadPrompt?.oldQuality != null
        onPendingDownloadPromptChange(null)
        scope.launch {
            enqueueDownloadWork(
                videoData = videoData,
                redownload = redownload,
                autoGroupName = autoGroupName,
            )
        }
    }

    private suspend fun enqueueDownloadWork(
        videoData: HanimeVideo,
        redownload: Boolean = false,
        autoGroupName: String? = null,
    ) {
        // 重下载要先删旧目录再入队，SAF 删除可能要几秒。整段放进不可取消的块：
        // 用户中途退出页面，也不能停在"旧的已删、新的没入队"的状态。
        if (redownload) {
            withContext(NonCancellable) {
                doEnqueueDownloadWork(videoData, redownload = true, autoGroupName)
            }
        } else {
            doEnqueueDownloadWork(videoData, redownload = false, autoGroupName)
        }
    }

    private suspend fun doEnqueueDownloadWork(
        videoData: HanimeVideo,
        redownload: Boolean,
        autoGroupName: String?,
    ) {
        Log.d(
            TAG,
            "▶ 确认下载：videoCode=${videoCode}, quality=${getCheckedQuality()}, " +
                    "redownload=$redownload, autoGroup=${autoGroupName ?: "无"}"
        )
        context.requestPostNotificationPermission()
        val quality = getCheckedQuality()
        // 注意顺序：先入队并提示，再后台补写 info.json。
        // info.json 的 SAF 写入可能很慢（如 DownloadsProvider，数秒），
        // 若放在 addTask 之前：toast 迟迟不出现，且用户在 toast 前退出
        // 播放页会取消整个协程，任务根本不会加入队列。
        // 重下载的"删旧目录"是例外，必须早于入队；整段流程已包在不可取消的块里。
        val autoGroup = autoGroupName?.let { resolveAutoGroup(videoData, it) }
        Log.d(
            TAG,
            "分组解析完成：videoCode=${videoCode}, groupId=${autoGroup?.id ?: "不分组"}"
        )
        autoGroup?.createdName?.let { name ->
            GlobalToasts.show(
                context.getString(R.string.download_auto_group_created, name),
                level = GlobalToasts.ToastLevel.SUCCESS,
            )
        }
        if (redownload) {
            // 先清掉旧目录和旧记录再入队：入队后会补写 info.json，删除若放在入队之后会把它一并删掉
            withContext(Dispatchers.IO) {
                SafFileManager.deleteDownloadVideoFolder(context, videoCode)
                DatabaseRepo.HanimeDownload.delete(videoCode)
            }
            Log.d(TAG, "旧下载已清除，准备重新下载：videoCode=$videoCode")
        }
        HanimeDownloadManager.addTask(
            HanimeDownloadWorker.Args(
                quality = quality,
                downloadUrl = videoData.videoUrls[quality]?.link,
                videoType = videoData.videoUrls[quality]?.suffix,
                hanimeName = videoData.title,
                videoCode = videoCode,
                coverUrl = videoData.coverUrl,
                groupId = autoGroup?.id,
            ),
            redownload = redownload,
        )
        Log.d(TAG, "已提交下载队列（addTask）：videoCode=${videoCode}, quality=$quality")
        // 占位入库：让任务立刻出现在下载列表（列表读 DB，而 Worker 要先完成
        // 慢速 SAF 目录走建/探长才会入库，期间可能长达十几秒）。
        // length=0 的占位由 Worker 的"长度补全"分支补全真实值。
        if (DatabaseRepo.HanimeDownload.find(videoCode, quality.orEmpty()) == null) {
            DatabaseRepo.HanimeDownload.insert(
                HanimeDownloadEntity(
                    groupId = autoGroup?.id ?: DownloadGroupEntity.DEFAULT_GROUP_ID,
                    coverUrl = videoData.coverUrl,
                    coverUri = null,
                    title = videoData.title,
                    addDate = System.currentTimeMillis(),
                    videoCode = videoCode,
                    videoUri = "",
                    quality = quality.orEmpty(),
                    videoUrl = videoData.videoUrls[quality]?.link.orEmpty(),
                    length = 0,
                    downloadedLength = 0,
                    state = DownloadState.Unknown,
                )
            )
            Log.d(TAG, "占位实体已入库（length 待 Worker 补全）：videoCode=${videoCode}")
        }
        // 下载启动埋点
        HAnalytics.logEvent(
            FirebaseConstants.EVENT_DOWNLOAD_START,
            FirebaseConstants.PARAM_VIDEO_CODE to videoCode,
            FirebaseConstants.PARAM_QUALITY to quality,
            FirebaseConstants.PARAM_REDOWNLOAD to redownload,
        )
        GlobalToasts.show(
            context.getString(R.string.added_to_download_queue),
            level = GlobalToasts.ToastLevel.SUCCESS,
        )
        // 后台补写 info.json（应用级作用域，页面退出不影响）
        HCacheManager.saveHanimeVideoInfoDetached(context, videoCode, videoData)
    }

    private data class ResolvedGroup(val id: Int, val createdName: String?)

    /**
     * 解析自动分组：已有同名分组则复用，否则新建。
     *
     * @return 目标分组；分组名为空白时返回 null（即不自动分组）
     */
    private suspend fun resolveAutoGroup(videoData: HanimeVideo, name: String): ResolvedGroup? =
        withContext(Dispatchers.IO) {
            val groupName = name.trim().takeIf { it.isNotEmpty() }
                ?: return@withContext null
            val existing = DatabaseRepo.HanimeDownload.findGroupByName(groupName)
            val groupId = existing?.id
                ?: DatabaseRepo.HanimeDownload.createNewGroup(groupName).toInt()
            moveUngroupedSeriesToGroup(videoData, groupId)
            ResolvedGroup(id = groupId, createdName = groupName.takeIf { existing == null })
        }

    /**
     * 把同系列中仍处于默认分组（未分组）的影片一并归入目标分组。
     * 用户手动分过组的影片保持原位。
     */
    private suspend fun moveUngroupedSeriesToGroup(videoData: HanimeVideo, groupId: Int) {
        val seriesCodes = videoData.playlist?.video?.map { it.videoCode }.orEmpty()
        seriesCodes.forEach { videoCode ->
            val entity = DatabaseRepo.HanimeDownload.find(videoCode) ?: return@forEach
            if (entity.groupId != DownloadGroupEntity.DEFAULT_GROUP_ID) return@forEach
            DatabaseRepo.HanimeDownload.updateVideoGroup(videoCode, groupId)
        }
    }

    fun openDownloadPermissionSettings() {
        onRequestDownloadPermissionSettings()
    }

    fun goToDownloadPermissionSettings() {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:${context.packageName}".toUri()
        })
    }
}
