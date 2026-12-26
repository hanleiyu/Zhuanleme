package com.incometracker.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat

/**
 * Screen-on / unlock recovery. HyperOS often never delivers [Intent.ACTION_BOOT_COMPLETED];
 * unlocking the phone is the next chance to rebuild the alarm chain.
 */
object EarnedWidgetWake {
    const val THROTTLE_MS = 30_000L

    @Volatile
    var lastWakeMs: Long = 0
        internal set

    fun resetForTest() {
        lastWakeMs = 0
    }

    fun onInteractive(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!EarnedWidgetRefresh.hasWidgets(context)) return false
        if (lastWakeMs != 0L && nowMs - lastWakeMs < THROTTLE_MS) return false
        lastWakeMs = nowMs
        EarnedWidgetRefresh.recover(context)
        return true
    }

    fun register(context: Context, receiver: BroadcastReceiver = Receiver()) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            context.applicationContext,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT,
                Intent.ACTION_SCREEN_ON,
                -> onInteractive(context)
            }
        }
    }
}
