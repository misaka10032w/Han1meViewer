package com.yenaly.han1meviewer.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.logic.GetchuNetworkRepo.getGetchuPreview
import com.yenaly.han1meviewer.logic.GetchuNetworkRepo.getGetchuPreviewDetail
import com.yenaly.han1meviewer.logic.model.GetchuPreview
import com.yenaly.han1meviewer.logic.model.GetchuPreviewDetail
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PageStateCache
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GetchuPreviewViewModel @Inject constructor() : ViewModel() {

    private val previewCache = PageStateCache<String, PageState<GetchuPreview>>()
    private val detailCache = PageStateCache<String, PageState<GetchuPreviewDetail>>()

    private val _previewFlow = MutableStateFlow<PageState<GetchuPreview>>(PageState.Loading)
    val previewFlow = _previewFlow.asStateFlow()

    private val _detailStates =
        MutableStateFlow<Map<String, PageState<GetchuPreviewDetail>>>(emptyMap())

    // 每个 id 复用同一个派生流，避免重组时反复新建 stateIn 订阅
    private val detailStateFlows = mutableMapOf<String, StateFlow<PageState<GetchuPreviewDetail>>>()

    fun detailState(id: String): StateFlow<PageState<GetchuPreviewDetail>> =
        detailStateFlows.getOrPut(id) {
            _detailStates
                .map { states -> states[id] ?: detailCache.get(id) ?: PageState.Loading }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), detailCache.get(id) ?: PageState.Loading)
        }

    fun getPreview(date: String) {
        viewModelScope.launch {
            Log.d("GetchuPreviewVM", "getPreview date=$date cacheHit=${previewCache.get(date) != null}")
            previewCache.get(date)?.let {
                _previewFlow.value = it
                Log.d("GetchuPreviewVM", "emit cached list date=$date state=${it.logSummary()}")
                return@launch
            }
            _previewFlow.value = PageState.Loading
            getGetchuPreview(date).collect { state ->
                Log.d("GetchuPreviewVM", "emit list date=$date state=${state.logSummary()}")
                _previewFlow.value = state
                if (state is PageState.Success || state is PageState.NoMoreData) {
                    previewCache.put(date, state)
                }
            }
        }
    }

    fun getDetail(id: String) {
        viewModelScope.launch {
            Log.d("GetchuPreviewVM", "getDetail id=$id cacheHit=${detailCache.get(id) != null}")
            detailCache.get(id)?.let { cachedState ->
                setDetailState(id, cachedState)
                Log.d("GetchuPreviewVM", "emit cached detail id=$id state=${cachedState.logSummary()}")
                return@launch
            }
            setDetailState(id, PageState.Loading)
            getGetchuPreviewDetail(id).collect { state ->
                Log.d("GetchuPreviewVM", "emit detail id=$id state=${state.logSummary()}")
                setDetailState(id, state)
                if (state is PageState.Success || state is PageState.NoMoreData) {
                    detailCache.put(id, state)
                }
            }
        }
    }

    private fun setDetailState(id: String, state: PageState<GetchuPreviewDetail>) {
        _detailStates.value += (id to state)
    }

    private fun PageState<*>.logSummary(): String {
        return when (this) {
            is PageState.Loading -> "Loading"
            is PageState.Empty -> "Empty"
            is PageState.Error -> "Error(${throwable::class.simpleName}: ${throwable.message})"
            PageState.NoMoreData -> "NoMoreData"
            is PageState.Success<*> -> when (val value = info) {
                is GetchuPreview -> "Success(GetchuPreview groups=${value.groups.size} totalItems=${value.groups.sumOf { it.items.size }})"
                is GetchuPreviewDetail -> "Success(GetchuPreviewDetail title=${value.title.take(60)} samples=${value.sampleImages.size})"
                else -> "Success(${value?.let { it::class.simpleName }})"
            }
        }
    }
}
