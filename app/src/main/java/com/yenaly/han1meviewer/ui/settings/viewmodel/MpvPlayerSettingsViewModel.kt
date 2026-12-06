package com.yenaly.han1meviewer.ui.settings.viewmodel

import androidx.lifecycle.ViewModel
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** MPV 设置页：各项在下次创建播放器时生效。界面只传值，设置字段的结构只出现在这里。 */
@HiltViewModel
class MpvPlayerSettingsViewModel @Inject constructor() : ViewModel() {

    val settings: StateFlow<AppSettings> = AppDataStore.settings.state

    fun setProfile(profile: String) =
        AppDataStore.settings.set { it.copy(mpv = it.mpv.copy(profile = profile)) }

    fun setGpuNextRenderer(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(mpv = it.mpv.copy(gpuNextRenderer = enabled)) }

    fun setInterpolation(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(mpv = it.mpv.copy(interpolation = enabled)) }

    fun setDeband(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(mpv = it.mpv.copy(deband = enabled)) }

    fun setFramedrop(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(mpv = it.mpv.copy(framedrop = enabled)) }

    fun setHwdec(hwdec: String) =
        AppDataStore.settings.set { it.copy(mpv = it.mpv.copy(hwdec = hwdec)) }

    fun setCacheSecs(secs: Int) =
        AppDataStore.settings.set { it.copy(mpv = it.mpv.copy(cacheSecs = secs)) }

    fun setTlsVerify(enabled: Boolean) =
        AppDataStore.settings.set { it.copy(mpv = it.mpv.copy(tlsVerify = enabled)) }

    fun setNetworkTimeout(timeout: Int) =
        AppDataStore.settings.set { it.copy(mpv = it.mpv.copy(networkTimeout = timeout)) }

    fun setCustomParams(params: String) =
        AppDataStore.settings.set { it.copy(mpv = it.mpv.copy(customParams = params)) }
}