package com.yenaly.han1meviewer.ui.component.layout

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex

/**
 * 顶部可折叠条 + 内容区。
 *
 * 条显隐只做平移 / 淡入淡出，内容区的顶部让位固定为条的全高，不随动画变化：
 * 内容区既不改尺寸也不位移（挤压会让顶部锚定的 LazyGrid 末尾拉不上来）。
 * 预留的空白只在列表 offset = 0 时可见，而那时条一定显示着。
 *
 * @param headerVisible 是否显示顶部条
 * @param header 顶部条内容；隐藏时仍会被测量（不绘制、不接收触摸）
 * @param content 内容区，参数为顶部让位高度
 */
@Composable
fun CollapsingHeaderBox(
    headerVisible: Boolean,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    content: @Composable (contentPaddingTop: Dp) -> Unit,
) {
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val progress by animateFloatAsState(if (headerVisible) 1f else 0f, label = "collapsingHeader")
    val density = LocalDensity.current
    val paddingTop = with(density) { headerHeightPx.toDp() }

    Box(modifier) {
        content(paddingTop)
        if (headerVisible || progress > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { headerHeightPx = it.height }
                    .graphicsLayer {
                        alpha = progress
                        translationY = -headerHeightPx * (1f - progress)
                    }
                    .background(MaterialTheme.colorScheme.background)
                    .zIndex(1f),
            ) {
                header()
            }
        } else {
            // 0x0 测量壳：不绘制，子节点在父边界外所以不命中触摸
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(
                            constraints.copy(minHeight = 0, maxHeight = constraints.maxHeight)
                        )
                        layout(0, 0) { placeable.place(0, 0) }
                    }
                    .graphicsLayer { alpha = 0f },
            ) {
                Box(modifier = Modifier.onSizeChanged { headerHeightPx = it.height }) {
                    header()
                }
            }
        }
    }
}
