package com.incometracker.app.widget

import android.appwidget.AppWidgetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.incometracker.app.IncomeApplication
import com.incometracker.app.R
import com.incometracker.app.domain.AppData
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.Money
import com.incometracker.app.domain.SampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(application = IncomeApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class EarnedWidgetTest {

    private val context = ApplicationProvider.getApplicationContext<IncomeApplication>()
    private val sample = SampleData.create()
    private val working = LocalDateTime.of(2026, 12, 23, 14, 30)
    private val daily = 23_000.0 / 23

    @Before
    fun workManager() {
        val config = Configuration.Builder().setExecutor(SynchronousExecutor()).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @Test
    fun `working mid-afternoon matches the today card including previous-month estimate`() {
        val state = EarnedWidgetUpdater.stateFrom(sample, working)
        assertEquals(WidgetPillStyle.WORKING, state.pillStyle)
        assertEquals("工作中 13:00-17:00", state.statusText)
        assertEquals(daily * 4.5 / 8, state.earnedYuan, 1e-9)
        assertEquals(daily, state.targetYuan, 1e-9)
        assertEquals(0.5625, state.fraction, 1e-9)
        assertEquals(56, state.percent)
        assertEquals(Money.formatNumber(daily * 4.5 / 8), state.amountText)
        assertEquals(
            "${Money.formatExact(daily * 4.5 / 8)} / ${Money.formatExact(daily)}",
            state.progressText,
        )
        val engine = IncomeEngine(sample, working.toLocalDate())
        assertEquals(engine.todaySnapshot(working).earned, state.earnedYuan, 0.0)
        assertFalse(engine.salaryFor(engine.jobs[1], java.time.YearMonth.of(2026, 12))!!.isActual)
    }

    @Test
    fun `after work is 100 percent with the finished pill`() {
        val state = EarnedWidgetUpdater.stateFrom(sample, LocalDateTime.of(2026, 12, 23, 19, 0))
        assertEquals(WidgetPillStyle.NEUTRAL, state.pillStyle)
        assertEquals("已下班", state.statusText)
        assertEquals(daily, state.earnedYuan, 1e-9)
        assertEquals(100, state.percent)
        assertEquals(EarnedWidgetState.PROGRESS_MAX, state.progress)
    }

    @Test
    fun `rest day shows the rest pill and no invented income`() {
        val state = EarnedWidgetUpdater.stateFrom(sample, LocalDateTime.of(2026, 12, 26, 10, 0))
        assertEquals(WidgetPillStyle.REST, state.pillStyle)
        assertEquals("休息日", state.statusText)
        assertTrue(state.restDay)
        assertEquals(0.0, state.earnedYuan, 0.0)
        assertEquals(0.0, state.targetYuan, 0.0)
        assertEquals(0, state.percent)
    }

    @Test
    fun `rest day widget is a centered label on every size and opens the app`() {
        val state = EarnedWidgetUpdater.stateFrom(sample, LocalDateTime.of(2026, 12, 26, 10, 0))
        val sizes = mapOf(
            WidgetLayout.STANDARD to (280 to 128),
            WidgetLayout.WIDE to (280 to 72),
            WidgetLayout.SQUARE to (140 to 128),
            WidgetLayout.MINI to (140 to 64),
        )
        for (layout in WidgetLayout.entries) {
            val (width, height) = sizes.getValue(layout)
            val root = render(state, layout, width, height)
            assertEquals("$layout", View.GONE, root.findViewById<View>(R.id.widget_content).visibility)
            val label = root.findViewById<TextView>(R.id.widget_rest_label)
            assertEquals("$layout", View.VISIBLE, label.visibility)
            assertEquals("$layout", "休息日", label.text.toString())
            assertEquals("$layout", 0xFFB45309.toInt(), label.currentTextColor)
        }
        render(state).performClick()
        assertEquals(MainActivityName, shadowOf(context).nextStartedActivity.component?.className)
    }

    @Test
    fun `empty rest day widget says 休息日 instead of 暂无工作`() {
        val state = EarnedWidgetUpdater.stateFrom(AppData(), LocalDateTime.of(2026, 12, 26, 10, 0))
        assertTrue(state.restDay)
        assertEquals("休息日", state.statusText)
        val root = render(state)
        assertEquals("休息日", root.findViewById<TextView>(R.id.widget_rest_label).text.toString())
        assertEquals(View.GONE, root.findViewById<View>(R.id.widget_content).visibility)
    }

    @Test
    fun `unemployed rest day widget still shows zero and the rest pill`() {
        val state = EarnedWidgetUpdater.stateFrom(sample, LocalDateTime.of(2026, 1, 24, 10, 0))
        assertFalse(state.restDay)
        assertEquals(WidgetPillStyle.REST, state.pillStyle)
        assertEquals("休息日", state.statusText)
        assertEquals(0.0, state.earnedYuan, 0.0)
        val root = render(state)
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.widget_content).visibility)
        assertEquals(View.GONE, root.findViewById<View>(R.id.widget_rest_label).visibility)
        assertEquals("休息日", root.findViewById<TextView>(R.id.widget_status).text.toString())
        assertEquals("0.00", root.findViewById<TextView>(R.id.widget_amount).text.toString())
    }

    @Test
    fun `unentered month uses previous-month daily wage not base salary`() {
        val state = EarnedWidgetUpdater.stateFrom(sample, working)
        assertEquals(23_000.0 / 23, state.targetYuan, 1e-9)
        assertTrue(state.targetYuan < 1_600.0) // 底薪 16000 would be far larger per day
        val november = IncomeEngine(sample, working.toLocalDate())
            .salaryFor(sample.jobs[1], java.time.YearMonth.of(2026, 11))!!
        assertTrue(november.isActual)
        assertEquals(1_900_000L, november.netAmountCents)
    }

    @Test
    fun `no active job`() {
        val state = EarnedWidgetUpdater.stateFrom(AppData(), working)
        assertEquals(WidgetPillStyle.NEUTRAL, state.pillStyle)
        assertEquals("暂无工作", state.statusText)
        assertEquals(0.0, state.earnedYuan, 0.0)
        assertEquals("0%", state.percentText)
    }

    @Test
    fun `lunch break uses the resume time`() {
        val state = EarnedWidgetUpdater.stateFrom(sample, LocalDateTime.of(2026, 12, 23, 12, 30))
        assertEquals("休息中 · 13:00 继续", state.statusText)
        assertEquals(WidgetPillStyle.NEUTRAL, state.pillStyle)
        assertEquals(daily * 3 / 8, state.earnedYuan, 1e-9)
    }

    @Test
    fun `overtime extra day uses the overtime pill`() {
        val saturday = LocalDateTime.of(2026, 12, 26, 10, 0)
        val state = EarnedWidgetUpdater.stateFrom(SampleData.withSaturdays(), saturday)
        assertEquals(WidgetPillStyle.OVERTIME, state.pillStyle)
        assertEquals("加班中 09:00-12:00", state.statusText)
        assertTrue(state.earnedYuan > 0)
    }

    @Test
    fun `remote views bind amount progress and status`() {
        val state = EarnedWidgetUpdater.stateFrom(sample, working)
        val root = render(state)
        assertEquals(state.amountText, root.findViewById<TextView>(R.id.widget_amount).text.toString())
        assertEquals(state.progressText, root.findViewById<TextView>(R.id.widget_ratio).text.toString())
        assertEquals("56%", root.findViewById<TextView>(R.id.widget_percent).text.toString())
        assertEquals("工作中 13:00-17:00", root.findViewById<TextView>(R.id.widget_status).text.toString())
        assertEquals(state.progress, root.findViewById<ProgressBar>(R.id.widget_progress).progress)
        root.performClick()
        assertEquals(
            MainActivityName,
            shadowOf(context).nextStartedActivity.component?.className,
        )
    }

    @Test
    fun `provider info is a 4 by 2 home screen widget named 今日已赚`() {
        assertEquals("今日已赚", context.getString(R.string.widget_title))
        val receiver = context.packageManager.getReceiverInfo(
            android.content.ComponentName(context, EarnedWidgetProvider::class.java),
            android.content.pm.PackageManager.GET_META_DATA,
        )
        assertEquals("今日已赚", receiver.loadLabel(context.packageManager).toString())
        assertEquals(R.xml.earned_widget_info, receiver.metaData.getInt("android.appwidget.provider"))
        val parser = context.resources.getXml(R.xml.earned_widget_info)
        while (parser.eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "appwidget-provider") {
                fun attr(name: String) = parser.getAttributeValue("http://schemas.android.com/apk/res/android", name)
                assertEquals("250.0dip", attr("minWidth"))
                assertEquals("110.0dip", attr("minHeight"))
                assertEquals("4", attr("targetCellWidth"))
                assertEquals("2", attr("targetCellHeight"))
                assertEquals("1800000", attr("updatePeriodMillis"))
                assertEquals("0x3", attr("resizeMode"))
                assertEquals("0x1", attr("widgetCategory"))
                assertEquals("110.0dip", attr("minResizeWidth"))
                assertEquals("40.0dip", attr("minResizeHeight"))
                assertEquals("1024.0dip", attr("maxResizeWidth"))
                assertEquals("1024.0dip", attr("maxResizeHeight"))
                return
            }
            parser.next()
        }
        throw AssertionError("appwidget-provider tag missing")
    }

    @Test
    fun `alarm is armed and cancelled with the widget`() {
        val alarms = context.getSystemService(android.app.AlarmManager::class.java)
        EarnedWidgetAlarms.schedule(context, working)
        assertTrue(shadowOf(alarms).scheduledAlarms.isNotEmpty())
        EarnedWidgetAlarms.cancel(context)
        assertTrue(shadowOf(alarms).scheduledAlarms.isEmpty())
    }

    @Test
    fun `scheduler enqueues a 15 minute unique periodic refresh`() {
        EarnedWidgetScheduler.ensure(context)
        val work = WorkManager.getInstance(context).getWorkInfosForUniqueWork(EarnedWidgetScheduler.WORK_NAME).get()
        assertEquals(1, work.size)
        assertTrue(work.single().state.isFinished.not())
        EarnedWidgetScheduler.cancel(context)
        val cancelled = WorkManager.getInstance(context).getWorkInfosForUniqueWork(EarnedWidgetScheduler.WORK_NAME).get()
        assertTrue(cancelled.all { it.state.isFinished })
    }

    @Test
    fun `repository persist notifies the widget updater callback`() {
        var calls = 0
        val file = File(context.cacheDir, "widget-repo.json")
        file.delete()
        val repo = com.incometracker.app.data.IncomeRepository(file)
        kotlinx.coroutines.runBlocking { repo.load() }
        repo.afterPersist = { calls++ }
        kotlinx.coroutines.runBlocking { repo.update { it } }
        assertEquals(1, calls)
    }

    @Test
    fun `layout tier from size picks 2x1 2x2 4x1 4x2 and larger`() {
        assertEquals(WidgetLayout.MINI, WidgetLayout.from(110, 40))
        assertEquals(WidgetLayout.MINI, WidgetLayout.from(180, 70))
        assertEquals(WidgetLayout.SQUARE, WidgetLayout.from(110, 110))
        assertEquals(WidgetLayout.SQUARE, WidgetLayout.from(180, 140))
        assertEquals(WidgetLayout.SQUARE, WidgetLayout.from(199, 140))
        assertEquals(WidgetLayout.WIDE, WidgetLayout.from(200, 40))
        assertEquals(WidgetLayout.WIDE, WidgetLayout.from(300, 70))
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.from(200, 110))
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.from(250, 110))
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.from(400, 200))
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.fromOptions(Bundle()))
        val twoByTwo = Bundle()
        twoByTwo.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 180)
        twoByTwo.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 120)
        assertEquals(WidgetLayout.SQUARE, WidgetLayout.fromOptions(twoByTwo))
    }

    @Test
    fun `one-row heights around 80-110dp stay on the short layout`() {
        for (height in 80..109) {
            assertEquals("2x1 at ${height}dp", WidgetLayout.MINI, WidgetLayout.from(110, height))
            assertEquals("2x1 at ${height}dp", WidgetLayout.MINI, WidgetLayout.from(180, height))
            assertEquals("3x1 at ${height}dp", WidgetLayout.WIDE, WidgetLayout.from(234, height))
            assertEquals("4x1 at ${height}dp", WidgetLayout.WIDE, WidgetLayout.from(250, height))
            assertEquals(WidgetLayout.MINI, WidgetLayout.fromRemoteSize(144f, height.toFloat()))
            assertEquals(WidgetLayout.WIDE, WidgetLayout.fromRemoteSize(255f, height.toFloat()))
        }
        assertEquals(WidgetLayout.SQUARE, WidgetLayout.from(110, 110))
        assertEquals(WidgetLayout.SQUARE, WidgetLayout.from(180, 110))
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.from(234, 110))
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.from(250, 110))
        assertEquals(WidgetLayout.SQUARE, WidgetLayout.from(144, 180))
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.from(250, 140))
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.from(328, 180))
    }

    @Test
    fun `landscape options use max width and min height`() {
        val fourByOne = Bundle()
        fourByOne.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
        fourByOne.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 400)
        fourByOne.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40)
        fourByOne.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 70)
        assertEquals(WidgetLayout.WIDE, WidgetLayout.fromOptions(fourByOne))

        val twoByTwo = Bundle()
        twoByTwo.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
        twoByTwo.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 180)
        twoByTwo.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
        twoByTwo.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)
        assertEquals(WidgetLayout.SQUARE, WidgetLayout.fromOptions(twoByTwo))
    }

    @Test
    fun `portrait options use max height so a 4x2 is not classified as 4x1`() {
        val options = Bundle()
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 400)
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40)
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 140)
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.fromOptions(options))
        assertEquals(WidgetLayout.WIDE, WidgetLayout.from(250, 40))
    }

    @Test
    fun `shrink to 2x1 then enlarge to 4x2 follows the updated bounds`() {
        val shrunk = Bundle()
        shrunk.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
        shrunk.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 110)
        shrunk.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40)
        shrunk.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 40)
        assertEquals(WidgetLayout.MINI, WidgetLayout.fromOptions(shrunk))

        val oneRow = Bundle()
        oneRow.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 200)
        oneRow.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 280)
        oneRow.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40)
        oneRow.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 94)
        assertEquals(WidgetLayout.WIDE, WidgetLayout.fromOptions(oneRow))

        val enlarged = Bundle()
        enlarged.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
        enlarged.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 400)
        enlarged.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40)
        enlarged.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 140)
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.fromOptions(enlarged))

        val staleMin = Bundle()
        staleMin.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
        staleMin.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 250)
        staleMin.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40)
        staleMin.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 140)
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.fromOptions(staleMin))
    }

    @Test
    fun `OPTION_APPWIDGET_SIZES uses the largest host size and does not lock to a tiny entry`() {
        val options = Bundle()
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 400)
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40)
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 140)
        options.putParcelableArrayList(
            AppWidgetManager.OPTION_APPWIDGET_SIZES,
            arrayListOf(android.util.SizeF(110f, 40f), android.util.SizeF(250f, 140f)),
        )
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.fromOptions(options))

        val staleSizes = Bundle()
        staleSizes.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
        staleSizes.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 400)
        staleSizes.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40)
        staleSizes.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 140)
        staleSizes.putParcelableArrayList(
            AppWidgetManager.OPTION_APPWIDGET_SIZES,
            arrayListOf(android.util.SizeF(110f, 40f)),
        )
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.fromOptions(staleSizes))
    }

    @Test
    fun `API 31 size map keeps one-row HyperOS sizes on the short layout`() {
        assertEquals(4, WidgetLayout.sizeBreakpoints().size)
        assertEquals(
            android.util.SizeF(WidgetLayout.WIDE_MIN_DP.toFloat(), WidgetLayout.TALL_MIN_DP.toFloat()),
            WidgetLayout.sizeBreakpoints().entries.first { it.value == WidgetLayout.STANDARD }.key,
        )
        assertEquals(WidgetLayout.MINI, WidgetLayout.fromRemoteSize(110f, 40f))
        assertEquals(WidgetLayout.MINI, WidgetLayout.fromRemoteSize(144f, 55f))
        assertEquals(WidgetLayout.MINI, WidgetLayout.fromRemoteSize(144f, 94f))
        assertEquals(WidgetLayout.SQUARE, WidgetLayout.fromRemoteSize(144f, 144f))
        assertEquals(WidgetLayout.WIDE, WidgetLayout.fromRemoteSize(288f, 55f))
        assertEquals(WidgetLayout.WIDE, WidgetLayout.fromRemoteSize(234f, 94f))
        assertEquals(WidgetLayout.WIDE, WidgetLayout.fromRemoteSize(255f, 85f))
        assertEquals(WidgetLayout.WIDE, WidgetLayout.fromRemoteSize(200f, 88f))
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.fromRemoteSize(250f, 110f))
        assertEquals(WidgetLayout.STANDARD, WidgetLayout.fromRemoteSize(328f, 180f))
        val state = EarnedWidgetUpdater.stateFrom(sample, working)
        val views = EarnedWidgetViews.build(
            context,
            state,
            AppWidgetManager.getInstance(context),
            99,
        )
        val wide = applySized(views, 255f, 85f)
        assertEquals("工作中 13:00-17:00", wide.findViewById<TextView>(R.id.widget_status).text.toString())
        assertNull(wide.findViewById(R.id.widget_ratio))
        val standard = applySized(views, 250f, 140f)
        assertEquals(state.progressText, standard.findViewById<TextView>(R.id.widget_ratio).text.toString())
        val mini = applySized(views, 110f, 40f)
        assertNull(mini.findViewById(R.id.widget_status))
        assertNull(mini.findViewById(R.id.widget_ratio))
    }

    @Test
    fun `short status pill drops the clock range`() {
        assertEquals("工作中", EarnedWidgetState.shortStatus("工作中 13:00-17:00"))
        assertEquals("休息中", EarnedWidgetState.shortStatus("休息中 · 13:00 继续"))
        assertEquals("加班中", EarnedWidgetState.shortStatus("加班中 09:00-12:00"))
        assertEquals("已下班", EarnedWidgetState.shortStatus("已下班"))
        assertEquals("休息日", EarnedWidgetState.shortStatus("休息日"))
        assertEquals("未开始", EarnedWidgetState.shortStatus("未开始"))
        assertEquals("暂无工作", EarnedWidgetState.shortStatus("暂无工作"))
        assertEquals("加班日", EarnedWidgetState.shortStatus("加班日"))
        val workingState = EarnedWidgetUpdater.stateFrom(sample, working)
        assertEquals("工作中 13:00-17:00", workingState.statusText)
        assertEquals("工作中", workingState.shortStatusText)
        val breakState = EarnedWidgetUpdater.stateFrom(sample, LocalDateTime.of(2026, 12, 23, 12, 30))
        assertEquals("休息中", breakState.shortStatusText)
        val overtime = EarnedWidgetUpdater.stateFrom(SampleData.withSaturdays(), LocalDateTime.of(2026, 12, 26, 10, 0))
        assertEquals("加班中", overtime.shortStatusText)
    }

    @Test
    fun `square layout binds the short status and 日薪进度`() {
        val state = EarnedWidgetUpdater.stateFrom(sample, working)
        val square = render(state, WidgetLayout.SQUARE, 140, 128)
        assertEquals("工作中", square.findViewById<TextView>(R.id.widget_status).text.toString())
        assertEquals("日薪进度", square.findViewById<TextView>(R.id.widget_ratio).text.toString())
        assertEquals("56%", square.findViewById<TextView>(R.id.widget_percent).text.toString())
        val wide = render(state, WidgetLayout.WIDE, 280, 72)
        assertEquals("工作中 13:00-17:00", wide.findViewById<TextView>(R.id.widget_status).text.toString())
        assertNull(wide.findViewById(R.id.widget_ratio))
        assertEquals("56%", wide.findViewById<TextView>(R.id.widget_percent).text.toString())
        val mini = render(state, WidgetLayout.MINI, 140, 64)
        assertNull(mini.findViewById(R.id.widget_status))
        assertNull(mini.findViewById(R.id.widget_ratio))
        assertEquals("56%", mini.findViewById<TextView>(R.id.widget_percent).text.toString())
        assertEquals(state.amountText, mini.findViewById<TextView>(R.id.widget_amount).text.toString())
    }

    @Test
    fun `preview screenshots of working after-work and rest-day`() {
        val workingState = EarnedWidgetUpdater.stateFrom(sample, working)
        screenshot("widget-working", workingState)
        screenshot("widget-working-wide", workingState, WidgetLayout.WIDE, 280, 72)
        screenshot("widget-working-square", workingState, WidgetLayout.SQUARE, 140, 128)
        screenshot("widget-working-mini", workingState, WidgetLayout.MINI, 140, 64)
        screenshot("widget-after-work", EarnedWidgetUpdater.stateFrom(sample, LocalDateTime.of(2026, 12, 23, 19, 0)))
        val restDay = EarnedWidgetUpdater.stateFrom(sample, LocalDateTime.of(2026, 12, 26, 10, 0))
        screenshot("widget-rest-day", restDay)
        screenshot("widget-rest-day-wide", restDay, WidgetLayout.WIDE, 280, 72)
        screenshot("widget-rest-day-square", restDay, WidgetLayout.SQUARE, 140, 128)
        screenshot("widget-rest-day-mini", restDay, WidgetLayout.MINI, 140, 64)
        screenshot("widget-empty", EarnedWidgetUpdater.stateFrom(AppData(), working))
    }

    private fun applySized(views: android.widget.RemoteViews, widthDp: Float, heightDp: Float): ViewGroup {
        val method = android.widget.RemoteViews::class.java.declaredMethods.first {
            it.name == "getRemoteViewsToApply" &&
                it.parameterCount == 2 &&
                it.parameterTypes[1] == android.util.SizeF::class.java
        }
        method.isAccessible = true
        val inner = method.invoke(views, context, android.util.SizeF(widthDp, heightDp))
            as android.widget.RemoteViews
        return inner.apply(context, FrameLayout(context)) as ViewGroup
    }

    private fun render(
        state: EarnedWidgetState,
        layout: WidgetLayout = WidgetLayout.STANDARD,
        widthDp: Int = 280,
        heightDp: Int = 128,
    ): ViewGroup {
        val views = EarnedWidgetViews.build(context, state, layout)
        val host = FrameLayout(context)
        val root = views.apply(context, host) as ViewGroup
        val width = dp(widthDp)
        val height = dp(heightDp)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, width, height)
        return root
    }

    private fun screenshot(
        name: String,
        state: EarnedWidgetState,
        layout: WidgetLayout = WidgetLayout.STANDARD,
        widthDp: Int = 280,
        heightDp: Int = 128,
    ) {
        val view = render(state, layout, widthDp, heightDp)
        val pad = dp(16)
        val bitmap = Bitmap.createBitmap(view.width + pad * 2, view.height + pad * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFFF5F7F6.toInt())
        canvas.translate(pad.toFloat(), pad.toFloat())
        view.draw(canvas)
        fun save(dir: File) {
            dir.mkdirs()
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        System.getProperty("screenshots.dir")?.let { save(File(it)) }
        runCatching { save(File("/opt/cursor/artifacts")) }
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()

    companion object {
        private const val MainActivityName = "com.incometracker.app.MainActivity"
    }
}
