package com.yenaly.han1meviewer.ui.component.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.ui.theme.SpacingLarge
import com.yenaly.han1meviewer.ui.theme.SpacingNormal
import com.yenaly.han1meviewer.ui.theme.VideoNormalCardMinWidth

/**
 * 视频/播放列表网格所在容器的可用宽度。
 *
 * 双栏、多栏布局中应在详情容器外层通过 [CompositionLocalProvider] 提供实际面板宽度；
 * 未提供时回退到整个窗口宽度。
 */
val LocalVideoGridAvailableWidth = compositionLocalOf<Dp?> { null }

/**
 * 双栏详情面板中允许的最小视频卡片宽度。
 *
 * 比全屏单栏的 145dp 略小，避免在 300dp 左右的面板里直接退化成单列，
 * 同时仍能阻止三列或更多列被挤进狭窄区域。
 */
private val SplitPaneMinVideoCardWidth = 120.dp

@Composable
fun getColumnCount(
    itemWidth: Int,
    contentPadding: Dp = SpacingNormal,
    itemSpacing: Dp = SpacingNormal,
): Int {
    val availableWidthDp = currentGridAvailableWidthDp()
    val usableWidth = (availableWidthDp - contentPadding * 2).coerceAtLeast(0.dp)
    return maxOf(
        1,
        ((usableWidth + itemSpacing) / (itemWidth.dp + itemSpacing)).toInt(),
    )
}

@Composable
fun rememberCardResponsiveWidth(
    horizontalPadding: Dp = SpacingLarge,
    itemSpacing: Dp = SpacingNormal
): Pair<Dp, Float> {
    val containerWidth = LocalWindowInfo.current.containerSize.width
    val density = LocalDensity.current
    val currentWidthDp = with(density) { containerWidth.toDp() }

    val isPreview = LocalInspectionMode.current
    val itemsToShow = if (!isPreview) {
        Preferences.horizontalCardCountConfig.countForWidthDp(currentWidthDp.value.toInt())
    } else {
        val estimatedCardWidth = 160.dp
        maxOf(1f, ((currentWidthDp - (horizontalPadding * 2)) / (estimatedCardWidth + itemSpacing)))
    }

    val safeItemsToShow = maxOf(1f, itemsToShow)
    val cardWidth = (currentWidthDp - (horizontalPadding * 2) - (itemSpacing * (safeItemsToShow - 1))) / safeItemsToShow

    return Pair(cardWidth, safeItemsToShow)
}

/**
 * 计算视频网格列数。
 *
 * 设置中的网格列数继续作为个性化偏好，但会结合**实际可用宽度**进行修正：
 * - 手机宽度继续使用自适应列数；
 * - 平板单栏按窗口宽度取偏好列数；
 * - 双栏等窄容器按面板宽度取偏好列数，并按最小卡片宽度限制最大列数，
 *   避免三列甚至更多列被挤进狭窄的详情面板。
 */
@Composable
fun rememberVideoGridColumns(minCardWidth: Dp = VideoNormalCardMinWidth): Int {
    val windowWidthDp = currentWindowWidthDp()
    val availableWidthDp = LocalVideoGridAvailableWidth.current ?: windowWidthDp
    val isPreview = LocalInspectionMode.current
    val isNarrowedContainer = availableWidthDp < windowWidthDp
    val fittingMinWidth = if (isNarrowedContainer) {
        minOf(minCardWidth, SplitPaneMinVideoCardWidth)
    } else {
        minCardWidth
    }
    val maxFittingColumns = videoGridColumnsForWidth(availableWidthDp, fittingMinWidth)

    if (isPreview) return maxOf(2, maxFittingColumns)

    val useTabletColumns = windowWidthDp.value >=
            WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND
    if (!useTabletColumns) return maxOf(2, maxFittingColumns)

    val preferredColumns = Preferences.searchGridColumnsConfig
        .columnsForWidthDp(availableWidthDp.value.toInt())
        .coerceAtLeast(1)
    return if (isNarrowedContainer) {
        minOf(preferredColumns, maxFittingColumns).coerceAtLeast(1)
    } else {
        preferredColumns
    }
}

@Composable
private fun currentWindowWidthDp(): Dp = with(LocalDensity.current) {
    LocalWindowInfo.current.containerSize.width.toDp()
}

@Composable
private fun currentGridAvailableWidthDp(): Dp {
    val windowWidthDp = currentWindowWidthDp()
    return LocalVideoGridAvailableWidth.current ?: windowWidthDp
}

private fun videoGridColumnsForWidth(width: Dp, minCardWidth: Dp): Int {
    val usableWidth = (width - SpacingNormal * 2).coerceAtLeast(0.dp)
    return maxOf(
        1,
        ((usableWidth + SpacingNormal) / (minCardWidth + SpacingNormal)).toInt(),
    )
}
