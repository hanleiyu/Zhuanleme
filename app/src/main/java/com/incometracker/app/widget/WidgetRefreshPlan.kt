package com.incometracker.app.widget

import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.WorkSegment
import com.incometracker.app.domain.workOn
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * When the home-screen widget should wake next.
 *
 * During a shift the amount ticks with the clock, so we refresh every [ACTIVE_INTERVAL].
 * Between shifts, overnight, and on rest days we sleep until the next start or midnight.
 */
object WidgetRefreshPlan {
    /** One minute: AlarmManager's practical floor, and tight enough that 今日已赚 visibly moves. */
    val ACTIVE_INTERVAL: Duration = Duration.ofMinutes(1)

    fun segmentsOn(engine: IncomeEngine, date: LocalDate): List<WorkSegment> =
        engine.activeJobs(date)
            .map { it.workOn(date) }
            .filter { it.isWorked }
            .flatMap { it.segments }
            .sortedBy { it.start }

    fun nextRefreshAt(engine: IncomeEngine, now: LocalDateTime): LocalDateTime =
        nextRefreshAt(now, segmentsOn(engine, now.toLocalDate()))

    fun nextRefreshAt(now: LocalDateTime, todaySegments: List<WorkSegment>): LocalDateTime {
        val today = now.toLocalDate()
        val midnight = today.plusDays(1).atStartOfDay()
        if (todaySegments.isEmpty()) return midnight
        val time = now.toLocalTime()
        val current = todaySegments.find { time >= it.start && time < it.end }
        if (current != null) {
            val tick = now.plus(ACTIVE_INTERVAL)
            val end = LocalDateTime.of(today, current.end)
            return minOf(tick, end)
        }
        val upcoming = todaySegments.filter { it.start > time }.minByOrNull { it.start }
        return if (upcoming != null) LocalDateTime.of(today, upcoming.start) else midnight
    }
}
