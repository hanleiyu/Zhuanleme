package com.incometracker.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.incometracker.app.MainActivity
import com.incometracker.app.R

object EarnedWidgetViews {

    private const val OPEN_REQUEST = 0
    private const val REFRESH_REQUEST = 1
    private val REST_TEXT = 0xFFB45309.toInt()

    fun build(context: Context, state: EarnedWidgetState): RemoteViews =
        build(context, state, WidgetLayout.STANDARD)

    fun build(context: Context, state: EarnedWidgetState, layout: WidgetLayout): RemoteViews {
        val views = RemoteViews(context.packageName, layout.layoutRes)
        bind(context, views, state, layout)
        views.setOnClickPendingIntent(R.id.widget_root, openApp(context))
        if (state.restDay) {
            views.setOnClickPendingIntent(R.id.widget_rest_label, openApp(context))
        } else {
            views.setOnClickPendingIntent(R.id.widget_header, refresh(context))
            if (layout != WidgetLayout.MINI) {
                views.setOnClickPendingIntent(R.id.widget_status, refresh(context))
            }
        }
        return views
    }

    fun build(
        context: Context,
        state: EarnedWidgetState,
        manager: AppWidgetManager,
        widgetId: Int,
        options: Bundle? = null,
    ): RemoteViews {
        // Always ship the full 4-tier map on API 31+. A 1-entry map built from
        // OPTION_APPWIDGET_SIZES would lock the widget to the size it had when last updated.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return responsive(context, state)
        val bundle = options ?: manager.getAppWidgetOptions(widgetId)
        return build(context, state, WidgetLayout.fromOptions(bundle))
    }

    fun bind(context: Context, views: RemoteViews, state: EarnedWidgetState, layout: WidgetLayout) {
        if (state.restDay) {
            views.setViewVisibility(R.id.widget_content, View.GONE)
            views.setViewVisibility(R.id.widget_rest_label, View.VISIBLE)
            views.setTextViewText(R.id.widget_rest_label, state.statusText)
            views.setTextColor(R.id.widget_rest_label, REST_TEXT)
            return
        }
        views.setViewVisibility(R.id.widget_content, View.VISIBLE)
        views.setViewVisibility(R.id.widget_rest_label, View.GONE)
        views.setTextViewText(R.id.widget_amount, state.amountText)
        views.setTextViewText(R.id.widget_percent, state.percentText)
        views.setProgressBar(R.id.widget_progress, EarnedWidgetState.PROGRESS_MAX, state.progress, false)
        views.setImageViewResource(R.id.widget_dot, dot(state.pillStyle))
        if (layout != WidgetLayout.MINI) {
            val status = if (layout == WidgetLayout.SQUARE) state.shortStatusText else state.statusText
            views.setTextViewText(R.id.widget_status, status)
            views.setInt(R.id.widget_status, "setBackgroundResource", pillBackground(state.pillStyle))
            views.setTextColor(R.id.widget_status, pillText(state.pillStyle))
        }
        when (layout) {
            WidgetLayout.STANDARD -> views.setTextViewText(R.id.widget_ratio, state.progressText)
            WidgetLayout.SQUARE -> views.setTextViewText(R.id.widget_ratio, context.getString(R.string.widget_progress_label))
            WidgetLayout.WIDE, WidgetLayout.MINI -> Unit
        }
    }

    fun responsive(context: Context, state: EarnedWidgetState): RemoteViews {
        val layouts = WidgetLayout.sizeBreakpoints().mapValues { (_, layout) ->
            build(context, state, layout)
        }
        return RemoteViews(layouts)
    }

    private fun pillBackground(style: WidgetPillStyle): Int = when (style) {
        WidgetPillStyle.WORKING -> R.drawable.widget_pill_working
        WidgetPillStyle.REST -> R.drawable.widget_pill_rest
        WidgetPillStyle.OVERTIME -> R.drawable.widget_pill_overtime
        WidgetPillStyle.NEUTRAL -> R.drawable.widget_pill_neutral
    }

    private fun pillText(style: WidgetPillStyle): Int = when (style) {
        WidgetPillStyle.WORKING -> 0xFF0B6E4F.toInt()
        WidgetPillStyle.REST, WidgetPillStyle.OVERTIME -> REST_TEXT
        WidgetPillStyle.NEUTRAL -> 0xFF374151.toInt()
    }

    private fun dot(style: WidgetPillStyle): Int = when (style) {
        WidgetPillStyle.WORKING, WidgetPillStyle.OVERTIME -> R.drawable.widget_dot
        WidgetPillStyle.REST -> R.drawable.widget_dot_rest
        WidgetPillStyle.NEUTRAL -> R.drawable.widget_dot_neutral
    }

    private fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            OPEN_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun refresh(context: Context): PendingIntent {
        val intent = Intent(context, EarnedWidgetProvider::class.java)
            .setAction(EarnedWidgetProvider.ACTION_REFRESH)
        return PendingIntent.getBroadcast(
            context,
            REFRESH_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
