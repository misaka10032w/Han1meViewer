package com.yenaly.han1meviewer.ui.component.notification

import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 与网站一致：1–99 显示数字，超过 99 显示 99+。 */
fun formatUnreadNotificationCount(count: Int): String =
    if (count > 99) "99+" else count.coerceAtLeast(0).toString()

/**
 * 「我的」导航按钮使用的未读角标，与铃铛共用同一份状态和同一套截断规则。
 * 计数为 0 时不占位、不绘制。
 */
@Composable
fun UnreadNotificationBadge(
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    BadgedBox(
        badge = {
            if (count > 0) {
                // BadgedBox 默认把角标压在图标右上角；再向右上让出间距，避免遮住主图标。
                val horizontalOffset = when {
                    count > 99 -> 12.dp
                    count >= 10 -> 10.dp
                    else -> 8.dp
                }
                Badge(
                    modifier = modifier.offset(x = horizontalOffset, y = (-6).dp),
                    containerColor = Color(0xFFCC0000),
                    contentColor = Color.White,
                ) {
                    Text(formatUnreadNotificationCount(count))
                }
            }
        }
    ) {
        content()
    }
}
