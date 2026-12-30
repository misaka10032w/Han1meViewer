package com.yenaly.han1meviewer.ui.component.dialog

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview
import com.yenaly.han1meviewer.worker.BatchDownloadHelper

/**
 * 批量入队弹窗。
 *
 * 处理中不提供任何按钮，也不能通过返回键或点击外部关闭；全部处理完成后切换为结果态，
 * 此时只有点击“好的”确认才会关闭。
 */

@Composable
fun BatchDownloadEnqueueDialog(
    progress: BatchDownloadHelper.EnqueueProgress?,
    runningTitle: String,
    onAcknowledge: () -> Unit,
) {
    val finished = progress?.isFinished == true
    val total = progress?.total ?: 0
    val current = progress?.current ?: 0
    val targetFraction = if (total > 0) {
        (current.toFloat() / total).coerceIn(0f, 1f)
    } else {
        0f
    }

    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(
            durationMillis = 400,
            easing = FastOutSlowInEasing,
        ),
        label = "batch_download_progress",
    )

    val queued = progress?.queued ?: 0
    val skipped = progress?.skipped ?: 0
    val failed = progress?.failed ?: 0

    val colors = MaterialTheme.colorScheme

    ConfirmDialog(
        visible = true,
        title = if (finished) {
            stringResource(R.string.batch_download_finished_title)
        } else {
            runningTitle
        },
        message = null,
        confirmText = if (finished) {
            stringResource(R.string.ok)
        } else null,
        dismissText = null,
        onConfirm = onAcknowledge,
        onDismiss = {},
        cancelable = false,
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // 状态图标
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(64.dp)
                        .background(
                            color = if (finished) {
                                colors.tertiaryContainer
                            } else {
                                colors.primaryContainer
                            },
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (finished) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.Downloading
                        },
                        contentDescription = null,
                        tint = if (finished) {
                            colors.onTertiaryContainer
                        } else {
                            colors.onPrimaryContainer
                        },
                        modifier = Modifier.size(32.dp),
                    )
                }

                if (!finished) {
                    // 处理中
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (progress == null || total <= 0) {
                                    stringResource(R.string.batch_download_enqueuing_title)
                                } else {
                                    stringResource(
                                        R.string.batch_download_enqueuing,
                                        current,
                                        total,
                                    )
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                            )

                            if (total > 0) {
                                Text(
                                    text = "${(animatedFraction * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.primary,
                                )
                            }
                        }

                        if (progress == null || total <= 0) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                            )
                        } else {
                            LinearWavyProgressIndicator(
                                progress = { animatedFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                            )
                        }
                    }
                }

                // 统计信息
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BatchDownloadStatItem(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.batch_download_added),
                        value = queued,
                        icon = Icons.Rounded.CheckCircle,
                        color = colors.primary,
                    )

                    BatchDownloadStatItem(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.batch_download_skipped),
                        value = skipped,
                        icon = Icons.Rounded.SkipNext,
                        color = colors.secondary,
                    )

                    BatchDownloadStatItem(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.batch_download_failed),
                        value = failed,
                        icon = Icons.Rounded.ErrorOutline,
                        color = if (failed > 0) {
                            colors.error
                        } else {
                            colors.onSurfaceVariant
                        },
                    )
                }
            }
        },
    )
}

@Composable
private fun BatchDownloadStatItem(
    label: String,
    value: Int,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(20.dp),
        )

        AnimatedContent(
            targetState = value,
            transitionSpec = {
                (fadeIn(tween(180)) + slideInVertically { it / 3 }) togetherWith
                        (fadeOut(tween(180)) + slideOutVertically { -it / 3 })
            },
            label = "batch_download_stat",
        ) { count ->
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = color,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}


@Preview(
    name = "处理中 - 浅色",
    showBackground = true, showSystemUi = true,
)
@Composable
private fun BatchDownloadEnqueueDialogRunningPreview() {
    ComponentPreview {
        BatchDownloadEnqueueDialog(
            progress = BatchDownloadHelper.EnqueueProgress(
                current = 12,
                total = 30,
                queued = 10,
                skipped = 2,
                failed = 0,
                isFinished = false,
            ),
            runningTitle = "正在加入下载队列",
            onAcknowledge = {},
        )
    }
}

@Preview(
    name = "处理中 - 深色",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true, showSystemUi = true,
)
@Composable
private fun BatchDownloadEnqueueDialogRunningDarkPreview() {
    ComponentPreview {
        BatchDownloadEnqueueDialog(
            progress = BatchDownloadHelper.EnqueueProgress(
                current = 18,
                total = 30,
                queued = 15,
                skipped = 2,
                failed = 1,
                isFinished = false,
            ),
            runningTitle = "正在加入下载队列",
            onAcknowledge = {},
        )
    }
}

@Preview(
    name = "初始化加载中",
    showBackground = true, showSystemUi = true,
)
@Composable
private fun BatchDownloadEnqueueDialogLoadingPreview() {
    ComponentPreview {
        BatchDownloadEnqueueDialog(
            progress = null,
            runningTitle = "正在加入下载队列",
            onAcknowledge = {},
        )
    }
}

@Preview(
    name = "完成 - 全部成功",
    showBackground = true, showSystemUi = true,
)
@Composable
private fun BatchDownloadEnqueueDialogSuccessPreview() {
    ComponentPreview {
        BatchDownloadEnqueueDialog(
            progress = BatchDownloadHelper.EnqueueProgress(
                current = 30,
                total = 30,
                queued = 30,
                skipped = 0,
                failed = 0,
                isFinished = true,
            ),
            runningTitle = "正在加入下载队列",
            onAcknowledge = {},
        )
    }
}

@Preview(
    name = "完成 - 存在失败",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true, showSystemUi = true,
)
@Composable
private fun BatchDownloadEnqueueDialogFailedPreview() {
    ComponentPreview {
        BatchDownloadEnqueueDialog(
            progress = BatchDownloadHelper.EnqueueProgress(
                current = 30,
                total = 30,
                queued = 22,
                skipped = 5,
                failed = 3,
                isFinished = true,
            ),
            runningTitle = "正在加入下载队列",
            onAcknowledge = {},
        )
    }
}
