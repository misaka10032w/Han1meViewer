package com.yenaly.han1meviewer.ui.video.screen

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

private const val FLING_FRICTION_PER_SECOND = 2f

/** 评论列表在下拉刷新容器内侧接入此连接，使回到列表顶部后的下拉先展开播放器。 */
internal val LocalVideoHeaderScrollConnection = staticCompositionLocalOf<NestedScrollConnection?> { null }

/**
 * 收起时头部实际变小，内容区紧贴播放器。折叠比例只在测量及滚动回调中读取。
 *
 * 竖屏视频先收至 [collapsedHeightPx]，暂停后还可继续收起紧凑窗口。
 * 下拉时先让内容回到顶部，再用剩余位移展开竖屏播放器。
 */
@Composable
fun VideoCollapsingHeader(
    headerHeightPx: Int,
    scrollEnabled: Boolean,
    initialCollapsed: Boolean,
    onCollapseRatioChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    collapsedHeightPx: Int = 0,
    allowHideCompactHeader: Boolean = false,
    headerContent: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    // 0..1 从展开收到小窗，1..2 从小窗收到隐藏。暂停只解锁后一段，画面留在原处。
    var foldProgress by remember { mutableFloatStateOf(if (initialCollapsed) 1f else 0f) }
    var collapseRangePx by remember { mutableIntStateOf(0) }
    var compactPx by remember { mutableIntStateOf(0) }
    val currentScrollEnabled by rememberUpdatedState(scrollEnabled)
    val canHideCompact by rememberUpdatedState(allowHideCompactHeader)
    val pinned by rememberUpdatedState(collapsedHeightPx > 0)
    val currentOnCollapseRatioChange by rememberUpdatedState(onCollapseRatioChange)

    LaunchedEffect(scrollEnabled, allowHideCompactHeader) {
        val limit = when {
            !scrollEnabled -> 0f
            allowHideCompactHeader -> 2f
            else -> 1f
        }
        if (foldProgress > limit) {
            animate(foldProgress, limit, animationSpec = tween(durationMillis = 220)) { value, _ ->
                foldProgress = minOf(foldProgress, value)
            }
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { foldProgress.coerceAtMost(1f) }.collect { currentOnCollapseRatioChange(it) }
    }

    fun foldedPx(): Float = collapseRangePx * foldProgress.coerceAtMost(1f) +
            compactPx * (foldProgress - 1f).coerceAtLeast(0f)

    fun maxFoldPx() = collapseRangePx + if (canHideCompact) compactPx else 0

    fun consumeFold(delta: Float): Float {
        if (!currentScrollEnabled || delta == 0f) return 0f
        val previous = foldedPx()
        val next = (previous - delta).coerceIn(0f, maxOf(previous, maxFoldPx().toFloat()))
        if (previous == next) return 0f
        foldProgress = if (next > collapseRangePx) {
            1f + (next - collapseRangePx) / compactPx
        } else if (collapseRangePx > 0) {
            next / collapseRangePx
        } else {
            0f
        }
        return previous - next
    }

    val minFlingVelocityPx = with(LocalDensity.current) { 50.dp.toPx() }

    /** 指数衰减下，走过距离 d 后速度减少 k*d；在端点按实际行程返还余速。 */
    suspend fun consumeFling(velocityY: Float): Velocity {
        fun canFold() = currentScrollEnabled &&
                (if (velocityY < 0f) foldedPx() < maxFoldPx() else foldedPx() > 0f)

        if (abs(velocityY) < minFlingVelocityPx || !canFold()) return Velocity.Zero
        var velocity = velocityY
        var lastFrame = withFrameNanos { it }
        while (abs(velocity) >= minFlingVelocityPx) {
            val frame = withFrameNanos { it }
            val dt = ((frame - lastFrame) / 1_000_000_000f).coerceIn(0f, 0.032f)
            val nextVelocity = velocity * exp(-FLING_FRICTION_PER_SECOND * dt)
            val consumed = consumeFold((velocity - nextVelocity) / FLING_FRICTION_PER_SECOND)
            if (!canFold()) {
                val remaining = velocity - consumed * FLING_FRICTION_PER_SECOND
                return Velocity(0f, velocityY - remaining)
            }
            velocity = nextVelocity
            lastFrame = frame
        }
        return Velocity(0f, velocityY)
    }

    val nestedScrollConnection = remember(minFlingVelocityPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                if (available.y < 0f || !pinned) Offset(0f, consumeFold(available.y)) else Offset.Zero

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset =
                if (available.y > 0f) Offset(0f, consumeFold(available.y)) else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity =
                if (available.y < 0f || !pinned) consumeFling(available.y) else Velocity.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                if (pinned && available.y > 0f) consumeFling(available.y) else Velocity.Zero
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val expanded = constraints.constrainHeight(headerHeightPx)
                    compactPx = constraints.constrainHeight(collapsedHeightPx).coerceAtMost(expanded)
                    collapseRangePx = expanded - compactPx
                    val height = expanded - foldedPx().roundToInt()
                    val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                    layout(placeable.width, height) { placeable.place(0, 0) }
                }
                .clipToBounds(),
        ) {
            headerContent()
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .nestedScroll(nestedScrollConnection),
        ) {
            CompositionLocalProvider(
                LocalVideoHeaderScrollConnection provides nestedScrollConnection.takeIf { collapsedHeightPx > 0 },
                content = content,
            )
        }
    }
}
