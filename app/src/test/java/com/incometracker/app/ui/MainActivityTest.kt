package com.incometracker.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.incometracker.app.IncomeApplication
import com.incometracker.app.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Launches the shipped activity with its real application, storage and device clock. */
@RunWith(RobolectricTestRunner::class)
@Config(application = IncomeApplication::class, qualifiers = "en-rUS-w411dp-h891dp-420dpi")
class MainActivityTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun `first launch creates empty storage and pickers are Chinese on an English device`() {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("今日已赚").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("休息日").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue("\"jobs\": []" in File(compose.activity.filesDir, "income.json").readText())

        compose.onNodeWithText("汇总").performClick()
        compose.onNode(hasText("职业") and hasClickAction()).performClick()
        compose.onNodeWithText("入职日期").performClick()
        compose.onNodeWithText("选择日期").assertIsDisplayed()
        compose.onNodeWithText("确定").performClick()
        compose.onNodeWithText("选择日期").assertDoesNotExist()
    }
}
