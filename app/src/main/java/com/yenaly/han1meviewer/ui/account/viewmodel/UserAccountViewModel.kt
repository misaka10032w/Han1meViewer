package com.yenaly.han1meviewer.ui.account.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.model.UserAccount
import com.yenaly.han1meviewer.logic.model.UserAccountAction
import com.yenaly.han1meviewer.logic.model.UserAccountActionEvent
import com.yenaly.han1meviewer.logic.model.UserAccountSubmittingState
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.state.PageState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class UserAccountViewModel @Inject constructor(@ApplicationContext private val context: Context) : ViewModel() {

    private val _accountState = MutableStateFlow<PageState<UserAccount>>(PageState.Loading)
    val accountState = _accountState.asStateFlow()

    private val _actionFlow = MutableSharedFlow<UserAccountActionEvent>()
    val actionFlow = _actionFlow.asSharedFlow()

    private val _submittingState = MutableStateFlow(UserAccountSubmittingState.Idle)
    val submittingState = _submittingState.asStateFlow()

    private var loadJob: Job? = null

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
                _accountState.value = state
            }
        }
    }

    fun updateProfile(name: String) {
        val account = (_accountState.value as? PageState.Success)?.info ?: return
        if (_submittingState.value != UserAccountSubmittingState.Idle) return
        viewModelScope.launch {
            _submittingState.value = UserAccountSubmittingState.UpdatingProfile
            _actionFlow.emit(
                UserAccountActionEvent(
                    UserAccountAction.ProfileUpdated,
                    PageState.Loading
                )
            )
            NetworkRepo.updateUserAccountProfile(
                userId = account.userId,
                csrfToken = account.csrfToken,
                name = name,
            ).collect { state ->
                _actionFlow.emit(UserAccountActionEvent(UserAccountAction.ProfileUpdated, state))
                if (state is PageState.Success) {
                    loadAccount(forceReload = true)
                }
                if (state !is PageState.Loading) {
                    _submittingState.value = UserAccountSubmittingState.Idle
                }
            }
        }
    }

    fun updatePassword(oldPassword: String, newPassword: String, newPasswordConfirm: String) {
        val account = (_accountState.value as? PageState.Success)?.info ?: return
        if (_submittingState.value != UserAccountSubmittingState.Idle) return
        viewModelScope.launch {
            _submittingState.value = UserAccountSubmittingState.UpdatingPassword
            _actionFlow.emit(
                UserAccountActionEvent(
                    UserAccountAction.PasswordUpdated,
                    PageState.Loading
                )
            )
            NetworkRepo.updateUserAccountPassword(
                userId = account.userId,
                csrfToken = account.csrfToken,
                oldPassword = oldPassword,
                newPassword = newPassword,
                newPasswordConfirm = newPasswordConfirm,
            ).collect { state ->
                _actionFlow.emit(UserAccountActionEvent(UserAccountAction.PasswordUpdated, state))
                if (state !is PageState.Loading) {
                    _submittingState.value = UserAccountSubmittingState.Idle
                }
            }
        }
    }

    fun updateAvatar(avatarFile: File) {
        val account = (_accountState.value as? PageState.Success)?.info ?: return
        if (_submittingState.value != UserAccountSubmittingState.Idle) return
        viewModelScope.launch {
            _submittingState.value = UserAccountSubmittingState.UpdatingAvatar
            _actionFlow.emit(
                UserAccountActionEvent(
                    UserAccountAction.AvatarUpdated,
                    PageState.Loading
                )
            )
            NetworkRepo.updateUserAccountAvatar(
                userId = account.userId,
                csrfToken = account.csrfToken,
                avatarFile = avatarFile,
            ).collect { state ->
                _actionFlow.emit(UserAccountActionEvent(UserAccountAction.AvatarUpdated, state))
                if (state is PageState.Success) {
                    loadAccount(forceReload = true)
                }
                if (state !is PageState.Loading) {
                    _submittingState.value = UserAccountSubmittingState.Idle
                }
            }
        }
    }
}