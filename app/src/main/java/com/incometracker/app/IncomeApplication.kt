package com.incometracker.app

import android.app.Application
import com.incometracker.app.data.IncomeRepository
import com.incometracker.app.widget.EarnedWidgetRefresh
import com.incometracker.app.widget.EarnedWidgetUpdater
import com.incometracker.app.widget.EarnedWidgetWake
import java.io.File

class IncomeApplication : Application() {
    val repository by lazy {
        IncomeRepository(File(filesDir, "income.json")).also { repo ->
            repo.afterPersist = { EarnedWidgetUpdater.updateAll(this) }
        }
    }

    private val wakeReceiver = EarnedWidgetWake.Receiver()

    override fun onCreate() {
        super.onCreate()
        EarnedWidgetWake.register(this, wakeReceiver)
        EarnedWidgetRefresh.recoverIfPinned(this, replaceWork = true)
    }
}
