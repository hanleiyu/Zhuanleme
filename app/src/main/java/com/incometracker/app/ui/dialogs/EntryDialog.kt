package com.incometracker.app.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.incometracker.app.domain.Bonus
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.Money
import com.incometracker.app.domain.Payday
import com.incometracker.app.domain.SalaryRecord
import com.incometracker.app.domain.Severance
import com.incometracker.app.domain.Validation
import com.incometracker.app.domain.centsToYuan
import com.incometracker.app.domain.deleteBonus
import com.incometracker.app.domain.deleteSalary
import com.incometracker.app.domain.deleteSeverance
import com.incometracker.app.domain.upsertBonus
import com.incometracker.app.domain.upsertSalary
import com.incometracker.app.domain.upsertSeverance
import com.incometracker.app.ui.IncomeType
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.Sheet
import com.incometracker.app.ui.components.TabularFigures
import com.incometracker.app.ui.full
import com.incometracker.app.ui.stageRange
import com.incometracker.app.ui.theme.AppColors
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

internal const val HOUSING_FUND_LABEL = "公积金（个人 + 公司）"
private const val AMOUNT_ERROR = "请填写正确的金额，最多两位小数"

/** Form for one salary, bonus or severance record. */
@Composable
fun EntryDialog(engine: IncomeEngine, viewModel: IncomeViewModel, sheet: Sheet.Entry) {
    var type by rememberSaveable { mutableStateOf(sheet.type) }
    val title = when {
        sheet.canSwitchType -> "额外收入"
        type == IncomeType.SALARY -> if (sheet.month == null) "新增月薪" else "${sheet.month.full()}工资"
        sheet.id != null -> "编辑${type.label}"
        else -> "添加${type.label}"
    }
    FormDialog(title, onClose = { viewModel.close(sheet) }) {
        if (sheet.canSwitchType) ChoiceGroup("类型", IncomeType.entries, type, { it.label }) { type = it }
        if (engine.jobs.isEmpty()) {
            BodyText("请先在汇总页添加职业。")
            return@FormDialog
        }
        when (type) {
            IncomeType.SALARY -> SalaryForm(engine, viewModel, sheet)
            IncomeType.BONUS -> BonusForm(engine, viewModel, sheet)
            IncomeType.SEVERANCE -> SeveranceForm(engine, viewModel, sheet)
        }
    }
}

@Composable
private fun SalaryForm(engine: IncomeEngine, viewModel: IncomeViewModel, sheet: Sheet.Entry) {
    val currentMonth = YearMonth.from(engine.today)
    // Opened from a month's own row or strip: that month is what the user is editing.
    val fixedMonth = sheet.month.takeUnless { sheet.canSwitchType }
    val candidates = if (fixedMonth != null) engine.jobsInMonth(fixedMonth) else engine.jobs.reversed()
    var jobId by rememberSaveable {
        mutableStateOf(sheet.jobId ?: (candidates.find { it.isActiveOn(engine.today) } ?: candidates.first()).id)
    }
    val job = engine.jobs.find { it.id == jobId } ?: return
    var month by rememberSaveable {
        val firstMissing = engine.salaryMonths(job).lastOrNull { it.second?.isActual != true }?.first
        mutableStateOf(sheet.month ?: firstMissing ?: currentMonth)
    }

    if (candidates.size > 1 && !(sheet.jobId != null && sheet.month == null)) {
        ChoiceGroup("职业", candidates, job, { it.name }) { jobId = it.id }
    }
    if (fixedMonth == null) MonthField("工资所属月份", month, currentMonth, { month = it })

    // Everything below belongs to one record, so it starts over when the job or month changes.
    key(jobId, month) {
        val record = job.salaryRecord(month)
        val salary = engine.salaryFor(job, month)
        val payday = Payday.forEarnedMonth(month)
        var net by rememberSaveable { mutableStateOf(record?.let { Money.toInput(it.netAmountCents) }.orEmpty()) }
        // Rarely changes from month to month, so a new record starts with the estimated one.
        var housingFund by rememberSaveable {
            val initial = record?.housingFundCents
                ?: job.salaries.filter { it.isActual && it.month < month }.maxByOrNull { it.month }?.housingFundCents
            mutableStateOf(initial?.takeIf { it > 0 }?.let(Money::toInput).orEmpty())
        }
        var isActual by rememberSaveable { mutableStateOf(record?.isActual ?: true) }
        var paidDate by rememberSaveable { mutableStateOf(record?.paidDate ?: payday) }
        var error by rememberSaveable { mutableStateOf<String?>(null) }

        if (salary != null && !salary.isActual) {
            BodyText(
                engine.estimateNote(job, month) ?: "当前预估 ${Money.format(salary.totalCents)}",
                Modifier.testTag("estimate-note"),
            )
        }
        AmountInput(
            if (isActual) "实发工资（到手）" else "预估工资（到手）",
            net,
            { net = it },
            Modifier.testTag("amount"),
        )
        AmountInput(
            HOUSING_FUND_LABEL,
            housingFund,
            { housingFund = it },
            Modifier.testTag("housing-fund"),
            isOptional = true,
        )
        val netCents = Money.parseCents(net)
        val housingFundCents = Money.parseOptionalCents(housingFund)
        val totalCents = if (netCents != null && housingFundCents != null) netCents + housingFundCents else null
        val work = engine.workIn(job, month)
        SalaryTotal(totalCents, work.workdays, extraDays = work.extraDays)
        SwitchRow("已到账，记为实发", isActual) { isActual = it }
        if (isActual) DateField("到账日期", paidDate, { paidDate = it })

        FormFooter(
            error = error,
            onSave = {
                error = Validation.salaryMonth(job, month, engine.today)
                    ?: AMOUNT_ERROR.takeIf { totalCents == null }
                if (error == null && netCents != null && housingFundCents != null) {
                    val customDate = paidDate.takeIf { isActual && it != payday }
                    val saved = SalaryRecord(month, netCents, housingFundCents, isActual, customDate)
                    viewModel.submit(sheet) { it.upsertSalary(jobId, saved) }
                }
            },
            onDelete = record?.let { { viewModel.submit(sheet) { data -> data.deleteSalary(jobId, month) } } },
            deleteMessage = if (job.isOngoing(engine.today)) {
                "删除 ${month.full()} 的记录后，该月会按上月实发 + 公积金折算日薪预估。"
            } else {
                "删除 ${month.full()} 的记录后，该月不再计入工资。"
            },
        )
    }
}

/** 月薪合计 and the daily wage it gives, updated while typing. */
@Composable
private fun SalaryTotal(totalCents: Long?, workdays: Int, extraDays: Int) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(AppColors.Mint, shape)
            .border(1.dp, AppColors.MintStrong, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TotalLine("月薪合计", totalCents?.let(Money::format) ?: "未填写", "salary-total", 19.sp)
        if (totalCents != null && workdays + extraDays > 0) {
            val daily = Money.formatExact(totalCents.centsToYuan() / (workdays + extraDays))
            val days = if (extraDays > 0) "$workdays 个工作日 + 加班 $extraDays 天" else "$workdays 个工作日"
            TotalLine("基础日薪（$days）", daily, "daily-wage", 16.sp)
        }
    }
}

@Composable
private fun TotalLine(label: String, value: String, tag: String, valueSize: TextUnit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            Modifier.weight(1f),
            color = AppColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            value,
            Modifier.testTag(tag),
            color = AppColors.Emerald,
            fontSize = valueSize,
            fontWeight = FontWeight.Bold,
            style = TabularFigures,
        )
    }
}

@Composable
private fun BonusForm(engine: IncomeEngine, viewModel: IncomeViewModel, sheet: Sheet.Entry) {
    val existing = remember { engine.data.bonuses.find { it.id == sheet.id } }
    val id = rememberSaveable { sheet.id ?: UUID.randomUUID().toString() }
    var jobId by rememberSaveable {
        val current = engine.activeJobs(engine.today).lastOrNull() ?: engine.jobs.last()
        mutableStateOf(existing?.jobId ?: sheet.jobId ?: current.id)
    }
    var amount by rememberSaveable { mutableStateOf(existing?.let { Money.toInput(it.amountCents) }.orEmpty()) }
    var date by rememberSaveable { mutableStateOf(existing?.date ?: defaultDate(engine, sheet)) }
    var note by rememberSaveable { mutableStateOf(existing?.note.orEmpty()) }
    var isAnnual by rememberSaveable { mutableStateOf(existing?.isAnnual ?: false) }
    var year by rememberSaveable { mutableIntStateOf(existing?.attributionYear ?: (date.year - 1)) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val job = engine.jobs.find { it.id == jobId } ?: return
    val cents = Money.parseCents(amount)

    ChoiceGroup("职业", engine.jobs.reversed(), job, { it.name }) { jobId = it.id }
    AmountInput("奖金（到手）", amount, { amount = it }, Modifier.testTag("amount"))
    DateField("到账日期", date, { date = it })
    SwitchRow("这是年终奖", isAnnual) { isAnnual = it }
    if (isAnnual) {
        val workdays = engine.workdaysInYear(job, year)
        Stepper("归属 $year 年", { year-- }, { year++ })
        if (cents != null && workdays > 0) {
            BodyText("$year 年每个工作日加 ${Money.formatExact(cents.centsToYuan() / workdays)}（$workdays 个工作日）")
        }
    }
    TextInput("备注（选填）", note, { note = it })
    FormFooter(
        error = error,
        onSave = {
            error = AMOUNT_ERROR.takeIf { cents == null }
                ?: if (isAnnual) Validation.attributionYear(engine, job, year) else null
            if (error == null && cents != null) {
                val saved = Bonus(id, jobId, date, cents, note.trim(), year.takeIf { isAnnual })
                viewModel.submit(sheet) { it.upsertBonus(saved) }
            }
        },
        onDelete = existing?.let { { viewModel.submit(sheet) { data -> data.deleteBonus(id) } } },
    )
}

@Composable
private fun SeveranceForm(engine: IncomeEngine, viewModel: IncomeViewModel, sheet: Sheet.Entry) {
    val existing = remember { engine.data.severances.find { it.id == sheet.id } }
    val id = rememberSaveable { sheet.id ?: UUID.randomUUID().toString() }
    val gaps = engine.gaps.reversed()
    var afterJobId by rememberSaveable {
        mutableStateOf(existing?.afterJobId ?: sheet.jobId ?: gaps.firstOrNull()?.afterJob?.id)
    }
    var amount by rememberSaveable { mutableStateOf(existing?.let { Money.toInput(it.amountCents) }.orEmpty()) }
    var date by rememberSaveable { mutableStateOf(existing?.date ?: defaultDate(engine, sheet)) }
    var note by rememberSaveable { mutableStateOf(existing?.note.orEmpty()) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val cents = Money.parseCents(amount)
    val linkedJobId = afterJobId

    if (linkedJobId == null) {
        BodyText("赔偿金要关联一段失业期间。请先在汇总页编辑职业，填写离职日期。")
        return
    }
    val gap = gaps.find { it.afterJob.id == linkedJobId }
    if (gaps.isNotEmpty()) {
        ChoiceGroup("失业期间", gaps, gap, { stageRange(it!!.start, it.end.takeUnless { _ -> it.isOpen }) }) {
            afterJobId = it!!.afterJob.id
        }
    }
    AmountInput("赔偿金（到手）", amount, { amount = it }, Modifier.testTag("amount"))
    if (gap != null && gap.workdays > 0 && cents != null) {
        val total = gap.severances.filter { it.id != id }.sumOf { it.amountCents } + cents
        val daily = Money.formatExact(total.centsToYuan() / gap.workdays)
        BodyText("合计 ${Money.format(total)}，按 ${gap.workdays} 个工作日折算 $daily/天")
    }
    DateField("到账日期", date, { date = it })
    TextInput("备注（选填）", note, { note = it })
    FormFooter(
        error = error,
        onSave = {
            error = AMOUNT_ERROR.takeIf { cents == null }
            if (cents != null) {
                val saved = Severance(id, linkedJobId, date, cents, note.trim())
                viewModel.submit(sheet) { it.upsertSeverance(saved) }
            }
        },
        onDelete = existing?.let { { viewModel.submit(sheet) { data -> data.deleteSeverance(id) } } },
    )
}

/** Today, unless the form was opened from another calendar month. */
private fun defaultDate(engine: IncomeEngine, sheet: Sheet.Entry): LocalDate =
    sheet.month?.takeIf { it != YearMonth.from(engine.today) }?.atDay(1) ?: engine.today
