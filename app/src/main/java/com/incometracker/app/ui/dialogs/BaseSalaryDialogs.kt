package com.incometracker.app.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.incometracker.app.domain.BaseSalaryPeriod
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.Job
import com.incometracker.app.domain.Money
import com.incometracker.app.domain.Validation
import com.incometracker.app.domain.deleteBaseSalary
import com.incometracker.app.domain.upsertBaseSalary
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.Sheet
import com.incometracker.app.ui.baseSalaryRange
import com.incometracker.app.ui.components.TabularFigures
import com.incometracker.app.ui.theme.AppColors
import java.time.YearMonth

@Composable
fun BaseSalaryRows(job: Job, viewModel: IncomeViewModel) {
    job.baseSalaryPeriods.sortedByDescending { it.startMonth }.forEach { period ->
        val shape = RoundedCornerShape(12.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(AppColors.Panel)
                .border(1.dp, AppColors.Border, shape)
                .clickable(role = Role.Button, onClickLabel = "编辑") {
                    viewModel.open(Sheet.BaseSalaryForm(job.id, period.startMonth))
                }
                .padding(12.dp)
                .testTag("base-salary-${period.startMonth}"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    baseSalaryRange(period, job),
                    color = AppColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    style = TabularFigures,
                )
                Text(
                    "约定底薪，不是到手预估",
                    color = AppColors.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                Money.format(period.amountCents),
                color = AppColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                style = TabularFigures,
            )
        }
    }
}

@Composable
fun BaseSalaryDialog(engine: IncomeEngine, viewModel: IncomeViewModel, sheet: Sheet.BaseSalaryForm) {
    val job = engine.jobs.find { it.id == sheet.jobId } ?: return
    val existing = remember { job.baseSalaryPeriods.find { it.startMonth == sheet.startMonth } }
    val currentMonth = YearMonth.from(engine.today)
    var startMonth by rememberSaveable {
        mutableStateOf(existing?.startMonth ?: YearMonth.from(job.startDate).coerceAtMost(currentMonth))
    }
    var amount by rememberSaveable {
        mutableStateOf(existing?.let { Money.toInput(it.amountCents) }.orEmpty())
    }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    FormDialog(
        if (existing == null) "添加底薪" else "编辑底薪",
        onClose = { viewModel.close(sheet) },
    ) {
        BodyText("底薪是劳动合同里的约定数字，和公积金缴费基数有关。预估到手工资只用已录入的实发 + 公积金，不会拿底薪来算。")
        MonthField("从哪个月开始", startMonth, currentMonth, { startMonth = it })
        AmountInput("底薪（税前约定）", amount, { amount = it }, Modifier.testTag("base-salary"))
        FormFooter(
            error = error,
            onSave = {
                val cents = Money.parseCents(amount)
                val period = BaseSalaryPeriod(startMonth, cents ?: 0)
                error = when {
                    cents == null -> "请填写正确的金额，最多两位小数"
                    else -> Validation.baseSalaryPeriod(period, job)
                }
                if (error == null && cents != null) {
                    viewModel.submit(sheet) { data ->
                        val cleared = if (existing != null && existing.startMonth != startMonth) {
                            data.deleteBaseSalary(job.id, existing.startMonth)
                        } else {
                            data
                        }
                        cleared.upsertBaseSalary(job.id, period)
                    }
                }
            },
            onDelete = existing?.let {
                { viewModel.submit(sheet) { data -> data.deleteBaseSalary(job.id, existing.startMonth) } }
            },
            deleteMessage = "只删除这条底薪记录，已录入的实发工资和预估都不受影响。",
        )
    }
}
