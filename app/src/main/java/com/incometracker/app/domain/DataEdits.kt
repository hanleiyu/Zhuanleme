package com.incometracker.app.domain

import java.time.LocalDate
import java.time.YearMonth

fun AppData.upsertJob(job: Job): AppData = copy(jobs = jobs.upsert(job) { it.id })

/** Removes the job together with its bonuses and the severance paid for leaving it. */
fun AppData.deleteJob(jobId: String): AppData = copy(
    jobs = jobs.filterNot { it.id == jobId },
    bonuses = bonuses.filterNot { it.jobId == jobId },
    severances = severances.filterNot { it.afterJobId == jobId },
)

fun AppData.upsertSalary(jobId: String, record: SalaryRecord): AppData = updateJob(jobId) { job ->
    job.copy(salaries = job.salaries.upsert(record) { it.month }.sortedBy { it.month })
}

fun AppData.deleteSalary(jobId: String, month: YearMonth): AppData = updateJob(jobId) { job ->
    job.copy(salaries = job.salaries.filterNot { it.month == month })
}

fun AppData.upsertOvertimeRule(jobId: String, rule: OvertimeRule): AppData = updateJob(jobId) { job ->
    job.copy(overtimeRules = job.overtimeRules.upsert(rule) { it.id })
}

fun AppData.deleteOvertimeRule(jobId: String, id: String): AppData = updateJob(jobId) { job ->
    job.copy(overtimeRules = job.overtimeRules.filterNot { it.id == id })
}

fun AppData.upsertBaseSalary(jobId: String, period: BaseSalaryPeriod): AppData = updateJob(jobId) { job ->
    job.copy(baseSalaryPeriods = job.baseSalaryPeriods.upsert(period) { it.startMonth }.sortedBy { it.startMonth })
}

fun AppData.deleteBaseSalary(jobId: String, startMonth: YearMonth): AppData = updateJob(jobId) { job ->
    job.copy(baseSalaryPeriods = job.baseSalaryPeriods.filterNot { it.startMonth == startMonth })
}

fun AppData.upsertBonus(bonus: Bonus): AppData = copy(bonuses = bonuses.upsert(bonus) { it.id })

fun AppData.deleteBonus(id: String): AppData = copy(bonuses = bonuses.filterNot { it.id == id })

fun AppData.upsertSeverance(severance: Severance): AppData = copy(severances = severances.upsert(severance) { it.id })

fun AppData.deleteSeverance(id: String): AppData = copy(severances = severances.filterNot { it.id == id })

private fun AppData.updateJob(jobId: String, transform: (Job) -> Job): AppData =
    copy(jobs = jobs.map { if (it.id == jobId) transform(it) else it })

private fun <T, K> List<T>.upsert(item: T, key: (T) -> K): List<T> =
    if (any { key(it) == key(item) }) map { if (key(it) == key(item)) item else it } else this + item

/** User-facing validation; each function returns the problem to show, or null when the input is valid. */
object Validation {

    fun job(job: Job): String? {
        val outside = job.salaries.count { it.month !in job.months() }
        val outsideBase = job.baseSalaryPeriods.count { it.startMonth !in job.months() }
        return when {
            job.name.isBlank() -> "请填写公司名称"
            job.endDate != null && job.endDate < job.startDate -> "离职日期不能早于入职日期"
            outside > 0 -> "有 $outside 条月薪记录超出任职日期，请先在月薪记录里删除"
            outsideBase > 0 -> "有 $outsideBase 条底薪记录超出任职日期，请先删除"
            job.baseSalaryPeriods.distinctBy { it.startMonth }.size < job.baseSalaryPeriods.size ->
                "有重复起始月份的底薪"
            else -> segments(job.segments)
                ?: job.overtimeRules.firstNotNullOfOrNull { overtimeRule(it, job) }?.let { "加班规则：$it" }
                ?: job.baseSalaryPeriods.firstNotNullOfOrNull { baseSalaryPeriod(it, job) }
        }
    }

    fun baseSalaryPeriod(period: BaseSalaryPeriod, job: Job): String? = when {
        period.amountCents <= 0 -> "请填写底薪金额"
        period.startMonth !in job.months() -> "起始月份超出任职日期"
        else -> null
    }

    fun overtimeRule(rule: OvertimeRule, job: Job): String? = when {
        rule.daysOfWeek.isEmpty() -> "请至少选择一个加班的星期"
        rule.daysOfWeek.any { it !in 1..7 } -> "星期只能是 1 到 7"
        rule.daysOfWeek.distinct().size < rule.daysOfWeek.size -> "星期不能重复"
        rule.startDate < job.startDate -> "开始日期不能早于入职日期"
        job.endDate != null && rule.startDate > job.endDate -> "开始日期不能晚于离职日期"
        rule.endDate != null && rule.endDate < rule.startDate -> "结束日期不能早于开始日期"
        rule.endDate != null && job.endDate != null && rule.endDate > job.endDate -> "结束日期不能晚于离职日期"
        else -> segments(rule.segments)
    }

    fun segments(segments: List<WorkSegment>): String? = when {
        segments.isEmpty() -> "请至少添加一个工作时段"
        segments.any { it.end <= it.start } -> "每个工作时段的结束时间要晚于开始时间"
        segments.zipWithNext().any { (a, b) -> b.start < a.start } -> "工作时段要按时间先后排列"
        segments.zipWithNext().any { (a, b) -> b.start < a.end } -> "工作时段不能重叠"
        else -> null
    }

    fun salaryMonth(job: Job, month: YearMonth, today: LocalDate): String? {
        val lastMonth = minOf(job.endDate?.let(YearMonth::from) ?: YearMonth.from(today), YearMonth.from(today))
        return when {
            month < YearMonth.from(job.startDate) -> "该月份早于入职日期"
            month > lastMonth && job.salaryRecord(month) == null ->
                if (month > YearMonth.from(today)) "不能录入未来月份的实发工资" else "该月份晚于离职日期"
            else -> null
        }
    }

    fun attributionYear(engine: IncomeEngine, job: Job, year: Int): String? =
        if (engine.workdaysInYear(job, year) == 0) "${job.name} 在 $year 年没有工作日" else null
}

/** Adds or replaces the 底薪 that starts at the job's first month. */
fun Job.withBaseSalary(amountCents: Long, startMonth: YearMonth = YearMonth.from(startDate)): Job {
    val period = BaseSalaryPeriod(startMonth, amountCents)
    val periods = baseSalaryPeriods.filterNot { it.startMonth == startMonth } + period
    return copy(baseSalaryPeriods = periods.sortedBy { it.startMonth })
}
