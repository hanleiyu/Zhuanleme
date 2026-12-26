package com.incometracker.app.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle

class EarnedWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        EarnedWidgetUpdater.updateAll(context)
        if (appWidgetIds.isNotEmpty()) {
            EarnedWidgetScheduler.ensure(context)
            EarnedWidgetAlarms.schedule(context)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        EarnedWidgetUpdater.update(context, appWidgetManager, appWidgetId, options = newOptions)
        EarnedWidgetAlarms.schedule(context)
    }

    override fun onEnabled(context: Context) {
        EarnedWidgetScheduler.ensure(context)
        EarnedWidgetAlarms.schedule(context)
        EarnedWidgetUpdater.updateAll(context)
    }

    override fun onDisabled(context: Context) {
        EarnedWidgetScheduler.cancel(context)
        EarnedWidgetAlarms.cancel(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH,
            ACTION_MIUI_UPDATE,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_USER_UNLOCKED,
            ACTION_QUICKBOOT,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            -> {
                val replaceWork = intent.action == Intent.ACTION_MY_PACKAGE_REPLACED ||
                    intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED ||
                    intent.action == Intent.ACTION_BOOT_COMPLETED ||
                    intent.action == Intent.ACTION_USER_UNLOCKED ||
                    intent.action == ACTION_QUICKBOOT
                EarnedWidgetRefresh.recover(context, replaceWork = replaceWork)
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.incometracker.app.widget.REFRESH"
        const val ACTION_MIUI_UPDATE = "miui.appwidget.action.APPWIDGET_UPDATE"
        const val ACTION_QUICKBOOT = "android.intent.action.QUICKBOOT_POWERON"

        fun refreshAll(context: Context) = EarnedWidgetUpdater.updateAll(context)
    }
}
