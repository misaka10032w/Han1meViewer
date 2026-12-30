package com.yenaly.han1meviewer.ui.component.list

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 全局统一的下拉刷新容器：M3 [PullToRefreshBox] + expressive 指示器，从容器顶边（顶栏下方）滑出。
 * 页面不要直接用 PullToRefreshBox 或 Modifier.pullToRefresh。
 * AndroidView 里的 WebView 不会向 Compose 分发嵌套滚动，这类页面请用
 * [HanimePullToRefreshWebView]。
 *
 * @param indicatorTopPadding 指示器距容器顶部的让位，配合 [com.yenaly.han1meviewer.ui.component.layout.CollapsingHeaderBox] 让指示器从条的下方滑出
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HanimePullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: PullToRefreshState = rememberPullToRefreshState(),
    enabled: Boolean = true,
    indicatorTopPadding: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
        state = state,
        enabled = enabled,
        indicator = {
            // 以顶边为锚点缩放，围绕中心缩放会让指示器在槽位中间凭空出现
            val scale = if (isRefreshing) 1f
            else LinearOutSlowInEasing.transform(state.distanceFraction).coerceIn(0f, 1f)
            PullToRefreshDefaults.LoadingIndicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = indicatorTopPadding)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    },
            )
        },
        content = content,
    )
}
