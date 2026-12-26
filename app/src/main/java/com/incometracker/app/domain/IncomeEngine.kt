package com.incometracker.app.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * Where an unentered month's monthly total came from: a previous month's entered net + housing
 * fund, copied as a fixed amount. This month's daily wage divides that total by this month's
 * worked days (normal workdays plus overtime days).
 */
data class EstimateBasis(
    val month: YearMonth,
    val netAmountCents: Long,
    val housingFundCents: Long,
    val workedDays: Int,
    /** True when the immediately previous month had no entered net income. */
    val isFallback: Boolean,
) {
    val sourceCents: Long get() = netAmountCents + housingFundCents
}

/** Salary that applies to one earned month, either recorded as received or estimated. */
data class MonthSalary(
    val month: YearMonth,
    val netAmountCents: Long,
    val housingFundCents: Long,
    val isActual: Boolean,
    val paidDate: LocalDate,
    /**
     * Extra overtime pay stacked on an old-style estimate. Always 0 now: the daily wage already
     * spreads previous income across overtime days, so extra days just get that wage.
     */
    val overtimeCents: Long = 0,
    val estimate: EstimateBasis? = null,
) {
    /** The salary before overtime pay, which the daily wage is derived from. */
    val baseCents: Long get() = netAmountCents + housingFundCents
    val totalCents: Long get() = baseCents + overtimeCents
}

/** Wage of one job per worked day or hour, split by where it comes from. */
data class DayWage(val base: Double, val annualBonus: Double) {
    val total: Double get() = base + annualBonus

    /** The same split per day or hour; 0 when there are none. */
    operator fun div(units: Double): DayWage =
        if (units <= 0) DayWage(0.0, 0.0) else DayWage(base / units, annualBonus / units)
}

/** A stretch between two jobs. [end] is inclusive, and is today while the gap is still open. */
data class Gap(
    val afterJob: Job,
    val start: LocalDate,
    val end: LocalDate,
    val isOpen: Boolean,
    val severances: List<Severance>,
) {
    val workdays: Int by lazy { ChinaWorkCalendar.countWorkdays(start, end) }
    val totalCents: Long get() = severances.sumOf { it.amountCents }

    /** 折算日薪: severance per working day, like a salary; 0 when the gap has no working day. */
    val daily: Double get() = if (workdays == 0) 0.0 else totalCents.centsToYuan() / workdays

    private val firstWorkday: LocalDate? by lazy { datesBetween(start, end).firstOrNull(ChinaWorkCalendar::isWorkday) }

    /**
     * Severance credited to [date], 0 on rest days. Every working day gets the rounded daily rate and the
     * first one absorbs the rounding difference, so the days add up to [totalCents] to the cent. The first
     * rather than the last, because the last day of an open gap is today, which should show the plain rate.
     */
    fun centsOn(date: LocalDate): Long {
        if (date !in this || !ChinaWorkCalendar.isWorkday(date)) return 0
        val others = workdays - 1
        val rounded = Math.round(totalCents.toDouble() / workdays)
        val perDay = if (rounded * others <= totalCents) rounded else totalCents / workdays
        return if (date == firstWorkday) totalCents - perDay * others else perDay
    }

    operator fun contains(date: LocalDate) = date in start..end
}

enum class DayKind { WORK, REST, UNEMPLOYED, NONE }

data class DayIncome(
    val date: LocalDate,
    val kind: DayKind,
    val wage: Double,
    val oneTimeBonus: Double,
    val severance: Double,
    val hasOvertime: Boolean,
) {
    val total: Double get() = wage + oneTimeBonus + severance
}

data class JobToday(
    val job: Job,
    val salary: MonthSalary?,
    val work: WorkDay,
    /** What the whole day is worth; 0 on a day without work. */
    val target: Double,
    val monthWorkdays: Int,
    val monthExtraDays: Int,
    val progress: LiveProgress,
    val earnedToday: Double,
    val earnedThisMonth: Double,
)

data class TodaySnapshot(
    val date: LocalDate,
    val kind: DayKind,
    val jobs: List<JobToday>,
    val gap: Gap?,
    /** What today is worth, or the usual rate on a rest day. */
    val dailyWage: Double,
    /** 0 while unemployed: a day of severance has no working hours. */
    val hourlyWage: Double,
    /** Null on days without work. */
    val status: WorkStatus?,
    val target: Double,
    val earned: Double,
    val fraction: Double,
    val workedHours: Double,
    val oneTimeBonus: Double,
) {
    val hasOvertime: Boolean get() = jobs.any { it.work.overtimeSeconds > 0 }

    /** Work on a day that would otherwise be free. */
    val isExtraDay: Boolean get() = jobs.any { it.work.isExtra }
}

data class CategoryTotals(
    val salaryCents: Long,
    val bonusCents: Long,
    val severanceCents: Long,
    /** The part of [salaryCents] that went into the housing fund. */
    val housingFundCents: Long,
) {
    val totalCents: Long get() = salaryCents + bonusCents + severanceCents
}

enum class SummaryFilter(val label: String) { ALL("全部"), YEAR("今年"), MONTH("本月") }

/**
 * Totals for one 底薪 period, same 口径 as the company card: salary net + housing fund
 * (including estimates) plus bonuses allocated to this period. Severance stays on the gap card.
 */
data class BaseSalarySummary(
    val period: BaseSalaryPeriod,
    val totalCents: Long,
    val recordedMonths: Int,
    val workedDays: Int,
    val workedSeconds: Long = 0,
    /** Inclusive natural days of the period, including weekends and holidays. Not the 日薪 divisor. */
    val calendarDays: Int = 0,
) {
    val monthlyCents: Long? get() =
        if (recordedMonths == 0) null else Math.round(totalCents.toDouble() / recordedMonths)
    val daily: Double get() =
        if (workedDays == 0) 0.0 else totalCents.centsToYuan() / workedDays
    val hourly: Double get() =
        if (workedSeconds == 0L) 0.0 else totalCents.centsToYuan() / (workedSeconds / 3600.0)
}

sealed interface Stage {
    val start: LocalDate
    val end: LocalDate?

    data class Work(
        val job: Job,
        val isOngoing: Boolean,
        val totalCents: Long,
        /** This month's salary for an ongoing job, the monthly average for an ended one. */
        val monthlyCents: Long?,
        val isEstimated: Boolean,
        /** 累计 ÷ 计薪日, same formula for ongoing and ended jobs. Not today's live 日薪. */
        val rate: DayWage,
        /** 累计 ÷ 工时, same formula for ongoing and ended jobs. Not today's live 时薪. */
        val hourly: DayWage,
        /** Overtime this month for an ongoing job, over the whole job for an ended one. */
        val overtimeDays: Int,
        val overtimeHours: Double,
        /** Paid worked days that divide 日薪. Not shown on the date line. */
        val workedDays: Int = 0,
        /** Worked seconds that divide 时薪, including overtime hours. */
        val workedSeconds: Long = 0,
        /** Inclusive natural days of the job (or the filter window), including weekends and holidays. */
        val calendarDays: Int = 0,
        val baseSalarySummaries: List<BaseSalarySummary> = emptyList(),
    ) : Stage {
        override val start get() = job.startDate
        override val end get() = job.endDate
    }

    data class Unemployed(val gap: Gap) : Stage {
        override val start get() = gap.start
        override val end get() = gap.end.takeUnless { gap.isOpen }
    }
}

/**
 * Every derived number in the app, as a pure function of the stored [data] and [today].
 *
 * Results are memoised per instance and the caches are not synchronised: use an instance from one thread.
 */
class IncomeEngine(val data: AppData, val today: LocalDate) {

    private val currentMonth: YearMonth = YearMonth.from(today)
    private val monthWork = HashMap<Pair<String, YearMonth>, MonthWork>()
    private val monthSalaries = HashMap<Pair<String, YearMonth>, MonthSalary>()
    private val annualRates = HashMap<Pair<String, Int>, Double>()

    val jobs: List<Job> = data.jobs.sortedBy { it.startDate }

    // region Salary

    /**
     * First month the job is paid for. When the first record is for the month after the start date
     * (joined on the 30th, first payslip a month later), the days before it are part of that first payslip.
     */
    fun firstEarnedMonth(job: Job): YearMonth {
        val startMonth = YearMonth.from(job.startDate)
        val firstRecord = job.salaries.minOfOrNull { it.month }
        return if (firstRecord == startMonth.plusMonths(1)) firstRecord else startMonth
    }

    fun earnedMonthOf(job: Job, date: LocalDate): YearMonth = maxOf(YearMonth.from(date), firstEarnedMonth(job))

    /** Dates covered by the salary of [month], or null when the job does not cover that month. */
    fun earnedPeriod(job: Job, month: YearMonth): ClosedRange<LocalDate>? {
        val first = firstEarnedMonth(job)
        if (month < first) return null
        val start = if (month == first) job.startDate else month.atDay(1)
        val end = minOf(month.atEndOfMonth(), job.endDate ?: LocalDate.MAX)
        return if (start <= end) start..end else null
    }

    /**
     * Recorded salary for [month], or an estimate when the job is ongoing and nothing is recorded.
     * Months after the current one are projected too, but [totals] never counts them.
     */
    fun salaryFor(job: Job, month: YearMonth): MonthSalary? = monthSalaries.getOrPut(job.id to month) {
        monthPayFor(job, month) ?: return null
    }

    private fun monthPayFor(job: Job, month: YearMonth): MonthSalary? {
        if (earnedPeriod(job, month) == null) return null
        val payday = Payday.forEarnedMonth(month)
        job.salaryRecord(month)?.let {
            return MonthSalary(month, it.netAmountCents, it.housingFundCents, it.isActual, it.paidDate ?: payday)
        }
        if (!job.isOngoing(today)) return null
        return estimateFromPrevious(job, month)
    }

    /**
     * Unentered months copy the previous entered net + housing fund as a fixed monthly
     * total. Worked-day counts only split that total into a daily wage. A month that is
     * only partly employed (joined or left mid-month) takes the same fraction of that
     * total as its calendar workdays over a full month; overtime days do not raise the
     * monthly amount. Falls back to the nearest earlier actual month. Never uses 底薪.
     */
    private fun estimateFromPrevious(job: Job, month: YearMonth): MonthSalary? {
        val previous = month.minusMonths(1)
        var cursor = previous
        val first = firstEarnedMonth(job)
        while (cursor >= first) {
            val record = job.salaryRecord(cursor)
            if (record != null && record.isActual && workIn(job, cursor).workedDays > 0) {
                val (netCents, housingCents) = copyMonthlyAmount(job, month, record)
                return MonthSalary(
                    month = month,
                    netAmountCents = netCents,
                    housingFundCents = housingCents,
                    isActual = false,
                    paidDate = Payday.forEarnedMonth(month),
                    estimate = EstimateBasis(
                        month = cursor,
                        netAmountCents = record.netAmountCents,
                        housingFundCents = record.housingFundCents,
                        workedDays = workIn(job, cursor).workedDays,
                        isFallback = cursor != previous,
                    ),
                )
            }
            cursor = cursor.minusMonths(1)
        }
        return null
    }

    /** Full months copy [record] as-is; a mid-month join or leave takes a workday fraction. */
    private fun copyMonthlyAmount(job: Job, month: YearMonth, record: SalaryRecord): Pair<Long, Long> {
        val fullWorkdays = ChinaWorkCalendar.countWorkdays(month.atDay(1), month.atEndOfMonth())
        val jobWorkdays = workdaysInMonth(job, month)
        if (fullWorkdays <= 0 || jobWorkdays >= fullWorkdays) {
            return record.netAmountCents to record.housingFundCents
        }
        val totalCents = Math.round(record.totalCents.toDouble() * jobWorkdays / fullWorkdays)
        val netCents = Math.round(record.netAmountCents.toDouble() * jobWorkdays / fullWorkdays).coerceIn(0, totalCents)
        return netCents to (totalCents - netCents)
    }

    /** User-facing explanation of a dynamic estimate, or null when the month is recorded or cannot be estimated. */
    fun estimateNote(job: Job, month: YearMonth): String? {
        val salary = salaryFor(job, month) ?: return null
        val basis = salary.estimate ?: return null
        val days = workIn(job, month).workedDays
        val from = "${basis.month.year}年${basis.month.monthValue}月"
        val daily = if (days == 0) {
            Money.formatExact(0.0)
        } else {
            Money.formatExact(salary.totalCents.centsToYuan() / days)
        }
        val source = if (basis.housingFundCents > 0) {
            "${Money.format(basis.netAmountCents)} + 公积金 ${Money.format(basis.housingFundCents)}"
        } else {
            Money.format(basis.netAmountCents)
        }
        val math = "月薪合计 ${Money.format(salary.totalCents)}（$source），日薪 $daily（÷ 本月 $days 个计薪日）"
        return if (basis.isFallback) {
            "上月没有录入实发，按最近的${from}实发计算。$math"
        } else {
            "按上月（${from}）实发计算。$math"
        }
    }

    /** All months of the job up to the current month (or later recorded ones), newest first. */
    fun salaryMonths(job: Job): List<Pair<YearMonth, MonthSalary?>> {
        val jobEnd = job.endDate?.let(YearMonth::from) ?: currentMonth
        val last = maxOf(minOf(jobEnd, currentMonth), job.salaries.maxOfOrNull { it.month } ?: YearMonth.of(0, 1))
        return generateSequence(last) { it.minusMonths(1) }
            .takeWhile { it >= firstEarnedMonth(job) }
            .map { it to salaryFor(job, it) }
            .toList()
    }

    // endregion

    // region Daily wage

    /** The schedule of every day that the salary of [month] pays for. */
    fun workIn(job: Job, month: YearMonth): MonthWork = monthWork.getOrPut(job.id to month) {
        val period = earnedPeriod(job, month)
        MonthWork(period?.let { datesBetween(it.start, it.endInclusive).map(job::workOn).toList() }.orEmpty())
    }

    /**
     * Days that share the salary of [month]. Recorded and estimated months both spread pay across
     * normal workdays and overtime days; evening overtime hours do not add a day.
     */
    fun paidDays(job: Job, month: YearMonth, isActual: Boolean = true): Int = workIn(job, month).workedDays

    /** Working days of [month] that fall inside the job's date range. */
    fun workdaysInMonth(job: Job, month: YearMonth): Int = ChinaWorkCalendar.countWorkdays(
        maxOf(job.startDate, month.atDay(1)),
        minOf(job.endDate ?: LocalDate.MAX, month.atEndOfMonth()),
    )

    /** Overtime days of [month] that are not normal workdays. */
    fun extraDaysInMonth(job: Job, month: YearMonth): List<LocalDate> =
        datesBetween(month.atDay(1), month.atEndOfMonth()).filter { job.workOn(it).isExtra }.toList()

    fun workdaysInYear(job: Job, year: Int): Int = ChinaWorkCalendar.countWorkdays(
        maxOf(job.startDate, LocalDate.of(year, 1, 1)),
        minOf(job.endDate ?: LocalDate.MAX, LocalDate.of(year, 12, 31)),
    )

    fun baseDailyWage(job: Job, month: YearMonth): Double {
        val salary = salaryFor(job, month) ?: return 0.0
        val days = paidDays(job, month)
        return if (days == 0) 0.0 else salary.baseCents.centsToYuan() / days
    }

    /** What [job] pays for the whole of [day]. Extra overtime days get the same daily wage as workdays. */
    private fun wageOn(job: Job, day: WorkDay): Double {
        if (!day.isWorked) return 0.0
        val month = earnedMonthOf(job, day.date)
        val base = baseDailyWage(job, month)
        val annualBonus = if (day.isWorkday) annualBonusDaily(job, day.date.year) else 0.0
        return base + annualBonus
    }

    /** What one bonus adds to each working day of its attribution year; 0 for one-time bonuses. */
    fun annualBonusDaily(bonus: Bonus): Double {
        val job = data.jobs.find { it.id == bonus.jobId } ?: return 0.0
        val workdays = workdaysInYear(job, bonus.attributionYear ?: return 0.0)
        return if (workdays == 0) 0.0 else bonus.amountCents.centsToYuan() / workdays
    }

    fun annualBonusDaily(job: Job, year: Int): Double = annualRates.getOrPut(job.id to year) {
        data.bonuses.filter { it.jobId == job.id && it.attributionYear == year }.sumOf(::annualBonusDaily)
    }

    /** The job's daily rate around [date], whether or not [date] itself is a working day. */
    fun rateOn(job: Job, date: LocalDate): DayWage =
        DayWage(baseDailyWage(job, earnedMonthOf(job, date)), annualBonusDaily(job, date.year))

    /** 时薪 of the month around [date]: everything it pays over everything that is worked. */
    fun hourlyRateOn(job: Job, date: LocalDate): DayWage {
        val month = earnedMonthOf(job, date)
        val work = workIn(job, month)
        val totalYuan = (salaryFor(job, month)?.totalCents ?: 0).centsToYuan()
        return DayWage(totalYuan, annualBonusDaily(job, date.year) * work.workdays) / (work.seconds / 3600.0)
    }

    // endregion

    // region Gaps

    /** Every uncovered stretch between jobs, plus the open one after the last job has ended. */
    val gaps: List<Gap> by lazy {
        buildList {
            var lastEnded: Job? = null
            for (job in jobs) {
                lastEnded?.let { previous ->
                    if (previous.endDate!!.plusDays(1) < job.startDate) {
                        add(gapAfter(previous, job.startDate.minusDays(1), isOpen = false))
                    }
                }
                if (job.endDate == null) return@buildList
                if (lastEnded == null || job.endDate > lastEnded.endDate!!) lastEnded = job
            }
            lastEnded?.takeIf { it.endDate!! < today }?.let { add(gapAfter(it, today, isOpen = true)) }
        }
    }

    private fun gapAfter(job: Job, end: LocalDate, isOpen: Boolean) = Gap(
        afterJob = job,
        start = job.endDate!!.plusDays(1),
        end = end,
        isOpen = isOpen,
        severances = data.severances.filter { it.afterJobId == job.id }.sortedBy { it.date },
    )

    fun gapOn(date: LocalDate): Gap? = gaps.find { date in it }

    // endregion

    fun activeJobs(date: LocalDate): List<Job> = jobs.filter { it.isActiveOn(date) }

    fun jobsInMonth(month: YearMonth): List<Job> =
        jobs.filter { it.startDate <= month.atEndOfMonth() && (it.endDate == null || it.endDate >= month.atDay(1)) }

    fun day(date: LocalDate): DayIncome {
        val work = activeJobs(date).map { it to it.workOn(date) }
        val severance = gapOn(date)?.centsOn(date)?.centsToYuan() ?: 0.0
        return DayIncome(
            date = date,
            kind = when {
                severance > 0 -> DayKind.UNEMPLOYED
                work.any { (_, day) -> day.isWorked } -> DayKind.WORK
                ChinaWorkCalendar.isWorkday(date) -> DayKind.NONE
                else -> DayKind.REST
            },
            wage = work.sumOf { (job, day) -> wageOn(job, day) },
            oneTimeBonus = oneTimeBonusOn(date),
            severance = severance,
            hasOvertime = work.any { (_, day) -> day.overtimeSeconds > 0 },
        )
    }

    private fun oneTimeBonusOn(date: LocalDate): Double =
        data.bonuses.filter { !it.isAnnual && it.date == date }.sumOf { it.amountCents }.centsToYuan()

    fun bonusesPaidIn(month: YearMonth): List<Bonus> =
        data.bonuses.filter { YearMonth.from(it.date) == month }.sortedBy { it.date }

    fun severancesPaidIn(month: YearMonth): List<Severance> =
        data.severances.filter { YearMonth.from(it.date) == month }.sortedBy { it.date }

    fun todaySnapshot(now: LocalDateTime): TodaySnapshot {
        val date = now.toLocalDate()
        val day = day(date)
        val jobsToday = activeJobs(date).map { jobToday(it, now) }
        val gap = gapOn(date)?.takeIf { jobsToday.isEmpty() }
        val worked = jobsToday.sumOf { it.progress.workedSeconds }
        val scheduled = jobsToday.sumOf { it.progress.scheduledSeconds }
        val isWorked = day.kind == DayKind.WORK
        val daily = when {
            gap != null -> gap.daily
            isWorked -> day.wage
            else -> jobsToday.sumOf { rateOn(it.job, date).total }
        }
        return TodaySnapshot(
            date = date,
            kind = day.kind,
            jobs = jobsToday,
            gap = gap,
            dailyWage = daily,
            hourlyWage = if (isWorked) perHour(daily, scheduled / 3600) else usualHourlyWage(jobsToday, date),
            status = if (isWorked) {
                LiveEarnings.status(jobsToday.flatMap { it.work.segments }, now.toLocalTime())
            } else {
                null
            },
            target = (if (isWorked) daily else 0.0) + day.severance,
            earned = jobsToday.sumOf { it.earnedToday } + day.severance,
            fraction = if (day.severance > 0) 1.0 else LiveProgress(worked, scheduled).fraction,
            workedHours = worked / 3600,
            oneTimeBonus = day.oneTimeBonus,
        )
    }

    /** 日薪 ÷ each job's usual hours, for rest days that still show 时薪. */
    private fun usualHourlyWage(jobs: List<JobToday>, date: LocalDate): Double = perHour(
        jobs.sumOf { rateOn(it.job, date).total },
        jobs.sumOf { it.job.dailyWorkHours },
    )

    private fun perHour(amount: Double, hours: Double): Double = if (hours > 0) amount / hours else 0.0

    private fun jobToday(job: Job, now: LocalDateTime): JobToday {
        val date = now.toLocalDate()
        val month = YearMonth.from(date)
        val work = job.workOn(date)
        val target = wageOn(job, work)
        val progress = LiveEarnings.progress(work.segments, now.toLocalTime())
        val earnedToday = target * progress.fraction
        val earnedBefore = datesBetween(maxOf(job.startDate, month.atDay(1)), date.minusDays(1))
            .sumOf { wageOn(job, job.workOn(it)) }
        return JobToday(
            job = job,
            salary = salaryFor(job, earnedMonthOf(job, date)),
            work = work,
            target = target,
            monthWorkdays = workdaysInMonth(job, month),
            monthExtraDays = extraDaysInMonth(job, month).size,
            progress = progress,
            earnedToday = earnedToday,
            earnedThisMonth = earnedBefore + earnedToday,
        )
    }

    // region Summary

    /**
     * Salaries are attributed to the month they were earned in, bonuses and severance to the month
     * they were paid in. Nothing after the current month counts, so projections never inflate a total.
     */
    fun totals(filter: SummaryFilter): CategoryTotals {
        val salaries = jobs.flatMap(::countedSalaries).filter { filter.includes(it.month) }
        return CategoryTotals(
            salaryCents = salaries.sumOf { it.totalCents },
            bonusCents = data.bonuses.filter { filter.includes(YearMonth.from(it.date)) }.sumOf { it.amountCents },
            severanceCents = data.severances.filter { filter.includes(YearMonth.from(it.date)) }
                .sumOf { it.amountCents },
            housingFundCents = salaries.sumOf { it.housingFundCents },
        )
    }

    private fun countedSalaries(job: Job): List<MonthSalary> =
        salaryMonths(job).mapNotNull { it.second }.filter { it.month <= currentMonth }

    private fun SummaryFilter.includes(month: YearMonth): Boolean = month <= currentMonth && when (this) {
        SummaryFilter.ALL -> true
        SummaryFilter.YEAR -> month.year == currentMonth.year
        SummaryFilter.MONTH -> month == currentMonth
    }

    /** Jobs and unemployment gaps that overlap [filter]'s range, newest first; figures are whole-stage. */
    fun stages(filter: SummaryFilter = SummaryFilter.ALL): List<Stage> {
        val worthShowing = gaps.filter { it.totalCents > 0 || ChinaWorkCalendar.countWorkdays(it.start, it.end) > 0 }
        val range = when (filter) {
            SummaryFilter.ALL -> LocalDate.MIN..LocalDate.MAX
            SummaryFilter.YEAR -> LocalDate.of(today.year, 1, 1)..LocalDate.of(today.year, 12, 31)
            SummaryFilter.MONTH -> currentMonth.atDay(1)..currentMonth.atEndOfMonth()
        }
        return (jobs.map { workStage(it, range) } + worthShowing.map(Stage::Unemployed))
            .filter { it.start <= range.endInclusive && (it.end ?: LocalDate.MAX) >= range.start }
            .sortedByDescending { it.start }
    }

    private fun workStage(job: Job, window: ClosedRange<LocalDate> = LocalDate.MIN..LocalDate.MAX): Stage.Work {
        val effectiveStart = maxOf(job.startDate, window.start)
        val effectiveEnd = minOf(job.endDate ?: today, today, window.endInclusive)
        val salaries = countedSalaries(job)
        val salaryCents = salaries.sumOf { it.totalCents }
        val bonuses = data.bonuses.filter { it.jobId == job.id && YearMonth.from(it.date) <= currentMonth }
        val bonusCents = bonuses.sumOf { it.amountCents }
        val paid = salaries.map { workIn(job, it.month) }
        val workedDays = paid.sumOf { it.workedDays }
        val workedSeconds = paid.sumOf { it.seconds }
        val split = DayWage(salaryCents.centsToYuan(), bonusCents.centsToYuan())
        val ongoing = job.isOngoing(today)
        val reference = maxOf(today, job.startDate)
        val thisMonth = salaryFor(job, earnedMonthOf(job, reference))
        val overtime = if (ongoing) {
            listOf(workIn(job, earnedMonthOf(job, reference)))
        } else {
            salaryMonths(job).map { (month, _) -> workIn(job, month) }
        }
        return Stage.Work(
            job = job,
            isOngoing = ongoing,
            totalCents = salaryCents + bonusCents,
            monthlyCents = if (ongoing) thisMonth?.totalCents
                else if (salaries.isEmpty()) null
                else Math.round(salaryCents.toDouble() / salaries.size),
            isEstimated = ongoing && thisMonth?.isActual == false,
            rate = split / workedDays.toDouble(),
            hourly = split / (workedSeconds / 3600.0),
            overtimeDays = overtime.sumOf { it.extraDays },
            overtimeHours = overtime.sumOf { it.overtimeSeconds } / 3600.0,
            workedDays = workedDays,
            workedSeconds = workedSeconds,
            calendarDays = inclusiveDays(effectiveStart, effectiveEnd),
            baseSalarySummaries = if (job.baseSalaryPeriods.size > 1) {
                baseSalarySummaries(job, effectiveStart, effectiveEnd)
            } else {
                emptyList()
            },
        )
    }

    /**
     * One row per 底薪 period, newest [BaseSalaryPeriod.startMonth] first.
     * Range boundaries still use the chronological next period via [Job.monthsCoveredBy].
     * Totals match the company card: counted salary (net + housing fund, estimates included)
     * plus bonuses. Year-end bonuses split by calendar workdays in [Bonus.attributionYear];
     * one-time bonuses go to the period that contains [Bonus.date], clamped to the first/last.
     */
    fun baseSalarySummaries(job: Job): List<BaseSalarySummary> =
        baseSalarySummaries(job, job.startDate, minOf(job.endDate ?: today, today))

    private fun baseSalarySummaries(
        job: Job,
        effectiveStart: LocalDate,
        effectiveEnd: LocalDate,
    ): List<BaseSalarySummary> {
        val periods = job.baseSalaryPeriods.sortedBy { it.startMonth }
        if (periods.isEmpty()) return emptyList()
        val salaries = MutableList(periods.size) { mutableListOf<MonthSalary>() }
        for (salary in countedSalaries(job)) {
            salaries[periodIndex(job, periods, salary.month)].add(salary)
        }
        val bonusCents = LongArray(periods.size)
        for (bonus in data.bonuses.filter { it.jobId == job.id && YearMonth.from(it.date) <= currentMonth }) {
            val year = bonus.attributionYear
            if (year != null) {
                val yearDays = workdaysInYear(job, year)
                if (yearDays == 0) {
                    bonusCents[periodIndex(job, periods, YearMonth.from(bonus.date))] += bonus.amountCents
                } else {
                    var remaining = bonus.amountCents
                    var remainingDays = yearDays
                    periods.forEachIndexed { i, period ->
                        val days = workdaysInPeriodYear(job, period, year)
                        if (remainingDays == 0) return@forEachIndexed
                        val share = remaining * days / remainingDays
                        bonusCents[i] += share
                        remaining -= share
                        remainingDays -= days
                    }
                    if (remaining != 0L) {
                        val fallback = periods.indices.lastOrNull { workdaysInPeriodYear(job, periods[it], year) > 0 }
                            ?: periods.lastIndex
                        bonusCents[fallback] += remaining
                    }
                }
            } else {
                bonusCents[periodIndex(job, periods, YearMonth.from(bonus.date))] += bonus.amountCents
            }
        }
        return job.baseSalaryPeriods.sortedByDescending { it.startMonth }.map { period ->
            val i = periods.indexOf(period)
            val months = salaries[i]
            BaseSalarySummary(
                period = period,
                totalCents = months.sumOf { it.totalCents } + bonusCents[i],
                recordedMonths = months.size,
                workedDays = months.sumOf { workIn(job, it.month).workedDays },
                workedSeconds = months.sumOf { workIn(job, it.month).seconds },
                calendarDays = periodCalendarDays(job, period, periods, effectiveStart, effectiveEnd),
            )
        }
    }

    /** Period covering [month], or the first/last period when [month] is outside every range. */
    private fun periodIndex(job: Job, periods: List<BaseSalaryPeriod>, month: YearMonth): Int {
        val match = job.baseSalaryFor(month) ?: if (month < periods.first().startMonth) periods.first() else periods.last()
        return periods.indexOf(match)
    }

    /**
     * Inclusive natural days of [period] inside [effectiveStart]..[effectiveEnd].
     * The first period starts at [effectiveStart] so the rows partition the job with no gap.
     */
    private fun periodCalendarDays(
        job: Job,
        period: BaseSalaryPeriod,
        periods: List<BaseSalaryPeriod>,
        effectiveStart: LocalDate,
        effectiveEnd: LocalDate,
    ): Int {
        val isFirst = period.startMonth == periods.first().startMonth
        val start = if (isFirst) effectiveStart else maxOf(effectiveStart, period.startMonth.atDay(1))
        val end = minOf(effectiveEnd, job.monthsCoveredBy(period).endInclusive.atEndOfMonth())
        return inclusiveDays(start, end)
    }

    /** Inclusive calendar days from [start] to [end]; 0 when the range is inverted. */
    fun inclusiveDays(start: LocalDate, end: LocalDate): Int {
        val days = ChronoUnit.DAYS.between(start, end)
        return if (days < 0) 0 else (days + 1).toInt()
    }

    /** Calendar workdays of [job] that fall in both [period] and [year]. */
    fun workdaysInPeriodYear(job: Job, period: BaseSalaryPeriod, year: Int): Int {
        val months = job.monthsCoveredBy(period)
        val start = maxOf(job.startDate, LocalDate.of(year, 1, 1), months.start.atDay(1))
        val end = minOf(job.endDate ?: LocalDate.MAX, LocalDate.of(year, 12, 31), months.endInclusive.atEndOfMonth())
        return if (start > end) 0 else ChinaWorkCalendar.countWorkdays(start, end)
    }

    // endregion
}
