package com.yenaly.han1meviewer.ui.player.surface

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.ui.player.HanimePlayerController
import com.yenaly.han1meviewer.ui.player.kernel.KernelType
import kotlin.math.roundToInt

/**
 * 可移动的视频渲染 Surface。
 *
 * 返回一个可组合函数（movableContent），在「折叠头部小窗 / 全屏覆盖层 / 平板分栏左栏」
 * 之间移动时复用同一个 [TextureView] 实例，播放不中断——取代旧版 JZVD
 * 把 View 搬到 decorView 的方案。
 *
 * ### SurfaceTexture 保留技巧（自 JZVD 迁移）
 * - [TextureView.SurfaceTextureListener.onSurfaceTextureDestroyed] 返回 `false`，
 *   纹理由本层持有而不释放；
 * - 跨容器移动时系统会回调 `onSurfaceTextureAvailable` 提供新纹理，
 *   此时把旧纹理 `setSurfaceTexture` 塞回去，渲染管线无缝衔接。
 *
 * @param controller 播放器控制器，负责把纹理挂载到内核并同步尺寸
 */
@Composable
fun rememberMovablePlayerSurface(
    controller: HanimePlayerController,
): @Composable (Modifier, IntSize?) -> Unit {
    return remember(controller) {
        var savedSurfaceTexture: SurfaceTexture? = null
        movableContentOf { modifier: Modifier, maxRenderSize: IntSize? ->
            Box(modifier = modifier, propagateMinConstraints = true) {
                AndroidView(
                    factory = { context ->
                        TextureView(context).apply {
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {

                                override fun onSurfaceTextureAvailable(
                                    surfaceTexture: SurfaceTexture,
                                    width: Int,
                                    height: Int,
                                ) {
                                    val saved = savedSurfaceTexture
                                    if (saved == null) {
                                        savedSurfaceTexture = surfaceTexture
                                        controller.attachSurfaceTexture(surfaceTexture)
                                    } else if (saved !== surfaceTexture) {
                                        // 跨布局移动后 TextureView 提供了新纹理，
                                        // 换回旧纹理避免画面重建、播放中断。
                                        setSurfaceTexture(saved)
                                    }
                                    controller.onSurfaceSizeChanged(width, height)
                                }

                                override fun onSurfaceTextureSizeChanged(
                                    surfaceTexture: SurfaceTexture,
                                    width: Int,
                                    height: Int,
                                ) {
                                    controller.onSurfaceSizeChanged(width, height)
                                }

                                override fun onSurfaceTextureDestroyed(
                                    surfaceTexture: SurfaceTexture,
                                ): Boolean {
                                    // 返回 false：纹理由本层持有，不随 View detach 释放，
                                    // 重新挂载后可继续使用。
                                    return false
                                }

                                override fun onSurfaceTextureUpdated(
                                    surfaceTexture: SurfaceTexture,
                                ) = Unit
                            }
                        }
                    },
                    modifier = Modifier.mpvRenderTarget(controller, maxRenderSize),
                )
            }
        }
    }
}

/** mpv 从预加载起使用固定画布，Compose 只缩放、裁剪画布内居中的视频。 */
@Composable
private fun Modifier.mpvRenderTarget(
    controller: HanimePlayerController,
    maxRenderSize: IntSize?,
): Modifier {
    if (controller.kernelType != KernelType.MpvPlayer) return this
    val video by controller.uiState.collectAsStateWithLifecycle()
    val bounds = maxRenderSize ?: LocalWindowInfo.current.containerSize
    if (bounds.width <= 0 || bounds.height <= 0) return this
    val hasVideoSize = video.videoWidth > 0 && video.videoHeight > 0
    val videoWidth = if (hasVideoSize) video.videoWidth else bounds.width
    val videoHeight = if (hasVideoSize) video.videoHeight else bounds.height
    val renderScale = minOf(bounds.width.toFloat() / videoWidth, bounds.height.toFloat() / videoHeight)
    return clipToBounds().layout { measurable, constraints ->
        val viewportWidth = constraints.constrainWidth(bounds.width)
        val viewportHeight = constraints.constrainHeight(bounds.height)
        val texture = measurable.measure(Constraints.fixed(bounds.width, bounds.height))
        val displayScale = minOf(viewportWidth.toFloat() / videoWidth, viewportHeight.toFloat() / videoHeight)
        val scale = displayScale / renderScale
        layout(viewportWidth, viewportHeight) {
            val x = ((viewportWidth - bounds.width * scale) / 2).roundToInt()
            val y = ((viewportHeight - bounds.height * scale) / 2).roundToInt()
            texture.placeWithLayer(x, y) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
            }
        }
    }
}
