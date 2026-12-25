package com.incometracker.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.incometracker.app.R
import com.incometracker.app.domain.ChinaWorkCalendar
import com.incometracker.app.domain.DayIncome
import com.incometracker.app.domain.DayKind
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.Money
import com.incometracker.app.ui.IncomeType
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.Sheet
import com.incometracker.app.ui.components.AddButton
import com.incometracker.app.ui.components.AppCard
import com.incometracker.app.ui.components.FitText
import com.incometracker.app.ui.components.HousingFundPill
import com.incometracker.app.ui.components.IconSquareButton
import com.incometracker.app.ui.components.Pill
import com.incometracker.app.ui.components.SalaryStatusPill
import com.incometracker.app.ui.components.SmallButton
import com.incometracker.app.ui.components.TabularFigures
import com.incometracker.app.ui.dialogs.MonthPickerDialog
import com.incometracker.app.ui.full
import com.incometracker.app.ui.monthDay
import com.incometracker.app.ui.monthDayWeek
import com.incometracker.app.ui.theme.AppColors
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun CalendarScreen(engine: IncomeEngine, viewModel: IncomeViewModel) {
    val month by viewModel.calendarMonth.collectAsStateWithLifecycle()
    var pickingMonth by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconSquareButton(R.drawable.ic_chevron_left, "上个月", { viewModel.showMonth(month.minusMonths(1)) })
                FitText(
                    month.full(),
                    Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClickLabel = "选择月份") { pickingMonth = true }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("month-title"),
                    fontSize = 21.sp,
                )
                IconSquareButton(R.drawable.ic_chevron_right, "下个月", { viewModel.showMonth(month.plusMonths(1)) })
            }
            AddButton(
                "额外收入",
                onClick = { viewModel.open(Sheet.Entry(IncomeType.BONUS, month = month, canSwitchType = true)) },
            )
        }
        SummaryStrip(engine, month, viewModel::open)
        AppCard(padding = PaddingValues(8.dp)) { MonthGrid(engine, month) }
        ExtraIncomeLine(engine, month, viewModel::open)
    }

    if (pickingMonth) {
        MonthPickerDialog(
            selected = month,
            current = YearMonth.from(engine.today),
            onPick = {
                viewModel.showMonth(it)
                pickingMonth = false
            },
            onDismiss = { pickingMonth = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryStrip(engine: IncomeEngine, month: YearMonth, open: (Sheet) -> Unit) {
    val workdays = ChinaWorkCalendar.countWorkdays(month)
    val jobs = engine.jobsInMonth(month)
    val paidJobs = jobs.filter { engine.earnedPeriod(it, month) != null }
    val salaries = paidJobs.mapNotNull { engine.salaryFor(it, month) }
    val paidWorkdays = paidJobs.singleOrNull()?.let { engine.workdaysInMonth(it, month) }
    val extraDays = jobs.flatMap { engine.extraDaysInMonth(it, month) }.distinct().size
    val overtimeCents = salaries.sumOf { it.overtimeCents }
    val canEdit = paidJobs.isNotEmpty() && month <= YearMonth.from(engine.today)
    val edit = {
        val target = paidJobs.find { engine.salaryFor(it, month)?.isActual != true } ?: paidJobs.last()
        open(Sheet.Entry(IncomeType.SALARY, jobId = target.id, month = month))
    }

    AppCard(padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            FlowRow(
                Modifier.weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StripTitle("本月 $workdays 个工作日")
                if (extraDays > 0) {
                    // Also explains the marker in the day cells.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OvertimeDot()
                        StripTitle("加班 $extraDays 天")
                    }
                }
            }
            val gap = engine.gaps.find { it.start <= month.atEndOfMonth() && it.end >= month.atDay(1) }
            val income = when {
                salaries.isNotEmpty() -> "月入 ${Money.format(salaries.sumOf { it.totalCents })}"
                paidJobs.isNotEmpty() -> "月入 未录入"
                jobs.isNotEmpty() -> "工资计入 ${month.plusMonths(1).monthValue}月"
                gap != null && gap.totalCents > 0 -> "赔偿金 ${Money.formatExact(gap.daily)}/天"
                engine.jobs.isEmpty() -> "还没有工作记录"
                else -> "月入 ¥0"
            }
            FitText(
                income,
                Modifier
                    .padding(start = 12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .then(if (canEdit) Modifier.clickable(role = Role.Button, onClick = edit) else Modifier)
                    .testTag("month-income"),
                color = AppColors.Emerald,
                fontSize = 17.sp,
            )
        }
        if (paidJobs.isEmpty()) return@AppCard
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            val payday = salaries.singleOrNull()?.paidDate
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOfNotNull(
                    payday?.let { "发薪日 ${it.monthDay()}" },
                    paidWorkdays?.takeIf { it != workdays }?.let { "计薪 $it 天" },
                    overtimeCents.takeIf { it > 0 }?.let { "加班费 ${Money.format(it)}" },
                ).forEach {
                    Text(
                        it,
                        color = AppColors.TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TabularFigures,
                    )
                }
                if (salaries.any { it.housingFundCents > 0 }) HousingFundPill()
                if (salaries.isNotEmpty()) SalaryStatusPill(isActual = salaries.all { it.isActual })
            }
            if (canEdit) {
                val recorded = salaries.size == paidJobs.size && salaries.all { it.isActual }
                SmallButton(if (recorded) "改月薪" else "录入实发", onClick = edit)
            }
        }
    }
}

@Composable
private fun StripTitle(text: String) {
    Text(
        text,
        color = AppColors.TextPrimary,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        style = TabularFigures,
    )
}

@Composable
private fun OvertimeDot(modifier: Modifier = Modifier) {
    Box(modifier.size(7.dp).background(AppColors.Gold, CircleShape))
}

@Composable
private fun MonthGrid(engine: IncomeEngine, month: YearMonth) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        "一二三四五六日".forEachIndexed { index, name ->
            Text(
                "$name",
                Modifier.weight(1f),
                color = if (index >= 5) AppColors.RestText else AppColors.TextSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
    val leading = month.atDay(1).dayOfWeek.value - 1
    val cells = List<LocalDate?>(leading) { null } + (1..month.lengthOfMonth()).map(month::atDay)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        cells.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { index ->
                    val date = week.getOrNull(index)
                    if (date == null) {
                        Box(Modifier.weight(1f))
                    } else {
                        DayCell(engine.day(date), engine.today, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private data class CellStyle(val background: Color, val border: Color, val day: Color, val amount: Color)

private fun cellStyle(day: DayIncome, today: LocalDate): CellStyle = when {
    day.date == today -> CellStyle(AppColors.Emerald, AppColors.Emerald, Color.White, Color.White)
    day.kind == DayKind.REST ->
        CellStyle(AppColors.RestTint, AppColors.RestTint, AppColors.TextPrimary, AppColors.RestText)
    day.kind == DayKind.UNEMPLOYED ->
        CellStyle(AppColors.Card, AppColors.AmberBorder, AppColors.TextPrimary, AppColors.AmberText)
    day.date > today -> CellStyle(AppColors.Card, AppColors.Border, AppColors.TextPrimary, AppColors.TextSecondary)
    else -> CellStyle(AppColors.Panel, AppColors.Panel, AppColors.TextPrimary, AppColors.Emerald)
}

@Composable
private fun DayCell(day: DayIncome, today: LocalDate, modifier: Modifier) {
    val style = cellStyle(day, today)
    val shape = RoundedCornerShape(12.dp)
    val label = when {
        day.total > 0 -> Money.formatWhole(day.total)
        day.kind == DayKind.REST -> "休"
        else -> ""
    }
    val description = "${day.date.monthDayWeek()} $label" + if (day.hasOvertime) " 加班" else ""
    Box(
        modifier
            .height(66.dp)
            .background(style.background, shape)
            .border(1.dp, style.border, shape)
            .testTag("day-${day.date}")
            .semantics(mergeDescendants = true) { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "${day.date.dayOfMonth}",
                color = style.day,
                fontSize = 18.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                style = TabularFigures,
            )
            FitText(
                label,
                Modifier.fillMaxWidth().padding(horizontal = 1.dp),
                color = style.amount,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
        if (day.hasOvertime) OvertimeDot(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp))
    }
}

@Composable
private fun ExtraIncomeLine(engine: IncomeEngine, month: YearMonth, open: (Sheet) -> Unit) {
    val bonuses = engine.bonusesPaidIn(month)
    val severances = engine.severancesPaidIn(month)
    if (bonuses.isEmpty() && severances.isEmpty()) return

    val tags = bonuses.map { if (it.isAnnual) "年终奖" else "奖金" } + severances.map { "赔偿金" }
    val total = bonuses.sumOf { it.amountCents } + severances.sumOf { it.amountCents }
    AppCard(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button) {
                open(
                    when {
                        tags.size > 1 -> Sheet.MonthExtras(month)
                        bonuses.isNotEmpty() -> Sheet.Entry(IncomeType.BONUS, id = bonuses.single().id)
                        else -> Sheet.Entry(IncomeType.SEVERANCE, id = severances.single().id)
                    },
                )
            }
            .testTag("extra-line"),
        padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "本月额外收入",
                Modifier.weight(1f),
                color = AppColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            tags.distinct().forEach { Pill(it) }
            Text(
                Money.format(total),
                color = AppColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                style = TabularFigures,
                maxLines = 1,
            )
        }
    }
}
