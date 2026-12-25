package com.incometracker.app.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.incometracker.app.R
import com.incometracker.app.domain.Money
import com.incometracker.app.ui.WEEKDAYS
import com.incometracker.app.ui.components.IconSquareButton
import com.incometracker.app.ui.components.SmallButton
import com.incometracker.app.ui.components.TabularFigures
import com.incometracker.app.ui.full
import com.incometracker.app.ui.theme.AppColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneOffset

private val FieldShape = RoundedCornerShape(12.dp)

/** Card-like dialog. Only the close button and back dismiss it, so a stray tap cannot lose input. */
@Composable
fun FormDialog(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp), Alignment.Center) {
            Surface(Modifier.widthIn(max = 520.dp).fillMaxWidth(), RoundedCornerShape(22.dp), AppColors.Card) {
                Column(Modifier.padding(horizontal = 18.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            title,
                            Modifier.weight(1f),
                            color = AppColors.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        IconSquareButton(R.drawable.ic_close, "关闭", onClose)
                    }
                    Column(
                        Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 4.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        content = content,
                    )
                }
            }
        }
    }
}

/** Error line plus save, and delete (after a confirmation) when [onDelete] is given. */
@Composable
fun FormFooter(
    error: String?,
    onSave: () -> Unit,
    onDelete: (() -> Unit)? = null,
    deleteLabel: String = "删除",
    deleteMessage: String = "删除后无法恢复。",
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    if (error != null) {
        Text(error, color = AppColors.Danger, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onDelete != null) {
            SmallButton(
                deleteLabel,
                onClick = { confirming = true },
                Modifier.height(50.dp),
                color = AppColors.Danger,
                background = Color(0xFFFEF2F2),
                border = Color(0xFFFECACA),
            )
        }
        Button(
            onClick = onSave,
            modifier = Modifier.weight(1f).height(50.dp),
            shape = FieldShape,
        ) {
            Text("保存", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
    if (confirming && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("$deleteLabel？", fontWeight = FontWeight.Bold) },
            text = { Text(deleteMessage, color = AppColors.TextPrimary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onDelete()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = AppColors.Danger),
                ) { Text("确认删除", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("取消") } },
        )
    }
}

@Composable
fun BodyText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        color = AppColors.TextSecondary,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        style = TabularFigures,
    )
}

@Composable
fun TextInput(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        shape = FieldShape,
    )
}

@Composable
fun AmountInput(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isOptional: Boolean = false,
) {
    val cents = if (isOptional) Money.parseOptionalCents(value) else Money.parseCents(value)
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        prefix = { Text("¥", color = AppColors.TextPrimary) },
        isError = value.isNotBlank() && cents == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        shape = FieldShape,
        textStyle = TabularFigures.copy(
            color = AppColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        ),
    )
}

/** Labelled value that opens a picker when tapped. */
@Composable
private fun PickerField(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(FieldShape)
            .border(1.dp, Color(0xFF94A3B8), FieldShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, color = AppColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(
            value,
            color = AppColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            style = TabularFigures,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, date: LocalDate, onChange: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    var picking by rememberSaveable { mutableStateOf(false) }
    PickerField(label, date.full(), { picking = true }, modifier)
    if (picking) {
        val state = rememberDatePickerState(date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let {
                            onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                        }
                        picking = false
                    },
                ) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("取消") } },
        ) {
            DatePicker(state)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(label: String, time: LocalTime, onChange: (LocalTime) -> Unit, modifier: Modifier = Modifier) {
    var picking by rememberSaveable { mutableStateOf(false) }
    PickerField(label, time.toString(), { picking = true }, modifier)
    if (picking) {
        val state = rememberTimePickerState(time.hour, time.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(label, fontWeight = FontWeight.Bold) },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onChange(LocalTime.of(state.hour, state.minute))
                        picking = false
                    },
                ) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("取消") } },
        )
    }
}

@Composable
fun MonthField(
    label: String,
    month: YearMonth,
    current: YearMonth,
    onChange: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    PickerField(label, month.full(), { picking = true }, modifier)
    if (picking) {
        MonthPickerDialog(
            selected = month,
            current = current,
            onPick = {
                onChange(it)
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
fun MonthPickerDialog(
    selected: YearMonth,
    current: YearMonth,
    onPick: (YearMonth) -> Unit,
    onDismiss: () -> Unit,
) {
    var year by rememberSaveable { mutableIntStateOf(selected.year) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = AppColors.Card) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Stepper("${year}年", { year-- }, { year++ })
                (1..12).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { number ->
                            val month = YearMonth.of(year, number)
                            Choice("${number}月", month == selected, { onPick(month) }, Modifier.weight(1f))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    TextButton(onClick = { onPick(current) }) { Text("回到本月", fontWeight = FontWeight.Bold) }
                    TextButton(onClick = onDismiss) { Text("取消", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
fun Stepper(text: String, onPrevious: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        IconSquareButton(R.drawable.ic_chevron_left, "上一年", onPrevious)
        Text(
            text,
            color = AppColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            style = TabularFigures,
        )
        IconSquareButton(R.drawable.ic_chevron_right, "下一年", onNext)
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) =
    Chip(text, selected, Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick), 14.dp, modifier)

@Composable
private fun Chip(
    text: String,
    selected: Boolean,
    interaction: Modifier,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier
            .clip(FieldShape)
            .background(if (selected) AppColors.Emerald else AppColors.Panel)
            .border(1.dp, if (selected) AppColors.Emerald else AppColors.Border, FieldShape)
            .then(interaction)
            .heightIn(min = 42.dp)
            .padding(horizontal = horizontalPadding, vertical = 10.dp),
        color = if (selected) Color.White else AppColors.TextPrimary,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceGroup(label: String, options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = AppColors.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { Choice(name(it), it == selected, { onSelect(it) }) }
        }
    }
}

/** Any number of ISO weekdays, kept in order. */
@Composable
fun WeekdayChips(selected: List<Int>, onChange: (List<Int>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("每周", color = AppColors.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WEEKDAYS.forEachIndexed { index, name ->
                val day = index + 1
                val isSelected = day in selected
                Chip(
                    "$name",
                    isSelected,
                    Modifier.toggleable(isSelected, role = Role.Checkbox) {
                        onChange(if (it) (selected + day).sorted() else selected - day)
                    },
                    horizontalPadding = 2.dp,
                    Modifier.weight(1f).semantics { contentDescription = "周$name" },
                )
            }
        }
    }
}

@Composable
fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Text(
            text,
            Modifier.weight(1f),
            color = AppColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Switch(checked, onCheckedChange = null)
    }
}
