package com.yenaly.han1meviewer.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 对话框正文最多占窗口高度的比例，超出部分在正文内部滚动。 */
private const val DIALOG_BODY_MAX_HEIGHT_FRACTION = 0.5f

/**
 * 对话框正文：高度不超过窗口的一半，超出时内部滚动。调用方不要再包 verticalScroll（嵌套会崩）。
 *
 * [windowHeightPx] 须在调用对话框的父 composition 里取 `LocalWindowInfo.current.containerSize.height`：
 * 对话框内容运行在自己的窗口里，那里的 LocalWindowInfo 是 wrap-content 的对话框窗口。
 */
@Composable
internal fun DialogBody(windowHeightPx: Int, content: @Composable () -> Unit) {
    val maxHeight: Dp = if (windowHeightPx <= 0) {
        Dp.Infinity // 窗口尚未布局时不限高
    } else {
        with(LocalDensity.current) { (windowHeightPx * DIALOG_BODY_MAX_HEIGHT_FRACTION).toDp() }
    }
    Column(
        modifier = Modifier
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState()),
    ) {
        content()
    }
}
