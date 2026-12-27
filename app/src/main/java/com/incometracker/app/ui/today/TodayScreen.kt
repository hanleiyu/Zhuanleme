package com.incometracker.app.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.incometracker.app.domain.DayKind
import com.incometracker.app.domain.Gap
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.JobToday
import com.incometracker.app.domain.Money
import com.incometracker.app.domain.TodaySnapshot
import com.incometracker.app.domain.WorkStatus
import com.incometracker.app.domain.totalHours
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.Sheet
import com.incometracker.app.ui.components.AddButton
import com.incometracker.app.ui.components.AppCard
import com.incometracker.app.ui.components.CardShape
import com.incometracker.app.ui.components.Dot
import com.incometracker.app.ui.components.EmptyCard
import com.incometracker.app.ui.components.FitText
import com.incometracker.app.ui.components.HousingFundPill
import com.incometracker.app.ui.components.Pill
import com.incometracker.app.ui.components.ScreenTitle
import com.incometracker.app.ui.components.SectionTitle
import com.incometracker.app.ui.components.Stat
import com.incometracker.app.ui.components.StatRow
import com.incometracker.app.ui.components.TabularFigures
import com.incometracker.app.ui.hoursText
import com.incometracker.app.ui.monthDayWeek
import com.incometracker.app.ui.scheduleText
import com.incometracker.app.ui.theme.AppColors
import java.util.Locale

@Composable
fun TodayScreen(engine: IncomeEngine, viewModel: IncomeViewModel) {
    val now by viewModel.now.collectAsStateWithLifecycle()
    val today = engine.todaySnapshot(now)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            ScreenTitle("今日")
            Text(
                today.date.monthDayWeek(),
                Modifier
                    .background(AppColors.Card, CircleShape)
                    .border(1.dp, AppColors.Border, CircleShape)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                color = AppColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (today.kind == DayKind.REST && today.gap == null) {
            RestDayCard()
        } else {
            HeroCard(today)
            when {
                today.gap != null -> GapStats(today.gap)
                engine.jobs.isNotEmpty() -> WorkStats(today)
            }
        }

        when {
            today.jobs.isNotEmpty() -> {
                SectionTitle("当前工作", Modifier.padding(top = 4.dp))
                today.jobs.forEach { JobCard(it) }
            }
            engine.jobs.isEmpty() -> EmptyCard(viewModel)
            today.gap == null -> AppCard {
                Text(
                    "今天没有进行中的工作",
                    Modifier.padding(bottom = 12.dp),
                    color = AppColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                AddButton("职业", onClick = { viewModel.open(Sheet.JobForm(null)) })
            }
        }
    }
}

@Composable
private fun RestDayCard() {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 160.dp)
            .background(Brush.linearGradient(listOf(Color(0xFFDDF6EA), Color(0xFFF7FDFA))), CardShape)
            .border(1.dp, AppColors.MintStrong, CardShape)
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "休息日",
            Modifier.testTag("rest-day"),
            color = AppColors.RestText,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroCard(today: TodaySnapshot) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.linearGradient(listOf(Color(0xFFDDF6EA), Color(0xFFF7FDFA))), CardShape)
            .border(1.dp, AppColors.MintStrong, CardShape)
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Dot(AppColors.Emerald)
            Text("今日已赚", color = AppColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (today.hasOvertime) Pill(if (today.isExtraDay) "加班日" else "含加班", Modifier.testTag("overtime"))
                StatusPill(today)
            }
        }
        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "¥",
                Modifier.padding(end = 10.dp),
                color = AppColors.Emerald,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
            )
            FitText(
                Money.formatNumber(today.earned),
                Modifier.weight(1f).testTag("earned"),
                color = AppColors.Emerald,
                fontSize = 54.sp,
            )
        }
        Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(AppColors.MintStrong)) {
            Box(
                Modifier
                    .fillMaxWidth(today.fraction.toFloat())
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(AppColors.Emerald),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.SpaceBetween) {
            Text(
                "${Money.formatExact(today.earned)} / ${Money.formatExact(today.target)}",
                color = AppColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                style = TabularFigures,
            )
            Text(
                "${(today.fraction * 100).toInt()}%",
                color = AppColors.Emerald,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                style = TabularFigures,
            )
        }
        if (today.oneTimeBonus > 0) {
            Text(
                "今日另有奖金 ${Money.formatExact(today.oneTimeBonus)}",
                Modifier.padding(top = 8.dp),
                color = AppColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                style = TabularFigures,
            )
        }
    }
}

@Composable
private fun StatusPill(today: TodaySnapshot) {
    val modifier = Modifier.testTag("status")
    when (today.kind) {
        DayKind.REST -> Pill("休息日", modifier, AppColors.RestTint, color = AppColors.RestText)
        DayKind.UNEMPLOYED -> Pill("失业期间", modifier)
        DayKind.NONE -> Unit
        DayKind.WORK -> when (val status = today.status) {
            is WorkStatus.Working ->
                Pill("工作中 ${status.segment}", modifier, AppColors.Emerald, AppColors.Emerald, Color.White)
            is WorkStatus.OnBreak -> Pill("休息中 · ${status.resumesAt} 继续", modifier)
            WorkStatus.NotStarted -> NeutralPill("未开始", modifier)
            WorkStatus.Finished -> NeutralPill("已下班", modifier)
            null -> Unit
        }
    }
}

@Composable
private fun NeutralPill(text: String, modifier: Modifier) =
    Pill(text, modifier, AppColors.Card, AppColors.Border, AppColors.TextPrimary)

@Composable
private fun WorkStats(today: TodaySnapshot) {
    AppCard {
        StatRow(
            listOf(
                Stat("今日日薪", Money.formatExact(today.dailyWage)),
                Stat("时薪", Money.formatExact(today.hourlyWage), AppColors.Emerald),
                Stat("已工作", String.format(Locale.US, "%.1f 小时", today.workedHours)),
            ),
        )
        today.jobs.forEach { Schedule(it, label = if (today.jobs.size > 1) it.job.name else "工作时间") }
    }
}

private const val MAX_SEGMENTS_ON_ONE_LINE = 3

/** Today's own schedule when it has overtime, the usual one otherwise. */
@Composable
private fun Schedule(today: JobToday, label: String) {
    val hasOvertime = today.work.overtimeSeconds > 0
    val segments = if (hasOvertime) today.work.segments else today.job.segments
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.SpaceBetween) {
        Text(label, color = AppColors.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "${if (hasOvertime) "今日" else "每日"} ${hoursText(segments.totalHours)}",
            color = AppColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            style = TabularFigures,
        )
    }
    if (segments.size <= MAX_SEGMENTS_ON_ONE_LINE) {
        FitText(scheduleText(segments), Modifier.padding(top = 4.dp), fontSize = 17.sp, minSize = 11.sp)
    } else {
        Text(
            scheduleText(segments),
            Modifier.padding(top = 4.dp),
            color = AppColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            style = TabularFigures,
        )
    }
}

@Composable
private fun GapStats(gap: Gap) {
    StatRow(
        listOf(
            Stat("折算日薪", Money.formatExact(gap.daily)),
            Stat("赔偿金", Money.format(gap.totalCents)),
            Stat("工作日", "${gap.workdays} 天"),
        ),
        background = AppColors.Card,
    )
}

@Composable
private fun JobCard(today: JobToday) {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Dot(AppColors.Emerald)
            Text(today.job.name, color = AppColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                today.job.title,
                Modifier.weight(1f),
                color = AppColors.TextSecondary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (today.salary != null && today.salary.housingFundCents > 0) HousingFundPill()
        }
        StatRow(
            listOf(
                Stat(
                    "本月月薪",
                    today.salary?.let { Money.format(it.totalCents) } ?: "未录入",
                    isEstimated = today.salary?.isActual == false,
                ),
                if (today.monthExtraDays > 0) {
                    Stat("工作日 + 加班", "${today.monthWorkdays} + ${today.monthExtraDays} 天")
                } else {
                    Stat("本月工作日", "${today.monthWorkdays} 天")
                },
                Stat("本月已赚", Money.formatExact(today.earnedThisMonth), AppColors.Emerald),
            ),
            Modifier.padding(top = 14.dp),
        )
    }
}
