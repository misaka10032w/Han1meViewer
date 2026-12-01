package com.yenaly.han1meviewer.logic.session

import android.webkit.CookieManager
import com.yenaly.han1meviewer.logic.network.HCookieJar
import com.yenaly.han1meviewer.logic.prefs.AppDataStore

fun login(cookies: String) {
    AppDataStore.session.login(cookies)
}

fun login(cookies: List<String>) {
    login(cookies.joinToString(";") {
        it.substringBefore(';')
    })
}

fun logout() {
    AppDataStore.session.logout()
    clearWebCookies()
}

/** 同 [logout]，但等登录态落盘后再返回；用于写完立刻重启进程的路径。 */
suspend fun logoutAndPersist() {
    AppDataStore.session.update { it.copy(isLoggedIn = false, loginCookie = "") }
    clearWebCookies()
}

private fun clearWebCookies() {
    HCookieJar.cookieMap.clear()
    CookieManager.getInstance().removeAllCookies(null)
}