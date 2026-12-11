package com.yenaly.han1meviewer.ui.yearinreview

import com.yenaly.han1meviewer.logic.entity.CheckInRecordEntity
import com.yenaly.han1meviewer.logic.entity.SideDishEntity
import com.yenaly.han1meviewer.logic.entity.WatchHistoryEntity
import com.yenaly.han1meviewer.logic.state.DownloadState
import com.yenaly.han1meviewer.ui.yearinreview.model.CheckInStats
import com.yenaly.han1meviewer.ui.yearinreview.model.CheckInTier
import com.yenaly.han1meviewer.ui.yearinreview.model.Chronotype
import com.yenaly.han1meviewer.ui.yearinreview.model.CoverRef
import com.yenaly.han1meviewer.ui.yearinreview.model.DishBreadth
import com.yenaly.han1meviewer.ui.yearinreview.model.DownloadStats
import com.yenaly.han1meviewer.ui.yearinreview.model.KeyframeStats
import com.yenaly.han1meviewer.ui.yearinreview.model.Personality
import com.yenaly.han1meviewer.ui.yearinreview.model.PersonalityReason
import com.yenaly.han1meviewer.ui.yearinreview.model.PersonalityVerdict
import com.yenaly.han1meviewer.ui.yearinreview.model.SearchStats
import com.yenaly.han1meviewer.ui.yearinreview.model.SideDishStats
import com.yenaly.han1meviewer.ui.yearinreview.model.TagCount
import com.yenaly.han1meviewer.ui.yearinreview.model.TopVideo
import com.yenaly.han1meviewer.ui.yearinreview.model.WatchRateTier
import com.yenaly.han1meviewer.ui.yearinreview.model.WatchStats
import com.yenaly.han1meviewer.ui.yearinreview.model.YearInReviewInput
import com.yenaly.han1meviewer.ui.yearinreview.model.YearInReviewReport
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * 年度总结的统计与称号判定。纯 Kotlin、无 Android 依赖，所有口径都集中在这里并配有单元测试。
 *
 * 口径说明：
 * - 「本年」以设备时区解释时间戳后落在 `year-01-01 .. year-12-31`；
 * - 观看历史每部影片一行，[WatchHistoryEntity.watchDate] 是最后一次打开时刻，因此「今年观看数」
 *   指最后打开时刻在本年的影片数；重看次数靠 v6 起累计的 [WatchHistoryEntity.watchCount]；
 * - 打卡记录按 `date` 字段（ISO 日期）筛选，时间分布取 `time` 的小时；
 * - 下载只把已完成任务的文件大小计入体积。
 */
object YearInReviewCalculator {

    private const val HOARDER_MIN_DOWNLOADS = 30
    private const val HOARDER_MIN_BYTES = 50L * 1024 * 1024 * 1024
    private const val LEGEND_MIN_CHECK_INS = 200
    private const val RADAR_MIN_KEYFRAMES = 50
    private const val NIGHT_SAGE_MIN_CHECK_INS = 30
    private const val NIGHT_SAGE_MIN_FEELING_CHARS = 100
    private const val CAPTAIN_MIN_DAYS = 80
    private const val SCHOLAR_MIN_FEELING_CHARS = 500
    private const val FIRST_LOVE_MIN_OPENS = 5
    private const val ARCHAEOLOGIST_MAX_NEWEST_RATIO = 20
    private const val CENTURY_MIN_VIDEOS = 100
    private const val GOURMET_MIN_DISHES = 10
    private const val FAITHFUL_MIN_TIMES = 5
    private const val SEARCHER_MIN_SEARCHES = 30
    private const val SPRINT_FINISHER_MIN_DECEMBER_SHARE = 30

    /** 配菜字串里的标题/代码分隔符，与打卡模块保持一致。 */
    private const val SIDE_DISH_SEPARATOR = "\u001E"
    private const val LEGACY_SIDE_DISH_SEPARATOR = "|"

    private const val COVERS_ON_WALL = 12
    private const val COVERS_IN_DOWNLOAD_ROW = 10
    private const val TOP_LIST_LIMIT = 5

    fun calculate(input: YearInReviewInput): YearInReviewReport {
        val zone = input.zone
        val yearStart = LocalDate.of(input.year, 1, 1)
        val yearEnd = LocalDate.of(input.year, 12, 31)
        val inYear: (LocalDate) -> Boolean = { date -> !date.isBefore(yearStart) && !date.isAfter(yearEnd) }
        val millisToDate: (Long) -> LocalDate = { millis ->
            Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        }

        val watch = watchStats(input, zone, inYear, millisToDate)
        val checkIn = checkInStats(input, inYear)
        val sideDish = sideDishStats(input.checkInRecords.filter { record ->
            parseDate(record.date)?.let(inYear) == true
        }, input.sideDishes)
        val search = searchStats(input, inYear, millisToDate)
        val download = downloadStats(input, inYear, millisToDate)
        val keyframe = keyframeStats(input, inYear, millisToDate)
        val chronotype = chronotype(watch.hourOfDay, checkIn.hourOfDay)

        val watchRateTier = when {
            watch.count == 0 -> WatchRateTier.NONE
            watch.watchedRate >= 90 -> WatchRateTier.PERFECTIONIST
            watch.watchedRate >= 60 -> WatchRateTier.MOSTLY
            watch.watchedRate >= 30 -> WatchRateTier.CURIOUS
            else -> WatchRateTier.PICKER
        }
        val checkInTier = checkInTier(checkIn.total)
        val dishBreadth = when {
            sideDish == null -> DishBreadth.NONE
            sideDish.unique <= 1 -> DishBreadth.ONE
            sideDish.unique < 10 -> DishBreadth.FEW
            else -> DishBreadth.WIDE
        }

        val installDate = input.firstInstallTimeMillis
            .takeIf { it > 0 }
            ?.let(millisToDate)
        val daysTogether = installDate
            ?.let { (ChronoUnit.DAYS.between(it, input.today) + 1).coerceAtLeast(1) }
            ?: 0

        val verdict = decidePersonality(watch, checkIn, download, keyframe, chronotype, sideDish, search)

        return YearInReviewReport(
            year = input.year,
            isOngoing = input.year == input.today.year,
            installDate = installDate,
            daysTogether = daysTogether,
            watch = watch,
            checkIn = checkIn,
            sideDish = sideDish,
            search = search,
            download = download,
            keyframe = keyframe,
            chronotype = chronotype,
            watchRateTier = watchRateTier,
            checkInTier = checkInTier,
            dishBreadth = dishBreadth,
            personality = verdict,
        )
    }

    // ---------------------------------------------------------------- 观影

    private fun watchStats(
        input: YearInReviewInput,
        zone: ZoneId,
        inYear: (LocalDate) -> Boolean,
        millisToDate: (Long) -> LocalDate,
    ): WatchStats {
        val rows = input.watchHistory.filter { inYear(millisToDate(it.watchDate)) }
        if (rows.isEmpty()) return WatchStats()

        val monthly = IntArray(12)
        val hourOfDay = IntArray(24)
        for ((coverUrl, title, releaseDate, watchDate) in rows) {
            val dateTime = Instant.ofEpochMilli(watchDate).atZone(zone).toLocalDateTime()
            monthly[dateTime.monthValue - 1]++
            hourOfDay[dateTime.hour]++
        }

        val watchedCount = rows.count { it.watched }
        val newestCount = rows.count { it.releaseDate > 0 && inYear(millisToDate(it.releaseDate)) }

        val topVideos = rows.asSequence()
            .filter { it.watchCount > 1 }
            .sortedByDescending { it.watchCount }
            .take(TOP_LIST_LIMIT)
            .map { TopVideo(it.videoCode, it.title, it.coverUrl, it.watchCount) }
            .toList()

        val earliestRow = rows.minByOrNull { it.watchDate }
        return WatchStats(
            count = rows.size,
            watchedCount = watchedCount,
            watchedRate = percent(watchedCount, rows.size),
            monthly = monthly,
            hourOfDay = hourOfDay,
            totalMinutes = rows.sumOf { it.durationMs ?: 0L } / 60_000L,
            covers = rows.asSequence()
                .sortedBy { (it.videoCode + input.year).hashCode() }
                .take(COVERS_ON_WALL)
                .map { CoverRef(it.videoCode, it.title, it.coverUrl) }
                .toList(),
            newestRatio = percent(newestCount, rows.size),
            earliest = earliestRow?.let { CoverRef(it.videoCode, it.title, it.coverUrl) },
            earliestDate = earliestRow?.let { millisToDate(it.watchDate) },
            totalOpenCount = rows.sumOf { it.watchCount },
            topVideos = topVideos,
            topTags = topCounts(rows.asSequence().flatMap { it.tags.orEmpty().splitAsList() }),
            topArtists = topCounts(rows.asSequence().mapNotNull { it.artist?.takeIf(String::isNotBlank) }),
            topGenres = topCounts(rows.asSequence().mapNotNull { it.genre?.takeIf(String::isNotBlank) }),
        )
    }

    // ---------------------------------------------------------------- 打卡

    private fun checkInStats(
        input: YearInReviewInput,
        inYear: (LocalDate) -> Boolean,
    ): CheckInStats {
        val dated = input.checkInRecords.mapNotNull { record ->
            parseDate(record.date)?.takeIf(inYear)?.let { it to record }
        }
        if (dated.isEmpty()) return CheckInStats()

        val heatmap = LinkedHashMap<LocalDate, Int>()
        val hourOfDay = IntArray(24)
        val typeCounts = LinkedHashMap<String, Int>()
        for ([date, record] in dated) {
            heatmap[date] = (heatmap[date] ?: 0) + 1
            record.time.hourOrNull()?.let { hourOfDay[it]++ }
            typeCounts[record.type] = (typeCounts[record.type] ?: 0) + 1
        }

        val dates = heatmap.keys.sorted()
        var bestStreak = 0
        var streak = 0
        var previous: LocalDate? = null
        for (date in dates) {
            streak = if (previous != null && date == previous.plusDays(1)) streak + 1 else 1
            if (streak > bestStreak) bestStreak = streak
            previous = date
        }

        val longestFeeling = dated.asSequence()
            .map { it.second.feeling.trim() }
            .filter { it.isNotEmpty() }
            .maxByOrNull { it.length }
            .orEmpty()

        return CheckInStats(
            total = dated.size,
            days = dates.size,
            bestStreak = bestStreak,
            typeCounts = typeCounts,
            heatmap = heatmap,
            hourOfDay = hourOfDay,
            totalFeelingChars = dated.sumOf { it.second.feeling.length },
            longestFeeling = longestFeeling,
        )
    }

    private fun sideDishStats(
        records: List<CheckInRecordEntity>,
        sideDishes: Map<String, SideDishEntity>,
    ): SideDishStats? {
        val items = records.asSequence()
            .flatMap { it.sideDishes.split(",").asSequence() }
            .mapNotNull { item -> parseSideDishItem(item) }
            .toList()
        if (items.isEmpty()) return null

        val topEntry = items.groupingBy { it.first }.eachCount().maxByOrNull { it.value } ?: return null
        val [topTitle, topCount] = topEntry
        val topCode = items.firstOrNull { it.first == topTitle }?.second.orEmpty()
        return SideDishStats(
            title = topTitle,
            videoCode = topCode,
            coverUrl = sideDishes[topCode]?.coverUrl.orEmpty(),
            count = topCount,
            unique = items.map { it.first }.distinct().size,
        )
    }

    /** 解析一条配菜文本为 `标题 to 影片代码`；兼容 `\u001E` 与旧版 `|` 分隔。 */
    private fun parseSideDishItem(item: String): Pair<String, String>? {
        val trimmed = item.trim()
        if (trimmed.isEmpty()) return null
        val title: String
        val code: String
        when {
            trimmed.contains(SIDE_DISH_SEPARATOR) -> {
                title = trimmed.substringBefore(SIDE_DISH_SEPARATOR)
                code = trimmed.substringAfter(SIDE_DISH_SEPARATOR)
            }

            trimmed.contains(LEGACY_SIDE_DISH_SEPARATOR) -> {
                title = trimmed.substringBefore(LEGACY_SIDE_DISH_SEPARATOR)
                code = trimmed.substringAfter(LEGACY_SIDE_DISH_SEPARATOR, "")
            }

            else -> {
                // 只有标题、没有代码的旧记录：依然算一道配菜，但无法跳转
                title = trimmed
                code = ""
            }
        }
        if (title.isBlank()) return null
        return title to code
    }

    // ---------------------------------------------------------------- 搜索

    private fun searchStats(
        input: YearInReviewInput,
        inYear: (LocalDate) -> Boolean,
        millisToDate: (Long) -> LocalDate,
    ): SearchStats {
        val advanced = input.advancedSearches.filter { inYear(millisToDate(it.createdAt)) }
        val simple = input.searches.filter { search ->
            search.searchTime?.let(millisToDate)?.let(inYear) == true
        }
        return SearchStats(
            advancedCount = advanced.size,
            topTags = topCounts(advanced.asSequence().flatMap { it.tags.orEmpty().splitAsList() }),
            topBrands = topCounts(advanced.asSequence().flatMap { it.brands.orEmpty().splitAsList() }),
            topGenres = topCounts(advanced.asSequence().mapNotNull { it.genre?.takeIf(String::isNotBlank) }),
            simpleCount = simple.size,
            topQueries = topCounts(simple.asSequence().map { it.query }),
        )
    }

    // ---------------------------------------------------------------- 下载

    private fun downloadStats(
        input: YearInReviewInput,
        inYear: (LocalDate) -> Boolean,
        millisToDate: (Long) -> LocalDate,
    ): DownloadStats {
        val rows = input.downloads.filter { inYear(millisToDate(it.addDate)) }
        if (rows.isEmpty()) return DownloadStats()
        return DownloadStats(
            count = rows.size,
            totalBytes = rows.asSequence()
                .filter { it.state == DownloadState.Finished }
                .sumOf { it.length },
            topQuality = rows.groupingBy { it.quality }.eachCount()
                .maxByOrNull { it.value }?.key,
            covers = rows.asSequence()
                .sortedByDescending { it.addDate }
                .take(COVERS_IN_DOWNLOAD_ROW)
                .map { CoverRef(it.videoCode, it.title, it.coverUri?.takeIf(String::isNotBlank) ?: it.coverUrl) }
                .toList(),
        )
    }

    // ---------------------------------------------------------------- 关键帧

    private fun keyframeStats(
        input: YearInReviewInput,
        inYear: (LocalDate) -> Boolean,
        millisToDate: (Long) -> LocalDate,
    ): KeyframeStats {
        val rows = input.keyframes.filter { entity ->
            (entity.createdTime > 0 && inYear(millisToDate(entity.createdTime))) ||
                    (entity.lastModifiedTime > 0 && inYear(millisToDate(entity.lastModifiedTime)))
        }
        return KeyframeStats(
            videos = rows.size,
            keyframes = rows.sumOf { it.keyframes.size },
            prompts = rows.sumOf { entity -> entity.keyframes.count { !it.prompt.isNullOrBlank() } },
            imported = rows.count { it.author != null },
        )
    }

    // ---------------------------------------------------------------- 时段 / 称号

    private fun chronotype(watchHours: IntArray, checkInHours: IntArray): Chronotype {
        var peak = -1
        var peakValue = 0
        for (hour in 0..23) {
            val value = watchHours[hour] + checkInHours[hour]
            if (value > peakValue) {
                peakValue = value
                peak = hour
            }
        }
        if (peak < 0) return Chronotype.NONE
        return when (peak) {
            22, 23, 0, 1 -> Chronotype.DEEP_NIGHT
            in 2..4 -> Chronotype.MIDNIGHT
            in 5..11 -> Chronotype.MORNING
            in 12..17 -> Chronotype.AFTERNOON
            else -> Chronotype.EVENING
        }
    }

    private fun checkInTier(total: Int): CheckInTier = when {
        total <= 0 -> CheckInTier.SAGE
        total <= 20 -> CheckInTier.HEALTHY
        total < 69 -> CheckInTier.MODERATE
        total == 69 -> CheckInTier.NICE
        total < LEGEND_MIN_CHECK_INS -> CheckInTier.STRONG
        else -> CheckInTier.LEGEND
    }

    /**
     * 按顺序首个命中即返回。规则越靠前越「稀有 / 有梗」，新增称号直接在对应位置插入一行，
     * 并同步 [Personality] 枚举与四语言文案。
     */
    private fun decidePersonality(
        watch: WatchStats,
        checkIn: CheckInStats,
        download: DownloadStats,
        keyframe: KeyframeStats,
        chronotype: Chronotype,
        sideDish: SideDishStats?,
        search: SearchStats,
    ): PersonalityVerdict {
        val nightOwl = chronotype == Chronotype.DEEP_NIGHT || chronotype == Chronotype.MIDNIGHT
        val peak = peakHour(checkIn.hourOfDay, watch.hourOfDay)

        if (checkIn.total >= LEGEND_MIN_CHECK_INS) {
            return PersonalityVerdict(Personality.LEGEND, listOf(PersonalityReason.CheckInTotal(checkIn.total)))
        }
        if (nightOwl && checkIn.days >= CAPTAIN_MIN_DAYS) {
            return PersonalityVerdict(
                Personality.CAPTAIN,
                listOf(PersonalityReason.NightPeak(peak), PersonalityReason.CheckInDays(checkIn.days)),
            )
        }
        if (keyframe.keyframes >= RADAR_MIN_KEYFRAMES) {
            return PersonalityVerdict(Personality.KEYFRAME_RADAR, listOf(PersonalityReason.Keyframes(keyframe.keyframes)))
        }
        if (download.count >= HOARDER_MIN_DOWNLOADS || download.totalBytes >= HOARDER_MIN_BYTES) {
            return PersonalityVerdict(
                Personality.HOARDER,
                listOf(PersonalityReason.Downloads(download.count, download.totalBytes)),
            )
        }
        if (nightOwl && checkIn.total >= NIGHT_SAGE_MIN_CHECK_INS &&
            checkIn.totalFeelingChars >= NIGHT_SAGE_MIN_FEELING_CHARS
        ) {
            return PersonalityVerdict(
                Personality.NIGHT_SAGE,
                listOf(
                    PersonalityReason.NightPeak(peak),
                    PersonalityReason.CheckInTotal(checkIn.total),
                    PersonalityReason.FeelingChars(checkIn.totalFeelingChars),
                ),
            )
        }
        if (checkIn.totalFeelingChars >= SCHOLAR_MIN_FEELING_CHARS) {
            return PersonalityVerdict(
                Personality.SCHOLAR,
                listOf(PersonalityReason.FeelingChars(checkIn.totalFeelingChars)),
            )
        }
        val topVideoOpens = watch.topVideos.firstOrNull()?.count ?: 0
        if (topVideoOpens >= FIRST_LOVE_MIN_OPENS) {
            return PersonalityVerdict(
                Personality.FIRST_LOVE,
                listOf(PersonalityReason.TopVideoOpens(topVideoOpens)),
            )
        }
        if (watch.count >= 10 && watch.newestRatio >= 60) {
            return PersonalityVerdict(Personality.NEW_CHASER, listOf(PersonalityReason.NewestRatio(watch.newestRatio)))
        }
        if (watch.count >= 10 && watch.newestRatio <= ARCHAEOLOGIST_MAX_NEWEST_RATIO) {
            return PersonalityVerdict(
                Personality.ARCHAEOLOGIST,
                listOf(PersonalityReason.NewestRatio(watch.newestRatio)),
            )
        }
        if (watch.count >= 10 && watch.watchedRate >= 85) {
            return PersonalityVerdict(Personality.COMPLETIONIST, listOf(PersonalityReason.WatchedRate(watch.watchedRate)))
        }
        if (watch.count >= 20 && watch.watchedRate < 25) {
            return PersonalityVerdict(
                Personality.SPEEDRUNNER,
                listOf(
                    PersonalityReason.WatchedRate(watch.watchedRate),
                    PersonalityReason.OpenCount(watch.totalOpenCount, watch.count),
                ),
            )
        }
        if (watch.count >= CENTURY_MIN_VIDEOS) {
            return PersonalityVerdict(
                Personality.CENTURY_CLUB,
                listOf(PersonalityReason.VideosWatched(watch.count)),
            )
        }
        if ((sideDish?.unique ?: 0) >= GOURMET_MIN_DISHES) {
            return PersonalityVerdict(
                Personality.GOURMET,
                listOf(PersonalityReason.SideDishes(sideDish!!.unique)),
            )
        }
        if (sideDish != null && sideDish.unique == 1 && sideDish.count >= FAITHFUL_MIN_TIMES) {
            return PersonalityVerdict(
                Personality.FAITHFUL,
                listOf(PersonalityReason.TopSideDish(sideDish.count)),
            )
        }
        val searchTotal = search.advancedCount + search.simpleCount
        if (searchTotal >= SEARCHER_MIN_SEARCHES) {
            return PersonalityVerdict(Personality.SEARCHER, listOf(PersonalityReason.SearchCount(searchTotal)))
        }
        val decemberShare = percent(watch.monthly[11], watch.count)
        if (watch.count >= 10 && decemberShare >= SPRINT_FINISHER_MIN_DECEMBER_SHARE) {
            return PersonalityVerdict(
                Personality.SPRINT_FINISHER,
                listOf(PersonalityReason.DecemberShare(decemberShare)),
            )
        }
        if (checkIn.total == 0 && watch.count >= 1) {
            return PersonalityVerdict(Personality.WELLNESS, listOf(PersonalityReason.NoCheckIn(watch.count)))
        }
        when (chronotype) {
            Chronotype.DEEP_NIGHT, Chronotype.MIDNIGHT ->
                return PersonalityVerdict(Personality.NIGHT_OWL, listOf(PersonalityReason.NightPeak(peak)))

            Chronotype.MORNING ->
                return PersonalityVerdict(Personality.EARLY_BIRD, listOf(PersonalityReason.NightPeak(peak)))

            else -> Unit
        }
        return PersonalityVerdict(
            Personality.LOW_KEY,
            if (watch.count > 0) {
                listOf(PersonalityReason.OpenCount(watch.totalOpenCount, watch.count))
            } else {
                emptyList()
            },
        )
    }

    /** 合并观影与打卡后的活跃峰值小时；没有任何记录时返回 -1。 */
    private fun peakHour(vararg hourArrays: IntArray): Int {
        var peak = -1
        var peakValue = 0
        for (hour in 0..23) {
            val value = hourArrays.sumOf { it[hour] }
            if (value > peakValue) {
                peakValue = value
                peak = hour
            }
        }
        return peak
    }

    // ---------------------------------------------------------------- 工具

    private fun percent(part: Int, total: Int): Int =
        if (total <= 0) 0 else (part * 100 + total / 2) / total

    private fun topCounts(names: Sequence<String>, limit: Int = TOP_LIST_LIMIT): List<TagCount> =
        names.map(String::trim)
            .filter(String::isNotBlank)
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { TagCount(it.key, it.value) }

    private fun String.splitAsList(): List<String> = split(",")

    private fun parseDate(text: String): LocalDate? =
        runCatching { LocalDate.parse(text, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull()

    /** 「HH:mm(:ss)」格式的小时；无法解析时为 null。 */
    private fun String.hourOrNull(): Int? = substringBefore(":").trim().toIntOrNull()?.takeIf { it in 0..23 }
}
