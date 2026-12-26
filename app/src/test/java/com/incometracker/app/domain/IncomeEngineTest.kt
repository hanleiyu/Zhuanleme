package com.incometracker.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit

class IncomeEngineTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val sample = SampleData.create()
    private val engine = IncomeEngine(sample, today)
    private val a = sample.jobs[0]
    private val b = sample.jobs[1]
    private val december = YearMonth.of(2026, 12)

    private fun date(text: String) = LocalDate.parse(text)
    private fun month(text: String) = YearMonth.parse(text)
    private fun snapshot(text: String, engine: IncomeEngine? = null): TodaySnapshot {
        val now = LocalDateTime.parse(text)
        return (engine ?: IncomeEngine(sample, now.toLocalDate())).todaySnapshot(now)
    }

    // region Base daily wage

    @Test
    fun `first payslip covers the start date in the previous month`() {
        assertEquals(20, engine.workIn(a, month("2025-01")).workdays) // 19 in January and 12-31
        assertEquals(550.0, engine.baseDailyWage(a, month("2025-01")), 1e-9)
        assertEquals(550.0, engine.day(date("2024-12-31")).total, 1e-9)
        assertNull(engine.salaryFor(a, month("2024-12")))
    }

    @Test
    fun `mid-month start divides by the workdays from the start date`() {
        assertEquals(17, engine.workIn(b, month("2026-03")).workdays)
        assertEquals(1000.0, engine.baseDailyWage(b, month("2026-03")), 1e-9)
    }

    @Test
    fun `daily wages of every paid month add up to net salary plus housing fund`() {
        for (job in sample.jobs) for (record in job.salaries) {
            val period = engine.earnedPeriod(job, record.month)!!
            val sum = datesBetween(period.start, period.endInclusive)
                .filter(ChinaWorkCalendar::isWorkday).sumOf { engine.rateOn(job, it).base }
            val expected = (record.netAmountCents + record.housingFundCents) / 100.0
            assertEquals("${job.name} ${record.month}", expected, sum, 1e-6)
        }
    }

    // endregion

    // region Bonuses

    @Test
    fun `annual bonus is spread over the workdays of its attribution year`() {
        assertEquals(1, engine.workdaysInYear(a, 2024))
        assertEquals(248, engine.workdaysInYear(a, 2025))
        assertEquals(0.0, engine.annualBonusDaily(a, 2024), 0.0)
        assertEquals(100.0, engine.annualBonusDaily(a, 2025), 1e-9)
        assertEquals(0.0, engine.annualBonusDaily(a, 2026), 0.0)
        assertEquals(650.0, engine.day(date("2025-01-02")).total, 1e-9)
        assertEquals(11200.0 / 23 + 100, engine.day(date("2025-12-01")).total, 1e-9)
    }

    @Test
    fun `annual bonus is not credited again on its payment date`() {
        assertEquals(0.0, engine.day(date("2026-01-09")).oneTimeBonus, 0.0)
        val paidEarly = sample.copy(bonuses = sample.bonuses.map { it.copy(date = date("2025-06-13")) })
        val day = IncomeEngine(paidEarly, today).day(date("2025-06-13"))
        assertEquals(500.0, day.oneTimeBonus, 0.0)
        assertEquals(550.0 + 100 + 500, day.total, 1e-9)
    }

    @Test
    fun `one-time bonus is credited on its date only`() {
        assertEquals(500.0, engine.day(date("2025-06-13")).oneTimeBonus, 0.0)
        assertEquals(1150.0, engine.day(date("2025-06-13")).total, 1e-9)
        assertEquals(650.0, engine.day(date("2025-06-16")).total, 1e-9)
    }

    // endregion

    // region Severance

    @Test
    fun `severance is spread over the workdays of the gap`() {
        val gap = engine.gaps.single()
        assertEquals(date("2026-01-17"), gap.start)
        assertEquals(date("2026-03-08"), gap.end)
        assertFalse(gap.isOpen)
        assertEquals(31, gap.workdays) // 10 in January, 16 in February, 5 in March
        assertEquals(4000000L, gap.totalCents)
        assertEquals(40000.0 / 31, gap.daily, 1e-9)
        assertEquals("¥1,290.32", Money.formatExact(gap.daily))
    }

    @Test
    fun `rest days in the gap carry no severance`() {
        // A Saturday, the Monday of Spring Festival and a Sunday.
        listOf("2026-01-17", "2026-02-16", "2026-03-08").map { engine.day(date(it)) }.forEach {
            assertEquals("${it.date}", DayKind.REST, it.kind)
            assertEquals("${it.date}", 0.0, it.total, 0.0)
        }
    }

    @Test
    fun `workdays in the gap carry severance, makeup weekends included`() {
        listOf("2026-01-20", "2026-02-14", "2026-02-28", "2026-03-06").map { engine.day(date(it)) }.forEach {
            assertEquals("${it.date}", DayKind.UNEMPLOYED, it.kind)
            assertEquals("${it.date}", 1290.32, it.severance, 1e-9)
        }
        assertEquals(0.0, engine.day(date("2026-01-16")).severance, 0.0)
        assertEquals(0.0, engine.day(date("2026-03-09")).severance, 0.0)
    }

    @Test
    fun `severance of all days adds up to the total to the cent`() {
        val gap = engine.gaps.single()
        val days = datesBetween(gap.start, gap.end).toList()
        assertEquals(4000000L, days.sumOf(gap::centsOn))
        assertEquals(31, days.count { gap.centsOn(it) > 0 })
        assertEquals(129040L, gap.centsOn(date("2026-01-19"))) // first workday absorbs the difference
        assertEquals(0L, gap.centsOn(date("2026-01-16")))

        // Awkward totals, down to fewer cents than days, never lose a cent or go negative.
        for (cents in listOf(1L, 16L, 30L, 31L, 32L, 46L, 47L, 9999999L)) {
            val other = gap.copy(severances = listOf(gap.severances.first().copy(amountCents = cents)))
            val amounts = days.map(other::centsOn)
            assertEquals("$cents", cents, amounts.sum())
            assertTrue("$cents", amounts.all { it >= 0 })
        }
    }

    @Test
    fun `gap without a single workday has no daily rate`() {
        val weekend = engine.gaps.single().copy(start = date("2026-01-17"), end = date("2026-01-18"))
        assertEquals(0, weekend.workdays)
        assertEquals(0.0, weekend.daily, 0.0)
        assertEquals(0L, weekend.centsOn(date("2026-01-17")))
    }

    @Test
    fun `gap stays open until today when no job follows`() {
        val open = IncomeEngine(sample.deleteJob(SampleData.B), date("2026-01-26"))
        val gap = open.gaps.single()
        assertTrue(gap.isOpen)
        assertEquals(date("2026-01-26"), gap.end)
        assertEquals(6, gap.workdays)
        assertEquals(gap.daily, open.day(gap.end).severance, 0.005)
        assertEquals(DayKind.NONE, open.day(date("2026-01-27")).kind)
    }

    @Test
    fun `adjacent and overlapping jobs leave no gap`() {
        fun job(id: String, start: String, end: String?) = Job(id, id, "", date(start), end?.let(::date))
        val jobs = listOf(
            job("a", "2024-01-01", "2024-12-31"),
            job("b", "2024-03-01", "2024-06-30"),
            job("c", "2025-01-01", null),
        )
        assertTrue(IncomeEngine(AppData(jobs = jobs), today).gaps.isEmpty())
    }

    // endregion

    // region Estimated and actual salary

    @Test
    fun `month without a record copies previous month net plus housing as a fixed total`() {
        val salary = engine.salaryFor(b, december)!!
        assertFalse(salary.isActual)
        assertEquals(1_900_000L, salary.netAmountCents)
        assertEquals(400_000L, salary.housingFundCents)
        assertEquals(2_300_000L, salary.totalCents)
        assertEquals(salary.netAmountCents + salary.housingFundCents, salary.baseCents)
        assertEquals(0L, salary.overtimeCents)
        assertEquals(date("2027-01-05"), salary.paidDate)
        assertEquals(23_000.0 / 23, engine.baseDailyWage(b, december), 1e-9)
        assertEquals(21, engine.workIn(b, month("2026-11")).workedDays)
        assertEquals(23, engine.workIn(b, december).workedDays)
        assertTrue(engine.salaryFor(b, month("2026-11"))!!.isActual)
        val basis = salary.estimate!!
        assertEquals(month("2026-11"), basis.month)
        assertEquals(1_900_000L, basis.netAmountCents)
        assertEquals(400_000L, basis.housingFundCents)
        assertFalse(basis.isFallback)
        val note = engine.estimateNote(b, december)!!
        assertTrue(note, "上月没有录入" !in note)
        assertTrue(note, "公积金" in note)
        assertTrue(note, "不含公积金" !in note)
        assertTrue(note, "× 本月" !in note)
        assertTrue(note, "÷ 本月 23 个计薪日" in note)
    }

    @Test
    fun `unentered month uses previous month daily wage including overtime days`() {
        val november = month("2026-11")
        val saturdays = OvertimeRule(
            id = "saturdays",
            startDate = LocalDate.of(2026, 11, 1),
            daysOfWeek = listOf(6),
            segments = WorkSegment.DEFAULT,
        )
        val job = Job(
            "job", "公司C", "", LocalDate.of(2026, 11, 1),
            salaries = listOf(SalaryRecord(november, 3_200_000, 800_000)),
            overtimeRules = listOf(saturdays),
            baseSalaryPeriods = listOf(BaseSalaryPeriod(november, 3500000)),
        )
        val engine = IncomeEngine(AppData(jobs = listOf(job)), today)
        assertEquals(25, engine.workIn(job, november).workedDays)
        assertEquals(27, engine.workIn(job, december).workedDays)
        assertEquals((32_000.0 + 8_000.0) / 27, engine.baseDailyWage(job, december), 1e-9)
        val salary = engine.salaryFor(job, december)!!
        assertFalse(salary.isActual)
        assertEquals(3_200_000L, salary.netAmountCents)
        assertEquals(800_000L, salary.housingFundCents)
        assertEquals(4_000_000L, salary.totalCents)
        assertEquals(0L, salary.overtimeCents)
        assertEquals(40_000.0, salary.totalCents / 100.0, 1e-9)
        assertEquals(november, salary.estimate!!.month)
        assertEquals(800_000L, salary.estimate!!.housingFundCents)
        assertEquals(3500000L, job.baseSalaryFor(december)!!.amountCents)
        assertEquals(3_200_000L, engine.salaryFor(job, november)!!.netAmountCents)
        assertEquals(800_000L, engine.salaryFor(job, november)!!.housingFundCents)
        assertTrue(engine.salaryFor(job, november)!!.isActual)
    }

    @Test
    fun `mid-month leave takes a workday fraction of the previous monthly total`() {
        val job = Job(
            "job", "公司C", "", LocalDate.of(2026, 3, 1),
            endDate = LocalDate.of(2026, 12, 15),
            salaries = listOf(SalaryRecord(month("2026-11"), 3_000_000, 500_000)),
        )
        val stillEmployed = LocalDate.of(2026, 12, 10)
        val engine = IncomeEngine(AppData(jobs = listOf(job)), stillEmployed)
        val full = ChinaWorkCalendar.countWorkdays(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))
        val partial = engine.workdaysInMonth(job, december)
        assertTrue(partial in 1 until full)
        val salary = engine.salaryFor(job, december)!!
        assertFalse(salary.isActual)
        assertEquals(Math.round(3_500_000.0 * partial / full), salary.totalCents)
        assertEquals(Math.round(3_000_000.0 * partial / full), salary.netAmountCents)
        val days = engine.workIn(job, december).workedDays
        assertEquals(salary.totalCents.centsToYuan() / days, engine.baseDailyWage(job, december), 1e-9)
    }

    @Test
    fun `falls back to the nearest earlier actual month and says so`() {
        val job = b.copy(salaries = b.salaries.filterNot { it.month == month("2026-11") })
        val engine = IncomeEngine(sample.copy(jobs = listOf(sample.jobs[0], job)), today)
        val salary = engine.salaryFor(job, december)!!
        assertTrue(salary.estimate!!.isFallback)
        assertEquals(month("2026-10"), salary.estimate!!.month)
        assertEquals(2000000L, salary.estimate!!.netAmountCents)
        val note = engine.estimateNote(job, december)!!
        assertTrue(note, "上月没有录入实发" in note)
        assertTrue(note, "2026年10月" in note)
        assertTrue(salary.housingFundCents > 0)
        assertEquals(400_000L, salary.estimate!!.housingFundCents)
    }

    @Test
    fun `base salary is not used as the estimate amount`() {
        val job = Job(
            "job", "公司C", "", LocalDate.of(2026, 12, 1),
            baseSalaryPeriods = listOf(BaseSalaryPeriod(december, 3500000)),
        )
        val engine = IncomeEngine(AppData(jobs = listOf(job)), today)
        assertNull(engine.salaryFor(job, december))
        assertEquals(3500000L, job.baseSalaryFor(december)!!.amountCents)
    }

    @Test
    fun `actual salary overrides the estimate everywhere`() {
        val actual = SalaryRecord(december, 2100000, 450000, paidDate = date("2027-01-04"))
        val updated = IncomeEngine(sample.upsertSalary(SampleData.B, actual), today)
        val job = updated.jobs[1]

        val salary = updated.salaryFor(job, december)!!
        assertTrue(salary.isActual)
        assertEquals(date("2027-01-04"), salary.paidDate)
        assertEquals(25500.0 / 23, updated.day(today).total, 1e-9)
        assertEquals(25500.0 / 23, updated.todaySnapshot(today.atTime(19, 0)).earned, 1e-9)
        SummaryFilter.entries.forEach {
            assertEquals(2_550_000L - engine.salaryFor(b, december)!!.totalCents, updated.totals(it).salaryCents - engine.totals(it).salaryCents)
        }
        val january = updated.salaryFor(job, month("2027-01"))!!
        assertFalse(january.isActual)
        assertTrue(january.housingFundCents > 0)
        assertEquals(december, january.estimate!!.month)
        assertEquals(2100000L, january.estimate!!.netAmountCents)
        assertEquals(450000L, january.estimate!!.housingFundCents)
    }

    @Test
    fun `saved expected month is kept but later months still use the previous actual`() {
        val raise = sample.upsertSalary(SampleData.B, SalaryRecord(december, 2500000, 500000, isActual = false))
        val january = LocalDate.of(2027, 1, 10)
        val saved = IncomeEngine(raise, january).salaryFor(b.copy(salaries = raise.jobs[1].salaries), december)!!
        assertEquals(2500000L to 500000L, saved.netAmountCents to saved.housingFundCents)
        val next = IncomeEngine(raise, january).salaryFor(raise.jobs[1], month("2027-01"))!!
        assertEquals(month("2026-11"), next.estimate!!.month)
        assertEquals(1900000L, next.estimate!!.netAmountCents)
        assertTrue(next.housingFundCents > 0)
        val received = raise.upsertSalary(SampleData.B, SalaryRecord(december, 2400000, 480000))
        val after = IncomeEngine(received, january).salaryFor(received.jobs[1], month("2027-01"))!!
        assertEquals(december, after.estimate!!.month)
        assertEquals(2400000L, after.estimate!!.netAmountCents)
    }

    @Test
    fun `ended job is never estimated`() {
        assertNull(engine.salaryFor(a, month("2026-01")))
        assertNull(engine.salaryFor(a, month("2026-02")))
        assertEquals(0.0, engine.day(date("2026-01-05")).total, 0.0)
        val (latest, salary) = engine.salaryMonths(a).first()
        assertEquals(month("2026-01"), latest)
        assertNull(salary)
    }

    @Test
    fun `salary sheet lists every month newest first`() {
        assertEquals((12 downTo 3).map { YearMonth.of(2026, it) }, engine.salaryMonths(b).map { it.first })
        assertEquals(13, engine.salaryMonths(a).size)
        assertEquals(month("2025-01"), engine.salaryMonths(a).last().first)
    }

    @Test
    fun `editing the housing fund of a month changes its wage and the totals`() {
        val october = month("2026-10")
        val record = b.salaryRecord(october)!!.copy(housingFundCents = 418000)
        val updated = IncomeEngine(sample.upsertSalary(SampleData.B, record), today)
        val workday = date("2026-10-12")

        assertEquals(24000.0 / 18, engine.day(workday).total, 1e-9)
        assertEquals(24180.0 / 18, updated.day(workday).total, 1e-9)
        for (filter in listOf(SummaryFilter.ALL, SummaryFilter.YEAR)) {
            assertEquals(18000L, updated.totals(filter).totalCents - engine.totals(filter).totalCents)
            assertEquals(18000L, updated.totals(filter).housingFundCents - engine.totals(filter).housingFundCents)
        }
        // November is the source of December's estimate; October's housing fund does not feed it.
        assertEquals(engine.totals(SummaryFilter.MONTH), updated.totals(SummaryFilter.MONTH))
    }

    // endregion

    // region Today

    @Test
    fun `today calendar and summary share the housing-inclusive estimate`() {
        val daily = 23000.0 / 23
        val salary = engine.salaryFor(b, december)!!
        assertEquals(daily, engine.baseDailyWage(b, december), 1e-9)
        assertEquals(daily, engine.day(today).wage, 1e-9)
        assertEquals(daily, engine.rateOn(b, today).total, 1e-9)
        val done = snapshot("2026-12-23T19:00:00")
        assertEquals(daily, done.dailyWage, 1e-9)
        assertEquals(daily, done.earned, 1e-9)
        assertEquals(daily, done.target, 1e-9)
        assertEquals(2_300_000L, salary.totalCents)
        assertEquals(400_000L, salary.housingFundCents)
        assertEquals(CategoryTotals(2_300_000, 0, 0, housingFundCents = 400_000), engine.totals(SummaryFilter.MONTH))
        val card = engine.stages().filterIsInstance<Stage.Work>().first { it.job.id == SampleData.B }
        assertEquals(card.monthlyCents, salary.totalCents)
        assertEquals(daily / 8, done.hourlyWage, 1e-9)
    }

    @Test
    fun `today at half past two`() {
        val snapshot = snapshot("2026-12-23T14:30:00")
        val daily = 23000.0 / 23
        assertEquals(daily, snapshot.dailyWage, 1e-9)
        assertEquals(daily / 8, snapshot.hourlyWage, 1e-9)
        assertEquals(4.5, snapshot.workedHours, 1e-9)
        assertEquals(daily * 4.5 / 8, snapshot.earned, 1e-9)
        assertEquals(WorkStatus.Working(b.segments[1]), snapshot.status)
        val job = snapshot.jobs.single()
        assertEquals(23, job.monthWorkdays)
        assertEquals(daily * 16.5625, job.earnedThisMonth, 1e-6)
    }

    @Test
    fun `before work, on a break and after work`() {
        val daily = 23000.0 / 23
        assertEquals(0.0, snapshot("2026-12-23T08:30:00").earned, 0.0)
        assertEquals(daily * 7 / 8, snapshot("2026-12-23T17:30:00").earned, 1e-9)
        assertEquals(daily, snapshot("2026-12-23T19:00:00").earned, 1e-9)
    }

    @Test
    fun `hourly wage with and without the annual bonus`() {
        val june = engine.hourlyRateOn(a, date("2025-06-13"))
        assertEquals(550.0 / 7, june.base, 1e-9)
        assertEquals(650.0 / 7, june.total, 1e-9)
        assertEquals(0.0, (june / 0.0).total, 0.0)
    }

    @Test
    fun `two jobs on one day share a weighted hourly wage`() {
        val evening = Job(
            "side", "side", "", date("2026-12-01"),
            segments = SampleData.segments("20:00-22:30"),
            salaries = listOf(SalaryRecord(december, 460000)),
        )
        val both = IncomeEngine(sample.upsertJob(evening), today).todaySnapshot(today.atTime(21, 0))
        val daily = 23000.0 / 23
        val eveningDaily = 4600.0 / 23
        assertEquals((daily + eveningDaily) / 10.5, both.hourlyWage, 1e-9)
        assertEquals(daily + eveningDaily * (1.0 / 2.5), both.earned, 1e-9)
        assertEquals(WorkStatus.Working(evening.segments.single()), both.status)
    }

    @Test
    fun `rest day earns nothing but still shows the month's rate`() {
        val saturday = snapshot("2026-12-26T14:30:00")
        assertEquals(DayKind.REST, saturday.kind)
        assertEquals(0.0, saturday.earned, 0.0)
        assertEquals(0.0, saturday.target, 0.0)
        assertEquals(0.0, saturday.fraction, 0.0)
        val daily = 23000.0 / 23
        assertEquals(daily, saturday.dailyWage, 1e-9)
        assertEquals(daily / 8, saturday.hourlyWage, 1e-9)
        assertNull(saturday.status)
    }

    @Test
    fun `makeup Saturday is a paid day`() {
        val saturday = snapshot("2026-05-09T21:00:00")
        assertEquals(DayKind.WORK, saturday.kind)
        assertEquals(22000.0 / 19, saturday.earned, 1e-9)
    }

    @Test
    fun `unemployed workday earns the severance rate`() {
        val monday = snapshot("2026-02-02T08:00:00")
        assertEquals(DayKind.UNEMPLOYED, monday.kind)
        assertEquals(1290.32, monday.earned, 1e-9)
        assertEquals(1290.32, monday.target, 1e-9)
        assertEquals(1.0, monday.fraction, 0.0)
        assertTrue(monday.jobs.isEmpty())
        assertEquals(0.0, monday.hourlyWage, 0.0)
        assertNull(monday.status)
    }

    @Test
    fun `unemployed rest day earns nothing`() {
        for (day in listOf("2026-02-01T12:00:00", "2026-02-16T12:00:00")) {
            val snapshot = snapshot(day)
            assertEquals(DayKind.REST, snapshot.kind)
            assertEquals(0.0, snapshot.earned, 0.0)
            assertEquals(0.0, snapshot.target, 0.0)
            assertEquals(0.0, snapshot.fraction, 0.0)
            assertEquals(31, snapshot.gap!!.workdays)
        }
    }

    @Test
    fun `nothing recorded at all`() {
        val empty = IncomeEngine(AppData(), today)
        val snapshot = snapshot("2026-12-23T14:30:00", empty)
        listOf(snapshot.earned, snapshot.target, snapshot.fraction, snapshot.dailyWage, snapshot.hourlyWage)
            .forEach { assertEquals(0.0, it, 0.0) }
        assertNull(snapshot.gap)
        assertEquals(DayKind.NONE, empty.day(today).kind)
        assertEquals(DayKind.REST, empty.day(date("2026-12-26")).kind)
        SummaryFilter.entries.forEach {
            assertEquals(CategoryTotals(0, 0, 0, 0), empty.totals(it))
            assertTrue(empty.stages(it).isEmpty())
        }
    }

    // endregion

    // region Summary

    @Test
    fun `totals for every filter`() {
        val all = CategoryTotals(35_520_000, 2_530_000, 4_000_000, housingFundCents = 4_920_000)
        assertEquals(all, engine.totals(SummaryFilter.ALL))
        assertEquals(42_050_000L, all.totalCents)
        assertEquals(
            CategoryTotals(22_200_000, 2_480_000, 4_000_000, housingFundCents = 3_600_000),
            engine.totals(SummaryFilter.YEAR),
        )
        assertEquals(CategoryTotals(2_300_000, 0, 0, housingFundCents = 400_000), engine.totals(SummaryFilter.MONTH))
    }

    @Test
    fun `future months never inflate totals`() {
        val later = sample.upsertBonus(Bonus("next", SampleData.B, date("2027-02-01"), 100000))
        assertEquals(engine.totals(SummaryFilter.ALL), IncomeEngine(later, today).totals(SummaryFilter.ALL))
        val march = engine.salaryFor(b, month("2027-03"))!!
        assertFalse(march.isActual)
        assertTrue(march.housingFundCents > 0)
        assertEquals(month("2026-11"), march.estimate!!.month)
    }

    @Test
    fun `stage cards`() {
        val (current, gap, former) = engine.stages()
        current as Stage.Work
        assertTrue(current.isOngoing && current.isEstimated)
        assertEquals(22_200_000L, current.totalCents)
        assertEquals(2_300_000L, current.monthlyCents)
        assertEquals(current.totalCents.centsToYuan() / current.workedDays, current.rate.total, 1e-9)
        assertEquals(current.totalCents.centsToYuan() / (current.workedSeconds / 3600.0), current.hourly.total, 1e-9)

        assertEquals(31, (gap as Stage.Unemployed).gap.workdays)
        assertEquals(4000000L, gap.gap.totalCents)

        former as Stage.Work
        assertFalse(former.isOngoing)
        assertEquals(15850000L, former.totalCents)
        assertEquals(1110000L, former.monthlyCents)
        assertEquals(249, former.workedDays)
        assertEquals(133200.0 / 249, former.rate.base, 1e-9)
        assertEquals(158500.0 / 249, former.rate.total, 1e-9)
        assertEquals(former.totalCents.centsToYuan() / former.workedDays, former.rate.total, 1e-9)
        assertEquals(former.totalCents.centsToYuan() / (former.workedSeconds / 3600.0), former.hourly.total, 1e-9)
        assertEquals(133200.0 / (former.workedSeconds / 3600.0), former.hourly.base, 1e-9)
    }

    @Test
    fun `ongoing summary rates use cumulative total not this month's estimate`() {
        val live = engine.rateOn(b, today)
        val liveHourly = engine.hourlyRateOn(b, today)
        assertEquals(23000.0 / 23, live.total, 1e-9)
        assertEquals(2_300_000 / 100.0 / (23 * 8), liveHourly.total, 1e-9)

        val card = engine.stages().filterIsInstance<Stage.Work>().first { it.job.id == SampleData.B }
        assertTrue(card.isOngoing)
        assertEquals(card.totalCents.centsToYuan() / card.workedDays, card.rate.total, 1e-9)
        assertEquals(card.totalCents.centsToYuan() / (card.workedSeconds / 3600.0), card.hourly.total, 1e-9)
        assertTrue(kotlin.math.abs(card.rate.total - live.total) > 1.0)
        assertTrue(kotlin.math.abs(card.hourly.total - liveHourly.total) > 0.01)
        val period = engine.baseSalarySummaries(b).single()
        assertEquals(period.totalCents, card.totalCents)
        assertEquals(period.workedDays, card.workedDays)
        assertEquals(period.daily, card.rate.total, 1e-9)
        assertEquals(period.hourly, card.hourly.total, 1e-9)

        val ended = engine.stages().filterIsInstance<Stage.Work>().first { it.job.id == SampleData.A }
        val (raise, first) = ended.baseSalarySummaries
        assertEquals(ended.totalCents, first.totalCents + raise.totalCents)
        assertEquals(ended.workedDays, first.workedDays + raise.workedDays)
        assertEquals(ended.workedSeconds, first.workedSeconds + raise.workedSeconds)
        assertEquals(ended.totalCents.centsToYuan() / ended.workedDays, ended.rate.total, 1e-9)
        assertEquals(ended.totalCents.centsToYuan() / (ended.workedSeconds / 3600.0), ended.hourly.total, 1e-9)
    }

    @Test
    fun `stage cards follow the filter`() {
        assertEquals(3, engine.stages(SummaryFilter.YEAR).size)
        assertEquals(1, engine.stages(SummaryFilter.MONTH).size)
    }

    @Test
    fun `summary stages are newest first`() {
        val stages = engine.stages()
        assertEquals(listOf(SampleData.B, null, SampleData.A), stages.map { (it as? Stage.Work)?.job?.id })
        assertTrue(stages[0].start > stages[1].start && stages[1].start > stages[2].start)
    }

    @Test
    fun `base-salary period summaries are newest first with chronological ranges`() {
        assertEquals(
            month("2025-01")..month("2025-06"),
            a.monthsCoveredBy(a.baseSalaryPeriods.first { it.startMonth == month("2025-01") }),
        )
        assertEquals(
            month("2025-07")..month("2026-01"),
            a.monthsCoveredBy(a.baseSalaryPeriods.first { it.startMonth == month("2025-07") }),
        )
        assertEquals(
            listOf(month("2025-07"), month("2025-01")),
            engine.baseSalarySummaries(a).map { it.period.startMonth },
        )
        val onCard = engine.stages().filterIsInstance<Stage.Work>().first { it.job.id == SampleData.A }
        assertEquals(
            listOf(month("2025-07"), month("2025-01")),
            onCard.baseSalarySummaries.map { it.period.startMonth },
        )
    }

    @Test
    fun `period summaries include housing fund and bonuses and sum to the company total`() {
        val (raise, first) = engine.baseSalarySummaries(a)
        val firstDays = months("2025-01", "2025-06").sumOf { engine.workIn(a, it).workedDays }
        val firstSeconds = months("2025-01", "2025-06").sumOf { engine.workIn(a, it).seconds }
        val yearDays = engine.workdaysInYear(a, 2025)
        val firstYearDays = engine.workdaysInPeriodYear(a, first.period, 2025)
        val raiseYearDays = engine.workdaysInPeriodYear(a, raise.period, 2025)
        assertEquals(yearDays, firstYearDays + raiseYearDays)
        val annual = 2_480_000L
        var remaining = annual
        var remainingDays = yearDays
        val firstAnnual = remaining * firstYearDays / remainingDays
        remaining -= firstAnnual
        remainingDays -= firstYearDays
        val raiseAnnual = remaining * raiseYearDays / remainingDays
        remaining -= raiseAnnual
        assertEquals(0L, remaining)
        assertEquals(6_600_000L + 50_000L + firstAnnual, first.totalCents)
        assertEquals(firstDays, first.workedDays)
        assertEquals(firstSeconds, first.workedSeconds)
        assertEquals(first.totalCents.centsToYuan() / firstDays, first.daily, 1e-9)

        val raiseDays = months("2025-07", "2025-12").sumOf { engine.workIn(a, it).workedDays }
        assertEquals(6_720_000L + raiseAnnual, raise.totalCents)
        assertEquals(raiseDays, raise.workedDays)
        assertEquals(a.salaryRecord(month("2026-01")), null)

        val onCard = engine.stages().filterIsInstance<Stage.Work>().first { it.job.id == SampleData.A }
        assertEquals(onCard.totalCents, first.totalCents + raise.totalCents)
        assertEquals(onCard.workedDays, first.workedDays + raise.workedDays)
        assertEquals(onCard.rate.total, onCard.totalCents.centsToYuan() / onCard.workedDays, 1e-9)
        assertEquals(2, onCard.baseSalarySummaries.size)

        val current = engine.baseSalarySummaries(b).single()
        val bCard = engine.stages().filterIsInstance<Stage.Work>().first { it.job.id == SampleData.B }
        assertEquals(bCard.totalCents, current.totalCents)
        assertTrue(engine.salaryFor(b, december)!!.housingFundCents > 0L)
        assertTrue(current.totalCents > 16_700_000L) // housing fund + December estimate
        assertTrue(bCard.baseSalarySummaries.isEmpty())
    }

    @Test
    fun `date line days are calendar days not workdays`() {
        fun days(from: String, to: String) =
            ChronoUnit.DAYS.between(date(from), date(to)).toInt() + 1

        val aCard = engine.stages().filterIsInstance<Stage.Work>().first { it.job.id == SampleData.A }
        assertEquals(days("2024-12-31", "2026-01-16"), aCard.calendarDays)
        val (raise, first) = engine.baseSalarySummaries(a)
        assertEquals(days("2024-12-31", "2025-06-30"), first.calendarDays)
        assertEquals(days("2025-07-01", "2026-01-16"), raise.calendarDays)
        assertEquals(aCard.calendarDays, first.calendarDays + raise.calendarDays)
        assertTrue(first.calendarDays > first.workedDays)
        assertEquals(first.totalCents.centsToYuan() / first.workedDays, first.daily, 1e-9)

        val bCard = engine.stages().filterIsInstance<Stage.Work>().first { it.job.id == SampleData.B }
        assertEquals(days("2026-03-09", "2026-12-23"), bCard.calendarDays)
        assertTrue(bCard.calendarDays > bCard.workedDays)

        val yearA = engine.stages(SummaryFilter.YEAR).filterIsInstance<Stage.Work>().first { it.job.id == SampleData.A }
        assertEquals(days("2026-01-01", "2026-01-16"), yearA.calendarDays)
        val (yearRaise, yearFirst) = yearA.baseSalarySummaries
        assertEquals(0, yearFirst.calendarDays)
        assertEquals(yearA.calendarDays, yearRaise.calendarDays)

        val monthB = engine.stages(SummaryFilter.MONTH).filterIsInstance<Stage.Work>().single()
        assertEquals(SampleData.B, monthB.job.id)
        assertEquals(days("2026-12-01", "2026-12-23"), monthB.calendarDays)
    }

    @Test
    fun `one-time bonus is clamped to the first or last period`() {
        val early = Bonus("early", "job", LocalDate.of(2024, 12, 1), 10_000)
        val late = Bonus("late", "job", LocalDate.of(2026, 6, 1), 20_000)
        val job = Job(
            "job", "公司D", "",
            LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31),
            salaries = months("2025-01", "2025-12").map { SalaryRecord(it, 100_000, 20_000) },
            baseSalaryPeriods = listOf(
                BaseSalaryPeriod(month("2025-01"), 80_000),
                BaseSalaryPeriod(month("2025-07"), 90_000),
            ),
        )
        val summaries = IncomeEngine(
            AppData(jobs = listOf(job), bonuses = listOf(early, late)),
            today,
        ).baseSalarySummaries(job)
        val (second, first) = summaries
        assertEquals(6 * 120_000L + 10_000L, first.totalCents)
        assertEquals(6 * 120_000L + 20_000L, second.totalCents)
        assertEquals(first.totalCents + second.totalCents, summaries.sumOf { it.totalCents })
    }

    @Test
    fun `annual bonus with no workdays in that year follows the payment date`() {
        val job = Job(
            "job", "公司E", "",
            LocalDate.of(2026, 3, 1),
            endDate = LocalDate.of(2026, 3, 31),
            salaries = listOf(SalaryRecord(month("2026-03"), 100_000, 10_000)),
            baseSalaryPeriods = listOf(
                BaseSalaryPeriod(month("2026-03"), 80_000),
                BaseSalaryPeriod(month("2026-09"), 90_000),
            ),
        )
        val bonus = Bonus("old", "job", LocalDate.of(2026, 4, 2), 50_000, attributionYear = 2024)
        val engine = IncomeEngine(AppData(jobs = listOf(job), bonuses = listOf(bonus)), today)
        assertEquals(0, engine.workdaysInYear(job, 2024))
        val (later, first) = engine.baseSalarySummaries(job)
        assertEquals(110_000L + 50_000L, first.totalCents)
        assertEquals(0L, later.totalCents)
        val card = engine.stages().filterIsInstance<Stage.Work>().single()
        assertEquals(card.totalCents, first.totalCents + later.totalCents)
    }

    @Test
    fun `base-salary period with no recorded income still appears`() {
        val job = Job(
            "job", "公司C", "", LocalDate.of(2026, 12, 1),
            baseSalaryPeriods = listOf(
                BaseSalaryPeriod(month("2026-03"), 3_000_000),
                BaseSalaryPeriod(december, 3_500_000),
            ),
        )
        val (latest, earlier) = IncomeEngine(AppData(jobs = listOf(job)), today).baseSalarySummaries(job)
        assertEquals(3_500_000L, latest.period.amountCents)
        assertEquals(0, latest.recordedMonths)
        assertEquals(0L, latest.totalCents)
        assertEquals(0, earlier.workedDays)
        val card = IncomeEngine(AppData(jobs = listOf(job)), today).stages().filterIsInstance<Stage.Work>().single()
        assertEquals(2, card.baseSalarySummaries.size)
    }

    @Test
    fun `estimates and housing fund count toward the period total`() {
        val estimated = SalaryRecord(month("2026-10"), 9_999_999, 888_888, isActual = false)
        val job = b.copy(salaries = b.salaries.filter { it.month != month("2026-10") } + estimated)
        val engine = IncomeEngine(sample.copy(jobs = listOf(a, job)), today)
        val summary = engine.baseSalarySummaries(job).single()
        val card = engine.stages().filterIsInstance<Stage.Work>().single { it.job.id == SampleData.B }
        assertEquals(card.totalCents, summary.totalCents)
        assertEquals(10, summary.recordedMonths)
        assertTrue(summary.totalCents > 16_700_000L)
    }

    private fun months(first: String, last: String): List<YearMonth> =
        generateSequence(month(first)) { it.plusMonths(1) }.takeWhile { it <= month(last) }.toList()

    // endregion
}
