package com.yenaly.han1meviewer.logic.network

import android.util.Log
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.util.net.toLogString
import com.yenaly.han1meviewer.util.net.toLoginCookieList
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "HCookieJar"

/**
 * 用於管理 Cookie。
 *
 * 服务端 Set-Cookie 按键合并后长期保存在内存里（忽略有效期），登出时整体清空。
 * 发送时同名只留一条，优先级：服务端 > Cloudflare 验证时保存的 > 登录时保存的，
 * 保证会话与页面里的 CSRF token 始终同属一个会话；`user_lang` 只发一条，以应用设置为准。
 *
 * @project Han1meViewer
 * @author Yenaly Liew - 创建 (2024/03/13)
 * @author misaka10032w - 更新 (2026/12/05)
 */
class HCookieJar : CookieJar {

    companion object {
        /** 只存服务端 Set-Cookie，键为 `name|path`；登出时整体清空。 */
        @JvmStatic
        val cookieMap: MutableMap<String, Cookie> = ConcurrentHashMap()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        // 同名只留一条，服务端 Set-Cookie 优先（否则本地保存的旧会话 cookie 会让 CSRF 校验返回 419），
        // 其次 CF cookie（Cloudflare 验证时写入，比登录 cookie 新），最后登录 cookie；服务端内部更长的 path 优先
        val merged = LinkedHashMap<String, Pair<Cookie, String>>()
        cookieMap.values
            .filter { it.matches(url) }
            .sortedByDescending { it.path.length }
            .forEach { merged.putIfAbsent(it.name, it to "server") }
        Preferences.cloudFlareCookie.toLoginCookieList(url.host).forEach {
            merged.putIfAbsent(it.name, it to "cf")
        }
        Preferences.loginCookie.toLoginCookieList(url.host).forEach {
            merged.putIfAbsent(it.name, it to "login")
        }
        userLangCookie(url.host)?.let { merged[it.name] = it to "lang" }

        val trace = merged.values.joinToString(prefix = "[", postfix = "]") { "${it.first.toLogString()}(${it.second})" }
        Log.d(TAG, "loadForRequest for ${url.host}: $trace")
        return merged.values.map { it.first }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        // 忽略服务端有效期，一律长期保存；失效由应用自行判断（登出时整体清空）
        cookies.forEach { cookieMap["${it.name}|${it.path}"] = it }
        val trace = cookies.joinToString(prefix = "[", postfix = "]") { it.toLogString() }
        Log.d(TAG, "saveFromResponse for ${url.host}: $trace")
    }

    /** 语言 cookie 只发这一条，以 [Preferences.videoLanguage] 为准。 */
    private fun userLangCookie(domain: String): Cookie? = runCatching {
        Cookie.Builder().domain(domain).name("user_lang").value(Preferences.videoLanguage).build()
    }.getOrNull()
}