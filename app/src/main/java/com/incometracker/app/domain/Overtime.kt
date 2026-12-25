package com.incometracker.app.domain

import java.time.LocalDate

/**
 * What one job schedules on one date: normal hours, overtime, or both merged. [segments] never overlap,
 * so time covered by the normal schedule and by several rules counts once.
 */
data class WorkDay(
    val date: LocalDate,
    /** A normal China workday within the job, makeup weekends included. */
    val isWorkday: Boolean,
    val segments: List<WorkSegment>,
    /** Scheduled time beyond the normal hours of the day. */
    val overtimeSeconds: Long,
) {
    val seconds: Long get() = segments.totalSeconds

    /** Worked although it is not a normal workday. */
    val isExtra: Boolean get() = !isWorkday && seconds > 0
    val isWorked: Boolean get() = isWorkday || isExtra
}

/** The schedule behind one month's salary. */
data class MonthWork(val days: List<WorkDay>) {
    val workdays: Int = days.count { it.isWorkday }
    val extraDays: Int = days.count { it.isExtra }
    val workedDays: Int get() = workdays + extraDays
    val seconds: Long = days.sumOf { it.seconds }
    val overtimeSeconds: Long = days.sumOf { it.overtimeSeconds }
}

fun Job.workOn(date: LocalDate): WorkDay {
    val isWorkday = isActiveOn(date) && ChinaWorkCalendar.isWorkday(date)
    val normal = if (isWorkday) segments else emptyList()
    val overtime = overtimeRules.filter { isActiveOn(date) && it.covers(date) }.flatMap { it.segments }
    val merged = (normal + overtime).union()
    val overtimeSeconds = merged.totalSeconds - normal.totalSeconds
    return WorkDay(date, isWorkday, if (overtimeSeconds > 0) merged else normal, overtimeSeconds)
}

private fun OvertimeRule.covers(date: LocalDate): Boolean =
    date >= startDate && (endDate == null || date <= endDate) && date.dayOfWeek.value in daysOfWeek &&
        !(skipHolidays && ChinaWorkCalendar.isHoliday(date))

/** The same stretches of time in order and without overlaps; touching segments become one. */
private fun List<WorkSegment>.union(): List<WorkSegment> =
    sortedBy { it.start }.fold(emptyList()) { merged, next ->
        val last = merged.lastOrNull()
        if (last == null || next.start > last.end) {
            merged + next
        } else {
            merged.dropLast(1) + WorkSegment(last.start, maxOf(last.end, next.end))
        }
    }
