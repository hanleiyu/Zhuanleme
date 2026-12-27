package com.incometracker.app.widget

import com.incometracker.app.domain.DayKind
import com.incometracker.app.domain.Money
import com.incometracker.app.domain.TodaySnapshot
import com.incometracker.app.domain.WorkStatus

enum class WidgetPillStyle { WORKING, REST, NEUTRAL, OVERTIME }

/**
 * What the home-screen widget shows: the Today hero card, derived from [TodaySnapshot]
 * so overtime, unentered-month estimates and rest days match the app.
 */
data class EarnedWidgetState(
    val earnedYuan: Double,
    val targetYuan: Double,
    val fraction: Double,
    val statusText: String,
    val pillStyle: WidgetPillStyle,
    /** Quiet rest day: centered label, no earnings. Unemployed weekends stay false. */
    val restDay: Boolean = false,
) {
    val percent: Int get() = (fraction * 100).toInt().coerceIn(0, 100)
    val amountText: String get() = Money.formatNumber(earnedYuan)
    val progressText: String get() = "${Money.formatExact(earnedYuan)} / ${Money.formatExact(targetYuan)}"
    val percentText: String get() = "$percent%"
    val progress: Int get() = (fraction * PROGRESS_MAX).toInt().coerceIn(0, PROGRESS_MAX)
    /** Compact pill copy without clock ranges, for the 2×2 widget. */
    val shortStatusText: String get() = shortStatus(statusText)

    companion object {
        const val PROGRESS_MAX = 1000

        fun shortStatus(statusText: String): String = when {
            statusText.startsWith("工作中") -> "工作中"
            statusText.startsWith("休息中") -> "休息中"
            statusText.startsWith("加班中") -> "加班中"
            else -> statusText
        }

        fun from(snapshot: TodaySnapshot, hasJobs: Boolean): EarnedWidgetState {
            if (snapshot.kind == DayKind.REST && snapshot.gap == null) {
                return EarnedWidgetState(
                    earnedYuan = snapshot.earned,
                    targetYuan = snapshot.target,
                    fraction = snapshot.fraction,
                    statusText = "休息日",
                    pillStyle = WidgetPillStyle.REST,
                    restDay = true,
                )
            }
            val (statusText, pillStyle) = status(snapshot, hasJobs)
            return EarnedWidgetState(
                earnedYuan = snapshot.earned,
                targetYuan = snapshot.target,
                fraction = snapshot.fraction,
                statusText = statusText,
                pillStyle = pillStyle,
            )
        }

        private fun status(snapshot: TodaySnapshot, hasJobs: Boolean): Pair<String, WidgetPillStyle> {
            if (!hasJobs) return "暂无工作" to WidgetPillStyle.NEUTRAL
            if (snapshot.isExtraDay) {
                val working = snapshot.status as? WorkStatus.Working
                return if (working != null) {
                    "加班中 ${working.segment}" to WidgetPillStyle.OVERTIME
                } else {
                    "加班日" to WidgetPillStyle.OVERTIME
                }
            }
            return when (snapshot.kind) {
                DayKind.REST -> "休息日" to WidgetPillStyle.REST
                DayKind.UNEMPLOYED -> "失业期间" to WidgetPillStyle.NEUTRAL
                DayKind.NONE -> "暂无工作" to WidgetPillStyle.NEUTRAL
                DayKind.WORK -> when (val status = snapshot.status) {
                    is WorkStatus.Working -> "工作中 ${status.segment}" to WidgetPillStyle.WORKING
                    is WorkStatus.OnBreak -> "休息中 · ${status.resumesAt} 继续" to WidgetPillStyle.NEUTRAL
                    WorkStatus.NotStarted -> "未开始" to WidgetPillStyle.NEUTRAL
                    WorkStatus.Finished -> "已下班" to WidgetPillStyle.NEUTRAL
                    null -> "暂无工作" to WidgetPillStyle.NEUTRAL
                }
            }
        }
    }
}
