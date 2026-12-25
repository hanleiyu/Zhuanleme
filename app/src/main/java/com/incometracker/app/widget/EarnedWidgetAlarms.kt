package com.incometracker.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import com.incometracker.app.IncomeApplication
import com.incometracker.app.domain.AppData
import com.incometracker.app.domain.IncomeEngine
import kotlinx.coroutines.runBlocking
import java.time.LocalDateTime
import java.time.ZoneId

/** Explicit [AlarmManager] ticks so 今日已赚 moves without opening the app. */
object EarnedWidgetAlarms {
    private const val REQUEST = 42

    fun schedule(context: Context, now: LocalDateTime = LocalDateTime.now()) {
        val app = context.applicationContext
        val engine = IncomeEngine(data(app), now.toLocalDate())
        val next = WidgetRefreshPlan.nextRefreshAt(engine, now)
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            .coerceAtLeast(System.currentTimeMillis() + 1_000)
        val manager = app.getSystemService(AlarmManager::class.java) ?: return
        val pending = pending(app)
        if (canExact(manager)) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        app.getSystemService(AlarmManager::class.java)?.cancel(pending(app))
    }

    private fun canExact(manager: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()

    private fun pending(context: Context): PendingIntent {
        val intent = Intent(EarnedWidgetProvider.ACTION_REFRESH)
            .setComponent(ComponentName(context, EarnedWidgetProvider::class.java))
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        return PendingIntent.getBroadcast(
            context,
            REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun data(context: Context): AppData {
        val repo = (context as? IncomeApplication)?.repository ?: return AppData()
        repo.data.value?.let { return it }
        return runCatching {
            runBlocking { repo.load() }
            repo.data.value ?: AppData()
        }.getOrDefault(AppData())
    }
}
