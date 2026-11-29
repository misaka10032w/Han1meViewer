package com.yenaly.han1meviewer.ui.component.appbar

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

/**
 * 与 M3 的 `pinnedScrollBehavior` 等价，只修正 `contentOffset` 的归零。
 *
 * M3 的 `onPostScroll` 只累加 `consumed`，归零只发生在惯性到顶（`onPostFling` 且
 * `available.y > 0`）时，慢拖回到顶部顶栏就回不到 `surface`。两个来源：
 * - 纯列表页：到顶后继续下拉，`available.y > 0` 但 M3 不处理，浮点累加留下残值；
 * - pull-to-refresh 页：它作为内层连接在 post-scroll 里先吃掉下拉余量，并折进 `consumed`
 *   传给外层，`contentOffset` 会被加成正数（下拉距离），比残值严重得多。
 * 对应处理：`available.y > 0` 直接归零；累加结果钳在 ≤ 0。
 */
@OptIn(ExperimentalMaterial3Api::class)
class PinnedAppBarScrollBehavior(
    override val state: TopAppBarState,
) : TopAppBarScrollBehavior {

    override val isPinned: Boolean = true
    override val snapAnimationSpec: AnimationSpec<Float>? = null
    override val flingAnimationSpec: DecayAnimationSpec<Float>? = null

    override val nestedScrollConnection: NestedScrollConnection =
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                state.contentOffset =
                    if (available.y > 0f) 0f
                    else (state.contentOffset + consumed.y).coerceAtMost(0f)
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (available.y > 0f) state.contentOffset = 0f
                return Velocity.Zero
            }
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberPinnedAppBarScrollBehavior(
    state: TopAppBarState = rememberTopAppBarState(),
): TopAppBarScrollBehavior = remember(state) { PinnedAppBarScrollBehavior(state) }
