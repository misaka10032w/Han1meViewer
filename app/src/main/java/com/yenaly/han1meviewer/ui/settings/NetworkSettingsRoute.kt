package com.yenaly.han1meviewer.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.constant.EMPTY_STRING
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.network.DohConfig
import com.yenaly.han1meviewer.logic.network.HDns
import com.yenaly.han1meviewer.logic.network.HProxySelector
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import com.yenaly.han1meviewer.logic.prefs.NetworkSettings
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.component.dialog.InfoDialog
import com.yenaly.han1meviewer.ui.navigation.settings.buildDomainOptions
import com.yenaly.han1meviewer.util.ext.runAfterUiSettles
import com.yenaly.han1meviewer.ui.settings.screen.NetworkSettingsScreen
import com.yenaly.han1meviewer.ui.settings.screen.NetworkSettingsUiState
import com.yenaly.han1meviewer.ui.settings.viewmodel.NetworkSettingsViewModel
import com.yenaly.han1meviewer.util.ext.ActivityManager
import com.yenaly.han1meviewer.util.ext.applicationContext

private enum class DohConflictTarget {
    EnableDoH,
    EnableBuiltInHosts,
}

@SuppressLint("LocalContextGetResourceValueCall")
/** 网络设置页的对话框状态；同一时刻只会出现一个。 */
private sealed interface NetworkDialog {
    data object DomainRestart : NetworkDialog
    data object HostsRestart : NetworkDialog
    data class CustomHostsValidation(val errors: List<String>) : NetworkDialog
    data object CustomMirrorValidation : NetworkDialog
    data object CustomMirrorWarning : NetworkDialog
    data object DohConflict : NetworkDialog
    data object Socks5Warning : NetworkDialog
    data object ApplyDeepLinks : NetworkDialog
}

@Composable
fun NetworkSettingsRouteScreen() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val viewModel: NetworkSettingsViewModel = hiltViewModel()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val delayResults by viewModel.delayResults.collectAsStateWithLifecycle()
    val isDelayTesting by viewModel.isDelayTesting.collectAsStateWithLifecycle()
    val dohTestResults by viewModel.dohTestResults.collectAsStateWithLifecycle()
    val isDohTesting by viewModel.isDohTesting.collectAsStateWithLifecycle()
    val customMirrorTestResult by viewModel.customMirrorTestResult.collectAsStateWithLifecycle()
    val isCustomMirrorTesting by viewModel.isCustomMirrorTesting.collectAsStateWithLifecycle()
    val currentHost = remember(settings) {
        settings.network.baseUrl.toUri().host ?: applicationContext.getString(R.string.unknow)
    }
    // 本页所有对话框互斥，用一个 sealed 状态代替一组布尔
    var dialog by remember { mutableStateOf<NetworkDialog?>(null) }
    var pendingDomainValue by remember { mutableStateOf("") }
    var pendingUseCustomMirrorSite by remember { mutableStateOf(settings.network.useCustomMirrorSite) }
    var pendingCustomMirrorSite by remember { mutableStateOf(settings.network.customMirrorSite) }
    var pendingAppendCustomMirrorPath by remember { mutableStateOf(settings.network.appendCustomMirrorPath) }
    var pendingDohConflictTarget by remember { mutableStateOf(DohConflictTarget.EnableDoH) }
    var pendingDohEnabled by remember { mutableStateOf(settings.network.useDoH) }
    var pendingDohPreset by remember { mutableStateOf(settings.network.dohPreset) }
    var pendingDohCustomUrl by remember { mutableStateOf(settings.network.dohCustomUrl) }
    var pendingDohBootstrapIps by remember { mutableStateOf(settings.network.dohBootstrapIps) }
    var pendingDohTimeoutSeconds by remember { mutableIntStateOf(settings.network.dohTimeoutSeconds) }
    val uiState = remember(settings, context) { buildNetworkSettingsUiState(settings, context) }
    val invalidIpOrPort = stringResource(R.string.invalid_ip_or_port)
    val actionNotSupport = stringResource(R.string.action_app_open_by_default_settings_not_support)

    // 取消切换域名 / 镜像站时，把待确认值恢复为当前设置
    fun resetPendingMirror() {
        pendingDomainValue = ""
        pendingUseCustomMirrorSite = settings.network.useCustomMirrorSite
        pendingCustomMirrorSite = settings.network.customMirrorSite
        pendingAppendCustomMirrorPath = settings.network.appendCustomMirrorPath
    }

    // 离开页面即停止探测，避免后台持续发请求
    DisposableEffect(Unit) {
        onDispose { viewModel.stopTests() }
    }

    UiEffectHost(effects = viewModel.effects) { effect ->
        if (effect is NetworkSettingsViewModel.Effect.DomainApplied) {
            coroutineScope.runAfterUiSettles {
                ActivityManager.restart(killProcess = true)
            }
        }
    }

    NetworkSettingsScreen(
        state = uiState,
        domainOptions = buildDomainOptions(context),
        currentHost = currentHost,
        delayResults = delayResults,
        dohTestResults = dohTestResults,
        isDelayTesting = isDelayTesting,
        isDohTesting = isDohTesting,
        proxyType = settings.network.proxyType,
        proxyIp = settings.network.proxyIp,
        proxyPort = settings.network.proxyPort,
        dohEnabled = settings.network.useDoH,
        dohPreset = settings.network.dohPreset,
        dohCustomUrl = settings.network.dohCustomUrl,
        dohBootstrapIps = settings.network.dohBootstrapIps,
        dohTimeoutSeconds = settings.network.dohTimeoutSeconds,
        useCustomMirrorSite = settings.network.useCustomMirrorSite,
        customMirrorSite = settings.network.customMirrorSite,
        appendCustomMirrorPath = settings.network.appendCustomMirrorPath,
        customMirrorTestResult = customMirrorTestResult,
        isCustomMirrorTesting = isCustomMirrorTesting,
        onDomainChange = { newValue ->
            if (newValue != settings.network.baseUrl) {
                pendingDomainValue = newValue
                pendingUseCustomMirrorSite = false
                pendingCustomMirrorSite = settings.network.customMirrorSite
                pendingAppendCustomMirrorPath = settings.network.appendCustomMirrorPath
                dialog = NetworkDialog.DomainRestart
            }
        },
        onSaveCustomMirrorSite = { enabled, url, appendPath ->
            val normalizedUrl = viewModel.normalizeCustomMirrorSite(url)
            if (enabled && normalizedUrl == null) {
                dialog = NetworkDialog.CustomMirrorValidation
                return@NetworkSettingsScreen
            }
            val customMirrorSite = normalizedUrl.orEmpty()
            if (enabled != settings.network.useCustomMirrorSite ||
                customMirrorSite != settings.network.customMirrorSite ||
                appendPath != settings.network.appendCustomMirrorPath
            ) {
                pendingUseCustomMirrorSite = enabled
                pendingCustomMirrorSite = customMirrorSite
                pendingAppendCustomMirrorPath = appendPath
                dialog = if (enabled) {
                    NetworkDialog.CustomMirrorWarning
                } else {
                    NetworkDialog.DomainRestart
                }
            }
        },
        onTestCustomMirrorSite = { url, appendPath ->
            viewModel.testCustomMirrorSite(url, appendPath)
        },
        useBackupMediaCdn = settings.network.useBackupMediaCdn,
        onUseBackupMediaCdnChange = { value ->
            viewModel.setUseBackupMediaCdn(value)
            dialog = NetworkDialog.HostsRestart
        },
        onUseBuiltInHostsChange = { value ->
            if (value && settings.network.useDoH) {
                dialog = NetworkDialog.DohConflict
                pendingDohConflictTarget = DohConflictTarget.EnableBuiltInHosts
                return@NetworkSettingsScreen
            }
            viewModel.setUseBuiltInHosts(value)
            dialog = NetworkDialog.HostsRestart
        },
        onSaveCustomHosts = { data ->
            val errors = HDns.validateCustomHosts(data)
            if (errors.isNotEmpty()) {
                dialog = NetworkDialog.CustomHostsValidation(errors)
                return@NetworkSettingsScreen
            }
            viewModel.saveCustomHosts(data)
        },
        customHostsData = settings.network.customHostsData,
        onSaveDohSettings = { enabled, preset, url, bootstrapIps, timeoutSeconds ->
            pendingDohEnabled = enabled
            pendingDohPreset = preset
            pendingDohCustomUrl = url
            pendingDohBootstrapIps = bootstrapIps
            pendingDohTimeoutSeconds = timeoutSeconds
            if (enabled && settings.network.useBuiltInHosts) {
                dialog = NetworkDialog.DohConflict
                pendingDohConflictTarget = DohConflictTarget.EnableDoH
                return@NetworkSettingsScreen
            }
            viewModel.applyDohSettings(enabled, preset, url, bootstrapIps, timeoutSeconds)
        },
        onOpenDelayTest = { viewModel.startDelayTest() },
        onOpenDohTest = { viewModel.runDohTest() },
        onDismissDelayTest = { viewModel.stopDelayTest() },
        onDismissDohTest = { viewModel.stopDohTest() },
        onApplyProxy = { type, ip, port ->
            val valid = when (type) {
                HProxySelector.TYPE_DIRECT, HProxySelector.TYPE_SYSTEM -> true
                HProxySelector.TYPE_HTTP, HProxySelector.TYPE_SOCKS -> HProxySelector.validateIp(ip) && HProxySelector.validatePort(
                    port
                )

                else -> false
            }
            if (!valid) {
                GlobalToasts.show(invalidIpOrPort, level = GlobalToasts.ToastLevel.WARNING)
                return@NetworkSettingsScreen
            }
            if (type == HProxySelector.TYPE_SOCKS) {
                dialog = NetworkDialog.Socks5Warning
            }
            viewModel.applyProxy(type, ip, port)
        },
        onOpenApplyDeepLinks = { dialog = NetworkDialog.ApplyDeepLinks },
    )

    ConfirmDialog(
        visible = dialog is NetworkDialog.DomainRestart,
        title = stringResource(R.string.attention),
        message = stringResource(R.string.domain_change_tips).trimIndent(),
        confirmText = stringResource(R.string.confirm),
        dismissText = stringResource(R.string.cancel),
        cancelable = false,
        onConfirm = {
            dialog = null
            // 落盘、登出在 ViewModel 里完成，完成后经效果通知这里重启
            viewModel.applyDomainAndMirror(
                domain = pendingDomainValue,
                useCustomMirrorSite = pendingUseCustomMirrorSite,
                customMirrorSite = pendingCustomMirrorSite,
                appendCustomMirrorPath = pendingAppendCustomMirrorPath,
            )
        },
        onDismiss = {
            resetPendingMirror()
            dialog = null
        },
    )

    if (dialog is NetworkDialog.CustomMirrorValidation) {
        InfoDialog(
            visible = true,
            title = stringResource(R.string.attention),
            message = stringResource(R.string.custom_mirror_site_invalid),
            onConfirm = { dialog = null },
        )
    }

    ConfirmDialog(
        visible = dialog is NetworkDialog.HostsRestart,
        title = stringResource(R.string.attention),
        message = stringResource(R.string.restart_or_not_working, EMPTY_STRING),
        confirmText = stringResource(R.string.confirm),
        dismissText = stringResource(R.string.cancel),
        cancelable = false,
        onConfirm = {
            dialog = null
            coroutineScope.runAfterUiSettles {
                ActivityManager.restart(killProcess = true)
            }
        },
        onDismiss = { dialog = null },
    )

    val validationErrors = dialog as? NetworkDialog.CustomHostsValidation
    if (validationErrors != null) {
        InfoDialog(
            visible = true,
            title = stringResource(R.string.attention),
            message = validationErrors.errors.joinToString("\n"),
            onConfirm = { dialog = null },
        )
    }

    ConfirmDialog(
        visible = dialog is NetworkDialog.CustomMirrorWarning,
        title = stringResource(R.string.attention),
        message = stringResource(R.string.custom_mirror_site_warning),
        confirmText = stringResource(R.string.confirm),
        dismissText = stringResource(R.string.cancel),
        cancelable = false,
        onConfirm = {
            dialog = null
            dialog = NetworkDialog.DomainRestart
        },
        onDismiss = {
            resetPendingMirror()
            dialog = null
        },
    )

    ConfirmDialog(
        visible = dialog is NetworkDialog.DohConflict,
        title = stringResource(R.string.attention),
        message = stringResource(R.string.doh_conflict_message),
        confirmText = stringResource(R.string.confirm),
        dismissText = stringResource(R.string.cancel),
        cancelable = false,
        onConfirm = {
            when (pendingDohConflictTarget) {
                DohConflictTarget.EnableDoH -> viewModel.applyDohSettings(
                    pendingDohEnabled, pendingDohPreset, pendingDohCustomUrl,
                    pendingDohBootstrapIps, pendingDohTimeoutSeconds,
                    disableBuiltInHosts = true,
                )

                DohConflictTarget.EnableBuiltInHosts -> viewModel.disableDohForBuiltInHosts()
            }
            dialog = null
        },
        onDismiss = { dialog = null },
    )

    if (dialog is NetworkDialog.Socks5Warning) {
        InfoDialog(
            visible = true,
            title = stringResource(R.string.warning),
            message = stringResource(R.string.mpv_socks5_warning),
            onConfirm = { dialog = null },
        )
    }

    if (dialog is NetworkDialog.ApplyDeepLinks) {
        ConfirmDialog(
            visible = true,
            title = stringResource(R.string.apply_deep_links),
            message = null,
            confirmText = stringResource(R.string.go_to_settings),
            dismissText = stringResource(R.string.cancel),
            onDismiss = { dialog = null },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.apply_deep_links_summary))
                    Text(stringResource(R.string.apply_deep_links_tips))
                    Image(
                        painter = painterResource(R.drawable.apply_deep_links),
                        contentDescription = null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            onConfirm = {
                dialog = null
                try {
                    val intent = Intent().apply {
                        action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS
                        } else {
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                        }
                        addCategory(Intent.CATEGORY_DEFAULT)
                        data = "package:${context.packageName}".toUri()
                        flags = Intent.FLAG_ACTIVITY_NO_HISTORY or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    }
                    context.startActivity(intent)
                } catch (e: Exception) {
                    GlobalToasts.show(actionNotSupport, level = GlobalToasts.ToastLevel.WARNING)
                    e.printStackTrace()
                }
            },
        )
    }
}

private fun buildNetworkSettingsUiState(settings: AppSettings, context: Context): NetworkSettingsUiState {
    val network = settings.network
    return NetworkSettingsUiState(
        domainName = network.baseUrl,
        domainDisplay = buildDomainOptions(context).firstOrNull { it.second == network.baseUrl }?.first
            ?: network.baseUrl,
        proxySummary = when (network.proxyType) {
            HProxySelector.TYPE_DIRECT -> context.getString(R.string.direct)
            HProxySelector.TYPE_SYSTEM -> context.getString(R.string.system_proxy)
            HProxySelector.TYPE_HTTP -> context.getString(
                R.string.http_proxy,
                network.proxyIp,
                network.proxyPort
            )

            HProxySelector.TYPE_SOCKS -> context.getString(
                R.string.socks_proxy,
                network.proxyIp,
                network.proxyPort
            )

            else -> context.getString(R.string.direct)
        },
        useBuiltInHosts = network.useBuiltInHosts,
        useBackupMediaCdn = network.useBackupMediaCdn,
        useCustomMirrorSite = network.useCustomMirrorSite,
        customMirrorSite = network.customMirrorSite,
        appendCustomMirrorPath = network.appendCustomMirrorPath,
        useDoH = network.useDoH,
        dohSummary = buildDohSummary(network, context),
        delaySummary = context.getString(R.string.node_latency_sum),
    )
}

private fun buildDohSummary(network: NetworkSettings, context: Context): String {
    if (!network.useDoH) return context.getString(R.string.doh_disabled_summary)
    if (network.useBuiltInHosts) return context.getString(R.string.doh_conflict_message)
    val core = if (network.dohPreset == "custom") {
        network.dohCustomUrl.ifBlank { context.getString(R.string.custom) }
    } else {
        DohConfig.selectedPreset().title
    }
    val bootstrap = DohConfig.bootstrapIps().takeIf { it.isNotEmpty() }?.joinToString()
    return if (bootstrap != null) "$core\nBootstrap: $bootstrap" else core
}
