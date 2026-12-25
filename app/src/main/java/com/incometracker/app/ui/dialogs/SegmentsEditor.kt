package com.incometracker.app.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.incometracker.app.R
import com.incometracker.app.domain.Validation
import com.incometracker.app.domain.WorkSegment
import com.incometracker.app.domain.totalHours
import com.incometracker.app.ui.components.AddButton
import com.incometracker.app.ui.components.IconSquareButton
import com.incometracker.app.ui.components.SectionTitle
import com.incometracker.app.ui.components.TabularFigures
import com.incometracker.app.ui.hoursText
import com.incometracker.app.ui.theme.AppColors
import java.time.LocalTime

val SegmentsSaver = listSaver<List<WorkSegment>, String>(
    save = { segments -> segments.flatMap { listOf(it.start.toString(), it.end.toString()) } },
    restore = { times -> times.map(LocalTime::parse).chunked(2) { (start, end) -> WorkSegment(start, end) } },
)

@Composable
fun SegmentsEditor(
    segments: List<WorkSegment>,
    title: String = "工作时段",
    onChange: (List<WorkSegment>) -> Unit,
) {
    val problem = Validation.segments(segments)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            SectionTitle(title)
            Text(
                problem ?: "每日 ${hoursText(segments.totalHours)}",
                Modifier.testTag("segments-total"),
                color = if (problem == null) AppColors.Emerald else AppColors.Danger,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                style = TabularFigures,
            )
        }
        segments.forEachIndexed { index, segment ->
            fun replace(changed: WorkSegment) = onChange(segments.toMutableList().also { it[index] = changed })
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TimeField("开始", segment.start, { replace(segment.copy(start = it)) }, Modifier.weight(1f))
                TimeField("结束", segment.end, { replace(segment.copy(end = it)) }, Modifier.weight(1f))
                if (segments.size > 1) {
                    IconSquareButton(
                        R.drawable.ic_close,
                        "删除时段 $segment",
                        { onChange(segments.filterIndexed { i, _ -> i != index }) },
                    )
                }
            }
        }
        nextSegment(segments)?.let { next -> AddButton("添加时段", onClick = { onChange(segments + next) }) }
    }
}

/** An hour's break after the last segment, then two hours of work; null when the day has no room left. */
private fun nextSegment(segments: List<WorkSegment>): WorkSegment? {
    val lastEnd = segments.maxOfOrNull { it.end } ?: return WorkSegment.DEFAULT.first()
    if (lastEnd >= LocalTime.of(22, 0)) return null
    val start = lastEnd.plusHours(1)
    return WorkSegment(start, if (start < LocalTime.of(22, 0)) start.plusHours(2) else LocalTime.of(23, 59))
}
