package com.incometracker.app.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/**
 * Invented data that touches every rule. As of 2026-12-23 company B's December is estimated from
 * November's ¥19,000 net + ¥4,000 housing fund as a fixed ¥23,000 month, ¥1,000 a day over 23 workdays.
 */
object SampleData {
    const val A = "job-a"
    const val B = "job-b"

    fun create() = AppData(
        jobs = listOf(
            // Joined on the last workday of 2024 and first paid for January; the last month is not recorded.
            Job(
                id = A,
                name = "公司A",
                title = "设计师",
                startDate = LocalDate.of(2024, 12, 31),
                endDate = LocalDate.of(2026, 1, 16),
                segments = segments("09:30-12:00", "13:30-18:00"),
                salaries = months("2025-01", "2025-06") { SalaryRecord(it, 1000000, 100000) } +
                    months("2025-07", "2025-12") { SalaryRecord(it, 1000000, 120000) },
                baseSalaryPeriods = listOf(
                    BaseSalaryPeriod(YearMonth.of(2025, 1), 900000),
                    BaseSalaryPeriod(YearMonth.of(2025, 7), 1000000),
                ),
            ),
            Job(
                id = B,
                name = "公司B",
                title = "工程师",
                startDate = LocalDate.of(2026, 3, 9),
                segments = segments("09:00-12:00", "13:00-17:00", "18:00-19:00"),
                salaries = months("2026-03", "2026-03") { SalaryRecord(it, 1400000, 300000) } +
                    months("2026-04", "2026-06") { SalaryRecord(it, 1900000, 300000) } +
                    months("2026-07", "2026-09") { SalaryRecord(it, 1900000, 400000) } +
                    months("2026-10", "2026-10") { SalaryRecord(it, 2000000, 400000) } +
                    months("2026-11", "2026-11") { SalaryRecord(it, 1900000, 400000) },
                baseSalaryPeriods = listOf(BaseSalaryPeriod(YearMonth.of(2026, 3), 1600000)),
            ),
        ),
        bonuses = listOf(
            Bonus("bonus-project", A, LocalDate.of(2025, 6, 13), 50000, "项目奖"),
            Bonus("bonus-annual", A, LocalDate.of(2026, 1, 9), 2480000, attributionYear = 2025),
        ),
        severances = listOf(
            Severance("severance-1", A, LocalDate.of(2026, 1, 30), 3000000, "离职补偿"),
            Severance("severance-2", A, LocalDate.of(2026, 2, 10), 1000000, "补充补偿"),
        ),
    )

    /** Every Saturday since May, worked like a normal day. */
    val SATURDAYS = OvertimeRule(
        id = "saturdays",
        startDate = LocalDate.of(2026, 5, 9),
        daysOfWeek = listOf(6),
        segments = segments("09:00-12:00", "13:00-18:00"),
    )

    fun withSaturdays() = create().upsertOvertimeRule(B, SATURDAYS)

    fun segments(vararg spans: String) = spans.map {
        val (start, end) = it.split("-").map(LocalTime::parse)
        WorkSegment(start, end)
    }

    private fun months(first: String, last: String, record: (YearMonth) -> SalaryRecord) =
        generateSequence(YearMonth.parse(first)) { it.plusMonths(1) }
            .takeWhile { it <= YearMonth.parse(last) }.map(record).toList()
}
