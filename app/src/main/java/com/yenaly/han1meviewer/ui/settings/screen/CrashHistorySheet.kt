package com.yenaly.han1meviewer.ui.settings.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.constant.HA1_GITHUB_ISSUE_URL
import com.yenaly.han1meviewer.logic.crash.CrashKind
import com.yenaly.han1meviewer.logic.crash.CrashRecord
import com.yenaly.han1meviewer.logic.crash.CrashSource
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.util.clip.copyToClipboard
import com.yenaly.han1meviewer.util.ext.browse
import java.text.DateFormat
import java.util.Date

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS
private const val WEEK_MS = 7 * DAY_MS

/** 弹层里一次最多排版的堆栈字符数。完整内容可能有好几万字符，全画出来会卡住主线程。 */
private const val MAX_DETAIL_DISPLAY_CHARS = 12_000

/**
 * 「最近崩溃」底部弹层：列出本机记录的最近崩溃，点开可看堆栈并复制。
 *
 * 记录只存在本机，点「复制」或「提交 BUG」才会带出去。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrashHistorySheet(
    records: List<CrashRecord>,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val cleared = stringResource(R.string.crash_cleared)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            shape = RoundedCornerShape(28.dp),
        ) {
            if (records.isEmpty()) {
                CrashHistoryEmpty()
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(top = 16.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "title") {
                        Text(
                            text = stringResource(R.string.about_recent_crashes),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    }
                    itemsIndexed(
                        items = records,
                        key = { index, record -> "${record.source.name}#$index#${record.timeMillis}" },
                    ) { _, record ->
                        CrashRecordCard(record)
                    }
                    item(key = "clear") {
                        TextButton(
                            onClick = {
                                onClear()
                                GlobalToasts.show(cleared, level = GlobalToasts.ToastLevel.INFO)
                            },
                        ) {
                            Text(stringResource(R.string.crash_clear))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CrashHistoryEmpty() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = stringResource(R.string.about_recent_crashes_none),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CrashRecordCard(record: CrashRecord) {
    var expanded by rememberSaveable(record.source, record.timeMillis) { mutableStateOf(false) }
    val context = LocalContext.current
    val kindLabel = stringResource(record.kind.labelRes())
    val copied = stringResource(R.string.copy_to_clipboard)

    Surface(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = record.kind.icon(),
                    contentDescription = null,
                    tint = record.kind.tint(),
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(22.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (record.isMainProcess) kindLabel else "$kindLabel · ${record.processSuffix}",
                        style = MaterialTheme.typography.labelMedium,
                        color = record.kind.tint(),
                    )
                    if (record.title.isNotEmpty()) {
                        Text(
                            text = record.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = if (expanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = record.metaLine(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (record.kind == CrashKind.UNKNOWN) {
                        Text(
                            text = stringResource(R.string.crash_unknown_title),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (record.kind == CrashKind.NATIVE) {
                        Text(
                            text = stringResource(R.string.crash_native_hint),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.crash_detail),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            text = record.detailForDisplay(),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier
                                .fillMaxWidth()
                                // 堆栈可能很长，限制高度后在弹层里滚动
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                        )
                    }
                    val reportText = record.toReportText()
                    Row {
                        TextButton(
                            onClick = {
                                reportText.copyToClipboard(kindLabel)
                                GlobalToasts.show(copied, level = GlobalToasts.ToastLevel.INFO)
                            },
                        ) {
                            Text(stringResource(R.string.crash_copy_record))
                        }
                        TextButton(onClick = { context.browse(HA1_GITHUB_ISSUE_URL) }) {
                            Text(stringResource(R.string.submit_bug))
                        }
                    }
                }
            }
        }
    }
}

/**
 * 崩溃发生时间的展示文本。
 * 兜底记录只知道发生在上次运行期间，就如实这么写，不给一个看起来很精确的时间。
 */
@Composable
internal fun crashTimeText(record: CrashRecord): String {
    if (record.source == CrashSource.CRASHLYTICS_FLAG) {
        return stringResource(R.string.crash_time_last_session)
    }
    val diff = System.currentTimeMillis() - record.timeMillis
    return when {
        diff < MINUTE_MS -> stringResource(R.string.crash_time_just_now)
        diff < HOUR_MS -> pluralQuantity(R.plurals.crash_time_minutes_ago, diff / MINUTE_MS)
        diff < DAY_MS -> pluralQuantity(R.plurals.crash_time_hours_ago, diff / HOUR_MS)
        diff < WEEK_MS -> pluralQuantity(R.plurals.crash_time_days_ago, diff / DAY_MS)
        else -> remember(record.timeMillis) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(record.timeMillis))
        }
    }
}

/** 展示用的堆栈文本：为空给提示，过长截断并说明，复制时用的仍是完整内容。 */
@Composable
private fun CrashRecord.detailForDisplay(): String {
    if (detail.isBlank()) return stringResource(R.string.crash_no_detail)
    if (detail.length <= MAX_DETAIL_DISPLAY_CHARS) return detail
    // 尽量在整行处截断
    val lastNewline = detail.lastIndexOf('\n', MAX_DETAIL_DISPLAY_CHARS - 1)
    val keep = if (lastNewline > MAX_DETAIL_DISPLAY_CHARS / 2) lastNewline + 1 else MAX_DETAIL_DISPLAY_CHARS
    return detail.take(keep) + "\n" + stringResource(R.string.crash_detail_truncated)
}

@Composable
private fun pluralQuantity(resId: Int, quantity: Long): String {
    val count = quantity.toInt()
    return pluralStringResource(resId, count, count)
}

@Composable
private fun CrashRecord.metaLine(): String {
    val parts = mutableListOf(crashTimeText(this))
    if (appVersion.isNotBlank()) parts += appVersion
    if (threadName.isNotBlank()) parts += stringResource(R.string.crash_thread_label, threadName)
    if (!isMainProcess) parts += stringResource(R.string.crash_process_label, processSuffix)
    return parts.joinToString(" · ")
}

/** 复制和反馈用的纯文本，一行元信息加原始堆栈。 */
@Composable
private fun CrashRecord.toReportText(): String {
    return buildString {
        val kindLabel = stringResource(kind.labelRes())
        appendLine(if (title.isBlank()) kindLabel else "$kindLabel: $title")
        appendLine(crashTimeText(this@toReportText))
        if (appVersion.isNotBlank()) appendLine(appVersion)
        if (!isMainProcess) appendLine(stringResource(R.string.crash_process_label, processSuffix))
        if (threadName.isNotBlank()) appendLine(stringResource(R.string.crash_thread_label, threadName))
        if (activityName.isNotBlank()) appendLine("Activity: $activityName")
        appendLine()
        append(detail.ifBlank { stringResource(R.string.crash_no_detail) })
    }
}

internal fun CrashKind.labelRes(): Int = when (this) {
    CrashKind.JAVA -> R.string.crash_kind_java
    CrashKind.NATIVE -> R.string.crash_kind_native
    CrashKind.ANR -> R.string.crash_kind_anr
    CrashKind.UNKNOWN -> R.string.crash_kind_unknown
}

private fun CrashKind.icon(): ImageVector = when (this) {
    CrashKind.JAVA -> Icons.Rounded.BugReport
    CrashKind.NATIVE -> Icons.Rounded.Memory
    CrashKind.ANR -> Icons.Rounded.HourglassEmpty
    CrashKind.UNKNOWN -> Icons.AutoMirrored.Rounded.HelpOutline
}

@Composable
private fun CrashKind.tint(): Color = when (this) {
    CrashKind.JAVA -> MaterialTheme.colorScheme.primary
    CrashKind.NATIVE -> MaterialTheme.colorScheme.error
    CrashKind.ANR -> MaterialTheme.colorScheme.tertiary
    CrashKind.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
}
