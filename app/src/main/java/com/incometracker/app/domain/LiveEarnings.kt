package com.incometracker.app.domain

import java.time.LocalTime

data class LiveProgress(val workedSeconds: Double, val scheduledSeconds: Double) {
    val fraction: Double get() = if (scheduledSeconds <= 0) 0.0 else (workedSeconds / scheduledSeconds).coerceIn(0.0, 1.0)
    val workedHours: Double get() = workedSeconds / 3600
}

/** Where a moment falls within a working day. */
sealed interface WorkStatus {
    data object NotStarted : WorkStatus
    data class Working(val segment: WorkSegment) : WorkStatus
    data class OnBreak(val resumesAt: LocalTime) : WorkStatus
    data object Finished : WorkStatus
}

object LiveEarnings {

    /** Time accrues inside segments only; breaks between them add nothing. */
    fun progress(segments: List<WorkSegment>, now: LocalTime): LiveProgress = LiveProgress(
        workedSeconds = segments.sumOf {
            ((minOf(it.end, now).toNanoOfDay() - it.start.toNanoOfDay()) / 1e9).coerceAtLeast(0.0)
        },
        scheduledSeconds = segments.totalSeconds.toDouble(),
    )

    /** 已赚 = 今日日薪 × 已工作时间 ÷ 当天应工作时长 */
    fun earned(dailyWage: Double, segments: List<WorkSegment>, now: LocalTime): Double =
        dailyWage * progress(segments, now).fraction

    fun status(segments: List<WorkSegment>, now: LocalTime): WorkStatus {
        segments.find { now >= it.start && now < it.end }?.let { return WorkStatus.Working(it) }
        val next = segments.filter { it.start > now }.minOfOrNull { it.start } ?: return WorkStatus.Finished
        return if (segments.any { it.end <= now }) WorkStatus.OnBreak(next) else WorkStatus.NotStarted
    }
}
