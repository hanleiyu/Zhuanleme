package com.incometracker.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.incometracker.app.data.Backup
import com.incometracker.app.data.IncomeRepository
import com.incometracker.app.domain.AppData
import com.incometracker.app.domain.Bonus
import com.incometracker.app.domain.IncomeEngine
import com.incometracker.app.domain.Money
import com.incometracker.app.domain.OvertimeRule
import com.incometracker.app.domain.SalaryRecord
import com.incometracker.app.domain.SampleData
import com.incometracker.app.domain.SummaryFilter
import com.incometracker.app.domain.Stage
import com.incometracker.app.domain.upsertBonus
import com.incometracker.app.domain.upsertOvertimeRule
import com.incometracker.app.ui.theme.IncomeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.concurrent.TimeUnit

/** Drives the real UI over a temporary data file, with the clock fixed at 2026-12-23 14:30. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
class AppFlowTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private var now = LocalDateTime.of(2026, 12, 23, 14, 30)
    private lateinit var repository: IncomeRepository
    private lateinit var viewModel: IncomeViewModel

    /** Stands in for the system file picker: answers at once with [picked], or cancels when it is null. */
    private val documentPicker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                requests += contract.createIntent(ApplicationProvider.getApplicationContext(), input)
                val result = if (picked == null) Activity.RESULT_CANCELED else Activity.RESULT_OK
                dispatchResult(requestCode, result, Intent().setData(picked))
            }
        }
    }
    private val requests = mutableListOf<Intent>()
    private var picked: Uri? = null
    private val document = Uri.parse("content://documents/backup.txt")
    private val resolver = shadowOf(ApplicationProvider.getApplicationContext<Context>().contentResolver)

    /** The next file the user picks for an import. */
    private fun pick(content: ByteArray, uri: Uri = document) {
        picked = uri
        resolver.registerInputStreamSupplier(uri) { content.inputStream() }
    }

    private val data get() = repository.data.value!!
    private val engine get() = IncomeEngine(data, now.toLocalDate())
    private val decemberDaily = 23_000.0 / 23
    private val decemberEstimate = Money.format(2_300_000)

    @Before
    fun setUp() {
        repository = IncomeRepository(File(folder.root, "income.json"), io = Dispatchers.Unconfined)
        viewModel = IncomeViewModel(repository) { now }
    }

    private fun launch(stored: AppData = SampleData.create()) {
        runBlocking { repository.update { stored } }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides documentPicker) {
                IncomeTheme { AppRoot(viewModel) }
            }
        }
        compose.waitForIdle()
    }

    /** No-op unless the build was started with -Pscreenshots=<dir>. */
    private fun screenshot(name: String) {
        compose.waitForIdle()
        System.getProperty("screenshots.dir")?.let { captureScreenRoboImage(File(it, "$name.png").path) }
    }

    private fun clickText(text: String) = compose.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick()

    private fun save() = compose.onNode(hasText("保存") and hasClickAction()).performScrollTo().performClick()

    /** Saves the uppermost of several stacked forms. */
    private fun saveTop() =
        compose.onAllNodes(hasText("保存") and hasClickAction()).onLast().performScrollTo().performClick()

    private fun assertNoForbiddenLabels() = listOf("主业", "副业", "在职").forEach {
        compose.onAllNodesWithText(it, substring = true).assertCountEquals(0)
    }

    @Test
    fun `today screen`() {
        launch()
        compose.onNodeWithText("12月23日 周三").assertIsDisplayed()
        compose.onNodeWithTag("earned").assertTextEquals(Money.formatNumber(decemberDaily * 4.5 / 8))
        compose.onNodeWithText("${Money.formatExact(decemberDaily * 4.5 / 8)} / ${Money.formatExact(decemberDaily)}").assertIsDisplayed()
        compose.onNodeWithText("56%").assertIsDisplayed()
        compose.onNodeWithText("4.5 小时").assertIsDisplayed()
        compose.onNodeWithText(Money.formatExact(decemberDaily / 8)).assertIsDisplayed()
        compose.onNodeWithText("09:00-12:00 · 13:00-17:00 · 18:00-19:00").assertIsDisplayed()
        compose.onNodeWithTag("status").assertTextEquals("工作中 13:00-17:00")
        compose.onNodeWithText("预估").assertIsDisplayed()
        compose.onNodeWithText(decemberEstimate).assertIsDisplayed()
        assertNoForbiddenLabels()
        screenshot("01-today")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp", fontScale = 1.3f)
    fun `narrow screen with large text`() {
        launch()
        screenshot("12-narrow-today")
        compose.onNodeWithText("预估").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(decemberEstimate).performScrollTo().assertIsDisplayed()
        clickText("日历")
        compose.onNodeWithText("录入实发").assertIsDisplayed()
        screenshot("13-narrow-calendar")
        clickText("汇总")
        screenshot("14-narrow-summary")
    }

    @Test
    fun `earned figure ticks with the clock`() {
        launch()
        now = now.plusSeconds(60)
        compose.waitUntil(5_000) {
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            compose.onAllNodes(hasTestTag("earned") and hasText(Money.formatNumber(decemberDaily * (4.5 + 1.0 / 60) / 8))).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `status follows the time of day`() {
        now = LocalDateTime.of(2026, 12, 23, 17, 30)
        launch()
        compose.onNodeWithTag("status").assertTextEquals("休息中 · 18:00 继续")
        compose.onNodeWithTag("earned").assertTextEquals(Money.formatNumber(decemberDaily * 7 / 8))
        screenshot("18-today-break")
        listOf(
            LocalDateTime.of(2026, 12, 23, 19, 0) to "已下班",
            LocalDateTime.of(2026, 12, 24, 8, 0) to "未开始",
        ).forEach { (time, status) ->
            now = time
            compose.waitUntil(5_000) {
                ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
                compose.onAllNodes(hasTestTag("status") and hasText(status)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        now = LocalDateTime.of(2026, 12, 26, 11, 0)
        compose.waitUntil(5_000) {
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            compose.onAllNodes(hasTestTag("rest-day") and hasText("休息日")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `today while unemployed`() {
        now = LocalDateTime.of(2026, 1, 20, 10, 0)
        launch()
        compose.onNodeWithTag("status").assertTextEquals("失业期间")
        compose.onNodeWithTag("earned").assertTextEquals("1,290.32")
        compose.onNodeWithText("31 天").assertIsDisplayed()
        screenshot("20-today-unemployed")
    }

    @Test
    fun `today on a rest day hides earnings and the stats card`() {
        now = LocalDateTime.of(2026, 12, 26, 11, 0)
        launch()
        compose.onNodeWithTag("rest-day").assertTextEquals("休息日")
        compose.onNodeWithText("今日已赚").assertDoesNotExist()
        compose.onAllNodesWithTag("earned").assertCountEquals(0)
        compose.onNodeWithText("今日日薪").assertDoesNotExist()
        compose.onNodeWithText("已工作").assertDoesNotExist()
        compose.onNodeWithText("公司B").assertIsDisplayed()
        screenshot("today-rest-day")
    }

    @Test
    fun `today on a statutory holiday hides earnings`() {
        now = LocalDateTime.of(2026, 10, 1, 11, 0)
        launch()
        compose.onNodeWithTag("rest-day").assertTextEquals("休息日")
        compose.onNodeWithText("今日已赚").assertDoesNotExist()
        compose.onAllNodesWithTag("earned").assertCountEquals(0)
    }

    @Test
    fun `today on a rest day while unemployed`() {
        now = LocalDateTime.of(2026, 1, 24, 10, 0)
        launch()
        compose.onNodeWithTag("status").assertTextEquals("休息日")
        compose.onNodeWithTag("earned").assertTextEquals("0.00")
        compose.onNodeWithText("今日已赚").assertIsDisplayed()
        compose.onNodeWithTag("rest-day").assertDoesNotExist()
    }

    @Test
    fun `empty rest day matches today and hides 今日已赚`() {
        now = LocalDateTime.of(2026, 12, 26, 11, 0)
        launch(AppData())
        compose.onNodeWithTag("rest-day").assertTextEquals("休息日")
        compose.onNodeWithText("今日已赚").assertDoesNotExist()
        compose.onAllNodesWithTag("earned").assertCountEquals(0)
        compose.onNodeWithTag("empty-card").assertIsDisplayed()
    }

    @Test
    fun `one-time bonus on a rest day stays off the today card`() {
        now = LocalDateTime.of(2026, 12, 26, 11, 0)
        launch(SampleData.create().upsertBonus(Bonus("rest-bonus", SampleData.B, now.toLocalDate(), 50_000)))
        compose.onNodeWithTag("rest-day").assertTextEquals("休息日")
        compose.onNodeWithText("今日另有奖金", substring = true).assertDoesNotExist()
        clickText("日历")
        compose.onNode(hasContentDescription("12月26日 周六 ¥500")).assertIsDisplayed()
        clickText("汇总")
        compose.onNodeWithTag("total").assertTextEquals("421,000.00")
    }

    @Test
    fun `work segments are edited in the job form`() {
        launch()
        clickText("汇总")
        clickText("编辑")
        compose.onNodeWithTag("segments-total").performScrollTo().assertTextEquals("每日 8 小时")
        screenshot("17-edit-segments")
        compose.onNode(hasContentDescription("删除时段 18:00-19:00")).performScrollTo().performClick()
        compose.onNodeWithTag("segments-total").assertTextEquals("每日 7 小时")
        compose.onNodeWithText("添加时段").performScrollTo().performClick()
        compose.onNodeWithTag("segments-total").assertTextEquals("每日 9 小时")
        save()
        assertEquals(
            listOf("09:00-12:00", "13:00-17:00", "18:00-20:00"),
            data.jobs[1].segments.map { it.toString() },
        )
    }

    @Test
    fun `calendar screen`() {
        launch()
        clickText("日历")
        compose.onNodeWithText("本月 23 个工作日").assertIsDisplayed()
        compose.onNodeWithTag("month-income").assertTextEquals("月入 $decemberEstimate")
        compose.onNode(hasContentDescription("12月23日 周三 ${Money.formatWhole(decemberDaily)}")).assertIsDisplayed()
        compose.onNode(hasContentDescription("12月26日 周六 休")).assertIsDisplayed()
        compose.onNodeWithTag("extra-line").assertDoesNotExist()
        assertNoForbiddenLabels()
        screenshot("02-calendar")

        viewModel.showMonth(YearMonth.of(2026, 3))
        compose.onNodeWithTag("month-income").assertTextEquals("月入 ¥17,000")
        screenshot("21-calendar-first-month")

        viewModel.showMonth(YearMonth.of(2026, 1))
        compose.onNodeWithTag("extra-line").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("¥54,800").assertIsDisplayed()
        screenshot("04-calendar-annual-bonus")

        viewModel.showMonth(YearMonth.of(2026, 2))
        compose.onNodeWithTag("month-income").assertTextEquals("赔偿金 ¥1,290.32/天")
        compose.onNode(hasContentDescription("2月16日 周一 休")).assertExists() // Spring Festival
        compose.onNode(hasContentDescription("2月7日 周六 休")).assertExists()
        compose.onNode(hasContentDescription("2月14日 周六 ¥1,290")).assertExists() // makeup workday
        screenshot("05-calendar-unemployed")
    }

    @Test
    fun `summary screen`() {
        launch()
        clickText("汇总")
        compose.onNodeWithTag("total").assertTextEquals("420,500.00")
        compose.onNodeWithTag("housing-fund-total").assertTextEquals("含公积金 ¥49,200")
        compose.onNodeWithText("¥355,200").assertExists()
        compose.onNodeWithText("¥1,290.32").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("31 天").assertIsDisplayed()
        assertNoForbiddenLabels()
        compose.onNodeWithText("累计总收入").performScrollTo()
        screenshot("03-summary")
        val bCard = engine.stages().filterIsInstance<Stage.Work>().first { it.job.id == SampleData.B }
        val aCard = engine.stages().filterIsInstance<Stage.Work>().first { it.job.id == SampleData.A }
        compose.onNodeWithText(Money.formatExact(aCard.hourly.total)).performScrollTo()
        listOf(
            "¥222,000", Money.formatExact(bCard.rate.total), Money.formatExact(bCard.hourly.total),
            "¥158,500", Money.formatExact(aCard.rate.total), Money.formatExact(aCard.hourly.total),
        ).forEach { compose.onNodeWithText(it).assertExists() }
        compose.onAllNodesWithText("累计").assertCountEquals(4)
        compose.onAllNodesWithText("日薪").assertCountEquals(4)
        compose.onAllNodesWithText("时薪").assertCountEquals(4)
        listOf("平均月薪", "本月日薪", "含年终奖日薪", "每日工时", "本月加班天数").forEach {
            compose.onAllNodesWithText(it).assertCountEquals(0)
        }
        compose.onAllNodesWithTag("base-salary-summary-2026-03").assertCountEquals(0)
        compose.onNodeWithText(withWorkedDays(stageRange(bCard.start, bCard.end), bCard.calendarDays)).assertExists()
        val (raise, first) = engine.baseSalarySummaries(data.jobs.first { it.id == SampleData.A })
        compose.onNodeWithTag("base-salary-summary-2025-07").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(withWorkedDays("2025.07 - 离职", raise.calendarDays)).assertIsDisplayed()
        compose.onNodeWithText("底薪 ¥10,000").assertIsDisplayed()
        compose.onNodeWithText(Money.format(raise.totalCents)).assertExists()
        compose.onNodeWithTag("base-salary-summary-2025-01").assertExists()
        compose.onNodeWithText(withWorkedDays("2025.01 - 2025.06", first.calendarDays)).assertExists()
        compose.onNodeWithText("底薪 ¥9,000").assertExists()
        compose.onNodeWithText(Money.format(first.totalCents)).assertExists()
        screenshot("06-summary-bottom")

        compose.onNodeWithText("今年").performScrollTo().performClick()
        compose.onNodeWithTag("total").assertTextEquals("286,800.00")
        clickText("本月")
        compose.onNodeWithTag("total").assertTextEquals("23,000.00")
    }

    @Test
    fun `entering the received salary corrects the estimate`() {
        launch()
        clickText("日历")
        clickText("录入实发")
        compose.onNodeWithTag("estimate-note").assertExists()
        compose.onNodeWithText("2026年11月", substring = true).assertIsDisplayed()
        compose.onNodeWithText("公积金 ¥4,000", substring = true).assertIsDisplayed()
        compose.onNodeWithText("2027年1月5日").assertIsDisplayed()
        compose.onNodeWithTag("amount").performTextInput("21000.5")
        compose.onNodeWithTag("salary-total").assertTextEquals("¥25,000.50") // housing fund carried over
        compose.onNodeWithTag("housing-fund").performTextReplacement("4500")
        compose.onNodeWithTag("salary-total").assertTextEquals("¥25,500.50")
        compose.onNodeWithTag("daily-wage").assertTextEquals("¥1,108.72")
        screenshot("07-enter-salary")
        save()

        compose.onNodeWithTag("month-income").assertTextEquals("月入 ¥25,500.50")
        compose.onNodeWithText("实发").assertIsDisplayed()
        compose.onNodeWithText("改月薪").assertIsDisplayed()
        compose.onNode(hasContentDescription("12月23日 周三 ¥1,109")).assertIsDisplayed()
        clickText("汇总")
        compose.onNodeWithTag("total").assertTextEquals("423,000.50")
    }

    @Test
    fun `tapping the monthly amount opens the same form and rejects bad input`() {
        launch()
        clickText("日历")
        compose.onNodeWithTag("month-income").performClick()
        save()
        compose.onNodeWithText("请填写正确的金额，最多两位小数").assertExists()
        assertEquals(SampleData.create(), data)
    }

    @Test
    fun `salary sheet edits any month`() {
        launch()
        clickText("汇总")
        clickText("调薪")
        compose.onNodeWithText("公司B · 月薪记录").assertIsDisplayed()
        screenshot("08-salary-list")
        compose.onNodeWithText("按上月 2026年11月实发 + 公积金").assertIsDisplayed()
        clickText("2026年10月")
        compose.onNodeWithTag("salary-total").assertTextEquals("¥24,000")
        compose.onNodeWithTag("amount").performTextReplacement("18000")
        compose.onNodeWithTag("housing-fund").performTextReplacement("4,200")
        save()
        compose.onNodeWithText("实发工资 ¥18,000 + 公积金 ¥4,200").assertExists()
        assertEquals(
            SalaryRecord(YearMonth.of(2026, 10), 1800000, 420000),
            data.jobs[1].salaryRecord(YearMonth.of(2026, 10)),
        )
    }

    @Test
    fun `housing fund can be cleared but not mistyped`() {
        val october = YearMonth.of(2026, 10)
        launch()
        viewModel.open(Sheet.Entry(IncomeType.SALARY, jobId = SampleData.B, month = october))
        compose.onNodeWithTag("salary-total").assertTextEquals("¥24,000")
        screenshot("26-edit-salary-hf")
        compose.onNodeWithTag("housing-fund").performTextReplacement("4000.123")
        compose.onNodeWithTag("salary-total").assertTextEquals("未填写")
        save()
        compose.onNodeWithText("请填写正确的金额，最多两位小数").assertExists()
        assertEquals(SampleData.create(), data)

        compose.onNodeWithTag("housing-fund").performTextReplacement("")
        compose.onNodeWithTag("salary-total").assertTextEquals("¥20,000")
        save()
        assertEquals(0L, data.jobs[1].salaryRecord(october)!!.housingFundCents)
    }

    @Test
    fun `annual bonus is added with its attribution year`() {
        launch()
        clickText("日历")
        clickText("额外收入")
        compose.onNodeWithTag("amount").performTextInput("16800")
        compose.onNode(hasText("这是年终奖")).performScrollTo().performClick()
        compose.onNode(hasContentDescription("下一年")).performScrollTo().performClick()
        compose.onNodeWithText("归属 2026 年").assertExists()
        screenshot("09-annual-bonus")
        save()

        val bonus = data.bonuses.last()
        assertEquals(2026, bonus.attributionYear)
        assertEquals(SampleData.B, bonus.jobId)
        compose.onNodeWithTag("extra-line").performScrollTo().assertIsDisplayed()
        assertTrue(engine.day(now.toLocalDate()).wage > decemberDaily + 0.01)
    }

    @Test
    fun `severance is edited from the gap card`() {
        launch()
        clickText("汇总")
        compose.onAllNodes(hasText("编辑") and hasClickAction())[1].performScrollTo().performClick()
        compose.onNodeWithText("共 31 个工作日", substring = true).assertIsDisplayed()
        screenshot("10-gap")
        clickText("补充补偿")
        compose.onNodeWithTag("amount").performTextReplacement("10000")
        save()
        assertEquals(1000000L, data.severances.last().amountCents)
        assertEquals("补充补偿", data.severances.last().note)
    }

    @Test
    fun `job can be added and deleted`() {
        launch()
        clickText("汇总")
        clickText("职业")
        compose.onNodeWithTag("job-name").performTextInput("新公司")
        compose.onNodeWithTag("base-salary").performScrollTo().performTextInput("18000")
        save()
        val added = data.jobs.last()
        assertEquals("新公司", added.name)
        assertEquals(1_800_000L, added.baseSalaryPeriods.single().amountCents)
        assertTrue(added.salaries.isEmpty())
        assertEquals(2_300_000L, engine.totals(SummaryFilter.MONTH).salaryCents)

        clickText("编辑")
        screenshot("11-edit-job")
        compose.onNodeWithText("删除职业").performScrollTo().performClick()
        clickText("确认删除")
        assertEquals(SampleData.create(), data)
    }

    @Test
    fun `base salary is viewed and edited on the job`() {
        launch()
        clickText("汇总")
        clickText("编辑")
        compose.onNodeWithTag("base-salary-2026-03").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("¥16,000").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("base-salary-2026-03").performScrollTo().performClick()
        compose.onNodeWithText("编辑底薪").assertIsDisplayed()
        compose.onNodeWithTag("base-salary").performTextReplacement("17000")
        saveTop()
        assertEquals(1_700_000L, data.jobs[1].baseSalaryPeriods.single().amountCents)
        compose.onNodeWithText("¥17,000").assertExists()
        compose.onNodeWithTag("base-salary-2026-03").assertExists()
    }

    // region Overtime

    @Test
    fun `overtime rule is added, edited, stopped and deleted`() {
        launch()
        clickText("汇总")
        clickText("编辑")
        compose.onNode(hasText("加班规则") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("添加加班规则").assertIsDisplayed()
        compose.onAllNodesWithTag("segments-total").assertCountEquals(2) // prefilled from the job
        compose.onNode(hasContentDescription("周六")).assertIsOn().performClick()
        saveTop()
        compose.onNodeWithText("请至少选择一个加班的星期").assertExists()
        assertEquals(SampleData.create(), data)

        compose.onNode(hasContentDescription("周日")).performScrollTo().performClick()
        compose.onNode(hasContentDescription("周六")).performClick()
        saveTop()
        val added = data.jobs[1].overtimeRules.single()
        assertEquals(OvertimeRule(added.id, now.toLocalDate(), null, listOf(6, 7), data.jobs[1].segments, true), added)
        compose.onNodeWithText("每周六、日").assertExists()
        compose.onNodeWithText("2026.12.23 起 至今").assertExists()

        compose.onNodeWithTag("overtime-${added.id}").performScrollTo().performClick()
        compose.onNodeWithText("编辑加班规则").assertIsDisplayed()
        compose.onNode(hasText("跳过法定节假日") and hasClickAction() and isToggleable()).performScrollTo().performClick()
        saveTop()
        assertEquals(added.copy(skipHolidays = false), data.jobs[1].overtimeRules.single())
        compose.onNodeWithText("法定节假日也加班").assertExists()

        clickText("停止加班")
        compose.onNodeWithText("加班的最后一天").assertIsDisplayed()
        saveTop()
        assertEquals(now.toLocalDate(), data.jobs[1].overtimeRules.single().endDate)
        compose.onNodeWithText("2026.12.23 - 2026.12.23").assertExists()
        compose.onNodeWithText("停止加班").assertDoesNotExist()

        // Saving the form underneath keeps the rule that was edited on top of it.
        saveTop()
        assertEquals(1, data.jobs[1].overtimeRules.size)

        clickText("编辑")
        compose.onNodeWithTag("overtime-${added.id}").performScrollTo().performClick()
        compose.onNodeWithText("删除").performScrollTo().performClick()
        clickText("确认删除")
        assertEquals(SampleData.create(), data)
    }

    @Test
    @Config(qualifiers = "w411dp-h1100dp-xhdpi")
    fun `overtime rule list and editor`() {
        launch(SampleData.withSaturdays())
        viewModel.open(Sheet.JobForm(SampleData.B))
        compose.onNodeWithText("每周六").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("2026.05.09 起 至今").assertIsDisplayed()
        compose.onNodeWithText("09:00-12:00 · 13:00-18:00").assertIsDisplayed()
        compose.onNodeWithText("跳过法定节假日").assertIsDisplayed()
        screenshot("38-overtime-rule-list")
        viewModel.close(Sheet.JobForm(SampleData.B))
        viewModel.open(Sheet.OvertimeForm(SampleData.B, "saturdays"))
        compose.onNodeWithText("编辑加班规则").assertIsDisplayed()
        screenshot("37-overtime-rules-editor")
    }

    @Test
    fun `calendar and summary with Saturday overtime`() {
        launch(SampleData.withSaturdays())
        clickText("日历")
        compose.onNodeWithText("本月 23 个工作日").assertIsDisplayed()
        compose.onNodeWithText("加班 4 天").assertIsDisplayed()
        compose.onNodeWithTag("month-income").assertTextEquals("月入 ¥23,000")
        compose.onNode(hasContentDescription("12月26日 周六 ¥852 加班")).assertIsDisplayed()
        compose.onNode(hasContentDescription("12月27日 周日 休")).assertIsDisplayed()
        compose.onNode(hasContentDescription("12月23日 周三 ¥852")).assertIsDisplayed()
        screenshot("40-calendar-overtime-saturday")

        clickText("录入实发")
        compose.onNodeWithTag("estimate-note").assertExists()
        compose.onNodeWithText("公积金 ¥4,000", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("amount").performTextInput("23000")
        compose.onNodeWithText("基础日薪（23 个工作日 + 加班 4 天）").assertExists()
        compose.onNodeWithTag("daily-wage").assertTextEquals("¥1,000.00") // 27,000 over 27 days
        viewModel.close(viewModel.sheets.value.single())

        clickText("汇总")
        compose.onAllNodesWithText("累计").assertCountEquals(4)
        compose.onAllNodesWithText("日薪").assertCountEquals(4)
        compose.onAllNodesWithText("时薪").assertCountEquals(4)
        compose.onAllNodesWithText("本月加班天数").assertCountEquals(0)
        compose.onNodeWithTag("total").assertTextEquals("420,500.00")
        screenshot("39-summary-overtime")
    }

    @Test
    fun `today on an overtime Saturday`() {
        now = LocalDateTime.of(2026, 12, 26, 14, 30)
        launch(SampleData.withSaturdays())
        compose.onNodeWithTag("overtime").assertTextEquals("加班日")
        compose.onNodeWithTag("status").assertTextEquals("工作中 13:00-18:00")
        compose.onNodeWithTag("earned").assertTextEquals(Money.formatNumber(23_000.0 / 27 * 4.5 / 8))
        compose.onNodeWithText("今日 8 小时").assertIsDisplayed()
        compose.onNodeWithText("23 + 4 天").assertIsDisplayed()
        compose.onNodeWithTag("rest-day").assertDoesNotExist()
        screenshot("41-today-overtime-saturday")
    }

    @Test
    fun `makeup Saturday still shows earnings`() {
        now = LocalDateTime.of(2026, 5, 9, 21, 0)
        launch()
        compose.onNodeWithText("今日已赚").assertIsDisplayed()
        compose.onNodeWithTag("earned").assertExists()
        compose.onNodeWithTag("rest-day").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp", fontScale = 1.3f)
    fun `narrow overtime day with an evening shift`() {
        val evening = SampleData.SATURDAYS.copy(
            id = "evenings", daysOfWeek = (1..5).toList(), segments = SampleData.segments("20:00-22:00"),
        )
        now = LocalDateTime.of(2026, 12, 23, 19, 30)
        launch(SampleData.withSaturdays().upsertOvertimeRule(SampleData.B, evening))
        compose.onNodeWithTag("overtime").assertTextEquals("含加班")
        compose.onNodeWithTag("status").assertTextEquals("休息中 · 20:00 继续")
        screenshot("narrow-overtime-today")
        clickText("日历")
        screenshot("narrow-overtime-calendar")
        viewModel.open(Sheet.OvertimeForm(SampleData.B, "evenings"))
        screenshot("narrow-overtime-editor")
    }

    // endregion

    // region Backup, import and clearing

    @Test
    fun `all screens without any record`() {
        launch(AppData())
        compose.onNodeWithText("还没有工作记录").assertIsDisplayed()
        compose.onNodeWithTag("earned").assertTextEquals("0.00")
        compose.onNodeWithText("导入数据").assertIsDisplayed()
        compose.onNodeWithText("添加工作").assertIsDisplayed()
        screenshot("31-empty-today")

        clickText("日历")
        compose.onNodeWithTag("month-income").assertTextEquals("还没有工作记录")
        compose.onNode(hasContentDescription("12月26日 周六 休")).assertExists()
        compose.onNode(hasContentDescription("12月23日 周三 ")).assertExists()
        compose.onAllNodesWithText("¥", substring = true).assertCountEquals(0)
        screenshot("32-empty-calendar")

        clickText("汇总")
        compose.onNodeWithTag("total").assertTextEquals("0.00")
        compose.onNodeWithText("还没有工作记录").assertIsDisplayed()
        compose.onNodeWithText("数据管理").performScrollTo().assertIsDisplayed()
        screenshot("33-empty-summary")
        SummaryFilter.entries.forEach {
            clickText(it.label)
            compose.onNodeWithTag("total").assertTextEquals("0.00")
        }

        clickText("添加工作")
        compose.onNodeWithTag("job-name").assertIsDisplayed()
    }

    @Test
    fun `first job is added from the empty today screen`() {
        launch(AppData())
        clickText("添加工作")
        compose.onNodeWithTag("job-name").performTextInput("公司C")
        compose.onNodeWithTag("base-salary").performScrollTo().performTextInput("18000")
        save()
        compose.onNodeWithText("公司C").assertExists()
        compose.onNodeWithTag("empty-card").assertDoesNotExist()
        clickText("汇总")
        compose.onNodeWithText("公司C").assertIsDisplayed()
        compose.onAllNodesWithTag("base-salary-summary-2026-12").assertCountEquals(0)
        compose.onAllNodesWithText("底薪 ¥18,000").assertCountEquals(0)
        compose.onAllNodesWithText("未录入").assertCountEquals(0)
        compose.onNode(hasText("编辑") and hasClickAction()).assertExists()
        compose.onNode(hasText("调薪") and hasClickAction()).assertExists()
        screenshot("15-summary-empty-base-salary")
    }

    @Test
    @Config(qualifiers = "w411dp-h1400dp-xhdpi")
    fun `summary shows the housing fund and the data card`() {
        launch()
        clickText("汇总")
        compose.onNodeWithText("含公积金", substring = true).assertIsDisplayed()
        val companyB = compose.onNodeWithText("公司B").fetchSemanticsNode().positionInRoot.y
        val companyA = compose.onNodeWithText("公司A").fetchSemanticsNode().positionInRoot.y
        val raise = compose.onNodeWithTag("base-salary-summary-2025-07").fetchSemanticsNode().positionInRoot.y
        val first = compose.onNodeWithTag("base-salary-summary-2025-01").fetchSemanticsNode().positionInRoot.y
        assertTrue(companyB < companyA)
        assertTrue(raise < first)
        compose.onAllNodesWithTag("base-salary-summary-2026-03").assertCountEquals(0)
        screenshot("summary-reversed")
        screenshot("summary-periods-preview")
        compose.onNodeWithText("数据管理").performScrollTo().assertIsDisplayed()
        screenshot("34-summary-synthetic-hf")
    }

    @Test
    fun `export writes the stored data to the chosen document`() {
        launch()
        val written = ByteArrayOutputStream()
        resolver.registerOutputStreamSupplier(document) { written }
        picked = document
        clickText("汇总")
        compose.onNodeWithText("导出数据").performScrollTo()
        clickText("导出数据")
        compose.onNodeWithText("数据已导出").assertExists()

        val request = requests.single()
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.action)
        assertEquals("text/plain", request.type)
        assertEquals("赚了么-备份.txt", request.getStringExtra(Intent.EXTRA_TITLE))
        assertEquals(File(folder.root, "income.json").readText(), written.toString("UTF-8"))
    }

    @Test
    fun `failed and cancelled pickers leave everything as it was`() {
        launch()
        clickText("汇总")
        compose.onNodeWithTag("data-card").performScrollTo()
        clickText("导出数据")
        clickText("导入数据")
        assertEquals(listOf(Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_OPEN_DOCUMENT), requests.map { it.action })
        assertEquals(emptyList<Sheet>(), viewModel.sheets.value)

        picked = document
        resolver.registerOutputStreamSupplier(document) { throw SecurityException() }
        resolver.registerInputStreamSupplier(document) { throw SecurityException() }
        clickText("导出数据")
        compose.onNodeWithText("导出失败，请换个位置重试").assertExists()
        clickText("导入数据")
        compose.onNodeWithText("读取文件失败，请重新选择").assertExists()
        assertEquals(SampleData.create(), data)
    }

    @Test
    fun `import shows a preview and replaces everything after confirmation`() {
        launch(AppData())
        pick(Backup.write(SampleData.create()))
        clickText("导入数据")
        assertEquals(
            listOf("text/plain", "application/json", "*/*"),
            requests.single().getStringArrayExtra(Intent.EXTRA_MIME_TYPES)!!.toList(),
        )
        listOf("2 个", "21 个月", "2 笔", "¥420,500").forEach {
            assertTrue(it, compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty())
        }
        screenshot("35-import-confirm")

        clickText("取消")
        assertEquals(AppData(), data)
        compose.onNodeWithTag("empty-card").assertExists()

        clickText("导入数据")
        clickText("确认覆盖导入")
        assertEquals(SampleData.create(), data)
        compose.onNodeWithText("数据已导入").assertExists()
        compose.onNodeWithTag("earned").assertTextEquals(Money.formatNumber(decemberDaily * 4.5 / 8))
        clickText("日历")
        compose.onNodeWithTag("month-income").assertTextEquals("月入 $decemberEstimate")
        clickText("汇总")
        compose.onNodeWithTag("total").assertTextEquals("420,500.00")
        assertEquals(SampleData.create(), reopened())
    }

    @Test
    fun `txt and json files with the same content import alike`() {
        launch(AppData())
        clickText("汇总")
        for (name in listOf("赚了么-备份.txt", "赚了么-备份.json")) {
            runBlocking { repository.update { AppData() } }
            pick(Backup.write(SampleData.create()), Uri.parse("content://documents").buildUpon().appendPath(name).build())
            compose.onNodeWithTag("data-card").performScrollTo()
            clickText("导入数据")
            clickText("确认覆盖导入")
            assertEquals(name, SampleData.create(), data)
            assertEquals(name, SampleData.create(), reopened())
        }
    }

    @Test
    fun `invalid file is explained and changes nothing`() {
        launch()
        clickText("汇总")
        pick("not json".toByteArray())
        compose.onNodeWithTag("data-card").performScrollTo()
        clickText("导入数据")
        compose.onNodeWithText("无法导入：文件内容不是有效的 JSON 文本，可能选错了文件").assertExists()
        screenshot("36-import-error-txt")
        compose.onNodeWithText("确认覆盖导入").assertDoesNotExist()
        assertEquals(SampleData.create(), data)
        assertEquals(SampleData.create(), reopened())
    }

    @Test
    fun `clearing needs a confirmation and survives a restart`() {
        launch()
        clickText("汇总")
        compose.onNodeWithText("清空数据").performScrollTo().performClick()
        clickText("取消")
        assertEquals(SampleData.create(), data)

        clickText("清空数据")
        clickText("确认清空")
        assertEquals(AppData(), data)
        compose.onNodeWithTag("total").assertTextEquals("0.00")
        assertEquals(AppData(), reopened())
    }

    /** What the next start of the app would load. */
    private fun reopened(): AppData = runBlocking {
        IncomeRepository(File(folder.root, "income.json")).apply { load() }.data.value!!
    }

    // endregion
}
