package com.incometracker.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.incometracker.app.data.IncomeRepository
import com.incometracker.app.data.InvalidBackupException
import com.incometracker.app.domain.AppData
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.SummaryFilter
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.YearMonth

enum class IncomeType(val label: String) { SALARY("工资"), BONUS("奖金"), SEVERANCE("赔偿金") }

/** A dialog on screen. They stack: editing a bonus from a job form returns to that form. */
sealed interface Sheet {
    data class JobForm(val jobId: String?) : Sheet
    data class SalaryList(val jobId: String) : Sheet
    data class GapDetail(val afterJobId: String) : Sheet
    data class OvertimeForm(val jobId: String, val ruleId: String? = null) : Sheet
    data class StopOvertime(val jobId: String, val ruleId: String) : Sheet
    data class BaseSalaryForm(val jobId: String, val startMonth: YearMonth? = null) : Sheet
    data class MonthExtras(val month: YearMonth) : Sheet

    /** A checked backup waiting for the user to confirm that it replaces everything. */
    data class ConfirmImport(val data: AppData) : Sheet
    data object ConfirmClear : Sheet

    /** Income entry form: edits record [id], or creates one when it is null. */
    data class Entry(
        val type: IncomeType,
        val id: String? = null,
        val jobId: String? = null,
        val month: YearMonth? = null,
        val canSwitchType: Boolean = false,
    ) : Sheet
}

class IncomeViewModel(
    private val repository: IncomeRepository,
    private val clock: () -> LocalDateTime = LocalDateTime::now,
) : ViewModel() {

    /** Ticks on every second while something is collecting it. */
    val now: StateFlow<LocalDateTime> = flow {
        while (true) {
            val time = clock()
            emit(time)
            delay(1000L - time.nano / 1_000_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), clock())

    val engine: StateFlow<IncomeEngine?> =
        combine(repository.data, now.map { it.toLocalDate() }.distinctUntilChanged()) { data, today ->
            data?.let { IncomeEngine(it, today) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private val _calendarMonth = MutableStateFlow(YearMonth.from(clock()))
    val calendarMonth: StateFlow<YearMonth> = _calendarMonth.asStateFlow()

    private val _filter = MutableStateFlow(SummaryFilter.ALL)
    val filter: StateFlow<SummaryFilter> = _filter.asStateFlow()

    private val _sheets = MutableStateFlow(emptyList<Sheet>())
    val sheets: StateFlow<List<Sheet>> = _sheets.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        viewModelScope.launch {
            try {
                repository.load()
            } catch (_: IOException) {
                _messages.send("读取数据失败，请检查存储空间后重新打开")
            }
        }
    }

    fun showMonth(month: YearMonth) {
        _calendarMonth.value = month
    }

    fun showFilter(filter: SummaryFilter) {
        _filter.value = filter
    }

    fun open(sheet: Sheet) = _sheets.update { if (sheet in it) it else it + sheet }

    fun close(sheet: Sheet) = _sheets.update { it - sheet }

    /** Saves an edit and closes [closing] once it is on disk; the form stays open if saving fails. */
    fun submit(vararg closing: Sheet, message: String? = null, edit: (AppData) -> AppData) {
        viewModelScope.launch {
            try {
                repository.update(edit)
                _sheets.update { it - closing.toSet() }
                message?.let { _messages.send(it) }
            } catch (_: IOException) {
                _messages.send("保存失败，请检查存储空间")
            }
        }
    }

    fun exportBackup(open: () -> OutputStream?) {
        viewModelScope.launch {
            _messages.send(
                try {
                    repository.exportTo(open)
                    "数据已导出"
                } catch (_: IOException) {
                    "导出失败，请换个位置重试"
                },
            )
        }
    }

    /** Checks the chosen file and, when it is usable, asks for confirmation. */
    fun openBackup(open: () -> InputStream?) {
        viewModelScope.launch {
            try {
                open(Sheet.ConfirmImport(repository.readBackup(open)))
            } catch (e: InvalidBackupException) {
                _messages.send("无法导入：${e.message}")
            } catch (_: IOException) {
                _messages.send("读取文件失败，请重新选择")
            }
        }
    }

    fun show(message: String) {
        _messages.trySend(message)
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5000L

        fun factory(repository: IncomeRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { IncomeViewModel(repository) }
        }
    }
}
