package com.incometracker.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class EditingTest {
    private val sample = SampleData.create()
    private val a = sample.jobs[0]
    private val b = sample.jobs[1]
    private val today = LocalDate.of(2026, 12, 23)

    @Test
    fun `money parsing`() {
        assertEquals(1200050L, Money.parseCents(" ¥12,000.5 "))
        assertEquals(1200055L, Money.parseCents("12000.55"))
        assertEquals(500L, Money.parseCents("5."))
        listOf("", "0", "-5", "1.234", "abc", "1e5").forEach { assertNull(it, Money.parseCents(it)) }
    }

    @Test
    fun `optional amount may be blank or zero`() {
        assertEquals(0L, Money.parseOptionalCents(" "))
        assertEquals(0L, Money.parseOptionalCents("0"))
        assertEquals(400000L, Money.parseOptionalCents("4,000"))
        listOf("-5", "1.234", "abc").forEach { assertNull(it, Money.parseOptionalCents(it)) }
    }

    @Test
    fun `money formatting`() {
        assertEquals("¥12,000", Money.format(1200000))
        assertEquals("¥12,000.55", Money.format(1200055))
        assertEquals("¥0.00", Money.formatExact(0.0))
        assertEquals("¥1,290", Money.formatWhole(1290.32))
        assertEquals("12000.55", Money.toInput(1200055))
        assertEquals("12000", Money.toInput(1200000))
    }

    @Test
    fun `deleting a job removes everything attached to it`() {
        val left = sample.deleteJob(SampleData.A)
        assertEquals(listOf(b), left.jobs)
        assertTrue(left.bonuses.isEmpty())
        assertTrue(left.severances.isEmpty())
    }

    @Test
    fun `salary upsert replaces the month and keeps order`() {
        val month = YearMonth.of(2026, 6)
        val job = sample.upsertSalary(SampleData.B, SalaryRecord(month, 100, 20)).jobs[1]
        assertEquals(b.salaries.size, job.salaries.size)
        assertEquals(120L, job.salaryRecord(month)!!.totalCents)
        assertEquals(b, sample.deleteSalary(SampleData.B, YearMonth.of(2030, 1)).jobs[1])
    }

    @Test
    fun `job validation`() {
        assertNull(Validation.job(a))
        assertNotNull(Validation.job(a.copy(name = " ")))
        assertNotNull(Validation.job(a.copy(endDate = LocalDate.of(2024, 1, 1))))
        assertNotNull(Validation.job(a.copy(segments = emptyList())))
        assertEquals("有 1 条月薪记录超出任职日期，请先在月薪记录里删除", Validation.job(a.copy(startDate = LocalDate.of(2025, 2, 3))))
    }

    @Test
    fun `overtime rule edits`() {
        val rule = SampleData.SATURDAYS
        val stopped = rule.copy(endDate = today)
        val data = sample.upsertOvertimeRule(SampleData.B, rule).upsertOvertimeRule(SampleData.B, stopped)
        assertEquals(listOf(stopped), data.jobs[1].overtimeRules)
        assertEquals(sample, data.deleteOvertimeRule(SampleData.B, rule.id))
    }

    @Test
    fun `job dates cannot leave an overtime rule outside`() {
        val rule = SampleData.SATURDAYS.copy(endDate = LocalDate.of(2026, 11, 28))
        val job = b.copy(overtimeRules = listOf(rule))
        assertNull(Validation.job(job))
        assertEquals("加班规则：结束日期不能晚于离职日期", Validation.job(job.copy(endDate = LocalDate.of(2026, 11, 27))))
        val open = job.copy(overtimeRules = listOf(rule.copy(endDate = null)))
        assertNull(Validation.job(open.copy(endDate = LocalDate.of(2026, 11, 27))))
    }

    @Test
    fun `salary month validation`() {
        assertNull(Validation.salaryMonth(b, YearMonth.of(2026, 12), today))
        assertNotNull(Validation.salaryMonth(b, YearMonth.of(2027, 1), today))
        assertNotNull(Validation.salaryMonth(b, YearMonth.of(2026, 2), today))
        assertNull(Validation.salaryMonth(a, YearMonth.of(2026, 1), today))
        assertNotNull(Validation.salaryMonth(a, YearMonth.of(2026, 2), today))
    }

    @Test
    fun `attribution year must contain workdays`() {
        val engine = IncomeEngine(sample, today)
        assertNull(Validation.attributionYear(engine, a, 2025))
        assertNotNull(Validation.attributionYear(engine, a, 2023))
    }

    @Test
    fun `base salary of a new job is recorded not estimated`() {
        val job = Job("n", "公司C", "", LocalDate.parse("2026-12-01")).withBaseSalary(1800000)
        assertEquals(listOf(BaseSalaryPeriod(YearMonth.of(2026, 12), 1800000)), job.baseSalaryPeriods)
        assertTrue(job.salaries.isEmpty())
        assertEquals(BaseSalaryPeriod(YearMonth.of(2026, 12), 1800000), job.baseSalaryFor(YearMonth.of(2026, 12)))
        assertNull(job.baseSalaryFor(YearMonth.of(2026, 11)))
    }

    @Test
    fun `base salary periods replace by start month and stay ordered`() {
        val first = BaseSalaryPeriod(YearMonth.of(2026, 3), 1600000)
        val raise = BaseSalaryPeriod(YearMonth.of(2026, 7), 1800000)
        val data = sample.upsertBaseSalary(SampleData.B, raise).upsertBaseSalary(SampleData.B, first)
        assertEquals(listOf(first, raise), data.jobs[1].baseSalaryPeriods)
        val replaced = first.copy(amountCents = 1700000)
        assertEquals(listOf(replaced, raise), data.upsertBaseSalary(SampleData.B, replaced).jobs[1].baseSalaryPeriods)
        assertEquals(
            emptyList<BaseSalaryPeriod>(),
            data.deleteBaseSalary(SampleData.B, first.startMonth)
                .deleteBaseSalary(SampleData.B, raise.startMonth)
                .jobs[1]
                .baseSalaryPeriods,
        )
    }
}
