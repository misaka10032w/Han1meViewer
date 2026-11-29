package com.yenaly.han1meviewer.ui.component.appbar

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * 顶栏背景直接读取 [MaterialTheme.colorScheme] 的 `surface`，跟随 HanimeTheme 的
 * 320ms 颜色补间。
 *
 * [androidx.compose.material3.TopAppBar] 内部还会对自己的 containerColor 做一次
 * `animateColorAsState`；这里统一把 TopAppBar 的 container 设为透明，由外层 Surface
 * 负责背景，避免二次动画导致顶栏滞后/末帧跳变。
 */
@Composable
fun HanimeAppBarSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        content()
    }
}

/**
 * 透明容器 + 显式内容色。显式传色可以保证顶栏文字/图标始终跟着当前动画中的
 * ColorScheme，而不是依赖 TopAppBarDefaults 的默认颜色解析。
 */
@Composable
fun hanimeTopAppBarColors(): TopAppBarColors =
    TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent,
        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        actionIconContentColor = MaterialTheme.colorScheme.onSurface,
        subtitleContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
