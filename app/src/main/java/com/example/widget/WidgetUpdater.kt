package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.R

object WidgetUpdater {
    fun updateAllWidgets(context: Context) {
        val manager = AppWidgetManager.getInstance(context)

        val todayComponent = ComponentName(context, TodayListWidgetProvider::class.java)
        val todayIds = manager.getAppWidgetIds(todayComponent)
        if (todayIds.isNotEmpty()) {
            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(todayIds, R.id.widget_task_list)
            val intent = Intent(context, TodayListWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, todayIds)
            }
            context.sendBroadcast(intent)
        }

        val nextComponent = ComponentName(context, NextAlarmWidgetProvider::class.java)
        val nextIds = manager.getAppWidgetIds(nextComponent)
        if (nextIds.isNotEmpty()) {
            val intent = Intent(context, NextAlarmWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, nextIds)
            }
            context.sendBroadcast(intent)
        }
    }
}
