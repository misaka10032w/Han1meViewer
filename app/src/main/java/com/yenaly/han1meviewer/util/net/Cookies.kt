package com.yenaly.han1meviewer.util.net

import android.util.Log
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
            val cleanedName = name.filter { it.code in 0x20..0x7E && it != '\n' && it != '\r' }
            val cleanValue = value.filter { it.code in 0x20..0x7E && it != '\n' && it != '\r' }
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