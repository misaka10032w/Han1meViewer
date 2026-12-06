package com.yenaly.han1meviewer.ui.settings.viewmodel

import androidx.lifecycle.ViewModel
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** 播放器设置页：界面只传值，设置字段的结构只出现在这里。 */
@HiltViewModel
class PlayerSettingsViewModel @Inject constructor() : ViewModel() {

    val settings: StateFlow<AppSettings> = AppDataStore.settings.state

    fun setKernel(kernel: String) =
        AppDataStore.settings.set { it.copy(player = it.player.copy(switchPlayerKernel = kernel)) }

    fun setShowBottomProgress(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(player = it.player.copy(showBottomProgress = enabled)) }

    fun setSpeed(speed: String) = AppDataStore.settings.set {
        it.copy(player = it.player.copy(playerSpeed = speed.toFloatOrNull() ?: it.player.playerSpeed))
    }

    fun setLongPressSpeedTimes(times: String) = AppDataStore.settings.set {
        it.copy(player = it.player.copy(longPressSpeedTimes = times.toFloatOrNull() ?: it.player.longPressSpeedTimes))
    }

    fun setSlideSensitivity(sensitivity: Int) =
        AppDataStore.settings.set { it.copy(player = it.player.copy(slideSensitivity = sensitivity)) }
}