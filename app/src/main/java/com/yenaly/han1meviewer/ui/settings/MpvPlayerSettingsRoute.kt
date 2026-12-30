package com.yenaly.han1meviewer.ui.settings

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import com.yenaly.han1meviewer.ui.settings.screen.MpvChoiceDialog
import com.yenaly.han1meviewer.ui.settings.screen.MpvPlayerSettingsScreen
import com.yenaly.han1meviewer.ui.settings.screen.MpvPlayerSettingsUiState
import com.yenaly.han1meviewer.ui.settings.viewmodel.MpvPlayerSettingsViewModel

@Composable
fun MpvPlayerSettingsRouteScreen() {
    val context = LocalContext.current
    val viewModel: MpvPlayerSettingsViewModel = hiltViewModel()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var activeDialog by remember { mutableStateOf<MpvChoiceDialog?>(null) }
    val uiState = remember(settings, context) { buildMpvPlayerSettingsUiState(settings, context) }

    MpvPlayerSettingsScreen(
        state = uiState,
        profileOptions = listOf(
            stringResource(R.string.profile_fast) to "fast",
            stringResource(R.string.profile_gpu_hq) to "gpu-hq",
        ),
        hwdecOptions = listOf(
            stringResource(R.string.decoding_auto) to "Auto",
            stringResource(R.string.decoding_hw) to "HW",
            stringResource(R.string.decoding_hw_plus) to "HW+",
            stringResource(R.string.decoding_sw) to "SW",
        ),
        activeDialog = activeDialog,
        onOpenProfileDialog = { activeDialog = MpvChoiceDialog.Profile },
        onOpenHwdecDialog = { activeDialog = MpvChoiceDialog.Hwdec },
        onOpenCustomParamsDialog = { activeDialog = MpvChoiceDialog.CustomParams },
        onDismissDialog = { activeDialog = null },
        onProfileChange = viewModel::setProfile,
        onEnableGpuNextRendererChange = viewModel::setGpuNextRenderer,
        onInterpolationChange = viewModel::setInterpolation,
        onDebandChange = viewModel::setDeband,
        onFramedropChange = viewModel::setFramedrop,
        onHwdecChange = viewModel::setHwdec,
        onCacheSecsChange = viewModel::setCacheSecs,
        onTlsVerifyChange = viewModel::setTlsVerify,
        onNetworkTimeoutChange = viewModel::setNetworkTimeout,
        onCustomParamsChange = viewModel::setCustomParams,
    )
}

private fun buildMpvPlayerSettingsUiState(settings: AppSettings, context: Context): MpvPlayerSettingsUiState {
    val mpv = settings.mpv
    val profile = mpv.profile
    // 历史版本可能保存已下线的 Vulkan/Vulkan+，内核会回落到 auto；设置页同步显示为 Auto。
    val hwdec = mpv.hwdec.let {
        if (it == "Auto" || it == "HW" || it == "HW+" || it == "SW") it else "Auto"
    }
    return MpvPlayerSettingsUiState(
        profile = profile,
        profileDisplay = when (profile) {
            "fast" -> context.getString(R.string.profile_fast)
            "gpu-hq" -> context.getString(R.string.profile_gpu_hq)
            else -> profile
        },
        enableGpuNextRenderer = mpv.gpuNextRenderer,
        interpolation = mpv.interpolation,
        deband = mpv.deband,
        framedrop = mpv.framedrop,
        hwdec = hwdec,
        hwdecDisplay = "${context.getString(R.string.mpv_hwdec_summary)} ($hwdec)",
        cacheSecs = mpv.cacheSecs,
        cacheSecsSummary = "${context.getString(R.string.mpv_cache_secs_summary)} (${mpv.cacheSecs} S)",
        tlsVerify = mpv.tlsVerify,
        networkTimeout = mpv.networkTimeout,
        networkTimeoutSummary = "${context.getString(R.string.mpv_network_timeout_summary)} (${mpv.networkTimeout} S)",
        customParams = mpv.customParams,
    )
}
