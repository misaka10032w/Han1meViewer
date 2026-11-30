package com.yenaly.han1meviewer.logic.prefs

import kotlinx.serialization.Serializable

/**
 * 登录态（Serialization DataStore，文件 session.json）。登出时整体清空登录字段。
 */
@Serializable
data class SessionState(
    val isLoggedIn: Boolean = false,
    val userId: String = "",
    val loginCookie: String = "",
    val cloudFlareCookie: String = "",
)
