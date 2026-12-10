package com.yenaly.han1meviewer.logic.network

import android.util.Log
import com.yenaly.han1meviewer.logic.prefs.Preferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response

/**
 * 站点域名轮换检测：挂在站点请求链末尾，观察应用实际落到的最终 URL（跟随跳转后）。
 *
 * 镜像站会整站跳转到新域名（如 hanime163.com → hanime166.com），而应用各处都以用户配置的站点地址为准，
 * 落后于跳转就会失效——影片 CDN 的防盗链校验 Referer，报旧域名只会拿到占位影片。
 * 这里不额外发请求：启动后的第一个站点请求（首页）即被观察到，最终域名与配置不一致时通过 [proposedSite]
 * 提出更换，由页面提示用户确认后再写入设置。
 *
 */
object SiteRotationMonitor : Interceptor {

    const val TAG = "SiteRotationMonitor"
    private val _proposedSite = MutableStateFlow<String?>(null)

    val proposedSite: StateFlow<String?> = _proposedSite.asStateFlow()

    /** 本进程内用户是否已对该轮换作出选择；避免随后续请求反复提示，Activity 重建后也不重复。 */
    @Volatile
    private var handled = false

    /** 用户已作出选择：清掉提案，本进程不再提示。 */
    fun dismiss() {
        handled = true
        _proposedSite.value = null
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        runCatching { check(chain.request().url, response.request.url) }
            .onFailure { Log.w(TAG, "Unused return value of 'runCatching'.") }
        return response
    }

    private fun check(requestUrl: HttpUrl, finalUrl: HttpUrl) {
        if (handled || _proposedSite.value != null) return
        val configured = Preferences.baseUrl.toHttpUrlOrNull() ?: return
        // 只看发往当前配置站点的请求：设置页探测其他镜像站等请求本就不在配置站点上，其跳转不算轮换
        if (requestUrl.origin() != configured.origin()) return
        if (finalUrl.origin() == configured.origin()) return
        // 以用户实际配置的地址为准（baseUrl 可能已去掉路径、补了斜杠），只换域名
        _proposedSite.value = finalUrl.replaceAuthorityOf(Preferences.userConfiguredSiteUrl)
    }

    /**
     * 把 [configuredUrl] 的 `scheme://host[:port]` 换成本 URL 的，其余部分（路径、查询、结尾斜杠）原样保留。
     */
    private fun HttpUrl.replaceAuthorityOf(configuredUrl: String): String? {
        val schemeEnd = configuredUrl.indexOf("://")
        if (schemeEnd == -1) return null
        val authorityStart = schemeEnd + 3
        // authority 到第一个 / ? # 为止，其后（路径、查询、片段）原样接回去
        val authorityEnd = configuredUrl.indexOfAny(charArrayOf('/', '?', '#'), authorityStart)
        val rest = if (authorityEnd == -1) "" else configuredUrl.substring(authorityEnd)
        // IPv6 字面量须加方括号（OkHttp 的 host 不带括号；若已带则不重复包）
        val hostPart = if (host.contains(':') && !host.startsWith("[")) "[${host}]" else host
        val portPart = if (port == defaultPortOf(scheme)) "" else ":$port"
        return "$scheme://$hostPart$portPart$rest"
    }

    private fun defaultPortOf(scheme: String) = when (scheme) {
        "https" -> 443
        "http" -> 80
        else -> -1
    }

    private fun HttpUrl.origin(): String = "$scheme://$host:$port"
}
