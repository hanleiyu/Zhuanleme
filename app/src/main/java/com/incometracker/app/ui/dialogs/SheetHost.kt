package com.incometracker.app.ui.dialogs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.Sheet

@Composable
fun SheetHost(engine: IncomeEngine, viewModel: IncomeViewModel) {
    val sheets by viewModel.sheets.collectAsStateWithLifecycle()
    sheets.forEach { sheet ->
        key(sheet) {
            when (sheet) {
                is Sheet.JobForm -> JobDialog(engine, viewModel, sheet)
                is Sheet.SalaryList -> SalaryListDialog(engine, viewModel, sheet)
                is Sheet.GapDetail -> GapDialog(engine, viewModel, sheet)
                is Sheet.OvertimeForm -> OvertimeDialog(engine, viewModel, sheet)
                is Sheet.StopOvertime -> StopOvertimeDialog(engine, viewModel, sheet)
                is Sheet.BaseSalaryForm -> BaseSalaryDialog(engine, viewModel, sheet)
                is Sheet.MonthExtras -> MonthExtrasDialog(engine, viewModel, sheet)
                is Sheet.Entry -> EntryDialog(engine, viewModel, sheet)
                is Sheet.ConfirmImport -> ConfirmImportDialog(engine.today, viewModel, sheet)
                Sheet.ConfirmClear -> ConfirmClearDialog(viewModel)
            }
        }
    }
}
