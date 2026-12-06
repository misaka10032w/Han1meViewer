package com.yenaly.han1meviewer.ui.account.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.UserAccount
import com.yenaly.han1meviewer.logic.model.UserAccountSubmittingState
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.ui.viewmodel.emitSuccess
import com.yenaly.han1meviewer.ui.viewmodel.observeLoginState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** 昵称或头像已变更，首页顶部的头像昵称需要重新拉取。 */
data object ProfileChanged : UiEffect

@HiltViewModel
class UserAccountViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appSession: AppSession,
) : ViewModel() {

    private val _accountState = MutableStateFlow<PageState<UserAccount>>(PageState.Loading)
    val accountState = _accountState.asStateFlow()

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    private val _submittingState = MutableStateFlow(UserAccountSubmittingState.Idle)
    val submittingState = _submittingState.asStateFlow()

    private var loadJob: Job? = null

    init {
        observeLoginState(
            // 登出后状态是"未登录"，登录新账号时重新加载；加载中说明页面的首次请求已在途，不打断
            onLogin = { if (_accountState.value is PageState.Error) loadAccount(forceReload = true) },
            onLogout = {
                loadJob?.cancel()
                _accountState.value = PageState.Error(
                    IllegalStateException(context.getString(R.string.not_logged_in_currently))
                )
            },
        )
    }

    fun loadAccount(forceReload: Boolean = false) {
        if (!forceReload && _accountState.value is PageState.Success) return
        val userId = Preferences.savedUserId
        // 取消上一次未完成的加载，避免晚到的旧账号资料覆盖当前状态
        loadJob?.cancel()
        if (userId.isBlank()) {
            _accountState.value = PageState.Error(
                IllegalStateException(context.getString(R.string.not_logged_in_currently))
            )
            return
        }
        loadJob = viewModelScope.launch {
            _accountState.value = PageState.Loading
            NetworkRepo.getUserAccountPage(userId).collect { state ->
                // 加载期间账号变了，这份资料不属于当前账号
                if (userId != Preferences.savedUserId) return@collect
                // 与首页、视频页一致：把页面带来的令牌更新进会话，本页的写请求统一读会话
                if (state is PageState.Success) appSession.updateCsrfToken(state.info.csrfToken)
                _accountState.value = state
            }
        }
    }

    fun updateProfile(name: String) {
        val account = loadedAccount() ?: return
        submitAction(UserAccountSubmittingState.UpdatingProfile, refreshHome = true) {
            NetworkRepo.updateUserAccountProfile(
                userId = account.userId,
                csrfToken = appSession.csrfToken.value,
                name = name,
            )
        }
    }

    fun updatePassword(oldPassword: String, newPassword: String, newPasswordConfirm: String) {
        val account = loadedAccount() ?: return
        submitAction(UserAccountSubmittingState.UpdatingPassword, refreshHome = false) {
            NetworkRepo.updateUserAccountPassword(
                userId = account.userId,
                csrfToken = appSession.csrfToken.value,
                oldPassword = oldPassword,
                newPassword = newPassword,
                newPasswordConfirm = newPasswordConfirm,
            )
        }
    }

    fun updateAvatar(avatarFile: File) {
        val account = loadedAccount() ?: return
        submitAction(UserAccountSubmittingState.UpdatingAvatar, refreshHome = true) {
            NetworkRepo.updateUserAccountAvatar(
                userId = account.userId,
                csrfToken = appSession.csrfToken.value,
                avatarFile = avatarFile,
            )
        }
    }

    private fun loadedAccount(): UserAccount? = (_accountState.value as? PageState.Success)?.info

    /**
     * 三个修改操作共用的提交流程：进行中用 [submitting] 挡住重复提交，所以在启动协程前就置位；
     * 成功提示并按需通知首页刷新，失败提示服务器信息。
     */
    private fun submitAction(
        submitting: UserAccountSubmittingState,
        refreshHome: Boolean,
        request: () -> Flow<PageState<Unit>>,
    ) {
        if (_submittingState.value != UserAccountSubmittingState.Idle) return
        _submittingState.value = submitting
        viewModelScope.launch {
            request().collect { state ->
                when (state) {
                    is PageState.Success -> {
                        _effects.emitSuccess(R.string.modify_success)
                        if (refreshHome) {
                            _effects.emit(ProfileChanged)
                            loadAccount(forceReload = true)
                        }
                    }

                    PageState.Loading -> Unit
                    // Empty / NoMoreData 原先静默，按失败提示
                    is PageState.Error -> _effects.tryEmit(
                        UiEffect.Message(state.throwable.message, R.string.modify_failed, GlobalToasts.ToastLevel.ERROR)
                    )

                    else -> _effects.tryEmit(
                        UiEffect.Message(null, R.string.modify_failed, GlobalToasts.ToastLevel.ERROR)
                    )
                }
                if (state !is PageState.Loading) {
                    _submittingState.value = UserAccountSubmittingState.Idle
                }
            }
        }
    }
}