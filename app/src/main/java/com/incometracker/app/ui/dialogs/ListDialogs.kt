package com.incometracker.app.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.incometracker.app.R
import com.incometracker.app.domain.Bonus
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.Money
import com.incometracker.app.domain.MonthSalary
import com.incometracker.app.domain.Severance
import com.incometracker.app.ui.IncomeType
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.Sheet
import com.incometracker.app.ui.components.AddButton
import com.incometracker.app.ui.components.Pill
import com.incometracker.app.ui.components.SalaryStatusPill
import com.incometracker.app.ui.components.TabularFigures
import com.incometracker.app.ui.full
import com.incometracker.app.ui.theme.AppColors

@Composable
fun SalaryListDialog(engine: IncomeEngine, viewModel: IncomeViewModel, sheet: Sheet.SalaryList) {
    val job = engine.jobs.find { it.id == sheet.jobId } ?: return
    FormDialog("${job.name} · 月薪记录", onClose = { viewModel.close(sheet) }) {
        AddButton(
            "新增月份",
            onClick = { viewModel.open(Sheet.Entry(IncomeType.SALARY, jobId = job.id)) },
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            engine.salaryMonths(job).forEach { (month, salary) ->
                RecordRow(
                    title = month.full(),
                    subtitle = salary?.let { "发薪日 ${it.paidDate.full()}" },
                    amount = salary?.let { Money.format(it.totalCents) } ?: "未录入",
                    breakdown = salary?.let(::breakdown),
                    onClick = { viewModel.open(Sheet.Entry(IncomeType.SALARY, jobId = job.id, month = month)) },
                ) {
                    if (salary != null) SalaryStatusPill(salary.isActual)
                }
            }
        }
    }
}

private fun breakdown(salary: MonthSalary): String? {
    salary.estimate?.let { basis ->
        val from = "${basis.month.year}年${basis.month.monthValue}月"
        val source = if (basis.isFallback) "上月无实发，用$from" else "上月 $from"
        return if (salary.housingFundCents > 0 || basis.housingFundCents > 0) {
            "按${source}实发 + 公积金折算"
        } else {
            "按${source}实发折算"
        }
    }
    if (salary.totalCents == salary.netAmountCents) return null
    val label = if (salary.isActual) "实发工资" else "预估工资"
    return listOfNotNull(
        "$label ${Money.format(salary.netAmountCents)}",
        salary.housingFundCents.takeIf { it > 0 }?.let { "公积金 ${Money.format(it)}" },
    ).joinToString(" + ")
}

@Composable
fun GapDialog(engine: IncomeEngine, viewModel: IncomeViewModel, sheet: Sheet.GapDetail) {
    val gap = engine.gaps.find { it.afterJob.id == sheet.afterJobId } ?: return
    FormDialog("失业期间", onClose = { viewModel.close(sheet) }) {
        val end = if (gap.isOpen) "至今" else gap.end.full()
        BodyText("${gap.start.full()} - $end，共 ${gap.workdays} 个工作日。起止日期由前后两份职业的日期决定。")
        SeveranceRows(gap.severances, viewModel)
        AddButton(
            "赔偿金",
            onClick = { viewModel.open(Sheet.Entry(IncomeType.SEVERANCE, jobId = gap.afterJob.id)) },
        )
    }
}

@Composable
fun MonthExtrasDialog(engine: IncomeEngine, viewModel: IncomeViewModel, sheet: Sheet.MonthExtras) {
    FormDialog("${sheet.month.full()}额外收入", onClose = { viewModel.close(sheet) }) {
        BonusRows(engine.bonusesPaidIn(sheet.month), engine, viewModel)
        SeveranceRows(engine.severancesPaidIn(sheet.month), viewModel)
    }
}

@Composable
fun BonusRows(bonuses: List<Bonus>, engine: IncomeEngine, viewModel: IncomeViewModel) {
    bonuses.forEach { bonus ->
        val share = bonus.attributionYear?.let { "$it 年日薪 +${Money.formatExact(engine.annualBonusDaily(bonus))}" }
        RecordRow(
            title = bonus.date.full(),
            subtitle = listOfNotNull(share, bonus.note.ifBlank { null }).joinToString("  ").ifBlank { null },
            amount = Money.format(bonus.amountCents),
            onClick = { viewModel.open(Sheet.Entry(IncomeType.BONUS, id = bonus.id)) },
        ) {
            Pill(if (bonus.isAnnual) "年终奖" else "奖金")
        }
    }
}

@Composable
fun SeveranceRows(severances: List<Severance>, viewModel: IncomeViewModel) {
    severances.forEach { severance ->
        RecordRow(
            title = severance.date.full(),
            subtitle = severance.note.ifBlank { null },
            amount = Money.format(severance.amountCents),
            onClick = { viewModel.open(Sheet.Entry(IncomeType.SEVERANCE, id = severance.id)) },
        ) {
            Pill("赔偿金")
        }
    }
}

@Composable
private fun RecordRow(
    title: String,
    subtitle: String?,
    amount: String,
    onClick: () -> Unit,
    breakdown: String? = null,
    tag: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppColors.Panel)
            .border(1.dp, AppColors.Border, shape)
            .clickable(role = Role.Button, onClickLabel = "编辑", onClick = onClick)
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        title,
                        color = AppColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        style = TabularFigures,
                    )
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            color = AppColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TabularFigures,
                        )
                    }
                }
                tag()
                Text(
                    amount,
                    color = AppColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    style = TabularFigures,
                )
            }
            if (breakdown != null) {
                Text(
                    breakdown,
                    color = AppColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TabularFigures,
                )
            }
        }
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            Modifier.size(18.dp),
            tint = AppColors.TextSecondary,
        )
    }
}
