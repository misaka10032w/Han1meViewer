package com.yenaly.han1meviewer.ui.yearinreview.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.checkin.screen.buildMonthLabels
import com.yenaly.han1meviewer.ui.checkin.screen.buildYearWeeks
import com.yenaly.han1meviewer.ui.checkin.screen.getContributionLevel
import java.time.LocalDate
import kotlin.math.max

/** 单个柱 / 格的错开入场进度。 */
private fun stagger(progress: Float, index: Int, step: Float = 0.05f, span: Float = 0.45f): Float =
    ((progress - index * step) / span).coerceIn(0f, 1f)

// ---------------------------------------------------------------- 月度柱状图

/**
 * 12 个月的柱状图。[dimAfter] 之后的月份（尚未到来的月份）以淡色显示。
 */
@Composable
fun MonthBarChart(
    values: IntArray,
    highlight: Int?,
    dimAfter: Int,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp),
        ) {
            val gap = 6.dp.toPx()
            val barWidth = (size.width - gap * 11) / 12f
            val maxValue = values.max().coerceAtLeast(1)
            val minWidth = 4.dp.toPx()
            values.forEachIndexed { index, value ->
                val f = eased(stagger(progress, index))
                val barHeight = max(
                    if (value > 0) minWidth else 0f,
                    value.toFloat() / maxValue * (size.height - minWidth) * f,
                )
                val color = when {
                    index > dimAfter -> track.copy(alpha = 0.35f)
                    index == highlight -> tertiary
                    else -> primary
                }
                val radius = CornerRadius(barWidth / 3f, barWidth / 3f)
                val x = index * (barWidth + gap)
                // 淡色月份也画一条基线，保证 12 个位置都能看见
                if (index > dimAfter) {
                    drawRoundRect(track.copy(alpha = 0.35f), Offset(x, size.height - minWidth), Size(barWidth, minWidth), radius)
                }
                drawRoundRect(color, Offset(x, size.height - barHeight), Size(barWidth, barHeight), radius)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            repeat(12) { index ->
                Text(
                    text = (index + 1).toString(),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (index == highlight) MaterialTheme.colorScheme.tertiary else labelColor,
                    fontWeight = if (index == highlight) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 完看率圆环

@Composable
fun RingChart(
    rate: Int,
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 170.dp,
) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = 16.dp.toPx()
            val inset = stroke / 2 + 2.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = primary,
                startAngle = -90f,
                sweepAngle = 360f * rate / 100f * eased(progress),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CountUpText(
                target = rate,
                fraction = progress,
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "% · " + stringResource(R.string.yr_watch_ring_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- 类型环形图

/**
 * 环形图：各段按顺序依次扫出。图例由调用方自行绘制（需要本地化类型名与 emoji）。
 */
@Composable
fun DonutChart(
    weights: List<Float>,
    colors: List<Color>,
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 180.dp,
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = 26.dp.toPx()
            val inset = stroke / 2 + 2.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            val total = weights.sum().takeIf { it > 0f } ?: return@Canvas
            var start = -90f
            weights.forEachIndexed { index, weight ->
                val sweep = weight / total * 360f
                val drawn = sweep * eased(stagger(progress, index, step = 0.08f, span = 0.4f))
                if (drawn > 0f) {
                    drawArc(
                        color = colors[index % colors.size],
                        startAngle = start,
                        sweepAngle = drawn,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Butt),
                    )
                }
                start += sweep
            }
        }
    }
}

/** 环形图默认配色：从主题色派生，五种以内不重复。 */
@Composable
fun donutPalette(): List<Color> {
    val scheme = MaterialTheme.colorScheme
    return listOf(scheme.primary, scheme.tertiary, scheme.secondary, scheme.inversePrimary, scheme.error)
}

// ---------------------------------------------------------------- 24 小时热度条

/**
 * 一行 24 格的热度条，颜色深浅代表该小时的记录数；高峰小时加一圈描边。
 */
@Composable
fun HourHeatStrip(
    hours: IntArray,
    peak: Int,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.tertiary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
        ) {
            val gap = 3.dp.toPx()
            val cellWidth = (size.width - gap * 23) / 24f
            val radius = CornerRadius(cellWidth / 3f, cellWidth / 3f)
            val maxValue = hours.max().coerceAtLeast(1)
            hours.forEachIndexed { index, value ->
                val f = eased(stagger(progress, index, step = 0.03f, span = 0.3f))
                val x = index * (cellWidth + gap)
                drawRoundRect(track.copy(alpha = 0.45f), Offset(x, 0f), Size(cellWidth, size.height), radius)
                if (value > 0) {
                    val alpha = 0.3f + 0.7f * value / maxValue
                    drawRoundRect(
                        primary.copy(alpha = alpha * f),
                        Offset(x, 0f),
                        Size(cellWidth, size.height),
                        radius,
                    )
                }
                if (index == peak && f > 0.5f) {
                    drawRoundRect(
                        color = outline,
                        topLeft = Offset(x - 1.5.dp.toPx(), -1.5.dp.toPx()),
                        size = Size(cellWidth + 3.dp.toPx(), size.height + 3.dp.toPx()),
                        cornerRadius = radius,
                        style = Stroke(2.dp.toPx()),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            listOf(0 to "0", 6 to "6", 12 to "12", 18 to "18", 23 to "23").forEach { [hour, label] ->
                val weight = if (hour == 0 || hour == 23) 1f else 5f
                Text(
                    text = label,
                    modifier = Modifier.weight(weight),
                    style = MaterialTheme.typography.labelSmall,
                    color = labelColor,
                    textAlign = when (hour) {
                        0 -> TextAlign.Start
                        23 -> TextAlign.End
                        else -> TextAlign.Center
                    },
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 年度热力图

/**
 * GitHub 风格的年度打卡热力图（列 = 周，行 = 周一到周日），按周从左到右点亮。
 */
@Composable
fun YearHeatmap(
    heatmap: Map<LocalDate, Int>,
    year: Int,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val weeks = remember(year) { buildYearWeeks(year) }
    val monthFormat = stringResource(R.string.report_month_format)
    val monthLabels = remember(year, weeks, monthFormat) { buildMonthLabels(year, weeks, monthFormat) }
    val dayLabels = listOf(
        stringResource(R.string.mon), stringResource(R.string.tue), stringResource(R.string.wed),
        stringResource(R.string.thu), stringResource(R.string.fri), stringResource(R.string.sat),
        stringResource(R.string.sun),
    )
    val primary = MaterialTheme.colorScheme.primary
    val emptyCell = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val today = LocalDate.now()
    val currentYear = today.year

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val labelWidth = 22.dp
        val cellGap = 3.dp
        val cellSize = (maxWidth - labelWidth - cellGap * (weeks.size - 1)) / weeks.size
        Column {
            // 月份标签行
            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.width(labelWidth))
                Box(modifier = Modifier.weight(1f).height(16.dp)) {
                    monthLabels.forEach { [label, weekIndex] ->
                        Text(
                            text = label,
                            modifier = Modifier.offset(x = (cellSize + cellGap) * weekIndex),
                            style = MaterialTheme.typography.labelSmall,
                            color = labelColor,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            for (dayIndex in 0..6) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 只在隔行显示星期标签，避免拥挤
                    Text(
                        text = dayLabels[dayIndex].takeIf { dayIndex % 2 == 1 }.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = labelColor,
                        modifier = Modifier.width(labelWidth),
                    )
                    weeks.forEachIndexed { weekIndex, week ->
                        val date = week.getOrNull(dayIndex)
                        val count = date?.let { heatmap[it] } ?: 0
                        val level = getContributionLevel(count)
                        val f = eased(stagger(progress, weekIndex, step = 0.022f, span = 0.25f))
                        val isFuture = date != null && year == currentYear && date.isAfter(today)
                        val color = when {
                            isFuture -> Color.Transparent
                            count > 0 -> primary.copy(alpha = (0.3f + level * 0.175f) * f)
                            else -> emptyCell.copy(alpha = emptyCell.alpha * f)
                        }
                        Box(
                            modifier = Modifier
                                .padding(end = cellGap)
                                .size(cellSize)
                                .clip(RoundedCornerShape(2.dp))
                                .background(color),
                        )
                    }
                }
            }
        }
    }
}
