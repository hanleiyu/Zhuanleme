package com.incometracker.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

/** Re-arms widget RemoteViews, the exact-alarm chain, and WorkManager. */
object EarnedWidgetRefresh {

    fun hasWidgets(context: Context): Boolean {
        val app = context.applicationContext
        val ids = AppWidgetManager.getInstance(app)
            .getAppWidgetIds(ComponentName(app, EarnedWidgetProvider::class.java))
        return ids.isNotEmpty()
    }

    fun recover(context: Context, replaceWork: Boolean = false) {
        EarnedWidgetUpdater.updateAll(context)
        EarnedWidgetScheduler.ensure(context, replace = replaceWork)
        EarnedWidgetAlarms.schedule(context)
    }

    fun recoverIfPinned(context: Context, replaceWork: Boolean = false) {
        if (!hasWidgets(context)) return
        recover(context, replaceWork)
    }
}
