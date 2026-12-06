package com.yenaly.han1meviewer.ui.player.video

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 播放器进度条。
 *
 * 三段轨道（背景 / 已缓冲 / 当前进度）+ 白色圆点 thumb，
 * 支持拖动期间冻结外部进度更新（[SliderState.isDragging]）。
 *
 * @param value 当前进度（0..1）
 * @param buffered 已缓冲进度（0..1）
 * @param onValueChange 拖动中回调（0..1）
 * @param onValueChangeFinished 拖动/点击结束回调，携带 Slider 的最终值（0..1）。
 *   注意不能依赖上一次 [onValueChange] 的值：点击位置恰好等于当前值时 Material3 不会
 *   调用 onValueChange，但仍会调用 onValueChangeFinished
 * @param onDragCancelled 已发出 [onValueChange] 后，手势以 Material3 Slider 不回调
 *   [onValueChangeFinished] 的方式终止时的兜底回调（如拖动被外层抢走等边界情况），
 *   上层可借此解除「拖动中」状态；此时不应 seek
 */
@Composable
fun PlayerSlider(
    value: Float,
    buffered: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: ((Float) -> Unit)? = null,
    onDragCancelled: (() -> Unit)? = null,
) {
    val sliderState = remember { SliderState(value.coerceIn(0f, 1f)) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    /** 已向外发出 onValueChange、但 Slider 尚未收尾（finish / cancel）。 */
    var finishPending by remember { mutableStateOf(false) }

    LaunchedEffect(value) {
        if (!sliderState.isDragging) {
            sliderState.value = value.coerceIn(0f, 1f)
        }
    }

    LaunchedEffect(isPressed) {
        if (!isPressed && !sliderState.isDragging && finishPending) {
            finishPending = false
            onDragCancelled?.invoke()
        }
    }

    Slider(
        state = sliderState,
        // Material3 1.5 的 Slider(state, onValueChange) 是受控契约：拖动/点击时
        // SliderState 只更新内部 rawOffset 并把新值交给 onValueChange，必须由调用方写回
        // state.value，thumb 与轨道才会移动（官方示例：onValueChange = { state.value = it }）。
        onValueChange = {
            finishPending = true
            sliderState.value = it
            onValueChange(it)
        },
        onValueChangeFinished = {
            finishPending = false
            onValueChangeFinished?.invoke(sliderState.value.coerceIn(0f, 1f))
        },
        modifier = modifier,
        interactionSource = interactionSource,

        // Thumb：光晕 + 实心白点
        thumb = {
            Box(
                modifier = Modifier.size(18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(Color.White.copy(alpha = 0.22f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(Color.White, CircleShape)
                )
            }
        },

        track = { state ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(100))
                        .background(Color.White.copy(alpha = 0.14f))
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(buffered.coerceIn(0f, 1f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(100))
                        .background(Color.White.copy(alpha = 0.32f))
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(state.value.coerceIn(0f, 1f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(100))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.82f),
                                )
                            )
                        )
                )
            }
        }
    )
}
