package com.yenaly.han1meviewer.ui.settings.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.entity.HKeyframeEntity
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 关键帧相关的三个页面共用：关键帧的数据库操作，以及关键帧设置的写入。
 *
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2022/07/01 001 13:40
 */
@HiltViewModel
class HKeyframeSettingsViewModel @Inject constructor() : ViewModel() {

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    val settings: StateFlow<AppSettings> = AppDataStore.settings.state

    fun setHKeyframesEnabled(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(hKeyframe = it.hKeyframe.copy(enabled = enabled)) }

    fun setSharedHKeyframesEnabled(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(hKeyframe = it.hKeyframe.copy(sharedEnabled = enabled)) }

    fun setSharedHKeyframesUseFirst(useFirst: Boolean) =
        AppDataStore.settings.set { it.copy(hKeyframe = it.hKeyframe.copy(sharedUseFirst = useFirst)) }

    fun setShowCommentWhenCountdown(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(hKeyframe = it.hKeyframe.copy(showCommentWhenCountdown = enabled)) }

    fun setCountdownRemindSec(seconds: Int) =
        AppDataStore.settings.set { it.copy(hKeyframe = it.hKeyframe.copy(countdownRemindSec = seconds)) }

    fun loadAllHKeyframes(keyword: String? = null) =
        DatabaseRepo.HKeyframe.loadAll(keyword).flowOn(Dispatchers.IO)

    fun deleteHKeyframes(entity: HKeyframeEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.HKeyframe.delete(entity)
        }
    }

    fun updateHKeyframes(entity: HKeyframeEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.HKeyframe.update(entity)
            _effects.tryEmit(UiEffect.Toast(R.string.modify_success, GlobalToasts.ToastLevel.SUCCESS))
        }
    }

    fun removeHKeyframe(videoCode: String, keyframe: HKeyframeEntity.Keyframe) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.HKeyframe.removeKeyframe(videoCode, keyframe)
            _effects.tryEmit(UiEffect.Toast(R.string.delete_success, GlobalToasts.ToastLevel.SUCCESS))
        }
    }


    fun modifyHKeyframe(
        videoCode: String,
        oldKeyframe: HKeyframeEntity.Keyframe, keyframe: HKeyframeEntity.Keyframe,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.HKeyframe.modifyKeyframe(videoCode, oldKeyframe, keyframe)
            _effects.tryEmit(UiEffect.Toast(R.string.modify_success, GlobalToasts.ToastLevel.SUCCESS))
        }
    }

    fun insertHKeyframes(entity: HKeyframeEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.HKeyframe.insert(entity)
        }
    }

    fun loadAllSharedHKeyframes() =
        DatabaseRepo.HKeyframe.loadAllShared().flowOn(Dispatchers.IO)
}