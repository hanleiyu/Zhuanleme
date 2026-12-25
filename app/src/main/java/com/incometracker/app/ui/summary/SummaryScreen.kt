package com.incometracker.app.ui.summary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.incometracker.app.domain.BaseSalarySummary
import com.incometracker.app.domain.CategoryTotals
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.Job
import com.incometracker.app.domain.Money
import com.incometracker.app.domain.Stage
import com.incometracker.app.domain.SummaryFilter
import com.incometracker.app.domain.centsToYuan
import com.incometracker.app.ui.IncomeType
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.Sheet
import com.incometracker.app.ui.baseSalaryRange
import com.incometracker.app.ui.withWorkedDays
import com.incometracker.app.ui.components.AddButton
import com.incometracker.app.ui.components.AppCard
import com.incometracker.app.ui.components.CardShape
import com.incometracker.app.ui.components.DataCard
import com.incometracker.app.ui.components.Dot
import com.incometracker.app.ui.components.EmptyCard
import com.incometracker.app.ui.components.FitText
import com.incometracker.app.ui.components.Pill
import com.incometracker.app.ui.components.ScreenTitle
import com.incometracker.app.ui.components.SectionTitle
import com.incometracker.app.ui.components.SmallButton
import com.incometracker.app.ui.components.Stat
import com.incometracker.app.ui.components.StatRow
import com.incometracker.app.ui.components.TabularFigures
import com.incometracker.app.ui.stageRange
import com.incometracker.app.ui.theme.AppColors

@Composable
fun SummaryScreen(engine: IncomeEngine, viewModel: IncomeViewModel) {
    val filter by viewModel.filter.collectAsStateWithLifecycle()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScreenTitle("汇总", Modifier.weight(1f))
            AddButton(
                "额外收入",
                onClick = { viewModel.open(Sheet.Entry(IncomeType.BONUS, canSwitchType = true)) },
            )
            AddButton("职业", onClick = { viewModel.open(Sheet.JobForm(null)) })
        }
        FilterBar(filter, viewModel::showFilter)
        TotalCard(engine.totals(filter))
        SectionTitle("各阶段统计", Modifier.padding(top = 4.dp))
        val stages = engine.stages(filter)
        stages.forEach { stage ->
            when (stage) {
                is Stage.Work -> WorkCard(stage, viewModel::open)
                is Stage.Unemployed -> GapCard(stage, viewModel::open)
            }
        }
        if (engine.jobs.isEmpty()) {
            EmptyCard(viewModel)
        } else if (stages.isEmpty()) {
            AppCard {
                Text(
                    "这段时间没有工作记录",
                    color = AppColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        DataCard(viewModel)
    }
}

@Composable
private fun FilterBar(selected: SummaryFilter, onSelect: (SummaryFilter) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color(0xFFE4EAE8), RoundedCornerShape(14.dp))
            .padding(4.dp),
    ) {
        SummaryFilter.entries.forEach { filter ->
            val isSelected = filter == selected
            Text(
                filter.label,
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isSelected) AppColors.Card else Color.Transparent)
                    .selectable(isSelected, role = Role.Tab) { onSelect(filter) }
                    .padding(vertical = 9.dp),
                color = if (isSelected) AppColors.Emerald else AppColors.TextSecondary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TotalCard(totals: CategoryTotals) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.linearGradient(listOf(AppColors.EmeraldDark, Color(0xFF0E8560))), CardShape)
            .padding(18.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("累计总收入", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (totals.housingFundCents > 0) {
                FitText(
                    "含公积金 ${Money.format(totals.housingFundCents)}",
                    Modifier.weight(1f).testTag("housing-fund-total"),
                    color = Color.White,
                    fontSize = 15.sp,
                    textAlign = TextAlign.End,
                )
            }
        }
        Row(Modifier.padding(top = 6.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "¥",
                Modifier.padding(end = 8.dp),
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
            )
            FitText(
                Money.formatNumber(totals.totalCents.centsToYuan()),
                Modifier.weight(1f).testTag("total"),
                color = Color.White,
                fontSize = 40.sp,
            )
        }
        StatRow(
            listOf(
                Stat("工资", Money.format(totals.salaryCents), Color.White),
                Stat("奖金", Money.format(totals.bonusCents), Color.White),
                Stat("赔偿金", Money.format(totals.severanceCents), Color.White),
            ),
            background = Color.White.copy(alpha = 0.14f),
            border = Color.White.copy(alpha = 0.28f),
            labelColor = Color.White,
        )
    }
}

@Composable
private fun WorkCard(stage: Stage.Work, open: (Sheet) -> Unit) {
    val job = stage.job
    AppCard {
        StageHeader(
            name = job.name,
            details = listOf(
                withWorkedDays(stageRange(job.startDate, job.endDate), stage.calendarDays),
                job.title,
            ).filter(String::isNotBlank),
            dot = if (stage.isOngoing) AppColors.Emerald else AppColors.Orange,
        ) {
            SmallButton("编辑", onClick = { open(Sheet.JobForm(job.id)) })
            SmallButton("调薪", onClick = { open(Sheet.SalaryList(job.id)) })
        }
        StatRow(
            listOf(
                Stat("累计", Money.format(stage.totalCents)),
                Stat("日薪", Money.formatExact(stage.rate.total), AppColors.Emerald),
                Stat("时薪", Money.formatExact(stage.hourly.total), AppColors.Emerald),
            ),
            Modifier.padding(top = 12.dp),
        )
        if (job.baseSalaryPeriods.size > 1) {
            stage.baseSalarySummaries.forEach { PeriodSummary(it, job) }
        }
    }
}

@Composable
private fun PeriodSummary(summary: BaseSalarySummary, job: Job) {
    val entered = summary.totalCents > 0 || summary.workedDays > 0
    Column(
        Modifier
            .padding(top = 12.dp)
            .testTag("base-salary-summary-${summary.period.startMonth}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                withWorkedDays(baseSalaryRange(summary.period, job), summary.calendarDays),
                Modifier.weight(1f),
                color = AppColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TabularFigures,
            )
            Text(
                "底薪 ${Money.format(summary.period.amountCents)}",
                color = AppColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                style = TabularFigures,
            )
        }
        StatRow(
            listOf(
                Stat("累计", if (entered) Money.format(summary.totalCents) else "未录入"),
                Stat(
                    "日薪",
                    if (summary.workedDays > 0) Money.formatExact(summary.daily) else "未录入",
                    AppColors.Emerald,
                ),
                Stat(
                    "时薪",
                    if (summary.workedSeconds > 0) Money.formatExact(summary.hourly) else "未录入",
                    AppColors.Emerald,
                ),
            ),
            labelColor = AppColors.TextPrimary,
            labelWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun GapCard(stage: Stage.Unemployed, open: (Sheet) -> Unit) {
    val gap = stage.gap
    AppCard {
        StageHeader(
            name = "失业期间",
            details = listOf(stageRange(stage.start, stage.end)),
            dot = AppColors.Orange,
            tag = "赔偿金",
        ) {
            SmallButton("编辑", onClick = { open(Sheet.GapDetail(gap.afterJob.id)) })
        }
        StatRow(
            listOf(
                Stat("赔偿金", Money.format(gap.totalCents)),
                Stat("工作日", "${gap.workdays} 天"),
                Stat("折算日薪", Money.formatExact(gap.daily), AppColors.Emerald),
            ),
            Modifier.padding(top = 12.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StageHeader(
    name: String,
    details: List<String>,
    dot: Color,
    tag: String? = null,
    buttons: @Composable () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(dot)
                Text(
                    name,
                    Modifier.weight(1f, fill = false),
                    color = AppColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (tag != null) Pill(tag)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                details.forEach {
                    Text(
                        it,
                        color = AppColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TabularFigures,
                    )
                }
            }
        }
        buttons()
    }
}
