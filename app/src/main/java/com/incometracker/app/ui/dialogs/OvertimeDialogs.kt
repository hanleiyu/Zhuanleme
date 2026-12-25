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
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.Job
import com.incometracker.app.domain.OvertimeRule
import com.incometracker.app.domain.Validation
import com.incometracker.app.domain.deleteOvertimeRule
import com.incometracker.app.domain.upsertOvertimeRule
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.Sheet
import com.incometracker.app.ui.components.SmallButton
import com.incometracker.app.ui.components.TabularFigures
import com.incometracker.app.ui.overtimeRange
import com.incometracker.app.ui.scheduleText
import com.incometracker.app.ui.theme.AppColors
import com.incometracker.app.ui.weekdaysText
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID

@Composable
fun OvertimeRows(job: Job, today: LocalDate, viewModel: IncomeViewModel) {
    job.overtimeRules.sortedByDescending { it.startDate }.forEach { rule ->
        val shape = RoundedCornerShape(12.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(AppColors.Panel)
                .border(1.dp, AppColors.Border, shape)
                .clickable(role = Role.Button, onClickLabel = "编辑") {
                    viewModel.open(Sheet.OvertimeForm(job.id, rule.id))
                }
                .padding(12.dp)
                .testTag("overtime-${rule.id}"),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    weekdaysText(rule.daysOfWeek),
                    Modifier.weight(1f),
                    color = AppColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (rule.endDate == null || rule.endDate > today) {
                    SmallButton("停止加班", onClick = { viewModel.open(Sheet.StopOvertime(job.id, rule.id)) })
                }
            }
            listOf(
                overtimeRange(rule, job),
                scheduleText(rule.segments),
                if (rule.skipHolidays) "跳过法定节假日" else "法定节假日也加班",
            ).forEach {
                Text(
                    it,
                    color = AppColors.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TabularFigures,
                )
            }
        }
    }
}

@Composable
fun OvertimeDialog(engine: IncomeEngine, viewModel: IncomeViewModel, sheet: Sheet.OvertimeForm) {
    val job = engine.jobs.find { it.id == sheet.jobId } ?: return
    val existing = remember { job.overtimeRules.find { it.id == sheet.ruleId } }
    val id = rememberSaveable { sheet.ruleId ?: UUID.randomUUID().toString() }
    val lastDay = job.endDate ?: LocalDate.MAX
    var startDate by rememberSaveable {
        mutableStateOf(existing?.startDate ?: engine.today.coerceIn(job.startDate, lastDay))
    }
    var isOpen by rememberSaveable { mutableStateOf(existing?.endDate == null) }
    var endDate by rememberSaveable { mutableStateOf(existing?.endDate ?: startDate) }
    var days by rememberSaveable {
        mutableStateOf(existing?.daysOfWeek.orEmpty().ifEmpty { listOf(DayOfWeek.SATURDAY.value) })
    }
    var segments by rememberSaveable(stateSaver = SegmentsSaver) {
        mutableStateOf(existing?.segments ?: job.segments)
    }
    var skipHolidays by rememberSaveable { mutableStateOf(existing?.skipHolidays ?: true) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    FormDialog(
        if (existing == null) "添加加班规则" else "编辑加班规则",
        onClose = { viewModel.close(sheet) },
    ) {
        WeekdayChips(days) { days = it }
        DateField("开始日期", startDate, { startDate = it })
        SwitchRow(if (job.endDate == null) "至今，还在继续" else "一直到离职", isOpen) { isOpen = it }
        if (!isOpen) DateField("结束日期（最后一天）", endDate, { endDate = it })
        SegmentsEditor(segments, title = "加班时段") { segments = it }
        SwitchRow("跳过法定节假日", skipHolidays) { skipHolidays = it }
        FormFooter(
            error = error,
            onSave = {
                val rule = OvertimeRule(id, startDate, endDate.takeUnless { isOpen }, days, segments, skipHolidays)
                error = Validation.overtimeRule(rule, job)
                if (error == null) viewModel.submit(sheet) { it.upsertOvertimeRule(job.id, rule) }
            },
            onDelete = existing?.let {
                { viewModel.submit(sheet) { data -> data.deleteOvertimeRule(job.id, id) } }
            },
            deleteMessage = "这条规则带来的加班天数和工时会一起去掉，预估会按去掉后的计薪日重算。只是不再加班的话，请用“停止加班”。",
        )
    }
}

/** Ends a rule without losing the overtime worked so far. */
@Composable
fun StopOvertimeDialog(engine: IncomeEngine, viewModel: IncomeViewModel, sheet: Sheet.StopOvertime) {
    val job = engine.jobs.find { it.id == sheet.jobId } ?: return
    val rule = job.overtimeRules.find { it.id == sheet.ruleId } ?: return
    var endDate by rememberSaveable {
        mutableStateOf(engine.today.coerceIn(rule.startDate, maxOf(rule.startDate, job.endDate ?: LocalDate.MAX)))
    }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    FormDialog("停止加班", onClose = { viewModel.close(sheet) }) {
        BodyText("${weekdaysText(rule.daysOfWeek)} · ${overtimeRange(rule, job)}")
        DateField("加班的最后一天", endDate, { endDate = it })
        FormFooter(
            error = error,
            onSave = {
                val stopped = rule.copy(endDate = endDate)
                error = Validation.overtimeRule(stopped, job)
                if (error == null) viewModel.submit(sheet) { it.upsertOvertimeRule(job.id, stopped) }
            },
        )
    }
}
