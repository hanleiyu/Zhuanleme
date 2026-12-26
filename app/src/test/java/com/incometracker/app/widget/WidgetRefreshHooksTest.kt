package com.incometracker.app.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.incometracker.app.IncomeApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = IncomeApplication::class, sdk = [35])
class WidgetRefreshHooksTest {

    private val context = ApplicationProvider.getApplicationContext<IncomeApplication>()
    private val provider = EarnedWidgetProvider()

    @Before
    fun setup() {
        val config = Configuration.Builder().setExecutor(SynchronousExecutor()).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        EarnedWidgetWake.resetForTest()
        EarnedWidgetAlarms.cancel(context)
    }

    @Test
    fun `manifest exposes HyperOS refresh metadata without miuiWidget flag`() {
        val receiver = context.packageManager.getReceiverInfo(
            ComponentName(context, EarnedWidgetProvider::class.java),
            android.content.pm.PackageManager.GET_META_DATA,
        )
        assertEquals("exposure", receiver.metaData.getString("miuiWidgetRefresh"))
        assertEquals(60_000, receiver.metaData.getInt("miuiWidgetRefreshMinInterval"))
        assertFalse(receiver.metaData.containsKey("miuiWidget"))
    }

    @Test
    fun `provider resolves HyperOS boot unlock and exact-alarm broadcasts`() {
        listOf(
            EarnedWidgetProvider.ACTION_MIUI_UPDATE,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            Intent.ACTION_USER_UNLOCKED,
            EarnedWidgetProvider.ACTION_QUICKBOOT,
        ).forEach { action ->
            val found = context.packageManager.queryBroadcastReceivers(
                Intent(action).setPackage(context.packageName),
                0,
            )
            assertTrue(
                action,
                found.any { it.activityInfo.name == EarnedWidgetProvider::class.java.name },
            )
        }
    }

    @Test
    fun `miui APPWIDGET_UPDATE re-arms the alarm chain`() {
        deliver(EarnedWidgetProvider.ACTION_MIUI_UPDATE)
        assertTrue(scheduledAlarms().isNotEmpty())
        assertWorkEnqueued()
    }

    @Test
    fun `exact alarm permission change re-arms alarms and WorkManager`() {
        deliver(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
        assertTrue(scheduledAlarms().isNotEmpty())
        assertWorkEnqueued()
    }

    @Test
    fun `USER_UNLOCKED re-arms the alarm chain`() {
        deliver(Intent.ACTION_USER_UNLOCKED)
        assertTrue(scheduledAlarms().isNotEmpty())
        assertWorkEnqueued()
    }

    @Test
    fun `QUICKBOOT_POWERON re-arms the alarm chain`() {
        deliver(EarnedWidgetProvider.ACTION_QUICKBOOT)
        assertTrue(scheduledAlarms().isNotEmpty())
        assertWorkEnqueued()
    }

    @Test
    fun `screen-on and unlock are throttled to 30 seconds when a widget is pinned`() {
        pinWidget()
        assertTrue(EarnedWidgetWake.onInteractive(context, 1_000L))
        assertFalse(EarnedWidgetWake.onInteractive(context, 1_000L + 29_999L))
        assertTrue(EarnedWidgetWake.onInteractive(context, 1_000L + 30_000L))
        assertEquals(1_000L + 30_000L, EarnedWidgetWake.lastWakeMs)
    }

    @Test
    fun `screen-on does nothing when no widget is pinned`() {
        assertFalse(EarnedWidgetRefresh.hasWidgets(context))
        assertFalse(EarnedWidgetWake.onInteractive(context, 5_000L))
        assertEquals(0L, EarnedWidgetWake.lastWakeMs)
    }

    @Test
    fun `exact alarm settings intent uses the package URI`() {
        val intent = WidgetBackgroundAccess.exactAlarmSettings(context)
        assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, intent.action)
        assertEquals("package:${context.packageName}", intent.data.toString())
        val battery = WidgetBackgroundAccess.batterySettings(context)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, battery.action)
        assertEquals("package:${context.packageName}", battery.data.toString())
    }

    private fun deliver(action: String) {
        provider.onReceive(context, Intent(action))
    }

    private fun scheduledAlarms() =
        shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms

    private fun assertWorkEnqueued() {
        val work = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(EarnedWidgetScheduler.WORK_NAME).get()
        assertTrue(work.isNotEmpty())
        assertTrue(work.any { !it.state.isFinished })
    }

    private fun pinWidget() {
        val manager = AppWidgetManager.getInstance(context)
        val component = ComponentName(context, EarnedWidgetProvider::class.java)
        shadowOf(manager).addBoundWidget(1, android.appwidget.AppWidgetProviderInfo().also { info ->
            info.provider = component
        })
    }
}
