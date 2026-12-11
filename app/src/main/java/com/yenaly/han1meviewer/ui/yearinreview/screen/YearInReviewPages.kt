package com.yenaly.han1meviewer.ui.yearinreview.screen

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.component.video.RetryableImage
import com.yenaly.han1meviewer.ui.yearinreview.component.BigNumber
import com.yenaly.han1meviewer.ui.yearinreview.component.CountChipFlow
import com.yenaly.han1meviewer.ui.yearinreview.component.CoverRow
import com.yenaly.han1meviewer.ui.yearinreview.component.CoverWall
import com.yenaly.han1meviewer.ui.yearinreview.component.LocalCoverLoadFailed
import com.yenaly.han1meviewer.ui.yearinreview.component.HChanBubble
import com.yenaly.han1meviewer.ui.yearinreview.component.HeroCover
import com.yenaly.han1meviewer.ui.yearinreview.component.HourHeatStrip
import com.yenaly.han1meviewer.ui.yearinreview.component.IllustrationCard
import com.yenaly.han1meviewer.ui.yearinreview.component.MonthBarChart
import com.yenaly.han1meviewer.ui.yearinreview.component.QuoteCard
import com.yenaly.han1meviewer.ui.yearinreview.component.RevealState
import com.yenaly.han1meviewer.ui.yearinreview.component.RingChart
import com.yenaly.han1meviewer.ui.yearinreview.component.SectionLabel
import com.yenaly.han1meviewer.ui.yearinreview.component.StatTileRow
import com.yenaly.han1meviewer.ui.yearinreview.component.YearHeatmap
import com.yenaly.han1meviewer.ui.yearinreview.component.YearInReviewPageLayout
import com.yenaly.han1meviewer.ui.yearinreview.component.reveal
import com.yenaly.han1meviewer.ui.yearinreview.model.Chronotype
import com.yenaly.han1meviewer.ui.yearinreview.model.CoverRef
import com.yenaly.han1meviewer.ui.yearinreview.model.DishBreadth
import com.yenaly.han1meviewer.ui.yearinreview.model.Personality
import com.yenaly.han1meviewer.ui.yearinreview.model.PersonalityReason
import com.yenaly.han1meviewer.ui.yearinreview.model.WatchRateTier
import com.yenaly.han1meviewer.ui.yearinreview.model.YearInReviewReport
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

// ---------------------------------------------------------------- 格式化工具

@Composable
fun formatBytes(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

@Composable
fun formatLongDate(date: LocalDate): String {
    // 取自可观察的 Configuration，语言切换后随之更新（而非 Locale.getDefault()）
    val locale = LocalConfiguration.current.locales[0]
    return date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
}

@Composable
fun formatMinutes(totalMinutes: Long): String {
    if (totalMinutes < 60) {
        return pluralStringResource(R.plurals.yr_minutes_format, totalMinutes.toInt(), totalMinutes.toInt())
    }
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return stringResource(R.string.yr_hours_minutes_format, hours.toInt(), minutes.toInt())
}

@Composable
fun timesText(count: Int): String = pluralStringResource(R.plurals.yr_times_format, count, count)

@Composable
fun videosText(count: Int): String = pluralStringResource(R.plurals.yr_videos_format, count, count)

@Composable
fun daysText(count: Int): String = pluralStringResource(R.plurals.yr_days_format, count, count)

private fun peakHourOf(vararg arrays: IntArray): Int {
    var peak = 0
    var best = -1
    for (hour in 0..23) {
        val value = arrays.sumOf { it[hour] }
        if (value > best) {
            best = value
            peak = hour
        }
    }
    return peak
}

private fun percent(part: Int, total: Int): Int = if (total <= 0) 0 else (part * 100f / total).roundToInt()

// ---------------------------------------------------------------- P0 封面

@Composable
fun CoverPage(
    report: YearInReviewReport,
    availableYears: List<Int>,
    reveal: RevealState,
    onYearSelected: (Int) -> Unit,
    userName: String?,
) {
    val named = !userName.isNullOrBlank()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        IllustrationCard(
            resId = R.drawable.yr_cover,
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .aspectRatio(4f / 5f)
                .reveal(reveal.at(0), slide = 28.dp),
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = report.year.toString(),
            modifier = Modifier.reveal(reveal.at(1)),
            style = MaterialTheme.typography.displayLarge,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.yr_report_of_year, report.year),
            modifier = Modifier.reveal(reveal.at(2)),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = if (named) stringResource(R.string.yr_cover_subtitle_named, userName) else stringResource(R.string.yr_cover_subtitle),
            modifier = Modifier
                .fillMaxWidth()
                .reveal(reveal.at(3)),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Box(modifier = Modifier.reveal(reveal.at(4))) {
            HChanBubble(
                text = if (named) stringResource(R.string.yr_cover_bubble_named, userName) else stringResource(R.string.yr_cover_bubble),
                resId = R.drawable.yr_avatar,
            )
        }
        if (availableYears.size > 1) {
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.reveal(reveal.at(5)),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                availableYears.take(4).forEach { year ->
                    FilterChip(
                        selected = year == report.year,
                        onClick = { onYearSelected(year) },
                        label = { Text(year.toString()) },
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.yr_local_only_badge),
            modifier = Modifier.reveal(reveal.at(6)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (report.isOngoing) {
            Text(
                text = stringResource(R.string.yr_ongoing_note),
                modifier = Modifier.reveal(reveal.at(6)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            )
        }
        Spacer(modifier = Modifier.height(72.dp))
    }
}

// ---------------------------------------------------------------- P1 相伴

@Composable
fun TogetherPage(report: YearInReviewReport, reveal: RevealState) {
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_days_kicker),
        title = stringResource(R.string.yr_days_since, report.installDate?.let { formatLongDate(it) }.orEmpty()),
        titleStyle = MaterialTheme.typography.titleLarge,
        illustration = {
            IllustrationCard(
                resId = R.drawable.yr_point,
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .aspectRatio(1f),
            )
        },
        contentStartIndex = 4,
    ) { start ->
        BigNumber(
            value = report.daysTogether.toInt(),
            unit = stringResource(R.string.yr_days_unit),
            fraction = reveal.at(start),
        )
        if (report.daysTogether > 365) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.yr_days_long),
                modifier = Modifier.reveal(reveal.at(start + 1)),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = stringResource(R.string.yr_days_footnote),
            modifier = Modifier.reveal(reveal.at(start + 2)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            textAlign = TextAlign.Center,
        )
    }
}

// ---------------------------------------------------------------- P2 观影总览

@Composable
fun WatchOverviewPage(report: YearInReviewReport, reveal: RevealState) {
    val quip = when (report.watchRateTier) {
        WatchRateTier.NONE -> R.string.yr_watch_rate_none
        WatchRateTier.PICKER -> R.string.yr_watch_rate_picker
        WatchRateTier.CURIOUS -> R.string.yr_watch_rate_curious
        WatchRateTier.MOSTLY -> R.string.yr_watch_rate_mostly
        WatchRateTier.PERFECTIONIST -> R.string.yr_watch_rate_perfectionist
    }
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_watch_kicker),
        title = stringResource(R.string.yr_watch_count_title, report.watch.count),
        subtitle = stringResource(
            R.string.yr_watch_watched_sub,
            report.watch.watchedRate,
            report.watch.watchedCount,
        ),
        footnote = stringResource(R.string.yr_watch_footnote),
    ) { start ->
        RingChart(
            rate = report.watch.watchedRate,
            progress = reveal.at(start, span = 0.7f),
            modifier = Modifier.reveal(reveal.at(start)),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(quip),
            modifier = Modifier
                .fillMaxWidth()
                .reveal(reveal.at(start + 1)),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary,
        )
        if (report.watch.totalMinutes > 0) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.yr_watch_minutes_sub, formatMinutes(report.watch.totalMinutes)),
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(start + 2)),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- P3 月度节奏

@Composable
fun MonthlyPage(report: YearInReviewReport, reveal: RevealState, today: LocalDate) {
    val monthly = report.watch.monthly
    val peak = monthly.indices.maxByOrNull { monthly[it] } ?: 0
    val peakValue = monthly[peak]
    val minValue = monthly.min()
    val lowest = monthly.indices.firstOrNull { monthly[it] == minValue } ?: 0
    val quipRes = when (peak + 1) {
        12 -> R.string.yr_month_quip_dec
        7, 8 -> R.string.yr_month_quip_summer
        1, 2 -> R.string.yr_month_quip_newyear
        else -> R.string.yr_month_quip_generic
    }
    val dimAfter = if (report.isOngoing) today.monthValue - 1 else 12
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_month_kicker),
        title = stringResource(R.string.yr_month_title, peak + 1),
        subtitle = stringResource(
            R.string.yr_month_sub,
            peakValue,
            percent(peakValue, report.watch.count),
        ),
    ) { start ->
        MonthBarChart(
            values = monthly,
            highlight = peak,
            dimAfter = dimAfter,
            progress = reveal.linear(delay = 0.1f, span = 0.8f),
            modifier = Modifier.reveal(reveal.at(start)),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(quipRes),
            modifier = Modifier
                .fillMaxWidth()
                .reveal(reveal.at(start + 1)),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary,
        )
        if (lowest != peak) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = buildString {
                    append(stringResource(R.string.yr_month_lowest, lowest + 1, minValue))
                    if (minValue < 3) append(" ").append(stringResource(R.string.yr_month_lowest_sage))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(start + 2)),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- P4 时段

@Composable
fun ChronoPage(report: YearInReviewReport, reveal: RevealState) {
    val type = report.chronotype
    val peak = peakHourOf(report.watch.hourOfDay, report.checkIn.hourOfDay)
    val title = stringResource(type.titleRes)
    val desc = when (type) {
        Chronotype.DEEP_NIGHT -> stringResource(R.string.yr_chrono_desc_deep_night, peak)
        Chronotype.MIDNIGHT -> stringResource(R.string.yr_chrono_desc_midnight, peak)
        Chronotype.MORNING -> stringResource(R.string.yr_chrono_desc_morning)
        Chronotype.AFTERNOON -> stringResource(R.string.yr_chrono_desc_afternoon)
        Chronotype.EVENING -> stringResource(R.string.yr_chrono_desc_evening, peak)
        Chronotype.NONE -> stringResource(R.string.yr_chrono_desc_none)
    }
    val night = type == Chronotype.DEEP_NIGHT || type == Chronotype.MIDNIGHT
    val hasCheckIn = report.checkIn.total > 0
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_chrono_kicker),
        title = title,
        subtitle = desc,
        illustration = if (night) {
            {
                IllustrationCard(
                    resId = R.drawable.yr_night,
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .aspectRatio(1f),
                )
            }
        } else null,
        contentStartIndex = if (night) 4 else 3,
    ) { start ->
        Text(
            text = stringResource(R.string.yr_chrono_peak, peak),
            modifier = Modifier.reveal(reveal.at(start)),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.yr_chrono_watch_row),
            modifier = Modifier
                .fillMaxWidth()
                .reveal(reveal.at(start + 1)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(modifier = Modifier.reveal(reveal.at(start + 1))) {
            HourHeatStrip(
                hours = report.watch.hourOfDay,
                peak = peak,
                progress = reveal.linear(delay = 0.15f, span = 0.7f),
            )
        }
        if (hasCheckIn) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.yr_chrono_checkin_row),
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(start + 2)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(modifier = Modifier.reveal(reveal.at(start + 2))) {
                HourHeatStrip(
                    hours = report.checkIn.hourOfDay,
                    peak = peak,
                    progress = reveal.linear(delay = 0.2f, span = 0.7f),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- P5 口味

@Composable
fun TastePage(report: YearInReviewReport, reveal: RevealState, onOpenVideo: (String) -> Unit) {
    val onCoverFailed = LocalCoverLoadFailed.current
    val watch = report.watch
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_taste_kicker),
        title = stringResource(R.string.yr_taste_title),
        footnote = if (watch.topTags.isEmpty()) stringResource(R.string.yr_taste_hint) else null,
    ) { start ->
        var index = start
        if (watch.topTags.isNotEmpty()) {
            SectionLabel(stringResource(R.string.yr_taste_tags), Modifier.reveal(reveal.at(index++)))
            Spacer(modifier = Modifier.height(8.dp))
            CountChipFlow(watch.topTags, Modifier.reveal(reveal.at(index++)), localize = true)
            Spacer(modifier = Modifier.height(14.dp))
        }
        if (watch.topArtists.isNotEmpty()) {
            SectionLabel(stringResource(R.string.yr_taste_artists), Modifier.reveal(reveal.at(index++)))
            Spacer(modifier = Modifier.height(8.dp))
            CountChipFlow(watch.topArtists, Modifier.reveal(reveal.at(index++)), localize = true)
            Spacer(modifier = Modifier.height(14.dp))
        }
        if (watch.topGenres.isNotEmpty()) {
            SectionLabel(stringResource(R.string.yr_taste_genres), Modifier.reveal(reveal.at(index++)))
            Spacer(modifier = Modifier.height(8.dp))
            CountChipFlow(watch.topGenres, Modifier.reveal(reveal.at(index++)), localize = true)
            Spacer(modifier = Modifier.height(14.dp))
        }
        if (watch.topVideos.isNotEmpty()) {
            SectionLabel(stringResource(R.string.yr_taste_rewatch_title), Modifier.reveal(reveal.at(index++)))
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.yr_taste_rewatch_sub),
                modifier = Modifier.reveal(reveal.at(index++)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            watch.topVideos.take(3).forEachIndexed { i, video ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenVideo(video.videoCode) }
                        .reveal(reveal.at(index + i, step = 0.06f)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val placeholder = painterResource(R.drawable.h_chan_loading)
                    val error = painterResource(R.drawable.h_chan_load_failed)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .width(110.dp)
                            .aspectRatio(16f / 9f),
                    ) {
                        if (video.coverUrl.isBlank()) {
                            Box(Modifier.fillMaxSize())
                        } else {
                            RetryableImage(
                                model = video.coverUrl,
                                contentDescription = video.title,
                                modifier = Modifier.fillMaxSize(),
                                placeholder = placeholder,
                                error = error,
                                contentScale = ContentScale.Crop,
                                onLoadFailed = onCoverFailed?.let { report -> { report(video.videoCode) } },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = video.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = timesText(video.count),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- P6 封面墙

@Composable
fun WallPage(report: YearInReviewReport, reveal: RevealState, onOpenVideo: (String) -> Unit) {
    val covers = report.watch.covers
    val sub = if (covers.size < report.watch.count) {
        stringResource(R.string.yr_wall_sub_sample, report.watch.count, covers.size)
    } else {
        stringResource(R.string.yr_wall_sub_all)
    }
    val earliest = report.watch.earliest
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_wall_kicker),
        title = stringResource(R.string.yr_wall_title),
        subtitle = sub,
    ) { start ->
        CoverWall(covers = covers, reveal = reveal, onOpen = onOpenVideo, modifier = Modifier.padding(top = 4.dp))
        if (earliest != null && report.watch.earliestDate != null) {
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.yr_wall_earliest, formatLongDate(report.watch.earliestDate), earliest.title),
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(start + 5)),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- P7 打卡战绩

@Composable
fun CheckInPage(report: YearInReviewReport, reveal: RevealState) {
    val tier = report.checkInTier
    val hot = report.checkIn.total >= 69
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_checkin_kicker),
        title = stringResource(tier.titleRes),
        subtitle = stringResource(tier.descRes, report.checkIn.total),
        footnote = stringResource(R.string.yr_checkin_footnote),
        illustration = if (hot) {
            {
                IllustrationCard(
                    resId = R.drawable.yr_fire,
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .aspectRatio(1f),
                )
            }
        } else null,
        contentStartIndex = if (hot) 4 else 3,
    ) { start ->
        BigNumber(
            value = report.checkIn.total,
            unit = stringResource(R.string.yr_poster_unit_times),
            fraction = reveal.at(start),
        )
        Spacer(modifier = Modifier.height(16.dp))
        StatTileRow(
            items = listOf(
                stringResource(R.string.yr_checkin_days_label) to daysText(report.checkIn.days),
                stringResource(R.string.yr_checkin_streak_label) to daysText(report.checkIn.bestStreak),
            ),
            modifier = Modifier.reveal(reveal.at(start + 1)),
        )
        Spacer(modifier = Modifier.height(20.dp))
        if (report.checkIn.total > 0) {
            YearHeatmap(
                heatmap = report.checkIn.heatmap,
                year = report.year,
                progress = reveal.linear(delay = 0.2f, span = 0.7f),
                modifier = Modifier.reveal(reveal.at(start + 2)),
            )
        } else {
            Text(
                text = stringResource(R.string.yr_checkin_none_hint),
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(start + 2)),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- P9 配菜 / 语录

@Composable
fun DishPage(report: YearInReviewReport, reveal: RevealState, onOpenVideo: (String) -> Unit) {
    val dish = report.sideDish
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_dish_kicker),
        title = stringResource(R.string.yr_dish_title),
    ) { start ->
        var index = start
        if (dish != null) {
            HeroCover(
                cover = CoverRef(dish.videoCode, dish.title, dish.coverUrl),
                modifier = Modifier.reveal(reveal.at(index++)),
                badge = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(8.dp),
                    ) {
                        Text(
                            text = timesText(dish.count),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                },
                onClick = dish.videoCode.takeIf { it.isNotBlank() }?.let { code -> { onOpenVideo(code) } },
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.yr_dish_sub, dish.title, dish.count),
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(index++)),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = when (report.dishBreadth) {
                    DishBreadth.ONE -> stringResource(R.string.yr_dish_breadth_one)
                    DishBreadth.FEW -> stringResource(R.string.yr_dish_breadth_few, dish.unique)
                    DishBreadth.WIDE -> stringResource(R.string.yr_dish_breadth_wide, dish.unique)
                    DishBreadth.NONE -> stringResource(R.string.yr_dish_breadth_none)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(index++)),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (report.checkIn.totalFeelingChars > 0 && report.checkIn.longestFeeling.isNotBlank()) {
            Spacer(modifier = Modifier.height(22.dp))
            SectionLabel(stringResource(R.string.yr_feeling_title), Modifier.reveal(reveal.at(index++)))
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.yr_feeling_sub, report.checkIn.totalFeelingChars),
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(index++)),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            QuoteCard(
                quote = report.checkIn.longestFeeling,
                modifier = Modifier.reveal(reveal.at(index++)),
            )
        }
    }
}

// ---------------------------------------------------------------- P10 搜索

@Composable
fun SearchPage(report: YearInReviewReport, reveal: RevealState) {
    val search = report.search
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_search_kicker),
        title = stringResource(R.string.yr_search_title, search.advancedCount),
        subtitle = stringResource(R.string.yr_search_simple_sub, search.simpleCount).takeIf { search.simpleCount > 0 },
    ) { start ->
        var index = start
        if (search.topQueries.isNotEmpty()) {
            SectionLabel(stringResource(R.string.yr_search_top_queries), Modifier.reveal(reveal.at(index++)))
            Spacer(modifier = Modifier.height(8.dp))
            CountChipFlow(search.topQueries, Modifier.reveal(reveal.at(index++)))
            Spacer(modifier = Modifier.height(14.dp))
        }
        if (search.topTags.isNotEmpty()) {
            SectionLabel(stringResource(R.string.yr_search_tags), Modifier.reveal(reveal.at(index++)))
            Spacer(modifier = Modifier.height(8.dp))
            CountChipFlow(search.topTags, Modifier.reveal(reveal.at(index++)), localize = true)
            Spacer(modifier = Modifier.height(14.dp))
        }
        if (search.topBrands.isNotEmpty()) {
            SectionLabel(stringResource(R.string.yr_search_brands), Modifier.reveal(reveal.at(index++)))
            Spacer(modifier = Modifier.height(8.dp))
            CountChipFlow(search.topBrands, Modifier.reveal(reveal.at(index++)), localize = true)
            Spacer(modifier = Modifier.height(14.dp))
        }
        if (search.topGenres.isNotEmpty()) {
            SectionLabel(stringResource(R.string.yr_search_genres), Modifier.reveal(reveal.at(index++)))
            Spacer(modifier = Modifier.height(8.dp))
            CountChipFlow(search.topGenres, Modifier.reveal(reveal.at(index++)), localize = true)
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.yr_search_quip),
            modifier = Modifier
                .fillMaxWidth()
                .reveal(reveal.at(index)),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

// ---------------------------------------------------------------- P11 下载

@Composable
fun DownloadPage(report: YearInReviewReport, reveal: RevealState, onOpenVideo: (String) -> Unit) {
    val download = report.download
    val quipRes = when {
        download.count == 0 -> R.string.yr_download_quip_zero
        download.totalBytes >= 100L * 1024 * 1024 * 1024 -> R.string.yr_download_quip_huge
        else -> R.string.yr_download_quip_normal
    }
    val sizeText = formatBytes(download.totalBytes)
    val sizeSub = download.topQuality?.let { stringResource(R.string.yr_download_size_sub, sizeText, it) }
        ?: stringResource(R.string.yr_download_size_sub_no_quality, sizeText)
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_download_kicker),
        title = stringResource(R.string.yr_download_title, download.count),
        subtitle = sizeSub.takeIf { download.count > 0 },
    ) { start ->
        BigNumber(
            value = download.count,
            unit = stringResource(R.string.yr_poster_unit_videos),
            fraction = reveal.at(start),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(quipRes),
            modifier = Modifier
                .fillMaxWidth()
                .reveal(reveal.at(start + 1)),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary,
        )
        if (download.covers.isNotEmpty()) {
            Spacer(modifier = Modifier.height(20.dp))
            CoverRow(
                covers = download.covers,
                reveal = reveal,
                onOpen = onOpenVideo,
                modifier = Modifier.reveal(reveal.at(start + 2)),
            )
        }
    }
}

// ---------------------------------------------------------------- P12 关键帧

@Composable
fun KeyframePage(report: YearInReviewReport, reveal: RevealState) {
    val keyframe = report.keyframe
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_keyframe_kicker),
        title = stringResource(
            R.string.yr_keyframe_title,
            keyframe.keyframes,
        ),
        subtitle = stringResource(
            R.string.yr_keyframe_sub,
            keyframe.videos,
            keyframe.prompts,
        ),
    ) { start ->
        StatTileRow(
            items = listOf(
                stringResource(R.string.yr_keyframe_videos_label) to keyframe.videos.toString(),
                stringResource(R.string.yr_keyframe_prompts_label) to keyframe.prompts.toString(),
                stringResource(R.string.shared) to keyframe.imported.toString(),
            ),
            modifier = Modifier.reveal(reveal.at(start)),
        )
        Spacer(modifier = Modifier.height(16.dp))
        if (keyframe.imported > 0) {
            Text(
                text = stringResource(R.string.yr_keyframe_imported, keyframe.imported),
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(start + 1)),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
        if (keyframe.keyframes >= 50) {
            Text(
                text = stringResource(R.string.yr_keyframe_quip_many),
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(start + 2)),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

// ---------------------------------------------------------------- P13 称号

@Composable
fun personaDescription(report: YearInReviewReport, personality: Personality): String {
    val peak = peakHourOf(report.watch.hourOfDay, report.checkIn.hourOfDay)
    return when (personality) {
        Personality.LEGEND -> stringResource(R.string.yr_persona_legend_desc, report.checkIn.total)
        Personality.CAPTAIN -> stringResource(R.string.yr_persona_captain_desc, report.checkIn.days)
        Personality.KEYFRAME_RADAR -> stringResource(R.string.yr_persona_radar_desc, report.keyframe.keyframes)
        Personality.HOARDER -> stringResource(
            R.string.yr_persona_hoarder_desc,
            report.download.count,
            formatBytes(report.download.totalBytes),
        )

        Personality.NIGHT_SAGE -> stringResource(
            R.string.yr_persona_night_sage_desc,
            report.checkIn.total,
            report.checkIn.totalFeelingChars,
        )

        Personality.SCHOLAR -> stringResource(R.string.yr_persona_scholar_desc, report.checkIn.totalFeelingChars)
        Personality.FIRST_LOVE -> stringResource(
            R.string.yr_persona_first_love_desc,
            report.watch.topVideos.firstOrNull()?.count ?: 0,
        )
        Personality.NEW_CHASER -> stringResource(R.string.yr_persona_new_chaser_desc, report.watch.newestRatio)
        Personality.ARCHAEOLOGIST -> stringResource(R.string.yr_persona_archaeologist_desc, report.watch.newestRatio)
        Personality.COMPLETIONIST -> stringResource(R.string.yr_persona_completionist_desc, report.watch.watchedRate)
        Personality.SPEEDRUNNER -> stringResource(R.string.yr_persona_speedrunner_desc, report.watch.watchedRate)
        Personality.CENTURY_CLUB -> stringResource(R.string.yr_persona_century_desc, report.watch.count)
        Personality.GOURMET -> stringResource(R.string.yr_persona_gourmet_desc, report.sideDish?.unique ?: 0)
        Personality.FAITHFUL -> stringResource(R.string.yr_persona_faithful_desc, report.sideDish?.count ?: 0)
        Personality.SEARCHER -> stringResource(
            R.string.yr_persona_searcher_desc,
            report.search.advancedCount + report.search.simpleCount,
        )
        Personality.SPRINT_FINISHER -> stringResource(
            R.string.yr_persona_sprinter_desc,
            if (report.watch.count > 0) report.watch.monthly[11] * 100 / report.watch.count else 0,
        )
        Personality.WELLNESS -> stringResource(R.string.yr_persona_wellness_desc, report.watch.count)
        Personality.NIGHT_OWL -> stringResource(R.string.yr_persona_night_owl_desc, peak)
        Personality.EARLY_BIRD -> stringResource(R.string.yr_persona_early_bird_desc, peak)
        Personality.LOW_KEY -> stringResource(R.string.yr_persona_low_key_desc, report.watch.totalOpenCount)
    }
}

@Composable
internal fun reasonText(reason: PersonalityReason): String = when (reason) {
    is PersonalityReason.CheckInTotal -> stringResource(R.string.yr_reason_checkin, reason.total)
    is PersonalityReason.Keyframes -> stringResource(R.string.yr_reason_keyframes, reason.count)
    is PersonalityReason.Downloads -> stringResource(R.string.yr_reason_downloads, reason.count)
    is PersonalityReason.NightPeak -> stringResource(R.string.yr_reason_night_peak, reason.hour)
    is PersonalityReason.FeelingChars -> stringResource(R.string.yr_reason_feeling, reason.chars)
    is PersonalityReason.WatchedRate -> stringResource(R.string.yr_reason_watched_rate, reason.pct)
    is PersonalityReason.NewestRatio -> stringResource(R.string.yr_reason_newest, reason.pct)
    is PersonalityReason.NoCheckIn -> stringResource(R.string.yr_reason_no_checkin, reason.watched)
    is PersonalityReason.OpenCount -> stringResource(R.string.yr_reason_opens, reason.opens)
    is PersonalityReason.CheckInDays -> stringResource(R.string.yr_reason_checkin_days, reason.days)
    is PersonalityReason.TopVideoOpens -> stringResource(R.string.yr_reason_reopened, reason.count)
    is PersonalityReason.VideosWatched -> stringResource(R.string.yr_reason_videos, reason.count)
    is PersonalityReason.SideDishes -> stringResource(R.string.yr_reason_dishes, reason.unique)
    is PersonalityReason.TopSideDish -> stringResource(R.string.yr_reason_top_dish, reason.count)
    is PersonalityReason.SearchCount -> stringResource(R.string.yr_reason_searches, reason.total)
    is PersonalityReason.DecemberShare -> stringResource(R.string.yr_reason_december, reason.pct)
}

/** 称号文字颜色：成就框的内容区是米白底，深色主题下不能用 onSurface（会是浅色）。 */
private val AchievementTextColor = Color(0xFF2B211F)

/**
 * 成就框内容区的位置。设计稿基准为 1280×1280，内容区矩形 (360, 820)–(1060, 1050)；
 * 这里统一换算成相对整图的比例，图片缩放后依然对齐。
 */
private const val ACHIEVEMENT_AREA_LEFT = 360f / 1280f
private const val ACHIEVEMENT_AREA_TOP = 820f / 1280f
private const val ACHIEVEMENT_AREA_WIDTH = 700f / 1280f
private const val ACHIEVEMENT_AREA_HEIGHT = 230f / 1280f


@Composable
fun PersonaPage(report: YearInReviewReport, reveal: RevealState, userName: String?) {
    val verdict = report.personality
    val title = stringResource(verdict.personality.titleRes)
    YearInReviewPageLayout(
        reveal = reveal,
        kicker = stringResource(R.string.yr_persona_kicker),
        title = if (userName.isNullOrBlank()) {
            stringResource(R.string.yr_persona_title, report.year)
        } else {
            stringResource(R.string.yr_persona_title_named, userName, report.year)
        },
        titleStyle = MaterialTheme.typography.titleLarge,
        contentStartIndex = 3,
    ) { start ->
        // 成就框居中放在标题与描述之间；称号写进框内的内容区（单行，字号按区域宽度自适应）。
        // 内容区按设计稿比例用绝对偏移摆放，图片缩放后仍然对齐。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .reveal(reveal.at(start), slide = 28.dp),
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth(0.74f)
                    .aspectRatio(1f),
            ) {
                val areaLeft = maxWidth * ACHIEVEMENT_AREA_LEFT
                val areaTop = maxHeight * ACHIEVEMENT_AREA_TOP
                val areaWidth = maxWidth * ACHIEVEMENT_AREA_WIDTH
                val areaHeight = maxHeight * ACHIEVEMENT_AREA_HEIGHT
                Image(
                    painter = painterResource(R.drawable.yr_achievement),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
                val density = LocalDensity.current
                val areaWidthPx = remember(areaWidth, density) { with(density) { areaWidth.roundToPx() } }
                // 单行自适应字号：从 22sp 逐级下调到 11sp，直到不超出内容区宽度
                val textMeasurer = rememberTextMeasurer()
                val fontSize = remember(title, areaWidthPx, textMeasurer) {
                    (22 downTo 11).firstOrNull { candidate ->
                        val layout = textMeasurer.measure(
                            text = AnnotatedString(title),
                            style = TextStyle(fontSize = candidate.sp, fontWeight = FontWeight.Black),
                            maxLines = 1,
                            constraints = Constraints(maxWidth = areaWidthPx),
                        )
                        layout.lineCount == 1 && !layout.didOverflowWidth
                    } ?: 11
                }
                Text(
                    text = title,
                    modifier = Modifier
                        .offset(x = areaLeft, y = areaTop)
                        .size(areaWidth, areaHeight)
                        .wrapContentHeight(Alignment.CenterVertically),
                    color = AchievementTextColor,
                    fontSize = fontSize.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = personaDescription(report, verdict.personality),
            modifier = Modifier
                .fillMaxWidth()
                .reveal(reveal.at(start + 1)),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (verdict.reasons.isNotEmpty()) {
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.yr_persona_because),
                modifier = Modifier.reveal(reveal.at(start + 2)),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            verdict.reasons.forEachIndexed { index, reason ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .padding(vertical = 4.dp)
                        .reveal(reveal.at(start + 3 + index, step = 0.06f)),
                ) {
                    Text(
                        text = reasonText(reason),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    }
}
