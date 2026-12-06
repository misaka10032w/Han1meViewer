package com.yenaly.han1meviewer.ui.settings.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.net.toUri
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.Parser
import com.yenaly.han1meviewer.logic.network.HDns
import com.yenaly.han1meviewer.logic.network.HProxySelector
import com.yenaly.han1meviewer.logic.network.HanimeNetwork
import com.yenaly.han1meviewer.logic.network.ServiceCreator
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import com.yenaly.han1meviewer.logic.session.logoutAndPersist
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.settings.screen.DelayResultUi
import com.yenaly.han1meviewer.ui.settings.screen.DohTestResultUi
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.net.InetAddress
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/**
 * 网络设置页：带副作用的设置写入（重建网络、切换域名后的登出），以及延迟 / DoH / 镜像站三个探测任务。
 * 探测用协程执行，结果以只读状态暴露；离开页面时由页面调用 [stopTests] 停止。
 */
@HiltViewModel
class NetworkSettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {

    sealed interface Effect : UiEffect {
        /** 域名 / 镜像站设置已落盘并已登出，页面需要重启进程 */
        data object DomainApplied : Effect
    }

    val settings: StateFlow<AppSettings> = AppDataStore.settings.state

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    // ---------- 设置写入 ----------

    fun applyProxy(type: Int, ip: String, port: Int) {
        AppDataStore.settings.set {
            it.copy(network = it.network.copy(proxyType = type, proxyIp = ip, proxyPort = port))
        }
        HProxySelector.rebuildNetwork()
        HanimeNetwork.rebuildNetwork()
    }

    fun setUseBackupMediaCdn(value: Boolean) =
        AppDataStore.settings.set { it.copy(network = it.network.copy(useBackupMediaCdn = value)) }

    fun setUseBuiltInHosts(value: Boolean) =
        AppDataStore.settings.set { it.copy(network = it.network.copy(useBuiltInHosts = value)) }

    fun saveCustomHosts(data: String) {
        AppDataStore.settings.set { it.copy(network = it.network.copy(customHostsData = data)) }
        if (settings.value.network.useBuiltInHosts) HanimeNetwork.rebuildNetwork()
    }

    /**
     * @param disableBuiltInHosts 与内置 Hosts 互斥：确认启用 DoH 时顺带关掉内置 Hosts
     */
    fun applyDohSettings(
        enabled: Boolean,
        preset: String,
        url: String,
        bootstrapIps: String,
        timeoutSeconds: Int,
        disableBuiltInHosts: Boolean = false,
    ) {
        AppDataStore.settings.set {
            it.copy(
                network = it.network.copy(
                    useDoH = enabled,
                    dohPreset = preset,
                    dohCustomUrl = url,
                    dohBootstrapIps = bootstrapIps,
                    dohTimeoutSeconds = timeoutSeconds.coerceIn(1, 60),
                    useBuiltInHosts = !disableBuiltInHosts && it.network.useBuiltInHosts,
                )
            )
        }
        HanimeNetwork.rebuildNetwork()
    }

    /** 确认启用内置 Hosts：顺带关掉 DoH。 */
    fun disableDohForBuiltInHosts() {
        AppDataStore.settings.set { it.copy(network = it.network.copy(useDoH = false, useBuiltInHosts = true)) }
        HanimeNetwork.rebuildNetwork()
    }

    /** 切换域名 / 镜像站：等设置落盘后登出，再通知页面重启。 */
    fun applyDomainAndMirror(
        domain: String,
        useCustomMirrorSite: Boolean,
        customMirrorSite: String,
        appendCustomMirrorPath: Boolean,
    ) {
        viewModelScope.launch {
            // 必须等设置落盘再重启进程，否则新域名可能来不及保存
            AppDataStore.settings.update { s ->
                s.copy(
                    network = s.network.copy(
                        domainName = domain.ifEmpty { s.network.domainName },
                        selectedBaseUrl = domain.ifEmpty { s.network.selectedBaseUrl },
                        useCustomMirrorSite = useCustomMirrorSite,
                        customMirrorSite = customMirrorSite,
                        appendCustomMirrorPath = appendCustomMirrorPath,
                    )
                )
            }
            logoutAndPersist()
            _effects.emit(Effect.DomainApplied)
        }
    }

    // ---------- 探测任务 ----------

    private val _delayResults = MutableStateFlow<List<DelayResultUi>>(emptyList())
    val delayResults: StateFlow<List<DelayResultUi>> = _delayResults.asStateFlow()
    /** 测试会话是否打开。界面以它作为弹窗的显示条件，所以结果出来后仍保持 true，直到用户关闭。 */
    private val _isDelayTesting = MutableStateFlow(false)
    val isDelayTesting: StateFlow<Boolean> = _isDelayTesting.asStateFlow()

    private val _dohTestResults = MutableStateFlow<List<DohTestResultUi>>(emptyList())
    val dohTestResults: StateFlow<List<DohTestResultUi>> = _dohTestResults.asStateFlow()
    /** 同 [isDelayTesting]：会话打开期间保持 true，结果出来后由弹窗展示，用户关闭时才复位。 */
    private val _isDohTesting = MutableStateFlow(false)
    val isDohTesting: StateFlow<Boolean> = _isDohTesting.asStateFlow()

    private val _customMirrorTestResult = MutableStateFlow<String?>(null)
    val customMirrorTestResult: StateFlow<String?> = _customMirrorTestResult.asStateFlow()
    private val _isCustomMirrorTesting = MutableStateFlow(false)
    val isCustomMirrorTesting: StateFlow<Boolean> = _isCustomMirrorTesting.asStateFlow()

    private var delayJob: Job? = null
    private var dohJob: Job? = null
    private var mirrorJob: Job? = null

    private fun currentHost(): String =
        settings.value.network.baseUrl.toUri().host ?: context.getString(R.string.unknow)

    /** 延迟测试：取节点列表后每一轮并发测量全部节点，轮间隔 2 秒，直到 [stopDelayTest]。 */
    fun startDelayTest() {
        if (_isDelayTesting.value) return
        val host = currentHost()
        _delayResults.value = emptyList()
        _isDelayTesting.value = true
        delayJob = viewModelScope.launch {
            try {
                val ipList = runCatching { withContext(Dispatchers.IO) { HDns().getCDNList(host) } }
                    .onFailure { Log.w(TAG, "延迟测试：获取节点列表失败", it) }
                    .getOrDefault(emptyList())
                Log.i(TAG, "延迟测试开始：host=$host, 节点数=${ipList.size}")
                _delayResults.value = ipList.map { DelayResultUi(it, -1) }
                var round = 0
                while (isActive && ipList.isNotEmpty()) {
                    round++
                    val results = coroutineScope {
                        ipList.map { ip -> async(Dispatchers.IO) { DelayResultUi(ip, measureDelay(ip)) } }.awaitAll()
                    }
                    _delayResults.value = results
                    Log.d(TAG, "延迟测试：第 $round 轮完成，${results.joinToString { "${it.ip}=${it.delay}ms" }}")
                    delay(DELAY_TEST_INTERVAL_MS.milliseconds)
                }
                // 节点列表为空时不再探测，弹窗保持打开显示空列表，与原先一致
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "延迟测试异常结束", t)
                _isDelayTesting.value = false
            }
        }
    }

    fun stopDelayTest() {
        if (!_isDelayTesting.value) return
        delayJob?.cancel()
        _isDelayTesting.value = false
        Log.i(TAG, "延迟测试停止")
    }

    fun runDohTest() {
        if (_isDohTesting.value) return
        val host = currentHost()
        _dohTestResults.value = emptyList()
        _isDohTesting.value = true
        Log.i(TAG, "DoH 测试开始：host=$host")
        dohJob = viewModelScope.launch {
            val start = System.currentTimeMillis()
            val result = runCatching { withContext(Dispatchers.IO) { HDns().lookupByDoHOnly(host) } }
            val delay = (System.currentTimeMillis() - start).toInt()
            _dohTestResults.value = listOf(
                result.fold(
                    onSuccess = { list ->
                        Log.i(TAG, "DoH 测试完成：${list.size} 个结果，耗时=${delay}ms")
                        DohTestResultUi(
                            host = host,
                            ips = list.mapNotNull { it.hostAddress }.distinct(),
                            delay = delay,
                            message = "",
                        )
                    },
                    onFailure = { throwable ->
                        Log.w(TAG, "DoH 测试失败：${throwable.message}")
                        DohTestResultUi(
                            host = host,
                            ips = emptyList(),
                            delay = -1,
                            message = throwable.message?.ifBlank { context.getString(R.string.network_timeout_text) }
                                ?: context.getString(R.string.network_timeout_text),
                        )
                    },
                )
            )
            // 进行中标记不复位：弹窗以它为显示条件，结果出来后要保持打开，直到用户关闭（stopDohTest）
        }
    }

    fun stopDohTest() {
        if (!_isDohTesting.value) return
        dohJob?.cancel()
        _isDohTesting.value = false
    }

    /** 测试自定义镜像站；地址不合法时直接把结果置为"地址无效"。 */
    fun testCustomMirrorSite(url: String, appendPath: Boolean) {
        if (_isCustomMirrorTesting.value) return
        val normalizedUrl = normalizeCustomMirrorSite(url)
        if (normalizedUrl == null) {
            _customMirrorTestResult.value = context.getString(R.string.custom_mirror_site_invalid)
            return
        }
        _isCustomMirrorTesting.value = true
        _customMirrorTestResult.value = context.getString(R.string.custom_mirror_site_testing)
        Log.i(TAG, "镜像站测试开始：url=$normalizedUrl")
        mirrorJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { probeCustomMirrorSite(normalizedUrl, appendPath) }
                Log.i(TAG, "镜像站测试结束：$result")
                _customMirrorTestResult.value = result
            } finally {
                // 被取消（离开页面）时不保留"测试中"的文案
                if (!isActive) _customMirrorTestResult.value = null
                _isCustomMirrorTesting.value = false
            }
        }
    }

    /** 校验并整理自定义镜像站地址：只接受不带查询串和片段的 https 地址，不合法返回 null。 */
    fun normalizeCustomMirrorSite(url: String): String? {
        val trimmed = url.trim().trimEnd('/')
        val uri = runCatching { trimmed.toUri() }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.host.isNullOrBlank()) return null
        if (!uri.query.isNullOrBlank() || !uri.fragment.isNullOrBlank()) return null
        return url.trim()
    }

    /** 离开页面时停止全部探测，避免后台持续发请求。 */
    fun stopTests() {
        stopDelayTest()
        stopDohTest()
        mirrorJob?.cancel()
    }

    private fun measureDelay(ip: String): Int {
        return try {
            val start = System.currentTimeMillis()
            val address = InetAddress.getByName(ip)
            val reachable = address.isReachable(2000)
            if (reachable) (System.currentTimeMillis() - start).toInt() else -1
        } catch (_: Exception) {
            -1
        }
    }

    private fun probeCustomMirrorSite(homeUrl: String, appendPath: Boolean): String {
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
                val watchTestResult = testCustomMirrorWatchUrl(apiBaseUrl)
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

    private fun testCustomMirrorWatchUrl(apiBaseUrl: String): String? {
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

    private companion object {
        const val TAG = "NetworkSettingsVM"
        const val DELAY_TEST_INTERVAL_MS = 2_000L
    }
}