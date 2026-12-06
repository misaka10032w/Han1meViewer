package com.yenaly.han1meviewer.logic.prefs

import kotlinx.serialization.Serializable

/**
 * 登录态（Serialization DataStore，文件 session.json）。登出清空 userId 与 loginCookie，保留 Cloudflare cookie。
 */
@Serializable
data class SessionState(
    val isLoggedIn: Boolean = false,
    val userId: String = "",
    val loginCookie: String = "",
    val cloudFlareCookie: String = "",
)
