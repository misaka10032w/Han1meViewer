package com.yenaly.han1meviewer.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.constant.EMPTY_STRING
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.Parser
import com.yenaly.han1meviewer.logic.network.DohConfig
import com.yenaly.han1meviewer.logic.network.HDns
import com.yenaly.han1meviewer.logic.network.HProxySelector
import com.yenaly.han1meviewer.logic.network.HanimeNetwork
import com.yenaly.han1meviewer.logic.network.ServiceCreator
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.NetworkSettings
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.session.logoutAndPersist
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.dialog.InfoDialog
import com.yenaly.han1meviewer.ui.navigation.settings.buildDomainOptions
import com.yenaly.han1meviewer.util.ext.runAfterUiSettles
import com.yenaly.han1meviewer.ui.settings.screen.DelayResultUi
import com.yenaly.han1meviewer.ui.settings.screen.DohTestResultUi
import com.yenaly.han1meviewer.ui.settings.screen.NetworkSettingsScreen
import com.yenaly.han1meviewer.ui.settings.screen.NetworkSettingsUiState
import com.yenaly.han1meviewer.util.ext.ActivityManager
import com.yenaly.han1meviewer.util.ext.applicationContext
import kotlinx.coroutines.launch
import okhttp3.Request
import java.net.InetAddress
import java.util.concurrent.Executors

private enum class DohConflictTarget {
    EnableDoH,
    EnableBuiltInHosts,
}

private fun saveDohSettings(
    enabled: Boolean,
    preset: String,
    url: String,
    bootstrapIps: String,
    timeoutSeconds: Int,
    transform: (NetworkSettings) -> NetworkSettings = { it },
) {
    AppDataStore.settings.set {
        it.copy(
            network = transform(
                it.network.copy(
                    useDoH = enabled,
                    dohPreset = preset,
                    dohCustomUrl = url,
                    dohBootstrapIps = bootstrapIps,
                    dohTimeoutSeconds = timeoutSeconds.coerceIn(1, 60),
                )
            )
        )
    }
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
    val settings by AppDataStore.settings.state.collectAsStateWithLifecycle()
    var currentHost by remember { mutableStateOf(Preferences.baseUrl) }
    var isDelayTesting by remember { mutableStateOf(false) }
    var isDohTesting by remember { mutableStateOf(false) }
    var isCustomMirrorTesting by remember { mutableStateOf(false) }
    var customMirrorTestResult by remember { mutableStateOf<String?>(null) }
    // 本页所有对话框互斥，用一个 sealed 状态代替一组布尔
    var dialog by remember { mutableStateOf<NetworkDialog?>(null) }
    var pendingDomainValue by remember { mutableStateOf("") }
    var pendingUseCustomMirrorSite by remember { mutableStateOf(Preferences.useCustomMirrorSite) }
    var pendingCustomMirrorSite by remember { mutableStateOf(Preferences.customMirrorSite) }
    var pendingAppendCustomMirrorPath by remember { mutableStateOf(Preferences.appendCustomMirrorPath) }
    var pendingDohConflictTarget by remember { mutableStateOf(DohConflictTarget.EnableDoH) }
    var pendingDohEnabled by remember { mutableStateOf(Preferences.useDoH) }
    var pendingDohPreset by remember { mutableStateOf(Preferences.dohPreset) }
    var pendingDohCustomUrl by remember { mutableStateOf(Preferences.dohCustomUrl) }
    var pendingDohBootstrapIps by remember { mutableStateOf(Preferences.dohBootstrapIps) }
    var pendingDohTimeoutSeconds by remember { mutableIntStateOf(Preferences.dohTimeoutSeconds) }
    val delayResults = remember { mutableStateListOf<DelayResultUi>() }
    val dohTestResults = remember { mutableStateListOf<DohTestResultUi>() }
    val delayHandler = remember { Handler(Looper.getMainLooper()) }
    val dohHandler = remember { Handler(Looper.getMainLooper()) }
    val executor = remember { Executors.newCachedThreadPool() }
    val uiState = remember(settings, context) { buildNetworkSettingsUiState(context) }
    val networkTimeoutText = stringResource(R.string.network_timeout_text)
    val invalidIpOrPort = stringResource(R.string.invalid_ip_or_port)
    val actionNotSupport = stringResource(R.string.action_app_open_by_default_settings_not_support)
    fun stopDelayTest() {
        isDelayTesting = false
        delayHandler.removeCallbacksAndMessages(null)
    }

    fun stopDohTest() {
        isDohTesting = false
        dohHandler.removeCallbacksAndMessages(null)
    }

    fun measureDelay(ip: String): Int {
        return try {
            val start = System.currentTimeMillis()
            val address = InetAddress.getByName(ip)
            val reachable = address.isReachable(2000)
            if (reachable) (System.currentTimeMillis() - start).toInt() else -1
        } catch (_: Exception) {
            -1
        }
    }

    fun testIp(ip: String) {
        if (!isDelayTesting) return
        executor.execute {
            val delay = measureDelay(ip)
            delayHandler.post {
                val index = delayResults.indexOfFirst { it.ip == ip }
                if (index >= 0) {
                    delayResults[index] = DelayResultUi(ip, delay)
                }
            }
        }
    }

    fun scheduleNextTest(ipList: List<String>) {
        if (!isDelayTesting) return
        ipList.forEach(::testIp)
        delayHandler.postDelayed({ scheduleNextTest(ipList) }, 2000)
    }

    fun runDohTest() {
        if (isDohTesting) return
        val host = Preferences.baseUrl.toUri().host ?: applicationContext.getString(R.string.unknow)
        currentHost = Preferences.baseUrl
        dohTestResults.clear()
        isDohTesting = true
        executor.execute {
            val start = System.currentTimeMillis()
            val result = runCatching { HDns().lookupByDoHOnly(host) }
            val delay = (System.currentTimeMillis() - start).toInt()
            dohHandler.post {
                dohTestResults.clear()
                result.onSuccess { list ->
                    dohTestResults.add(
                        DohTestResultUi(
                            host = host,
                            ips = list.mapNotNull { it.hostAddress }.distinct(),
                            delay = delay,
                            message = "",
                        )
                    )
                }.onFailure { throwable ->
                    Log.w("DOH_TEST", "lookup failed for $host: ${throwable.message}")
                    dohTestResults.add(
                        DohTestResultUi(
                            host = host,
                            ips = emptyList(),
                            delay = -1,
                            message = throwable.message?.ifBlank { networkTimeoutText }
                                ?: networkTimeoutText,
                        )
                    )
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopDelayTest()
            stopDohTest()
            executor.shutdownNow()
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
        proxyType = Preferences.proxyType,
        proxyIp = Preferences.proxyIp,
        proxyPort = Preferences.proxyPort,
        dohEnabled = Preferences.useDoH,
        dohPreset = Preferences.dohPreset,
        dohCustomUrl = Preferences.dohCustomUrl,
        dohBootstrapIps = Preferences.dohBootstrapIps,
        dohTimeoutSeconds = Preferences.dohTimeoutSeconds,
        useCustomMirrorSite = Preferences.useCustomMirrorSite,
        customMirrorSite = Preferences.customMirrorSite,
        appendCustomMirrorPath = Preferences.appendCustomMirrorPath,
        customMirrorTestResult = customMirrorTestResult,
        isCustomMirrorTesting = isCustomMirrorTesting,
        onDomainChange = { newValue ->
            val origin = Preferences.baseUrl
            if (newValue != origin) {
                pendingDomainValue = newValue
                pendingUseCustomMirrorSite = false
                pendingCustomMirrorSite = Preferences.customMirrorSite
                pendingAppendCustomMirrorPath = Preferences.appendCustomMirrorPath
                dialog = NetworkDialog.DomainRestart
            }
        },
        onSaveCustomMirrorSite = { enabled, url, appendPath ->
            val normalizedUrl = normalizeCustomMirrorSite(url)
            if (enabled && normalizedUrl == null) {
                dialog = NetworkDialog.CustomMirrorValidation
                return@NetworkSettingsScreen
            }
            val customMirrorSite = normalizedUrl.orEmpty()
            if (enabled != Preferences.useCustomMirrorSite ||
                customMirrorSite != Preferences.customMirrorSite ||
                appendPath != Preferences.appendCustomMirrorPath
            ) {
                pendingUseCustomMirrorSite = enabled
                pendingCustomMirrorSite = customMirrorSite
                pendingAppendCustomMirrorPath = appendPath
                if (enabled) {
                    dialog = NetworkDialog.CustomMirrorWarning
                } else {
                    dialog = NetworkDialog.DomainRestart
                }
            }
        },
        onTestCustomMirrorSite = { url, appendPath ->
            val normalizedUrl = normalizeCustomMirrorSite(url)
            if (normalizedUrl == null) {
                customMirrorTestResult = context.getString(R.string.custom_mirror_site_invalid)
                return@NetworkSettingsScreen
            }
            if (isCustomMirrorTesting) return@NetworkSettingsScreen
            isCustomMirrorTesting = true
            customMirrorTestResult = context.getString(R.string.custom_mirror_site_testing)
            executor.execute {
                val result = testCustomMirrorSite(context, normalizedUrl, appendPath)
                Handler(Looper.getMainLooper()).post {
                    customMirrorTestResult = result
                    isCustomMirrorTesting = false
                }
            }
        },
        useBackupMediaCdn = Preferences.useBackupMediaCdn,
        onUseBackupMediaCdnChange = { value ->
            AppDataStore.settings.set { it.copy(network = it.network.copy(useBackupMediaCdn = value)) }
            dialog = NetworkDialog.HostsRestart
        },
        onUseBuiltInHostsChange = { value ->
            if (value && Preferences.useDoH) {
                dialog = NetworkDialog.DohConflict
                pendingDohConflictTarget = DohConflictTarget.EnableBuiltInHosts
                return@NetworkSettingsScreen
            }
            AppDataStore.settings.set { it.copy(network = it.network.copy(useBuiltInHosts = value)) }
            dialog = NetworkDialog.HostsRestart
        },
        onSaveCustomHosts = { data ->
            val errors = HDns.validateCustomHosts(data)
            if (errors.isNotEmpty()) {
                dialog = NetworkDialog.CustomHostsValidation(errors)
                return@NetworkSettingsScreen
            }
            AppDataStore.settings.set { it.copy(network = it.network.copy(customHostsData = data)) }
            if (Preferences.useBuiltInHosts) {
                HanimeNetwork.rebuildNetwork()
            }
        },
        customHostsData = Preferences.customHostsData,
        onSaveDohSettings = { enabled, preset, url, bootstrapIps, timeoutSeconds ->
            pendingDohEnabled = enabled
            pendingDohPreset = preset
            pendingDohCustomUrl = url
            pendingDohBootstrapIps = bootstrapIps
            pendingDohTimeoutSeconds = timeoutSeconds
            if (enabled && Preferences.useBuiltInHosts) {
                dialog = NetworkDialog.DohConflict
                pendingDohConflictTarget = DohConflictTarget.EnableDoH
                return@NetworkSettingsScreen
            }
            saveDohSettings(enabled, preset, url, bootstrapIps, timeoutSeconds)
            currentHost = Preferences.baseUrl
            HanimeNetwork.rebuildNetwork()
        },
        onOpenDelayTest = {
            val host =
                Preferences.baseUrl.toUri().host ?: applicationContext.getString(R.string.unknow)
            currentHost = Preferences.baseUrl
            delayResults.clear()
            isDelayTesting = true
            executor.execute {
                val ipList = HDns().getCDNList(host)
                Handler(Looper.getMainLooper()).post {
                    Log.i("delayTest", ipList.toString())
                    delayResults.clear()
                    delayResults.addAll(ipList.map { DelayResultUi(it, -1) })
                    scheduleNextTest(ipList)
                }
            }
        },
        onOpenDohTest = { runDohTest() },
        onDismissDelayTest = { stopDelayTest() },
        onDismissDohTest = { stopDohTest() },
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
            AppDataStore.settings.set {
                it.copy(
                    network = it.network.copy(
                        proxyType = type,
                        proxyIp = ip,
                        proxyPort = port,
                    )
                )
            }
            HProxySelector.rebuildNetwork()
            HanimeNetwork.rebuildNetwork()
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
            // 等设置落盘后再重启进程，否则新域名可能来不及保存
            coroutineScope.launch {
                AppDataStore.settings.update { s ->
                    s.copy(
                        network = s.network.copy(
                            domainName = pendingDomainValue.ifEmpty { s.network.domainName },
                            selectedBaseUrl = pendingDomainValue.ifEmpty { s.network.selectedBaseUrl },
                            useCustomMirrorSite = pendingUseCustomMirrorSite,
                            customMirrorSite = pendingCustomMirrorSite,
                            appendCustomMirrorPath = pendingAppendCustomMirrorPath,
                        )
                    )
                }
                logoutAndPersist()
                coroutineScope.runAfterUiSettles {
                    ActivityManager.restart(killProcess = true)
                }
            }
        },
        onDismiss = {
            pendingDomainValue = ""
            pendingUseCustomMirrorSite = Preferences.useCustomMirrorSite
            pendingCustomMirrorSite = Preferences.customMirrorSite
            pendingAppendCustomMirrorPath = Preferences.appendCustomMirrorPath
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
            pendingUseCustomMirrorSite = Preferences.useCustomMirrorSite
            pendingCustomMirrorSite = Preferences.customMirrorSite
            pendingAppendCustomMirrorPath = Preferences.appendCustomMirrorPath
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
                DohConflictTarget.EnableDoH -> saveDohSettings(
                    pendingDohEnabled, pendingDohPreset, pendingDohCustomUrl,
                    pendingDohBootstrapIps, pendingDohTimeoutSeconds,
                ) { it.copy(useBuiltInHosts = false) }

                DohConflictTarget.EnableBuiltInHosts -> AppDataStore.settings.set {
                    it.copy(network = it.network.copy(useDoH = false, useBuiltInHosts = true))
                }
            }
            dialog = null
            HanimeNetwork.rebuildNetwork()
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

private fun buildNetworkSettingsUiState(context: Context): NetworkSettingsUiState {
    return NetworkSettingsUiState(
        domainName = Preferences.baseUrl,
        domainDisplay = buildDomainOptions(context).firstOrNull { it.second == Preferences.baseUrl }?.first
            ?: Preferences.baseUrl,
        proxySummary = when (Preferences.proxyType) {
            HProxySelector.TYPE_DIRECT -> context.getString(R.string.direct)
            HProxySelector.TYPE_SYSTEM -> context.getString(R.string.system_proxy)
            HProxySelector.TYPE_HTTP -> context.getString(
                R.string.http_proxy,
                Preferences.proxyIp,
                Preferences.proxyPort
            )

            HProxySelector.TYPE_SOCKS -> context.getString(
                R.string.socks_proxy,
                Preferences.proxyIp,
                Preferences.proxyPort
            )

            else -> context.getString(R.string.direct)
        },
        useBuiltInHosts = Preferences.useBuiltInHosts,
        useBackupMediaCdn = Preferences.useBackupMediaCdn,
        useCustomMirrorSite = Preferences.useCustomMirrorSite,
        customMirrorSite = Preferences.customMirrorSite,
        appendCustomMirrorPath = Preferences.appendCustomMirrorPath,
        useDoH = Preferences.useDoH,
        dohSummary = buildDohSummary(context),
        delaySummary = context.getString(R.string.node_latency_sum),
    )
}

private fun normalizeCustomMirrorSite(url: String): String? {
    val trimmed = url.trim().trimEnd('/')
    val uri = runCatching { trimmed.toUri() }.getOrNull() ?: return null
    if (uri.scheme != "https" || uri.host.isNullOrBlank()) return null
    if (!uri.query.isNullOrBlank() || !uri.fragment.isNullOrBlank()) return null
    return url.trim()
}

private fun testCustomMirrorSite(context: Context, homeUrl: String, appendPath: Boolean): String {
    return runCatching {
        val request = Request.Builder().url(homeUrl).get().build()
        ServiceCreator.hClient.newCall(request).execute().use { response ->
            val finalUrl = response.request.url.toString()
            val body = response.body.string()
            if (!response.isSuccessful) {
                return context.getString(
                    R.string.custom_mirror_site_test_failed_http,
                    response.code,
                    finalUrl,
                )
            }

            val apiBaseUrl = buildCustomMirrorApiBaseUrl(homeUrl, appendPath)
            val watchTestResult = testCustomMirrorWatchUrl(context, apiBaseUrl)
            when (val parseResult = Parser.homePageVer2(body)) {
                is PageState.Success -> if (watchTestResult == null) {
                    context.getString(
                        R.string.custom_mirror_site_test_success,
                        finalUrl,
                        apiBaseUrl,
                    )
                } else {
                    context.getString(
                        R.string.custom_mirror_site_test_partial_success,
                        finalUrl,
                        apiBaseUrl,
                        watchTestResult,
                    )
                }

                is PageState.Error -> context.getString(
                    R.string.custom_mirror_site_test_parse_failed,
                    finalUrl,
                    parseResult.throwable.message ?: parseResult.throwable::class.java.simpleName,
                )

                PageState.Loading, PageState.NoMoreData, PageState.Empty -> context.getString(
                    R.string.custom_mirror_site_test_parse_failed,
                    finalUrl,
                    context.getString(R.string.loading),
                )
            }
        }
    }.getOrElse { throwable ->
        context.getString(
            R.string.custom_mirror_site_test_failed,
            throwable.message ?: throwable::class.java.simpleName,
        )
    }
}

private fun testCustomMirrorWatchUrl(context: Context, apiBaseUrl: String): String? {
    return runCatching {
        val url = apiBaseUrl + "search"
        val request = Request.Builder().url(url).get().build()
        ServiceCreator.hClient.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                null
            } else {
                context.getString(
                    R.string.custom_mirror_site_watch_test_failed_http,
                    response.code,
                    response.request.url.toString(),
                )
            }
        }
    }.getOrElse { throwable ->
        context.getString(
            R.string.custom_mirror_site_watch_test_failed,
            throwable.message ?: throwable::class.java.simpleName,
        )
    }
}

private fun buildCustomMirrorApiBaseUrl(homeUrl: String, appendPath: Boolean): String {
    val url = if (appendPath) homeUrl else {
        val uri = homeUrl.toUri()
        "${uri.scheme}://${uri.encodedAuthority}"
    }
    return if (url.endsWith('/')) url else "$url/"
}

private fun buildDohSummary(context: Context): String {
    if (!Preferences.useDoH) return context.getString(R.string.doh_disabled_summary)
    if (Preferences.useBuiltInHosts) return context.getString(R.string.doh_conflict_message)
    val core = if (Preferences.dohPreset == "custom") {
        Preferences.dohCustomUrl.ifBlank { context.getString(R.string.custom) }
    } else {
        DohConfig.selectedPreset().title
    }
    val bootstrap = DohConfig.bootstrapIps().takeIf { it.isNotEmpty() }?.joinToString()
    return if (bootstrap != null) "$core\nBootstrap: $bootstrap" else core
}
