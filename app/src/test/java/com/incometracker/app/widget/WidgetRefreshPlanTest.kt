package com.incometracker.app.widget

import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.SampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class WidgetRefreshPlanTest {
    private val day = LocalDate.of(2026, 12, 23)
    private val segments = SampleData.segments("09:00-12:00", "13:00-17:00", "18:00-19:00")

    @Test
    fun `during a shift ticks every minute`() {
        val now = day.atTime(14, 30)
        assertEquals(now.plusMinutes(1), WidgetRefreshPlan.nextRefreshAt(now, segments))
    }

    @Test
    fun `near the end of a shift fires at the shift end`() {
        assertEquals(day.atTime(17, 0), WidgetRefreshPlan.nextRefreshAt(day.atTime(16, 59, 30), segments))
        assertEquals(day.atTime(12, 0), WidgetRefreshPlan.nextRefreshAt(day.atTime(11, 59, 20), segments))
    }

    @Test
    fun `lunch break waits for the next shift`() {
        assertEquals(day.atTime(13, 0), WidgetRefreshPlan.nextRefreshAt(day.atTime(12, 0), segments))
        assertEquals(day.atTime(13, 0), WidgetRefreshPlan.nextRefreshAt(day.atTime(12, 30), segments))
        assertEquals(day.atTime(18, 0), WidgetRefreshPlan.nextRefreshAt(day.atTime(17, 0), segments))
    }

    @Test
    fun `before work waits for the first shift`() {
        assertEquals(day.atTime(9, 0), WidgetRefreshPlan.nextRefreshAt(day.atTime(8, 0), segments))
        assertEquals(day.atTime(9, 0), WidgetRefreshPlan.nextRefreshAt(day.atStartOfDay(), segments))
    }

    @Test
    fun `after the last shift waits until midnight`() {
        val midnight = day.plusDays(1).atStartOfDay()
        assertEquals(midnight, WidgetRefreshPlan.nextRefreshAt(day.atTime(19, 0), segments))
        assertEquals(midnight, WidgetRefreshPlan.nextRefreshAt(day.atTime(23, 30), segments))
    }

    @Test
    fun `rest day waits until midnight`() {
        val rest = LocalDate.of(2026, 12, 26)
        assertEquals(rest.plusDays(1).atStartOfDay(), WidgetRefreshPlan.nextRefreshAt(rest.atTime(10, 0), emptyList()))
    }

    @Test
    fun `engine uses today's worked segments including overtime`() {
        val working = LocalDateTime.of(2026, 12, 23, 14, 30)
        val engine = IncomeEngine(SampleData.create(), working.toLocalDate())
        assertEquals(working.plusMinutes(1), WidgetRefreshPlan.nextRefreshAt(engine, working))
        assertEquals(
            LocalDateTime.of(2026, 12, 23, 13, 0),
            WidgetRefreshPlan.nextRefreshAt(engine, LocalDateTime.of(2026, 12, 23, 12, 30)),
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 24, 0, 0),
            WidgetRefreshPlan.nextRefreshAt(engine, LocalDateTime.of(2026, 12, 23, 19, 0)),
        )

        val saturday = LocalDateTime.of(2026, 12, 26, 10, 0)
        val rest = IncomeEngine(SampleData.create(), saturday.toLocalDate())
        assertTrue(WidgetRefreshPlan.segmentsOn(rest, saturday.toLocalDate()).isEmpty())
        assertEquals(LocalDateTime.of(2026, 12, 27, 0, 0), WidgetRefreshPlan.nextRefreshAt(rest, saturday))

        val overtime = IncomeEngine(SampleData.withSaturdays(), saturday.toLocalDate())
        assertEquals(saturday.plusMinutes(1), WidgetRefreshPlan.nextRefreshAt(overtime, saturday))
    }
}
