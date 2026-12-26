package com.incometracker.app.ui.dialogs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.Job
import com.incometracker.app.domain.Money
import com.incometracker.app.domain.Validation
import com.incometracker.app.domain.deleteJob
import com.incometracker.app.domain.upsertJob
import com.incometracker.app.domain.withBaseSalary
import com.incometracker.app.ui.IncomeType
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.Sheet
import com.incometracker.app.ui.components.AddButton
import com.incometracker.app.ui.components.SectionTitle
import java.time.YearMonth
import java.util.UUID

@Composable
fun JobDialog(engine: IncomeEngine, viewModel: IncomeViewModel, sheet: Sheet.JobForm) {
    val initial = remember {
        engine.jobs.find { it.id == sheet.jobId } ?: Job(id = "", name = "", title = "", startDate = engine.today)
    }
    val id = rememberSaveable { sheet.jobId ?: UUID.randomUUID().toString() }
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var title by rememberSaveable { mutableStateOf(initial.title) }
    var startDate by rememberSaveable { mutableStateOf(initial.startDate) }
    var isPresent by rememberSaveable { mutableStateOf(initial.endDate == null) }
    var endDate by rememberSaveable { mutableStateOf(initial.endDate ?: engine.today) }
    var segments by rememberSaveable(stateSaver = SegmentsSaver) { mutableStateOf(initial.segments) }
    var baseSalary by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    fun Job.withForm() = copy(
        id = id,
        name = name.trim(),
        title = title.trim(),
        startDate = startDate,
        endDate = endDate.takeUnless { isPresent },
        segments = segments,
    )

    fun save() {
        val baseCents = Money.parseCents(baseSalary)
        // Salaries, overtime and 底薪 may have been edited from this form's own stack, so start from the stored job.
        val job = (engine.jobs.find { it.id == id } ?: initial).withForm()
        error = Validation.job(job) ?: when {
            baseSalary.isNotBlank() && baseCents == null -> "底薪格式不正确"
            else -> null
        }
        if (error != null) return
        val saved = if (sheet.jobId == null && baseCents != null) {
            job.withBaseSalary(baseCents, YearMonth.from(job.startDate))
        } else {
            job
        }
        viewModel.submit(sheet) { it.upsertJob(saved) }
    }

    FormDialog(if (sheet.jobId == null) "添加职业" else "编辑职业", onClose = { viewModel.close(sheet) }) {
        TextInput("公司名称", name, { name = it }, Modifier.testTag("job-name"))
        TextInput("职位", title, { title = it })
        DateField("入职日期", startDate, { startDate = it })
        SwitchRow("目前仍在这家公司", isPresent) { isPresent = it }
        if (!isPresent) DateField("离职日期（最后一天）", endDate, { endDate = it })
        if (sheet.jobId == null) {
            AmountInput("底薪（税前约定，选填）", baseSalary, { baseSalary = it }, Modifier.testTag("base-salary"))
            BodyText("底薪只是记录，预估到手按已录入的实发 + 公积金，不会拿底薪来算。")
        }
        SegmentsEditor(segments) { segments = it }
        if (sheet.jobId != null) {
            val bonuses = engine.data.bonuses.filter { it.jobId == id }.sortedByDescending { it.date }
            val orphans = engine.data.severances
                .filter { it.afterJobId == id && engine.gaps.none { gap -> gap.afterJob.id == id } }
            val stored = engine.jobs.find { it.id == id }
            SectionTitle("底薪")
            stored?.let { BaseSalaryRows(it, viewModel) }
            AddButton("底薪", onClick = { viewModel.open(Sheet.BaseSalaryForm(id)) })
            SectionTitle("加班规则")
            stored?.let { OvertimeRows(it, engine.today, viewModel) }
            AddButton("加班规则", onClick = { viewModel.open(Sheet.OvertimeForm(id)) })
            SectionTitle("奖金")
            BonusRows(bonuses, engine, viewModel)
            SeveranceRows(orphans, viewModel)
            AddButton("奖金", onClick = { viewModel.open(Sheet.Entry(IncomeType.BONUS, jobId = id)) })
        }
        FormFooter(
            error = error,
            onSave = ::save,
            onDelete = sheet.jobId?.let { { viewModel.submit(sheet) { data -> data.deleteJob(id) } } },
            deleteLabel = "删除职业",
            deleteMessage = "这份职业的月薪记录、底薪、奖金和离职赔偿金会一起删除，无法恢复。",
        )
    }
}
