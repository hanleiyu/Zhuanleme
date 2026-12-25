package com.incometracker.app.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.incometracker.app.domain.AppData
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.Money
import com.incometracker.app.domain.SummaryFilter
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.Sheet
import com.incometracker.app.ui.components.TabularFigures
import com.incometracker.app.ui.theme.AppColors
import java.time.LocalDate

@Composable
fun ConfirmImportDialog(today: LocalDate, viewModel: IncomeViewModel, sheet: Sheet.ConfirmImport) {
    val data = sheet.data
    val total = remember(data, today) { IncomeEngine(data, today).totals(SummaryFilter.ALL).totalCents }
    ConfirmDialog(
        title = "导入这份备份？",
        confirmLabel = "确认覆盖导入",
        confirmColor = AppColors.Emerald,
        onConfirm = { viewModel.submit(sheet, message = "数据已导入") { data } },
        onCancel = { viewModel.close(sheet) },
    ) {
        PreviewLine("工作", "${data.jobs.size} 个")
        PreviewLine("月薪记录", "${data.jobs.sumOf { it.salaries.size }} 个月")
        val rules = data.jobs.sumOf { it.overtimeRules.size }
        if (rules > 0) PreviewLine("加班规则", "$rules 条")
        val periods = data.jobs.sumOf { it.baseSalaryPeriods.size }
        if (periods > 0) PreviewLine("底薪", "$periods 段")
        PreviewLine("奖金", "${data.bonuses.size} 笔")
        PreviewLine("赔偿金", "${data.severances.size} 笔")
        HorizontalDivider(color = AppColors.Border)
        PreviewLine("合计", Money.format(total), AppColors.Emerald)
        DialogText("现有数据会全部被替换，需要保留请先导出。")
    }
}

@Composable
fun ConfirmClearDialog(viewModel: IncomeViewModel) {
    ConfirmDialog(
        title = "清空全部数据？",
        confirmLabel = "确认清空",
        confirmColor = AppColors.Danger,
        onConfirm = { viewModel.submit(Sheet.ConfirmClear, message = "数据已清空") { AppData() } },
        onCancel = { viewModel.close(Sheet.ConfirmClear) },
    ) {
        DialogText("所有工作、月薪、奖金和赔偿金都会删除，无法恢复。需要保留请先导出。")
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    confirmLabel: String,
    confirmColor: Color,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title, color = AppColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { content() } },
        confirmButton = {
            TextButton(onConfirm, colors = ButtonDefaults.textButtonColors(contentColor = confirmColor)) {
                Text(confirmLabel, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onCancel, colors = ButtonDefaults.textButtonColors(contentColor = AppColors.TextSecondary)) {
                Text("取消", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        },
    )
}

@Composable
private fun DialogText(text: String) {
    Text(text, color = AppColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun PreviewLine(label: String, value: String, valueColor: Color = AppColors.TextPrimary) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(label, color = AppColors.TextSecondary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = valueColor, fontSize = 17.sp, fontWeight = FontWeight.Bold, style = TabularFigures)
    }
}
