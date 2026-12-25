package com.incometracker.app

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import com.incometracker.app.data.IncomeRepository
import com.incometracker.app.widget.EarnedWidgetAlarms
import com.incometracker.app.widget.EarnedWidgetProvider
import com.incometracker.app.widget.EarnedWidgetUpdater
import java.io.File

class IncomeApplication : Application() {
    val repository by lazy {
        IncomeRepository(File(filesDir, "income.json")).also { repo ->
            repo.afterPersist = { EarnedWidgetUpdater.updateAll(this) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val ids = AppWidgetManager.getInstance(this)
            .getAppWidgetIds(ComponentName(this, EarnedWidgetProvider::class.java))
        if (ids.isEmpty()) return
        EarnedWidgetAlarms.schedule(this)
        EarnedWidgetUpdater.updateAll(this)
    }
}
