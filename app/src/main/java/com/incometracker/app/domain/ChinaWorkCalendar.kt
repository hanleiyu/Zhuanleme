package com.incometracker.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/**
 * Mainland China statutory holidays and make-up workdays, per the State Council's yearly notices.
 * Years without published data (2028+) fall back to Monday–Friday.
 */
object ChinaWorkCalendar {

    private val holidays: Set<LocalDate> = buildSet {
        // 2023
        range("2022-12-31", "2023-01-02")
        range("2023-01-21", "2023-01-27")
        range("2023-04-05", "2023-04-05")
        range("2023-04-29", "2023-05-03")
        range("2023-06-22", "2023-06-24")
        range("2023-09-29", "2023-10-06")
        // 2024
        range("2024-01-01", "2024-01-01")
        range("2024-02-10", "2024-02-17")
        range("2024-04-04", "2024-04-06")
        range("2024-05-01", "2024-05-05")
        range("2024-06-10", "2024-06-10")
        range("2024-09-15", "2024-09-17")
        range("2024-10-01", "2024-10-07")
        // 2025
        range("2025-01-01", "2025-01-01")
        range("2025-01-28", "2025-02-04")
        range("2025-04-04", "2025-04-06")
        range("2025-05-01", "2025-05-05")
        range("2025-05-31", "2025-06-02")
        range("2025-10-01", "2025-10-08")
        // 2026
        range("2026-01-01", "2026-01-03")
        range("2026-02-15", "2026-02-23")
        range("2026-04-04", "2026-04-06")
        range("2026-05-01", "2026-05-05")
        range("2026-06-19", "2026-06-21")
        range("2026-09-25", "2026-09-27")
        range("2026-10-01", "2026-10-07")
        // 2027: State Council notice published 2026-11-05
        range("2027-01-01", "2027-01-03")
        range("2027-02-05", "2027-02-13")
        range("2027-04-03", "2027-04-05")
        range("2027-05-01", "2027-05-05")
        range("2027-06-09", "2027-06-09")
        range("2027-09-15", "2027-09-15")
        range("2027-10-01", "2027-10-07")
    }

    private val makeupWorkdays: Set<LocalDate> = listOf(
        "2023-01-28", "2023-01-29", "2023-04-23", "2023-05-06", "2023-06-25", "2023-10-07", "2023-10-08",
        "2024-02-04", "2024-02-18", "2024-04-07", "2024-04-28", "2024-05-11", "2024-09-14", "2024-09-29", "2024-10-12",
        "2025-01-26", "2025-02-08", "2025-04-27", "2025-09-28", "2025-10-11",
        "2026-01-04", "2026-02-14", "2026-02-28", "2026-05-09", "2026-09-20", "2026-10-10",
        "2027-01-31", "2027-02-14", "2027-05-08", "2027-09-26", "2027-10-09",
    ).mapTo(HashSet(), LocalDate::parse)

    fun isHoliday(date: LocalDate): Boolean = date in holidays

    fun isMakeupWorkday(date: LocalDate): Boolean = date in makeupWorkdays

    fun isWorkday(date: LocalDate): Boolean = isMakeupWorkday(date) || (!date.isWeekend() && !isHoliday(date))

    /** Counts workdays in [start]..[end], both inclusive; 0 when the range is empty. */
    fun countWorkdays(start: LocalDate, end: LocalDate): Int = datesBetween(start, end).count(::isWorkday)

    fun countWorkdays(month: YearMonth): Int = countWorkdays(month.atDay(1), month.atEndOfMonth())

    private fun LocalDate.isWeekend() = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY

    private fun MutableSet<LocalDate>.range(start: String, end: String) {
        addAll(datesBetween(LocalDate.parse(start), LocalDate.parse(end)))
    }
}

/** Every date in [start]..[end], both inclusive; empty when [end] is before [start]. */
fun datesBetween(start: LocalDate, end: LocalDate): Sequence<LocalDate> =
    generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }
