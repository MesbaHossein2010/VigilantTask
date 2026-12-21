package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.VigilApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TodayListWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val app = context.applicationContext as VigilApplication
        CoroutineScope(Dispatchers.IO).launch {
            val count = app.dao.getActiveTasksBlocking().size
            appWidgetIds.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_today_list)

                val serviceIntent = Intent(context, TodayWidgetRemoteViewsService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
                }
                @Suppress("DEPRECATION")
                views.setRemoteAdapter(R.id.widget_task_list, serviceIntent)
                views.setEmptyView(R.id.widget_task_list, R.id.widget_empty_view)
                views.setTextViewText(
                    R.id.widget_count,
                    when (count) {
                        0 -> "All caught up"
                        1 -> "1 active task"
                        else -> "$count active tasks"
                    }
                )

                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openAppPending = PendingIntent.getActivity(
                    context,
                    widgetId * 10 + 1,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(R.id.widget_header, openAppPending)

                val quickAddIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_OPEN_QUICK_ADD, true)
                }
                val quickAddPending = PendingIntent.getActivity(
                    context,
                    widgetId * 10 + 2,
                    quickAddIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(R.id.widget_add_button, quickAddPending)

                val itemClickIntent = Intent(context, TodayListWidgetProvider::class.java).apply {
                    action = ACTION_TOGGLE_TASK
                }
                val itemClickPending = PendingIntent.getBroadcast(
                    context,
                    widgetId * 10 + 3,
                    itemClickIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                views.setPendingIntentTemplate(R.id.widget_task_list, itemClickPending)

                appWidgetManager.updateAppWidget(widgetId, views)
                @Suppress("DEPRECATION")
                appWidgetManager.notifyAppWidgetViewDataChanged(widgetId, R.id.widget_task_list)
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_TASK) {
            val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
            val openOnly = intent.getBooleanExtra(EXTRA_OPEN_ONLY, false)
            if (taskId <= 0L) return

            if (openOnly) {
                val launch = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("extra_task_id", taskId)
                }
                context.startActivity(launch)
            } else {
                val pending = goAsync()
                val app = context.applicationContext as VigilApplication
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        app.repository.completeTask(taskId, completed = true)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_TASK = "com.example.widget.ACTION_TOGGLE_TASK"
        const val EXTRA_TASK_ID = "extra_widget_task_id"
        const val EXTRA_OPEN_ONLY = "extra_widget_open_only"
        const val EXTRA_OPEN_QUICK_ADD = "extra_open_quick_add"
    }
}
