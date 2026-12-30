package com.yenaly.han1meviewer.ui.component.list

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.webkit.WebView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * WebView 版下拉刷新容器。
 *
 * [HanimePullToRefreshBox] 依赖 Compose 的 nestedScroll，而 AndroidView 里的 WebView 不会把
 * 触摸手势分发给 Compose，直接包 WebView 时下拉完全不会触发刷新。这里在保留 WebView 自身
 * 触摸处理（点击、页面内滚动都不受影响）的前提下，观测「页面已在顶部且手指继续下滑」的位移，
 * 用手势位移驱动同一个 [PullToRefreshState]，指示器外观与其它页面保持一致。
 *
 * 顶部加载进度条也由本容器统一绘制，WebView 页面只要把 WebChromeClient.onProgressChanged
 * 的进度传进来即可获得与 Cloudflare 验证页一致的进度条。
 *
 * @param progress 页面加载进度（0..100），由 WebChromeClient 提供
 * @param state 可与外部共享，默认在内部 remember
 * @param webViewFactory 创建 WebView 的工厂
 */
// OnTouchListener 始终返回 false，点击由 WebView 自己处理；这里只观测下拉位移，
// 若再调用 performClick 会造成重复点击，因此抑制 ClickableViewAccessibility 检查。
@SuppressLint("ClickableViewAccessibility")
@Composable
fun HanimePullToRefreshWebView(
    isRefreshing: Boolean,
    progress: Int,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: PullToRefreshState = rememberPullToRefreshState(),
    webViewFactory: () -> WebView,
) {
    val currentIsRefreshing = rememberUpdatedState(isRefreshing)
    val currentOnRefresh = rememberUpdatedState(onRefresh)
    val scope = rememberCoroutineScope()
    val thresholdPx = with(LocalDensity.current) {
        PullToRefreshDefaults.PositionalThreshold.toPx()
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0, 100).toFloat(),
        animationSpec = ProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "loading_progress",
    )

    HanimePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = state,
        modifier = modifier,
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { _ ->
                webViewFactory().apply {
                    var activePointerId = MotionEvent.INVALID_POINTER_ID
                    var downX = 0f
                    var downY = 0f
                    var tracking = false
                    var lastFraction = 0f

                    setOnTouchListener { view, event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                activePointerId = event.getPointerId(0)
                                downX = event.x
                                downY = event.y
                                tracking = !currentIsRefreshing.value &&
                                        !view.canScrollVertically(-1)
                                lastFraction = 0f
                            }

                            MotionEvent.ACTION_MOVE -> {
                                val index = event.findPointerIndex(activePointerId)
                                if (tracking && index >= 0 && !currentIsRefreshing.value) {
                                    val dx = abs(event.getX(index) - downX)
                                    val dy = event.getY(index) - downY
                                    if (dy <= 0f || dx > dy) {
                                        // 往上拖或横向手势：收起已经拉出的指示器
                                        if (lastFraction > 0f) {
                                            lastFraction = 0f
                                            scope.launch { state.animateToHidden() }
                                        }
                                    } else if (!view.canScrollVertically(-1)) {
                                        val fraction = pullDistanceFraction(dy, thresholdPx)
                                        if (fraction != lastFraction) {
                                            lastFraction = fraction
                                            scope.launch { state.snapTo(fraction) }
                                        }
                                    }
                                }
                            }

                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                if (tracking) {
                                    val shouldRefresh =
                                        event.actionMasked == MotionEvent.ACTION_UP &&
                                                lastFraction > 1f &&
                                                !currentIsRefreshing.value
                                    tracking = false
                                    lastFraction = 0f
                                    if (shouldRefresh) currentOnRefresh.value()
                                    // 与 M3 PullToRefreshBox 松手时的行为一致：先收回，
                                    // 若 onRefresh 把 isRefreshing 置为 true，容器会再展开到顶部。
                                    if (!currentIsRefreshing.value) {
                                        scope.launch { state.animateToHidden() }
                                    }
                                }
                                activePointerId = MotionEvent.INVALID_POINTER_ID
                            }
                        }
                        // 返回 false，让 WebView 继续处理点击与页面内滚动
                        false
                    }
                }
            },
        )

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { animatedProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                strokeCap = StrokeCap.Round,
            )
        }
    }
}

/** 与 M3 PullToRefreshModifierNode 相同的位移计算（含 0.5 拖动系数与超阈值阻尼）。 */
private fun pullDistanceFraction(distancePulledPx: Float, thresholdPx: Float): Float {
    if (thresholdPx <= 0f) return 0f
    val adjusted = distancePulledPx * PullDragMultiplier
    if (adjusted <= thresholdPx) return adjusted / thresholdPx
    val overshoot = (adjusted / thresholdPx - 1f).coerceIn(0f, 2f)
    val tension = overshoot - overshoot * overshoot / 4f
    return 1f + tension
}

private const val PullDragMultiplier = 0.5f
