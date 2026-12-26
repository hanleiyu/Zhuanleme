package com.incometracker.app.widget

import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/** Exact-alarm and battery-unrestricted shortcuts for the data-management card. */
object WidgetBackgroundAccess {

    fun needsExactAlarm(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val manager = context.getSystemService(AlarmManager::class.java) ?: return false
        return !manager.canScheduleExactAlarms()
    }

    fun needsUnrestrictedBattery(context: Context): Boolean {
        val power = context.getSystemService(PowerManager::class.java) ?: return false
        return !power.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun exactAlarmSettings(context: Context): Intent {
        val data = packageUri(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).setData(data)
        }
        return appDetails(data)
    }

    fun batterySettings(context: Context): Intent = appDetails(packageUri(context))

    fun openExactAlarmSettings(context: Context) = open(context, exactAlarmSettings(context))

    fun openBatterySettings(context: Context) = open(context, batterySettings(context))

    private fun packageUri(context: Context): Uri = Uri.parse("package:${context.packageName}")

    private fun appDetails(data: Uri): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(data)

    private fun open(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(appDetails(packageUri(context)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
