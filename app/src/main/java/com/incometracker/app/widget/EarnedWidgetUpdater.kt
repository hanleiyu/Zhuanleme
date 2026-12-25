package com.incometracker.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import com.incometracker.app.IncomeApplication
import com.incometracker.app.domain.AppData
import com.incometracker.app.domain.IncomeEngine
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.time.LocalDateTime

object EarnedWidgetUpdater {

    fun updateAll(context: Context, now: LocalDateTime = LocalDateTime.now()) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val ids = manager.getAppWidgetIds(ComponentName(appContext, EarnedWidgetProvider::class.java))
        if (ids.isEmpty()) return
        val snapshot = state(appContext, now)
        ids.forEach { id ->
            manager.updateAppWidget(id, EarnedWidgetViews.build(appContext, snapshot, manager, id))
        }
        EarnedWidgetAlarms.schedule(appContext, now)
    }

    fun update(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        now: LocalDateTime = LocalDateTime.now(),
        options: Bundle? = null,
    ) {
        val appContext = context.applicationContext
        manager.updateAppWidget(
            widgetId,
            EarnedWidgetViews.build(appContext, state(appContext, now), manager, widgetId, options),
        )
    }

    fun state(context: Context, now: LocalDateTime = LocalDateTime.now()): EarnedWidgetState {
        val data = data(context)
        val engine = IncomeEngine(data, now.toLocalDate())
        return EarnedWidgetState.from(engine.todaySnapshot(now), engine.jobs.isNotEmpty())
    }

    fun stateFrom(data: AppData, now: LocalDateTime): EarnedWidgetState {
        val engine = IncomeEngine(data, now.toLocalDate())
        return EarnedWidgetState.from(engine.todaySnapshot(now), engine.jobs.isNotEmpty())
    }

    private fun data(context: Context): AppData {
        val repo = (context.applicationContext as? IncomeApplication)?.repository ?: return AppData()
        repo.data.value?.let { return it }
        return try {
            runBlocking { repo.load() }
            repo.data.value ?: AppData()
        } catch (_: IOException) {
            AppData()
        }
    }
}
