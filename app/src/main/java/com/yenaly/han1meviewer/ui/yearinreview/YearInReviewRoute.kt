package com.yenaly.han1meviewer.ui.yearinreview

import androidx.compose.runtime.Composable
import com.yenaly.han1meviewer.ui.yearinreview.screen.YearInReviewScreen

/**
 * 年度总结路由胶水层。
 *
 * @param onBack 关闭页面
 * @param onNavigateToVideo 点击封面进入影片
 * @param onGoHome 空状态页的「去首页逛逛」
 */
@Composable
fun YearInReviewRouteScreen(
    onBack: () -> Unit,
    onNavigateToVideo: (String) -> Unit,
    onGoHome: () -> Unit,
) {
    YearInReviewScreen(
        onBack = onBack,
        onNavigateToVideo = onNavigateToVideo,
        onGoHome = onGoHome,
    )
}
