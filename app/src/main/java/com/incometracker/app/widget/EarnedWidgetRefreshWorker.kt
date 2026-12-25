package com.incometracker.app.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class EarnedWidgetRefreshWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        EarnedWidgetUpdater.updateAll(applicationContext)
        EarnedWidgetAlarms.schedule(applicationContext)
        return Result.success()
    }
}
