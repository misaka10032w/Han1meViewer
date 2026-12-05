package com.yenaly.han1meviewer.ui.preview.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.constant.HanimeConstants
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.HanimePreview
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PageStateCache
import com.yenaly.han1meviewer.util.text.TagLocalizer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * @project Hanime1
 * @author Yenaly Liew
 * @time 2022/06/23 023 16:47
 */
@HiltViewModel
class PreviewViewModel @Inject constructor() : ViewModel() {

    private val previewCache = PageStateCache<String, PageState<HanimePreview>>()
    private val enrichAttempted = mutableSetOf<String>()
    private val enriching = mutableSetOf<String>()
    private var currentPreviewDate: String? = null
    private var previewJob: Job? = null

    private val _previewFlow =
        MutableStateFlow<PageState<HanimePreview>>(PageState.Loading)
    val previewFlow = _previewFlow.asStateFlow()

    fun getHanimePreview(date: String) {
        currentPreviewDate = date
        // 取消上一次未完成的加载，旧响应晚到也不会覆盖当前月份
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            previewCache.get(date)?.let {
                _previewFlow.value = it
                return@launch
            }
            _previewFlow.value = PageState.Loading
            val preview = loadPreview(date).withLocalizedTags()
            // 期间切换了月份，这次的结果已不属于当前页面
            if (date != currentPreviewDate) return@launch
            _previewFlow.value = preview
            if (preview is PageState.Success) {
                previewCache.put(date, preview)
            }
        }
    }

    fun getCachedPreview(date: String): PageState<HanimePreview>? = previewCache.get(date)

    /**
     * 新番預告頁面現在直接使用「新番預告」搜索結果首頁的列表。
     * AV 站沒有這個類型，仍保留舊的預覽頁接口。
     */
    private suspend fun loadPreview(date: String): PageState<HanimePreview> {
        return if (Preferences.baseUrl == HanimeConstants.HANIME_URL[3]) {
            NetworkRepo.getHanimePreview(date).first { it !is PageState.Loading }
        } else {
            NetworkRepo.getHanimePreviewFromSearch().first { it !is PageState.Loading }
        }
    }

    /**
     * 搜索結果只有基本資料；在卡片真正展示時再從影片詳情頁補全簡介、標籤等。
     */
    fun enrichPreview(date: String, videoCode: String?) {
        if (videoCode.isNullOrBlank()) return
        val cached = previewCache.get(date) as? PageState.Success ?: return
        val index = cached.info.previewInfo.indexOfFirst { it.videoCode == videoCode }
        if (index < 0) return
        val oldInfo = cached.info.previewInfo[index]
        // 舊版預覽頁已經帶有完整資料，不需要再請求詳情。
        if (oldInfo.introduction != null || oldInfo.tags.isNotEmpty()) return

        val key = "$date:$videoCode"
        if (key in enrichAttempted || !enriching.add(key)) return
        enrichAttempted += key
        viewModelScope.launch {
            var enriched = false
            try {
                val videoState = NetworkRepo.getHanimeVideo(videoCode)
                    .first { it !is PageState.Loading }
                if (videoState !is PageState.Success) return@launch

                val current = previewCache.get(date) as? PageState.Success ?: return@launch
                val currentIndex =
                    current.info.previewInfo.indexOfFirst { it.videoCode == videoCode }
                if (currentIndex < 0) return@launch

                val video = videoState.info
                val currentOldInfo = current.info.previewInfo[currentIndex]
                val newInfo = currentOldInfo.copy(
                    title = video.chineseTitle?.takeIf { it.isNotBlank() } ?: currentOldInfo.title,
                    videoTitle = video.title,
                    introduction = video.introduction,
                    brand = video.artist?.name?.takeIf { it.isNotBlank() },
                    releaseDate = video.uploadTime?.toString() ?: currentOldInfo.releaseDate,
                    tags = TagLocalizer.localizeTags(video.tags),
                )
                val newList = current.info.previewInfo.toMutableList().also {
                    it[currentIndex] = newInfo
                }
                val updated = current.info.copy(
                    headerPicUrl = if (currentIndex == 0 && video.coverUrl.isNotBlank()) {
                        video.coverUrl
                    } else {
                        current.info.headerPicUrl
                    },
                    previewInfo = newList,
                )
                val updatedState = PageState.Success(updated)
                previewCache.put(date, updatedState)
                enriched = true
                if (currentPreviewDate == date &&
                    _previewFlow.value is PageState.Success
                ) {
                    _previewFlow.value = updatedState
                }
            } catch (_: Exception) {
                // 詳情補全失敗時保留搜索結果的基本資料。
            } finally {
                enriching.remove(key)
                // 允許下次顯示該卡片時重試失敗的補全請求。
                if (!enriched) enrichAttempted.remove(key)
            }
        }
    }

    private fun PageState<HanimePreview>.withLocalizedTags(): PageState<HanimePreview> {
        return if (this is PageState.Success) {
            PageState.Success(info.withLocalizedTags())
        } else {
            this
        }
    }

    private fun HanimePreview.withLocalizedTags(): HanimePreview {
        return copy(previewInfo = previewInfo.map { info ->
            info.copy(tags = TagLocalizer.localizeTags(info.tags))
        })
    }
}