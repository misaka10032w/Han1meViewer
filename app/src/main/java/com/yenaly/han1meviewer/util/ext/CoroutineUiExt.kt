package com.yenaly.han1meviewer.util.ext

import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 等待界面完成两次帧刷新后执行 [block]。
 *
 * 适用于先关闭弹窗、再重建 Activity 或重启应用的场景，
 * 避免阻塞主线程导致弹窗停留在屏幕上。
 */
fun CoroutineScope.runAfterUiSettles(block: () -> Unit) {
    launch {
        withFrameNanos { }
        withFrameNanos { }
        block()
    }
}