package com.incometracker.app.ui.components

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.incometracker.app.ui.IncomeViewModel
import com.incometracker.app.ui.Sheet
import com.incometracker.app.ui.theme.AppColors
import com.incometracker.app.widget.WidgetBackgroundAccess

private const val BACKUP_NAME = "赚了么-备份.txt"

/** The content is JSON, but a .txt file opens and shares more easily on a phone. */
private const val BACKUP_TYPE = "text/plain"

/** Backups from 1.2.0 are .json files, and some file managers label either kind as unknown. */
private val IMPORT_TYPES = arrayOf(BACKUP_TYPE, "application/json", "*/*")

private val ButtonEmerald = Color(0xFF047857)
private val ButtonEmeraldDark = Color(0xFF065F46)

/** Lets the user pick a backup; the confirmation follows once the file has been checked. */
@Composable
private fun rememberImport(viewModel: IncomeViewModel): () -> Unit {
    val resolver = LocalContext.current.contentResolver
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) viewModel.openBackup { resolver.openInputStream(uri) }
    }
    return { viewModel.pickDocument { picker.launch(IMPORT_TYPES) } }
}

private fun IncomeViewModel.pickDocument(launch: () -> Unit) = try {
    launch()
} catch (_: ActivityNotFoundException) {
    show("这台手机没有可用的文件管理器")
}

/** Shown while there is no job at all: start from a backup or from scratch. */
@Composable
fun EmptyCard(viewModel: IncomeViewModel) {
    AppCard(Modifier.testTag("empty-card")) {
        SectionTitle("还没有工作记录")
        Text(
            "导入备份，或添加第一份工作。",
            Modifier.padding(top = 4.dp, bottom = 14.dp),
            color = AppColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledAction("导入数据", rememberImport(viewModel), Modifier.weight(1f))
            OutlinedAction("添加工作", { viewModel.open(Sheet.JobForm(null)) }, Modifier.weight(1f))
        }
    }
}

@Composable
fun DataCard(viewModel: IncomeViewModel) {
    val resolver = LocalContext.current.contentResolver
    val export = rememberLauncherForActivityResult(CreateDocument(BACKUP_TYPE)) { uri ->
        // "wt" also shortens the file when the user picks an existing, longer one.
        if (uri != null) viewModel.exportBackup { resolver.openOutputStream(uri, "wt") }
    }
    val import = rememberImport(viewModel)

    AppCard(Modifier.testTag("data-card")) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            SectionTitle("数据管理")
            TextButton(
                onClick = { viewModel.open(Sheet.ConfirmClear) },
                colors = ButtonDefaults.textButtonColors(contentColor = AppColors.Danger),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) { Text("清空数据", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledAction("导出数据", { viewModel.pickDocument { export.launch(BACKUP_NAME) } }, Modifier.weight(1f))
            OutlinedAction("导入数据", import, Modifier.weight(1f))
        }
        WidgetBackgroundRows()
    }
}

@Composable
private fun WidgetBackgroundRows() {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val needsAlarm = remember(tick) { WidgetBackgroundAccess.needsExactAlarm(context) }
    val needsBattery = remember(tick) { WidgetBackgroundAccess.needsUnrestrictedBattery(context) }
    if (!needsAlarm && !needsBattery) return
    Column(
        Modifier.padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (needsAlarm) {
            BackgroundActionRow(
                label = "精确闹钟未开启",
                action = "去开启",
                tag = "exact-alarm-settings",
                onClick = { WidgetBackgroundAccess.openExactAlarmSettings(context) },
            )
        }
        if (needsBattery) {
            BackgroundActionRow(
                label = "后台被省电限制",
                action = "去设置",
                tag = "battery-settings",
                onClick = { WidgetBackgroundAccess.openBatterySettings(context) },
            )
        }
    }
}

@Composable
private fun BackgroundActionRow(label: String, action: String, tag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = AppColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        OutlinedAction(action, onClick, Modifier.testTag(tag))
    }
}

private val ActionShape = RoundedCornerShape(12.dp)
private val ActionPadding = PaddingValues(horizontal = 8.dp)

@Composable
private fun FilledAction(text: String, onClick: () -> Unit, modifier: Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 46.dp),
        shape = ActionShape,
        colors = ButtonDefaults.buttonColors(ButtonEmerald, Color.White),
        contentPadding = ActionPadding,
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun OutlinedAction(text: String, onClick: () -> Unit, modifier: Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 46.dp),
        shape = ActionShape,
        colors = ButtonDefaults.outlinedButtonColors(AppColors.Mint, ButtonEmeraldDark),
        border = BorderStroke(1.dp, ButtonEmerald),
        contentPadding = ActionPadding,
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}
