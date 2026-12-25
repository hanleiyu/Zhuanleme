package com.incometracker.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class PaydayTest {

    @Test
    fun `payday is the 5th or the last workday before it`() {
        val expected = mapOf(
            "2024-01" to "2024-02-05",
            "2025-09" to "2025-09-30", // 10-01..10-08 is a holiday
            "2026-01" to "2026-02-05",
            "2026-03" to "2026-04-03", // 04-04..04-06 is a holiday
            "2026-04" to "2026-04-30", // 05-01..05-05 is a holiday
            "2026-08" to "2026-09-04", // the 5th is a Saturday
            "2026-09" to "2026-09-30", // 10-01..10-07 is a holiday
            "2026-12" to "2027-01-05",
        )
        assertEquals(expected, expected.mapValues { Payday.forEarnedMonth(YearMonth.parse(it.key)).toString() })
    }

    @Test
    fun `payday is always a workday no later than the 5th`() {
        generateSequence(YearMonth.of(2023, 1)) { it.plusMonths(1) }.take(60).forEach { month ->
            val payday: LocalDate = Payday.forEarnedMonth(month)
            assertTrue("$month", ChinaWorkCalendar.isWorkday(payday))
            assertTrue("$month", payday <= month.plusMonths(1).atDay(5))
        }
    }
}
