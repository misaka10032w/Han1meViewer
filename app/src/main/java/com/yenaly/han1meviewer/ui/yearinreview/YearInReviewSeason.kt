package com.yenaly.han1meviewer.ui.yearinreview

import java.time.LocalDate

/**
 * 年度总结的「上线季」：12 月 10 日 ～ 次年 1 月 31 日。
 *
 * 季内：「我的」页顶部显示引导横幅，进入应用时弹出一次引导（每天最多一次）；
 * 季外：入口卡片常驻，仍可随时回看任意年份。
 */
object YearInReviewSeason {
    private const val START_MONTH = 12
    private const val START_DAY = 25
    private const val END_MONTH = 1
    private const val END_DAY = 31

    fun isSeason(today: LocalDate): Boolean =
        (today.monthValue == START_MONTH && today.dayOfMonth >= START_DAY) ||
                (today.monthValue == END_MONTH && today.dayOfMonth <= END_DAY)

    /**
     * 默认展示的年份：12 月看今年，1 月看去年；其余时间今年过了 12/10 就看今年，否则看去年。
     */
    fun defaultReportYear(today: LocalDate): Int = when {
        today.monthValue == START_MONTH && today.dayOfMonth >= START_DAY -> today.year
        today.monthValue == END_MONTH -> today.year - 1
        today.monthValue > START_MONTH -> today.year
        else -> today.year - 1
    }
}
