package com.yenaly.han1meviewer.ui.yearinreview

import androidx.compose.runtime.Composable
import com.yenaly.han1meviewer.ui.yearinreview.screen.YearInReviewScreen

/**
 * 年度总结路由胶水层。
 *
 * @param onBack 关闭页面
 * @param onNavigateToVideo 点击封面进入影片
 * @param onGoHome 空状态页的「去首页逛逛」
 * @param userName 已登录时的用户名，会融入部分文案；未登录为 null
 */
@Composable
fun YearInReviewRouteScreen(
    onBack: () -> Unit,
    onNavigateToVideo: (String) -> Unit,
    onGoHome: () -> Unit,
    userName: String?,
) {
    YearInReviewScreen(
        onBack = onBack,
        onNavigateToVideo = onNavigateToVideo,
        onGoHome = onGoHome,
        userName = userName,
    )
}
