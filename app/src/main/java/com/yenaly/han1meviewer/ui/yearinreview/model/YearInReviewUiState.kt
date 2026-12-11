package com.yenaly.han1meviewer.ui.yearinreview.model

/** 年度总结的页面类型；顺序即翻页顺序。 */
enum class YearInReviewPage {
    COVER,
    TOGETHER,
    WATCH_OVERVIEW,
    MONTHLY,
    CHRONO,
    TASTE,
    WALL,
    CHECK_IN,
    RECIPE,
    DISH,
    SEARCH,
    DOWNLOAD,
    KEYFRAME,
    PERSONA,
    FINALE,
}

/** 根据报告里有数据的部分决定展示哪些页面：没有数据的页面直接跳过。 */
fun buildYearInReviewPages(report: YearInReviewReport): List<YearInReviewPage> = buildList {
    add(YearInReviewPage.COVER)
    if (report.daysTogether > 0) add(YearInReviewPage.TOGETHER)
    if (report.watch.count > 0) {
        add(YearInReviewPage.WATCH_OVERVIEW)
        add(YearInReviewPage.MONTHLY)
    }
    if (report.chronotype != Chronotype.NONE) add(YearInReviewPage.CHRONO)
    val hasTaste = report.watch.topTags.isNotEmpty() || report.watch.topArtists.isNotEmpty() ||
            report.watch.topGenres.isNotEmpty() || report.watch.topVideos.isNotEmpty()
    if (hasTaste) add(YearInReviewPage.TASTE)
    if (report.watch.count > 0) add(YearInReviewPage.WALL)
    // 打卡页永远展示：0 次时的「全年贤者模式」本身就是一张卡片
    add(YearInReviewPage.CHECK_IN)
    if (report.checkIn.total > 0) add(YearInReviewPage.RECIPE)
    if (report.sideDish != null || report.checkIn.totalFeelingChars > 0) add(YearInReviewPage.DISH)
    if (report.search.advancedCount > 0 || report.search.simpleCount > 0) add(YearInReviewPage.SEARCH)
    // 下载页同样永远展示：0 部时展示「streaming 原教旨主义者」
    add(YearInReviewPage.DOWNLOAD)
    if (report.keyframe.keyframes > 0) add(YearInReviewPage.KEYFRAME)
    add(YearInReviewPage.PERSONA)
    add(YearInReviewPage.FINALE)
}

sealed interface YearInReviewUiState {
    data object Loading : YearInReviewUiState

    /** 该年份观影与打卡都没有记录。 */
    data class Empty(val year: Int) : YearInReviewUiState

    data class Ready(
        val report: YearInReviewReport,
        val pages: List<YearInReviewPage>,
    ) : YearInReviewUiState
}
