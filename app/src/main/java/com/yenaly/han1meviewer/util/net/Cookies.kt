package com.yenaly.han1meviewer.util.net

import android.util.Log
import com.yenaly.han1meviewer.util.ext.shortHash
import okhttp3.Cookie

private const val TAG = "CookieString"

@JvmInline
value class CookieString(val cookie: String)

/**
 * 主要用於 [HCookieJar][com.yenaly.han1meviewer.logic.network.HCookieJar]，最好不要用到其他地方。
 */
fun CookieString.toLoginCookieList(domain: String): List<Cookie> {
    val cookieList = mutableListOf<Cookie>()
    cookie.split(';').forEachIndexed { index, cookie ->
        if (cookie.isNotBlank()) {
            val name = cookie.substringBefore('=').trim()
            val value = cookie.substringAfter('=').trim()
            val cleanedName = name.cleanCookiePart()
            val cleanValue = value.cleanCookiePart()
            if (cleanedName.isNotEmpty()) {
                try {
                    cookieList += Cookie.Builder()
                        .domain(domain)
                        .name(cleanedName)
                        .value(cleanValue)
                        .build()
                } catch (e: IllegalArgumentException) {
                    // 只记录键名，不输出值
                    Log.w(TAG, "无效片段已跳过: name=$cleanedName, error=${e.message}")
                }
            } else {
                Log.w(TAG, "第 ${index + 1} 段键名为空，已跳过")
            }
        }
    }
    return cookieList
}

/** 日志用：`name#哈希`。 */
fun Cookie.toLogString(): String = "${name}#${value.shortHash()}"

/** 日志用：输出为 `[name#哈希, …]`；键值的清洗规则与 [toLoginCookieList] 一致，哈希可直接对比。 */
fun CookieString.toLogString(): String = cookie.split(';').mapNotNull { fragment ->
    val name = fragment.substringBefore('=').cleanCookiePart()
    if (name.isEmpty()) null else "$name#${fragment.substringAfter('=').cleanCookiePart().shortHash()}"
}.joinToString(prefix = "[", postfix = "]")

/** 去掉首尾空白与不可打印字符。 */
private fun String.cleanCookiePart(): String = trim().filter { it.code in 0x20..0x7E }