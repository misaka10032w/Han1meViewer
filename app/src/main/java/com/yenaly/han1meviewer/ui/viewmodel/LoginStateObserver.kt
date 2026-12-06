package com.yenaly.han1meviewer.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import kotlinx.coroutines.launch

/**
 * 订阅登录态，只在状态**变化**时响应：登出时清掉本账号的数据（[onLogout]），登录后按需自动加载（[onLogin]）。
 *
 * 不响应初值：登录态的初值固定为未登录，启动期会先未登录、再已登录，恰好构成一次"登录"，
 * 创建得早的 ViewModel 由这次变化完成首次加载；创建时登录态已就绪的没有这次变化，首次加载仍由页面触发。
 */
fun ViewModel.observeLoginState(onLogin: () -> Unit, onLogout: () -> Unit) {
    viewModelScope.launch {
        var initialized = false
        AppDataStore.session.isLoggedIn.collect { loggedIn ->
            if (!initialized) {
                initialized = true
                return@collect
            }
            if (loggedIn) onLogin() else onLogout()
        }
    }
}
