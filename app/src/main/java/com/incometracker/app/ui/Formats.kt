package com.incometracker.app.ui

import com.incometracker.app.domain.BaseSalaryPeriod
import com.incometracker.app.domain.Job
import com.incometracker.app.domain.OvertimeRule
import com.incometracker.app.domain.WorkSegment
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

internal const val WEEKDAYS = "一二三四五六日"

fun LocalDate.monthDay(): String = "${monthValue}月${dayOfMonth}日"

fun LocalDate.monthDayWeek(): String = "${monthDay()} 周${WEEKDAYS[dayOfWeek.value - 1]}"

fun LocalDate.full(): String = "${year}年${monthDay()}"

fun YearMonth.full(): String = "${year}年${monthValue}月"

/** `7.5 小时`, without padding zeros. */
fun hoursText(hours: Double): String =
    DecimalFormat("0.##", DecimalFormatSymbols(Locale.US)).format(hours) + " 小时"

/** `09:00-12:00 · 13:00-18:00` */
fun scheduleText(segments: List<WorkSegment>): String = segments.joinToString(" · ")

/** `每周六` or `每周一、三`, given ISO weekdays. */
fun weekdaysText(days: List<Int>): String =
    if (days.size == 7) "每天" else "每周" + days.sorted().joinToString("、") { "${WEEKDAYS[it - 1]}" }

/** `2026.05.09 起 至今` or `2026.05.09 - 2026.06.30` */
fun overtimeRange(rule: OvertimeRule, job: Job): String = when {
    rule.endDate != null -> "${rule.startDate.dots()} - ${rule.endDate.dots()}"
    job.endDate != null -> "${rule.startDate.dots()} 起 至离职"
    else -> "${rule.startDate.dots()} 起 至今"
}

private fun LocalDate.dots(): String = "%d.%02d.%02d".format(Locale.US, year, monthValue, dayOfMonth)

fun YearMonth.dots(): String = "%d.%02d".format(Locale.US, year, monthValue)

private fun LocalDate.yearMonthDots(): String = YearMonth.from(this).dots()

/** `2024.03 - 至今` */
fun stageRange(start: LocalDate, end: LocalDate?): String =
    "${start.yearMonthDots()} - ${end?.yearMonthDots() ?: "至今"}"

/** `2025.07 - 离职` or `2025.01 - 2025.06`. Compact so a days suffix still fits on a phone. */
fun baseSalaryRange(period: BaseSalaryPeriod, job: Job): String {
    val start = period.startMonth.dots()
    val next = job.baseSalaryPeriods.any { it.startMonth > period.startMonth }
    val endMonth = job.monthsCoveredBy(period).endInclusive.takeIf { next }
    val end = when {
        endMonth != null -> endMonth.dots()
        job.endDate != null -> "离职"
        else -> "至今"
    }
    return "$start - $end"
}

/** `2024.12 - 2026.01 · 382天` — [days] is calendar days, not 计薪日. */
fun withWorkedDays(range: String, days: Int): String = "$range · ${days}天"
