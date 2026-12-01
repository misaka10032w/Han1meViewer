package com.yenaly.han1meviewer.ui.settings

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.ui.navigation.settings.toPrettySensitivityString
import com.yenaly.han1meviewer.ui.player.PlayerDefaults
import com.yenaly.han1meviewer.ui.player.kernel.KernelType
import com.yenaly.han1meviewer.ui.settings.screen.PlayerSettingsScreen
import com.yenaly.han1meviewer.ui.settings.screen.PlayerSettingsUiState

@Composable
fun PlayerSettingsRouteScreen(
    onNavigateToMpvSettings: () -> Unit,
) {
    val context = LocalContext.current
    val settings by AppDataStore.settings.state.collectAsStateWithLifecycle()
    val uiState = remember(settings, context) { buildPlayerSettingsUiState(context) }

    PlayerSettingsScreen(
        state = uiState,
        kernelOptions = KernelType.entries.map { it.name to it.name },
        speedOptions = PlayerDefaults.speedStringArray.zip(PlayerDefaults.speedArray.map { it.toString() }),
        longPressSpeedOptions = listOf(
            stringResource(R.string.d_speed_times, 1f) to "1",
            stringResource(R.string.d_speed_times, 1.5f) to "1.5",
            stringResource(R.string.d_speed_times, 2f) to "2",
            "${
                stringResource(
                    R.string.d_speed_times,
                    2.5f
                )
            } (${stringResource(R.string.default_)})" to "2.5",
            stringResource(R.string.d_speed_times, 2.8f) to "2.8",
            stringResource(R.string.d_speed_times, 3f) to "3",
            stringResource(R.string.d_speed_times, 3.2f) to "3.2",
            stringResource(R.string.d_speed_times, 3.5f) to "3.5",
            stringResource(R.string.d_speed_times, 3.8f) to "3.8",
            stringResource(R.string.d_speed_times, 4f) to "4",
        ),
        onKernelChange = { kernel ->
            AppDataStore.settings.set { it.copy(player = it.player.copy(switchPlayerKernel = kernel)) }
        },
        onShowBottomProgressChange = { enabled ->
            AppDataStore.settings.set { it.copy(player = it.player.copy(showBottomProgress = enabled)) }
        },
        onPlayerSpeedChange = { speed ->
            AppDataStore.settings.set {
                it.copy(player = it.player.copy(playerSpeed = speed.toFloatOrNull() ?: it.player.playerSpeed))
            }
        },
        onLongPressSpeedChange = { times ->
            AppDataStore.settings.set {
                it.copy(player = it.player.copy(longPressSpeedTimes = times.toFloatOrNull() ?: it.player.longPressSpeedTimes))
            }
        },
        onSlideSensitivityChange = { sensitivity ->
            AppDataStore.settings.set { it.copy(player = it.player.copy(slideSensitivity = sensitivity)) }
        },
        onOpenMpvSettings = onNavigateToMpvSettings,
    )
}

private fun buildPlayerSettingsUiState(context: Context): PlayerSettingsUiState {
    val kernel = Preferences.switchPlayerKernel
    val isMpvPlayer = kernel == KernelType.MpvPlayer.name
    val currentSpeed = Preferences.playerSpeed
    val currentLongPressSpeed = Preferences.longPressSpeedTime
    val speedDisplay = PlayerDefaults.speedStringArray.getOrElse(
        PlayerDefaults.speedArray.indexOfFirst { it == currentSpeed }.takeIf { it >= 0 }
            ?: PlayerDefaults.DEF_SPEED_INDEX
    ) { PlayerDefaults.speedStringArray[PlayerDefaults.DEF_SPEED_INDEX] }
    val longPressDisplay = context.getString(R.string.d_speed_times, currentLongPressSpeed)
    return PlayerSettingsUiState(
        kernel = kernel,
        kernelDisplay = kernel,
        mpvSettingsEnabled = isMpvPlayer,
        mpvSettingsSummary = if (isMpvPlayer) {
            context.getString(R.string.mpv_advanced_settings_summary)
        } else {
            context.getString(R.string.mpv_settings_disabled_summary)
        },
        showBottomProgress = Preferences.showBottomProgress,
        playerSpeed = currentSpeed.toString(),
        playerSpeedLabel = speedDisplay,
        longPressSpeedTimes = currentLongPressSpeed.toString(),
        longPressSpeedTimesLabel = longPressDisplay,
        slideSensitivity = Preferences.slideSensitivity,
        slideSensitivitySummary = toPrettySensitivityString(context, Preferences.slideSensitivity),
    )
}
