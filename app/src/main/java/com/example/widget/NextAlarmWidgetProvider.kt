package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.VigilApplication
import com.example.util.TimeFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NextAlarmWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val app = context.applicationContext as VigilApplication
        CoroutineScope(Dispatchers.IO).launch {
            val nextAlarm = app.dao.getNextAlarmTaskBlocking()
            appWidgetIds.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_next_alarm)
                if (nextAlarm != null && nextAlarm.effectiveTriggerMillis != null) {
                    val trig = nextAlarm.effectiveTriggerMillis!!
                    views.setTextViewText(R.id.widget_next_title, nextAlarm.title)
                    views.setTextViewText(
                        R.id.widget_next_time,
                        "${TimeFormatters.formatDueSummary(nextAlarm.dueTimeMillis, true, nextAlarm.snoozedUntilMillis)} · ${TimeFormatters.formatCountdown(trig)}",
                    )
                } else {
                    views.setTextViewText(R.id.widget_next_title, context.getString(R.string.widget_no_alarm))
                    views.setTextViewText(R.id.widget_next_time, context.getString(R.string.widget_tap_to_add))
                }

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    if (nextAlarm != null) putExtra("extra_task_id", nextAlarm.id)
                }
                val openPending = PendingIntent.getActivity(
                    context,
                    widgetId * 20 + 1,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(R.id.widget_next_root, openPending)

                val addIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(TodayListWidgetProvider.EXTRA_OPEN_QUICK_ADD, true)
                }
                val addPending = PendingIntent.getActivity(
                    context,
                    widgetId * 20 + 2,
                    addIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(R.id.widget_next_add, addPending)

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
