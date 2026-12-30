package com.incometracker.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ChinaWorkCalendarTest {

    @Test
    fun `workday counts of key months`() {
        val expected = mapOf(
            "2023-01" to 18, // 22 weekdays - 6 holidays + 01-28, 01-29
            "2023-10" to 19, // 22 - 5 + 10-07, 10-08
            "2024-02" to 18, // 21 - 5 + 02-04, 02-18
            "2024-05" to 21, // 23 - 3 + 05-11
            "2025-01" to 19, // 23 - 5 + 01-26
            "2025-10" to 18, // 23 - 6 + 10-11
            "2026-02" to 16, // 20 - 6 + 02-14, 02-28
            "2026-05" to 19, // 21 - 3 + 05-09
            "2026-12" to 23,
            "2027-01" to 21,
            "2027-02" to 15,
            "2027-03" to 23,
            "2027-04" to 21,
            "2027-05" to 19,
            "2027-06" to 21,
            "2027-07" to 22,
            "2027-08" to 22,
            "2027-09" to 22,
            "2027-10" to 17,
            "2027-11" to 22,
            "2027-12" to 23,
        )
        assertEquals(expected, expected.mapValues { ChinaWorkCalendar.countWorkdays(YearMonth.parse(it.key)) })
    }

    @Test
    fun `workday counts of whole years`() {
        val counts = (2023..2027).associateWith {
            ChinaWorkCalendar.countWorkdays(LocalDate.of(it, 1, 1), LocalDate.of(it, 12, 31))
        }
        assertEquals(mapOf(2023 to 249, 2024 to 251, 2025 to 248, 2026 to 248, 2027 to 248), counts)
    }

    @Test
    fun `every makeup workday is a weekend day that counts as a workday`() {
        val makeup = datesBetween(LocalDate.of(2023, 1, 1), LocalDate.of(2027, 12, 31))
            .filter(ChinaWorkCalendar::isMakeupWorkday).toList()
        assertEquals(31, makeup.size)
        makeup.forEach {
            assertTrue("$it", it.dayOfWeek.value >= 6)
            assertTrue("$it", ChinaWorkCalendar.isWorkday(it))
            assertFalse("$it", ChinaWorkCalendar.isHoliday(it))
        }
    }

    @Test
    fun `holidays on weekdays are rest days`() {
        listOf("2023-01-02", "2023-10-06", "2024-02-12", "2025-10-08", "2026-02-23", "2026-10-07", "2027-01-01", "2027-02-05", "2027-06-09", "2027-09-15", "2027-10-01").forEach {
            assertFalse(it, ChinaWorkCalendar.isWorkday(LocalDate.parse(it)))
        }
    }

    @Test
    fun `years without data fall back to Monday to Friday`() {
        assertEquals(21, ChinaWorkCalendar.countWorkdays(YearMonth.of(2028, 1)))
        assertTrue(ChinaWorkCalendar.isWorkday(LocalDate.of(2028, 10, 2)))
        assertFalse(ChinaWorkCalendar.isWorkday(LocalDate.of(2028, 10, 1)))
    }
}
