package com.yenaly.han1meviewer.ui.settings.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.logic.crash.CrashHistory
import com.yenaly.han1meviewer.logic.crash.CrashRecord
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 「设置 → 关于 → 关于」页的数据：目前只有最近崩溃。
 * 读取要走 binder（系统退出记录）和文件，所以放到 IO 线程。
 */
@HiltViewModel
class AboutViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _crashHistory = MutableStateFlow<List<CrashRecord>>(emptyList())
    val crashHistory: StateFlow<List<CrashRecord>> = _crashHistory.asStateFlow()

    init {
        refreshCrashHistory()
    }

    fun refreshCrashHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            // 协程里抛出异常会直接崩应用，而这里只是附属的展示数据
            _crashHistory.value = runCatching { CrashHistory.load(context) }
                .getOrElse { emptyList() }
                .take(CrashHistory.MAX_DISPLAY)
        }
    }

    fun clearCrashHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { CrashHistory.clear(context) }
            _crashHistory.value = runCatching { CrashHistory.load(context) }
                .getOrElse { emptyList() }
                .take(CrashHistory.MAX_DISPLAY)
        }
    }
}
