package com.incometracker.app.domain

import com.incometracker.app.domain.SampleData.segments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

/**
 * ¥35,000 a month (¥30,000 net and ¥5,000 housing fund) for 8 hours a day. March 2026 has 22 workdays
 * and 4 free Saturdays: the 7th, 14th, 21st and 28th.
 */
class OvertimeTest {
    private val march = YearMonth.of(2026, 3)
    private val today = LocalDate.of(2026, 3, 14)
    private val recordedDaily = 35000.0 / 22

    private val saturdays = OvertimeRule(
        id = "saturdays",
        startDate = LocalDate.of(2026, 2, 2),
        daysOfWeek = listOf(6),
        segments = WorkSegment.DEFAULT,
    )
    private val evenings = saturdays.copy(
        id = "evenings",
        daysOfWeek = (1..5).toList(),
        segments = segments("21:00-22:30"),
    )

    private val february = SalaryRecord(YearMonth.of(2026, 2), 3000000, 500000)

    /** March is estimated from February. */
    private fun estimated(vararg rules: OvertimeRule) = Job(
        "job", "公司A", "", LocalDate.of(2026, 2, 2), salaries = listOf(february), overtimeRules = rules.toList(),
    )

    private fun actual(vararg rules: OvertimeRule) =
        estimated(*rules).run { copy(salaries = salaries + february.copy(month = march)) }

    private fun engine(job: Job, today: LocalDate = this.today) = IncomeEngine(AppData(jobs = listOf(job)), today)
    private fun date(text: String) = LocalDate.parse(text)
    private fun days(month: YearMonth) = datesBetween(month.atDay(1), month.atEndOfMonth()).toList()
    private fun IncomeEngine.sum(month: YearMonth) = days(month).sumOf { day(it).total }

    // region Which hours count

    @Test
    fun `overtime on a makeup Saturday is a normal workday`() {
        val job = estimated(saturdays)
        for (text in listOf("2026-02-14", "2026-02-28", "2026-05-09")) {
            val day = job.workOn(date(text))
            assertEquals(text, WorkDay(date(text), isWorkday = true, WorkSegment.DEFAULT, overtimeSeconds = 0), day)
            assertFalse(day.isExtra)
            assertFalse(engine(job).day(day.date).hasOvertime)
        }
        val may = engine(job).workIn(job, YearMonth.of(2026, 5))
        assertEquals(19 to 3, may.workdays to may.extraDays) // the 16th, 23rd and 30th, not the 2nd (holiday) or 9th
    }

    @Test
    fun `longer overtime on a makeup Saturday adds only the extra minutes`() {
        val job = estimated(saturdays.copy(segments = segments("10:00-12:00", "13:00-20:00")))
        val day = job.workOn(date("2026-05-09"))
        assertEquals(segments("09:00-12:00", "13:00-20:00"), day.segments)
        assertEquals(2 * 3600L, day.overtimeSeconds)
        assertTrue(day.isWorkday && !day.isExtra)
    }

    @Test
    fun `statutory holidays are skipped unless the rule includes them`() {
        val saturday = date("2026-10-03")
        val thursday = date("2026-10-01")
        val skipping = saturdays.copy(daysOfWeek = listOf(4, 6))
        for (holiday in listOf(saturday, thursday)) {
            assertFalse(estimated(skipping).workOn(holiday).isWorked)
            assertTrue(estimated(skipping.copy(skipHolidays = false)).workOn(holiday).isExtra)
        }
        assertEquals(DayKind.REST, engine(estimated(skipping)).day(saturday).kind)
        assertEquals(DayKind.WORK, engine(estimated(skipping.copy(skipHolidays = false))).day(saturday).kind)
    }

    @Test
    fun `rule lasts from its start to its end or to the end of the job`() {
        fun extraDays(job: Job) = engine(job).extraDaysInMonth(job, march).map { it.dayOfMonth }
        assertEquals(listOf(7, 14, 21, 28), extraDays(estimated(saturdays)))
        assertEquals(listOf(14, 21), extraDays(estimated(saturdays.copy(startDate = date("2026-03-08"), endDate = date("2026-03-21")))))
        assertEquals(listOf(7, 14), extraDays(estimated(saturdays).copy(endDate = date("2026-03-20"))))
        // Import and forms refuse these; the job's dates win if they ever get here.
        val outside = saturdays.copy(startDate = date("2025-01-01"), endDate = date("2027-01-01"))
        val job = estimated(outside).copy(startDate = date("2026-03-10"), endDate = date("2026-03-27"), salaries = emptyList())
        assertEquals(listOf(14, 21), extraDays(job))
    }

    @Test
    fun `overlapping rules count once`() {
        val job = estimated(
            saturdays.copy(id = "1", segments = segments("09:00-12:00")),
            saturdays.copy(id = "2", segments = segments("10:00-14:00")),
            saturdays.copy(id = "3", segments = segments("14:00-15:00", "20:00-21:00")),
        )
        val day = job.workOn(today)
        assertEquals(segments("09:00-15:00", "20:00-21:00"), day.segments)
        assertEquals(7 * 3600L, day.overtimeSeconds)
        assertEquals(4, engine(job).workIn(job, march).extraDays)
    }

    // endregion

    // region Actual salary

    @Test
    fun `actual salary is spread over normal and extra days`() {
        val job = actual(saturdays)
        val engine = engine(job)
        val work = engine.workIn(job, march)
        assertEquals(22 to 4, work.workdays to work.extraDays)
        assertEquals(26 * 8 * 3600L, work.seconds)

        assertEquals(3500000L, engine.salaryFor(job, march)!!.totalCents)
        assertEquals(35000.0 / 26, engine.baseDailyWage(job, march), 1e-9)
        assertEquals(35000.0 / 208, engine.hourlyRateOn(job, today).base, 1e-9)
        assertEquals(35000.0 / 26, engine.day(date("2026-03-07")).total, 1e-9)
        assertEquals(35000.0 / 26, engine.day(date("2026-03-09")).total, 1e-9)
        assertEquals(0.0, engine.day(date("2026-03-08")).total, 0.0)
        assertEquals(35000.0, engine.sum(march), 1e-6)
        assertEquals(engine(actual()).totals(SummaryFilter.ALL), engine.totals(SummaryFilter.ALL))
    }

    @Test
    fun `evening overtime dilutes the hourly wage of an actual salary only`() {
        val job = actual(evenings)
        val engine = engine(job)
        val work = engine.workIn(job, march)
        assertEquals(22 to 0, work.workdays to work.extraDays)
        assertEquals(22 * 9.5 * 3600, work.seconds.toDouble(), 0.0)
        assertEquals(recordedDaily, engine.day(date("2026-03-09")).total, 1e-9)
        assertTrue(engine.day(date("2026-03-09")).hasOvertime)
        assertEquals(35000.0 / (22 * 9.5), engine.hourlyRateOn(job, today).base, 1e-9)
        assertEquals(35000.0, engine.sum(march), 1e-6)
    }

    // endregion

    // region Estimated salary

    @Test
    fun `full Saturday adds one previous-month daily wage to an estimate`() {
        val job = estimated(saturdays)
        val engine = engine(job)
        val februaryWork = engine.workIn(job, february.month)
        val marchWork = engine.workIn(job, march)
        val daily = 35000.0 / februaryWork.workedDays
        assertEquals(26, marchWork.workedDays)
        assertEquals(daily, engine.baseDailyWage(job, march), 1e-9)
        assertEquals(daily, engine.day(date("2026-03-09")).total, 1e-9)
        assertEquals(daily, engine.day(date("2026-03-07")).total, 1e-9)

        val salary = engine.salaryFor(job, march)!!
        assertFalse(salary.isActual)
        assertEquals(Math.round(3_000_000.0 * marchWork.workedDays / februaryWork.workedDays), salary.netAmountCents)
        assertEquals(Math.round(3_500_000.0 * marchWork.workedDays / februaryWork.workedDays), salary.totalCents)
        assertEquals(salary.totalCents - salary.netAmountCents, salary.housingFundCents)
        assertTrue(salary.housingFundCents > 0)
        assertEquals(0L, salary.overtimeCents)
        assertEquals(salary.totalCents / 100.0, engine.sum(march), 0.05)
        assertEquals(salary.totalCents, engine.totals(SummaryFilter.MONTH).salaryCents)
        assertEquals(salary.housingFundCents, engine.totals(SummaryFilter.MONTH).housingFundCents)
        assertEquals(3500000L + salary.totalCents, engine.totals(SummaryFilter.ALL).salaryCents)
        assertEquals(salary.totalCents.centsToYuan() / (marchWork.seconds / 3600.0), engine.hourlyRateOn(job, today).base, 1e-9)
    }

    @Test
    fun `saved expected month keeps the entered total and an actual salary replaces it`() {
        val data = AppData(jobs = listOf(estimated(saturdays)))
        fun total(isActual: Boolean): Long {
            val saved = data.upsertSalary("job", february.copy(month = march, isActual = isActual))
            return IncomeEngine(saved, today).totals(SummaryFilter.MONTH).salaryCents
        }
        assertEquals(3500000L, total(isActual = false))
        assertEquals(3500000L, total(isActual = true))
    }

    @Test
    fun `evening overtime adds no extra pay and no day to an estimate`() {
        val job = estimated(evenings)
        val engine = engine(job)
        val februaryWork = engine.workIn(job, february.month)
        val daily = 35000.0 / februaryWork.workedDays
        assertEquals(0, engine.workIn(job, march).extraDays)
        assertEquals(daily, engine.day(date("2026-03-09")).total, 1e-9)
        assertEquals(0L, engine.salaryFor(job, march)!!.overtimeCents)
        assertEquals(0.0, engine.day(date("2026-03-14")).total, 0.0)
    }

    @Test
    fun `later months are projected from the same source month but not counted`() {
        val job = estimated(saturdays)
        val engine = engine(job)
        val april = engine.salaryFor(job, march.plusMonths(1))!!
        assertFalse(april.isActual)
        assertEquals(0L, april.overtimeCents)
        assertEquals(february.month, april.estimate!!.month)
        assertEquals(engine.totals(SummaryFilter.YEAR), engine.totals(SummaryFilter.ALL))
        assertEquals(3500000L + engine.salaryFor(job, march)!!.totalCents, engine.totals(SummaryFilter.ALL).totalCents)
    }

    @Test
    fun `annual bonus stays on normal workdays`() {
        val job = estimated(saturdays)
        val bonus = Bonus("bonus", job.id, date("2026-03-20"), 1000000, attributionYear = 2026)
        val engine = IncomeEngine(AppData(jobs = listOf(job), bonuses = listOf(bonus)), today)
        val daily = 35000.0 / engine.workIn(job, february.month).workedDays
        val share = 10000.0 / engine.workdaysInYear(job, 2026)
        assertEquals(daily + share, engine.day(date("2026-03-09")).total, 1e-9)
        assertEquals(daily, engine.day(date("2026-03-07")).total, 1e-9)
    }

    // endregion

    // region Today and summary

    private fun snapshot(job: Job, time: String) =
        LocalDateTime.of(today, LocalTime.parse(time)).let { engine(job).todaySnapshot(it) }

    @Test
    fun `overtime Saturday counts up like a workday`() {
        val estimatedDaily = 35000.0 / engine(estimated(saturdays)).workIn(estimated(saturdays), february.month).workedDays
        for ((job, target) in listOf(estimated(saturdays) to estimatedDaily, actual(saturdays) to 35000.0 / 26)) {
            val expected = mapOf(
                "08:00" to (WorkStatus.NotStarted to 0.0),
                "10:30" to (WorkStatus.Working(WorkSegment.DEFAULT[0]) to 1.5),
                "12:30" to (WorkStatus.OnBreak(LocalTime.of(13, 0)) to 3.0),
                "19:00" to (WorkStatus.Finished to 8.0),
            )
            for ((time, state) in expected) {
                val snapshot = snapshot(job, time)
                assertEquals(time, state.first, snapshot.status)
                assertEquals(time, state.second, snapshot.workedHours, 1e-9)
                assertEquals(time, target * state.second / 8, snapshot.earned, 1e-9)
                assertEquals(target, snapshot.target, 1e-9)
                assertEquals(target, snapshot.dailyWage, 1e-9)
                assertEquals(target / 8, snapshot.hourlyWage, 1e-9)
                assertTrue(snapshot.isExtraDay && snapshot.hasOvertime)
            }
        }
    }

    @Test
    fun `month so far includes earlier Saturdays`() {
        val job = snapshot(estimated(saturdays), "19:00").jobs.single()
        val daily = 35000.0 / engine(estimated(saturdays)).workIn(estimated(saturdays), february.month).workedDays
        assertEquals(22 to 4, job.monthWorkdays to job.monthExtraDays)
        assertEquals(12 * daily, job.earnedThisMonth, 1e-6) // 10 workdays, the 7th and the 14th
    }

    @Test
    fun `workday with an evening shift`() {
        val monday = LocalDateTime.of(2026, 3, 9, 21, 30)
        val snapshot = engine(estimated(evenings), monday.toLocalDate()).todaySnapshot(monday)
        val daily = 35000.0 / engine(estimated(evenings)).workIn(estimated(evenings), february.month).workedDays
        assertEquals(WorkStatus.Working(evenings.segments.single()), snapshot.status)
        assertEquals(8.5, snapshot.workedHours, 1e-9)
        assertEquals(daily * 8.5 / 9.5, snapshot.earned, 1e-9)
        assertEquals(daily / 9.5, snapshot.hourlyWage, 1e-9)
        assertTrue(snapshot.hasOvertime && !snapshot.isExtraDay)
    }

    @Test
    fun `free Sunday stays a rest day`() {
        val sunday = LocalDateTime.of(2026, 3, 15, 10, 0)
        val snapshot = engine(actual(saturdays), sunday.toLocalDate()).todaySnapshot(sunday)
        assertEquals(DayKind.REST, snapshot.kind)
        assertNull(snapshot.status)
        assertEquals(0.0, snapshot.target, 0.0)
        assertEquals(35000.0 / 26, snapshot.dailyWage, 1e-9)
        assertEquals(35000.0 / 208, snapshot.hourlyWage, 1e-9)
        assertFalse(snapshot.hasOvertime)
    }

    @Test
    fun `summary card shows overtime of the month or of the whole job`() {
        val current = engine(estimated(saturdays, evenings)).stages().single() as Stage.Work
        assertEquals(4, current.overtimeDays)
        assertEquals(4 * 8 + 22 * 1.5, current.overtimeHours, 1e-9)
        assertEquals(engine(estimated(saturdays, evenings)).salaryFor(estimated(saturdays, evenings), march)!!.totalCents, current.monthlyCents)

        // February has 15 workdays from the 2nd and one free Saturday outside Spring Festival, the 7th.
        val ended = actual(saturdays).copy(endDate = date("2026-03-31"))
        val former = engine(ended, date("2026-06-01")).stages().filterIsInstance<Stage.Work>().single()
        val february = engine(ended).workIn(ended, YearMonth.of(2026, 2))
        val workedDays = february.workedDays + 26
        assertEquals(1, february.extraDays)
        assertEquals(5, former.overtimeDays)
        assertEquals(40.0, former.overtimeHours, 1e-9)
        assertEquals(70000.0 / workedDays, former.rate.base, 1e-9)
        assertEquals(70000.0 / workedDays / 8, former.hourly.base, 1e-9)
    }

    // endregion
}
