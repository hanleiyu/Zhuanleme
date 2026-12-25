@file:UseSerializers(LocalDateSerializer::class, LocalTimeSerializer::class, YearMonthSerializer::class)

package com.incometracker.app.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** One continuous stretch of paid work: [start] inclusive, [end] exclusive. */
@Serializable
data class WorkSegment(val start: LocalTime, val end: LocalTime) {
    val seconds: Long get() = Duration.between(start, end).seconds

    override fun toString() = "$start-$end"

    companion object {
        /** Schedule of a new job until the user edits it. */
        val DEFAULT = listOf(
            WorkSegment(LocalTime.of(9, 0), LocalTime.of(12, 0)),
            WorkSegment(LocalTime.of(13, 0), LocalTime.of(18, 0)),
        )
    }
}

val List<WorkSegment>.totalSeconds: Long get() = sumOf { it.seconds }
val List<WorkSegment>.totalHours: Double get() = totalSeconds / 3600.0

/** Overtime (加班) that repeats every week while the rule and the job last. */
@Serializable
data class OvertimeRule(
    val id: String,
    val startDate: LocalDate,
    /** Inclusive; null while the overtime continues. */
    val endDate: LocalDate? = null,
    /** ISO weekdays, 1 for Monday to 7 for Sunday. A list, so that a backup with duplicates can be refused. */
    val daysOfWeek: List<Int>,
    /** Same constraints as [Job.segments]. */
    val segments: List<WorkSegment>,
    /** Leaves out statutory holidays, not makeup workdays. */
    val skipHolidays: Boolean = true,
)

@Serializable
data class SalaryRecord(
    val month: YearMonth,
    /** 实发工资: what arrives in the bank account. */
    val netAmountCents: Long,
    /** 公积金: personal and company contributions together. */
    val housingFundCents: Long = 0,
    val isActual: Boolean = true,
    /** Only set when the user recorded a date; otherwise [Payday] supplies it. */
    val paidDate: LocalDate? = null,
) {
    /** 月薪合计: the figure every calculation uses. */
    val totalCents: Long get() = netAmountCents + housingFundCents
}

/** Contractual 底薪 for a stretch of months. Recorded data; never used as take-home. */
@Serializable
data class BaseSalaryPeriod(
    val startMonth: YearMonth,
    val amountCents: Long,
)

@Serializable
data class Job(
    val id: String,
    val name: String,
    val title: String = "",
    val startDate: LocalDate,
    /** Inclusive last day; null while the job is ongoing. */
    val endDate: LocalDate? = null,
    /** In time order and without overlaps, see [Validation.segments]. */
    @SerialName("workSegments")
    val segments: List<WorkSegment> = WorkSegment.DEFAULT,
    val salaries: List<SalaryRecord> = emptyList(),
    val overtimeRules: List<OvertimeRule> = emptyList(),
    val baseSalaryPeriods: List<BaseSalaryPeriod> = emptyList(),
) {
    val dailyWorkHours: Double get() = segments.totalHours

    fun isActiveOn(date: LocalDate): Boolean = date >= startDate && (endDate == null || date <= endDate)

    /** The job has not ended as of [today]. */
    fun isOngoing(today: LocalDate): Boolean = endDate == null || endDate >= today

    /** Months a salary can be recorded for. */
    fun months(): ClosedRange<YearMonth> = YearMonth.from(startDate)..YearMonth.from(endDate ?: LocalDate.MAX)

    fun salaryRecord(month: YearMonth): SalaryRecord? = salaries.find { it.month == month }

    /** The 底薪 that covers [month], or null before the first period. */
    fun baseSalaryFor(month: YearMonth): BaseSalaryPeriod? =
        baseSalaryPeriods.filter { it.startMonth <= month }.maxByOrNull { it.startMonth }

    /** Inclusive months this 底薪 covers. The last period runs to the job's end, or unbounded while ongoing. */
    fun monthsCoveredBy(period: BaseSalaryPeriod): ClosedRange<YearMonth> {
        val next = baseSalaryPeriods.map { it.startMonth }.filter { it > period.startMonth }.minOrNull()
        val end = next?.minusMonths(1) ?: YearMonth.from(endDate ?: LocalDate.MAX)
        return period.startMonth..end
    }
}

@Serializable
data class Bonus(
    val id: String,
    val jobId: String,
    val date: LocalDate,
    val amountCents: Long,
    val note: String = "",
    /** Set for a 年终奖: the year whose working days share the bonus. Null for a one-time bonus. */
    val attributionYear: Int? = null,
) {
    val isAnnual: Boolean get() = attributionYear != null
}

@Serializable
data class Severance(
    val id: String,
    /** The job whose end opened the unemployment gap this payment belongs to. */
    val afterJobId: String,
    val date: LocalDate,
    val amountCents: Long,
    val note: String = "",
)

@Serializable
data class AppData(
    val schemaVersion: Int = CURRENT_VERSION,
    val jobs: List<Job> = emptyList(),
    val bonuses: List<Bonus> = emptyList(),
    val severances: List<Severance> = emptyList(),
) {
    companion object {
        /**
         * 2: `workHours` (start, end, lunch) of a job became `segments`.
         * 3: `amountCents` of a salary became `netAmountCents`, and `housingFundCents` was added;
         *    `segments` became `workSegments` and the top-level `version` became `schemaVersion`.
         * 4: `overtimeRules` was added to a job.
         * 5: `baseSalaryPeriods` was added to a job.
         */
        const val CURRENT_VERSION = 5
    }
}
