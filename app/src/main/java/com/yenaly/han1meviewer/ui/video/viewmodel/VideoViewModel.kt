package com.yenaly.han1meviewer.ui.video.viewmodel

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.analytics.FirebaseAnalytics
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.constant.FirebaseConstants
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.cache.HCacheManager
import com.yenaly.han1meviewer.logic.entity.CheckInRecordEntity
import com.yenaly.han1meviewer.logic.entity.HKeyframeEntity
import com.yenaly.han1meviewer.logic.entity.WatchHistoryEntity
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.model.HanimeResolution
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.util.text.TagLocalizer
import com.yenaly.han1meviewer.util.analytics.HAnalytics
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.abs

/**
 * 播放页。页面级状态在 [videoHostUiStateFlow]，播放器内部状态由 HanimePlayerController 持有；
 * 写操作的结果只通过 [effects] 发给页面一次性消费。
 */
@HiltViewModel
class VideoViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appSession: AppSession,
) : ViewModel() {

    data class IntroScrollState(
        val firstVisibleItemIndex: Int = 0,
        val firstVisibleItemScrollOffset: Int = 0,
    )

    data class VideoHostUiState(
        val selectedTabIndex: Int = 0,
        val isAppBarExpanded: Boolean = true,
        val isInPipMode: Boolean = false,
        // 相关影片在别处展示时（独立标签页开关开启，或平板横屏分栏布局），简介底部不显示相关列表
        val hideRelatedInIntro: Boolean = false,
    )

    /** 按 videoCode 记录的简介页 UI 状态：系列列表与简介列表的位置。 */
    private data class VideoIntroUiState(
        val playlistFirstVisibleIndex: Int? = null,
        val reverseSeriesOrder: Boolean = false,
        val scrollState: IntroScrollState = IntroScrollState(),
    )

    companion object {
        /** 侧车字段以该分隔符记录来源影片 code */
        private const val SELF_SIDE_DISH_SEPARATOR = "\u001E"
        /**
         * 最小的 HKeyframe 保存間隔，暫定 5s
         */
        const val MIN_H_KEYFRAME_SAVE_INTERVAL = 5_000 // ms
    }

    private val videoIntroUiStateMap = mutableMapOf<String, VideoIntroUiState>()

    private val _hanimeVideoStateFlow =
        MutableStateFlow<PageState<HanimeVideo>>(PageState.Loading)
    val hanimeVideoStateFlow = _hanimeVideoStateFlow.asStateFlow()

    private val _hanimeVideoFlow = MutableStateFlow<HanimeVideo?>(null)
    val hanimeVideoFlow = _hanimeVideoFlow.asStateFlow()

    private val _videoHostUiStateFlow = MutableStateFlow(VideoHostUiState())
    val videoHostUiStateFlow = _videoHostUiStateFlow.asStateFlow()

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<UiEffect> = _effects.asSharedFlow()

    val settings: StateFlow<AppSettings> = AppDataStore.settings.state

    // ---------- 简介页各弹层里的设置写入：界面只传值 ----------

    fun setDownloadAutoGroup(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(download = it.download.copy(autoGroup = enabled)) }

    fun setGroupNameFromSeriesName(value: Boolean) =
        AppDataStore.settings.set { it.copy(download = it.download.copy(groupNameFromSeriesName = value)) }

    fun setGroupNameTraditional(value: Boolean?) =
        AppDataStore.settings.set { it.copy(download = it.download.copy(groupNameTraditional = value)) }

    fun setAutoPlayNext(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(player = it.player.copy(autoPlayNext = enabled)) }

    fun setReverseSeriesOrder(reverse: Boolean) =
        AppDataStore.settings.set { it.copy(player = it.player.copy(reverseSeriesOrder = reverse)) }

    /**
     * 评论数角标独立成流：评论数据在进场后异步到达，若放在
     * [VideoHostUiState] 里会让整个播放页宿主随之重组（播放器子树等），
     * 只有 tabs 需要消费它。
     */
    private val _commentBadgeCount = MutableStateFlow(0)
    val commentBadgeCount = _commentBadgeCount.asStateFlow()

    /**
     * 同系列影片已歸入的分組 id，作為下載時分組名的推薦項。
     *
     * 同系列任意一集在非預設分組中時推薦該分組，否則為 null。
     */
    val recommendedGroupId: StateFlow<Int?> =
        hanimeVideoFlow
            .map { video -> video?.playlist?.video?.map { it.videoCode }.orEmpty() }
            .distinctUntilChanged()
            .map { videoCodes ->
                if (videoCodes.isEmpty()) null
                else DatabaseRepo.HanimeDownload.findGroupIdOfSeries(videoCodes)
            }
            .flowOn(Dispatchers.IO)
            .catch { e -> e.printStackTrace() }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = null,
            )

    /**
     * 已下載分組列表，供下載時自動分組選擇（複用/挑選已有分組）使用。
     */
    val downloadGroups: StateFlow<List<DownloadGroupEntity>> =
        DatabaseRepo.HanimeDownload.getAllGroups()
            .flowOn(Dispatchers.IO)
            .catch { e -> e.printStackTrace() }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList(),
            )

    fun getPlaylistFirstVisibleIndex(videoCode: String, reverse: Boolean): Int? {
        return videoIntroUiStateMap[videoCode]
            ?.takeIf { it.reverseSeriesOrder == reverse }
            ?.playlistFirstVisibleIndex
    }

    fun setPlaylistFirstVisibleIndex(videoCode: String, reverse: Boolean, index: Int) {
        updateVideoIntroUiState(videoCode) {
            copy(playlistFirstVisibleIndex = index, reverseSeriesOrder = reverse)
        }
    }

    fun getIntroScrollState(videoCode: String): IntroScrollState {
        return videoIntroUiStateMap[videoCode]?.scrollState ?: IntroScrollState()
    }

    fun setIntroScrollState(
        videoCode: String,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
    ) {
        updateVideoIntroUiState(videoCode) {
            copy(
                scrollState = IntroScrollState(
                    firstVisibleItemIndex = firstVisibleItemIndex,
                    firstVisibleItemScrollOffset = firstVisibleItemScrollOffset,
                )
            )
        }
    }

    private inline fun updateVideoIntroUiState(
        videoCode: String,
        transform: VideoIntroUiState.() -> VideoIntroUiState,
    ) {
        val current = videoIntroUiStateMap[videoCode] ?: VideoIntroUiState()
        videoIntroUiStateMap[videoCode] = current.transform()
    }

    val isAppBarExpanded: Boolean
        get() = _videoHostUiStateFlow.value.isAppBarExpanded

    fun setAppBarExpanded(isExpanded: Boolean) {
        _videoHostUiStateFlow.update { it.copy(isAppBarExpanded = isExpanded) }
    }

    fun setSelectedTabIndex(selectedTabIndex: Int) {
        _videoHostUiStateFlow.update { it.copy(selectedTabIndex = selectedTabIndex) }
    }

    fun setHideRelatedInIntro(hide: Boolean) {
        _videoHostUiStateFlow.update { it.copy(hideRelatedInIntro = hide) }
    }

    fun setCommentBadgeCount(commentBadgeCount: Int) {
        _commentBadgeCount.value = commentBadgeCount
    }

    fun setPipMode(isInPipMode: Boolean, videoCode: String) {
        _videoHostUiStateFlow.update { it.copy(isInPipMode = isInPipMode) }
        // 画中画使用埋点（只在进入时记录，避免退出时重复）
        if (isInPipMode) {
            HAnalytics.logEvent(
                FirebaseConstants.EVENT_VIDEO_PIP,
                FirebaseConstants.PARAM_VIDEO_CODE to videoCode,
            )
        }
    }

    fun resolveTagSearchKey(tag: String): String = TagLocalizer.resolveSearchKey(tag)

    private fun HanimeVideo.withLocalizedLabels(): HanimeVideo {
        return copy(
            tags = TagLocalizer.localizeTags(tags),
            artist = artist?.copy(genre = TagLocalizer.localizeTag(artist.genre)),
        )
    }

    fun buildLocalPlayInfo(localPath: String? = null): HanimeVideo {
        val resolution = HanimeResolution()
        resolution.parseResolution(
            HanimeResolution.RES_1080P,
            resLink = localPath?:"",
            type = "video/mp4"
        )
        return HanimeVideo(
            title = "",
            coverUrl = "",
            chineseTitle = localPath?.toUri()?.lastPathSegment,
            introduction = "",
            uploadTime = null,
            views = "0",
            videoUrls = resolution.toResolutionLinkMap(),
            tags = emptyList(),
        )
    }

    private fun isFromDownload(videoCode: String, localUri: String?) =
        videoCode == "-1" || localUri != null

    private var loadVideoJob: Job? = null
    private var currentVideoCode: String? = null

    fun getHanimeVideo(videoCode: String, localUri: String? = null) {
        // 取消上一次未完成的加载，旧响应晚到也不会覆盖当前视频
        loadVideoJob?.cancel()
        currentVideoCode = videoCode
        if (videoCode == "-1") {
            val localPlayInfo = buildLocalPlayInfo(localUri)
            _hanimeVideoStateFlow.value = PageState.Success(localPlayInfo)
            _hanimeVideoFlow.value = localPlayInfo
            return
        }
        val fromDownload = isFromDownload(videoCode, localUri)
        // 观看影片埋点：使用 GA4 标准 view_item 事件
        HAnalytics.logEvent(
            FirebaseAnalytics.Event.VIEW_ITEM,
            FirebaseAnalytics.Param.ITEM_ID to videoCode,
            FirebaseConstants.PARAM_VIDEO_CODE to videoCode,
            FirebaseConstants.PARAM_FROM_DOWNLOAD to fromDownload,
            FirebaseConstants.PARAM_IS_LOCAL to (localUri != null),
        )
        _hanimeVideoStateFlow.value = PageState.Loading
        loadVideoJob = viewModelScope.launch {
            val flow = if (fromDownload) {
                HCacheManager.loadHanimeVideoInfo(context, videoCode).map { hv ->
                    if (hv == null) {
                        PageState.Empty
                    } else {
                        PageState.Success(hv)
                    }
                }
            } else {
                NetworkRepo.getHanimeVideo(videoCode)
            }
            flow.collect { state ->
                if (videoCode != currentVideoCode) return@collect
                val emitState = when {
                    localUri != null && state is PageState.Success -> {
                        val resolution = HanimeResolution()
                        resolution.parseResolution(
                            HanimeResolution.RES_1080P,
                            resLink = localUri,
                            type = "video/mp4"
                        )
                        PageState.Success(
                            // 本地檔案只有下載時選中的那一個版本，不展示版本切換入口
                            state.info.copy(
                                videoUrls = resolution.toResolutionLinkMap(),
                                versions = emptyList(),
                                currentVersionKey = null,
                            ).withLocalizedLabels()
                        )
                    }

                    state is PageState.Success -> {
                        PageState.Success(state.info.withLocalizedLabels())
                    }

                    else -> state
                }
                _hanimeVideoStateFlow.value = emitState
                if (emitState is PageState.Success) {
                    _hanimeVideoFlow.update { emitState.info }
                    appSession.updateCsrfToken(emitState.info.csrfToken)
                }
            }
        }
    }

    /**
     * 切換同一影片的版本（例如「通常版 / 全裸版」，站點 `#variation-switcher-bar`）。
     *
     * 只把 [HanimeVideo.videoUrls] 換成該版本的連結映射：頁面監聽到變化後讓播放器換源
     * （保留進度），下載也隨之取得當前版本的連結。其餘頁面資料不變，
     * 因此不經 [hanimeVideoStateFlow] 重發，避免頁面把它當成重新載入而重置播放器。
     */
    fun switchVersion(key: String) {
        val fromKey = _hanimeVideoFlow.value?.currentVersionKey ?: return
        if (fromKey == key) return
        val switched = _hanimeVideoFlow.updateAndGet { current ->
            val version = current?.versions?.firstOrNull { it.key == key }
                ?: return@updateAndGet current
            current.copy(videoUrls = version.videoUrls, currentVersionKey = key)
        }
        if (switched?.currentVersionKey != key) return
        HAnalytics.logEvent(
            FirebaseConstants.EVENT_VIDEO_VERSION_SWITCH,
            FirebaseConstants.PARAM_VIDEO_CODE to currentVideoCode,
            FirebaseConstants.PARAM_FROM_VIDEO_VERSION to fromKey,
            FirebaseConstants.PARAM_VIDEO_VERSION to key,
        )
    }

    fun addToFavVideo(
        videoCode: String,
        currentUserId: String?,
    ) = modifyFavVideoInternal(videoCode, likeStatus = false, currentUserId)

    fun removeFromFavVideo(
        videoCode: String,
        currentUserId: String?,
    ) = modifyFavVideoInternal(videoCode, likeStatus = true, currentUserId)

    private fun modifyFavVideoInternal(
        videoCode: String,
        likeStatus: Boolean,
        currentUserId: String?,
    ) {
        viewModelScope.launch {
            NetworkRepo.addToMyFavVideo(
                videoCode, likeStatus, currentUserId, appSession.csrfToken.value
            ).collect { state ->
                // 收藏/取消收藏埋点：GA4 标准 add_to_wishlist / remove_from_wishlist 事件
                val event = if (likeStatus) {
                    // SDK 无 REMOVE_FROM_WISHLIST 常量，使用 GA4 标准事件名
                    "remove_from_wishlist"
                } else {
                    FirebaseAnalytics.Event.ADD_TO_WISHLIST
                }
                HAnalytics.logResult(
                    event, state,
                    FirebaseAnalytics.Param.ITEM_ID to videoCode,
                    FirebaseConstants.PARAM_VIDEO_CODE to videoCode,
                )
                // 收藏 / 取消收藏都是同一个 toggle
                when (state) {
                    is PageState.Success ->
                        _hanimeVideoFlow.update { it?.rateVideo(isPositive = true) }

                    is PageState.Error ->
                        _effects.emit(UiEffect.Toast(R.string.add_failed, GlobalToasts.ToastLevel.ERROR))

                    else -> Unit
                }
            }
        }
    }

    fun rateVideo(videoCode: String, video: HanimeVideo, isPositive: Boolean) {
        viewModelScope.launch {
            NetworkRepo.rateVideo(
                videoCode = videoCode,
                isPositive = isPositive,
                likeStatus = video.isFav,
                unlikeStatus = video.isUnlike,
                likesCount = video.favTimes ?: 0,
                unlikesCount = video.unlikesCount ?: 0,
                currentUserId = video.currentUserId,
                token = appSession.csrfToken.value,
            ).collect { state ->
                HAnalytics.logResult(
                    "rate_video", state,
                    FirebaseConstants.PARAM_VIDEO_CODE to videoCode,
                    FirebaseConstants.PARAM_METHOD to if (isPositive) "like" else "dislike",
                )
                when (state) {
                    is PageState.Success ->
                        _hanimeVideoFlow.update { it?.rateVideo(isPositive) }

                    is PageState.Error ->
                        _effects.emit(UiEffect.Toast(R.string.modify_failed, GlobalToasts.ToastLevel.ERROR))

                    else -> Unit
                }
            }
        }
    }

    fun modifyMyList(
        listCode: String,
        videoCode: String,
        isChecked: Boolean,
        position: Int,
    ) {
        viewModelScope.launch {
            NetworkRepo.addToMyList(listCode, videoCode, isChecked, appSession.csrfToken.value).collect { state ->
                when (state) {
                    is PageState.Success -> _effects.emit(UiEffect.Toast(R.string.add_success, GlobalToasts.ToastLevel.SUCCESS))
                    is PageState.Error -> _effects.emit(UiEffect.Toast(R.string.add_failed, GlobalToasts.ToastLevel.ERROR))
                    else -> Unit
                }
                _hanimeVideoFlow.update { prev ->
                    val myList = prev?.myList?.myListInfo.orEmpty().toMutableList()
                    if (position in myList.indices) {
                        myList[position] = myList[position].copy(isSelected = isChecked)
                    }
                    prev?.copy(myList = prev.myList?.copy(myListInfo = myList))
                }
            }
        }
    }

    fun insertWatchHistory(history: WatchHistoryEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.WatchHistory.insert(history)
        }
    }

    /** 快速打卡：把当前影片记入侧车字段后落库，成功后以 Toast 反馈。 */
    fun quickCheckIn(videoCode: String, record: CheckInRecordEntity) {
        val normalized = if (record.sideDishes.contains(SELF_SIDE_DISH_SEPARATOR)) {
            record
        } else {
            record.copy(sideDishes = "${record.sideDishes}$SELF_SIDE_DISH_SEPARATOR$videoCode")
        }
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.CheckInRecord.insert(normalized)
            _effects.tryEmit(UiEffect.Toast(R.string.checkin, GlobalToasts.ToastLevel.SUCCESS))
        }
    }

    /** 已下载的同影片实体（用于"重下载 / 覆盖确认"），没有则为 null。 */
    suspend fun findDownloadedHanime(videoCode: String): HanimeDownloadEntity? =
        withContext(Dispatchers.IO) { DatabaseRepo.HanimeDownload.find(videoCode) }

    fun subscribeArtist(
        userId: String,
        artistId: String,
    ) = subscribeArtistInternal(userId, artistId, subscribe = true)

    fun unsubscribeArtist(
        userId: String,
        artistId: String,
    ) = subscribeArtistInternal(userId, artistId, subscribe = false)

    private fun subscribeArtistInternal(userId: String, artistId: String, subscribe: Boolean) {
        viewModelScope.launch {
            NetworkRepo.subscribeArtist(appSession.csrfToken.value, userId, artistId, subscribe).collect { state ->
                HAnalytics.logResult(
                    FirebaseConstants.EVENT_SUBSCRIBE_ARTIST, state,
                    FirebaseConstants.PARAM_METHOD to artistId,
                    FirebaseConstants.PARAM_IS_CANCEL to !subscribe,
                )
                when (state) {
                    is PageState.Success -> _hanimeVideoFlow.update {
                        it?.copy(artist = it.artist?.copy(post = it.artist.post?.copy(isSubscribed = subscribe)))
                    }

                    is PageState.Error ->
                        _effects.emit(UiEffect.Toast(R.string.modify_failed, GlobalToasts.ToastLevel.ERROR))

                    else -> Unit
                }
            }
        }
    }

    private val _forceRefresh = MutableSharedFlow<Unit>(replay = 1)
    private val hKeyframeMutex = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeKeyframe(videoCode: String): Flow<HKeyframeEntity?> {
        return _forceRefresh
            .onStart { emit(Unit) }
            .flatMapLatest {
                DatabaseRepo.HKeyframe.observe(videoCode).flowOn(Dispatchers.IO)
            }
    }

    /** [existing] 为该影片当前已保存的关键帧实体，用于保存间隔校验；没有则为 null。 */
    fun appendHKeyframe(
        existing: HKeyframeEntity?,
        videoCode: String,
        title: String,
        hKeyframe: HKeyframeEntity.Keyframe,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            hKeyframeMutex.withLock {
                val latest = DatabaseRepo.HKeyframe.findBy(videoCode) ?: existing
                val conflict = latest?.keyframes?.any { keyframeInDb ->
                    abs(keyframeInDb.position - hKeyframe.position) < MIN_H_KEYFRAME_SAVE_INTERVAL
                } == true
                if (conflict) {
                    Log.d("HKeyframe", "append_hkeyframe:time conflict: $hKeyframe")
                    _effects.emit(
                        UiEffect.Toast(
                            R.string.interval_must_greater_than_d,
                            GlobalToasts.ToastLevel.ERROR,
                            listOf(MIN_H_KEYFRAME_SAVE_INTERVAL / 1_000L),
                        )
                    )
                    return@withLock
                }
                DatabaseRepo.HKeyframe.appendKeyframe(videoCode, title, hKeyframe)
                Log.d("HKeyframe", "append_hkeyframe:$hKeyframe DONE!")
                _effects.emit(UiEffect.Toast(R.string.add_success, GlobalToasts.ToastLevel.SUCCESS))
                _forceRefresh.emit(Unit)
            }
        }
    }

    fun modifyHKeyframe(
        videoCode: String,
        oldKeyframe: HKeyframeEntity.Keyframe,
        keyframe: HKeyframeEntity.Keyframe,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.HKeyframe.modifyKeyframe(videoCode, oldKeyframe, keyframe)
        }
    }

    fun removeHKeyframe(videoCode: String, hKeyframe: HKeyframeEntity.Keyframe) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.HKeyframe.removeKeyframe(videoCode, hKeyframe)
        }
    }
}