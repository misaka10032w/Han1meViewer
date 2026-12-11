package com.yenaly.han1meviewer.ui.yearinreview

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog

/**
 * 进入应用时的年度总结引导弹窗（上线季内每天最多一次，没有「不再提示」）。
 *
 * @param year 引导查看的报告年份
 * @param userName 已登录时的用户名，会出现在标题里；未登录为 null
 */
@Composable
fun YearInReviewPromptDialog(
    visible: Boolean,
    year: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    userName: String? = null,
) {
    ConfirmDialog(
        visible = visible,
        title = if (userName.isNullOrBlank()) {
            stringResource(R.string.yr_launch_dialog_title, year)
        } else {
            stringResource(R.string.yr_launch_dialog_title_named, userName, year)
        },
        message = null,
        confirmText = stringResource(R.string.yr_launch_dialog_cta),
        dismissText = stringResource(R.string.yr_launch_dialog_later),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.drawable.yr_handheld_report),
                    contentDescription = null,
                    modifier = Modifier
                        .size(120.dp)
                        .clip(RoundedCornerShape(24.dp)),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.yr_launch_dialog_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.yr_local_only_badge),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
            }
        },
    )
}
