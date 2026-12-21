package com.example.widget

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.example.R
import com.example.VigilApplication
import com.example.data.local.DeliveryMode
import com.example.data.local.TaskEntity
import com.example.util.TimeFormatters

class TodayWidgetRemoteViewsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return TodayWidgetViewsFactory(applicationContext)
    }
}

private class TodayWidgetViewsFactory(
    private val context: Context,
) : RemoteViewsService.RemoteViewsFactory {

    private var tasks: List<TaskEntity> = emptyList()

    override fun onCreate() {}

    override fun onDataSetChanged() {
        val app = context.applicationContext as VigilApplication
        tasks = app.dao.getActiveTasksBlocking().take(15)
    }

    override fun onDestroy() {
        tasks = emptyList()
    }

    override fun getCount(): Int = tasks.size

    override fun getViewAt(position: Int): RemoteViews {
        val task = tasks.getOrNull(position) ?: return RemoteViews(context.packageName, R.layout.widget_today_item)
        val views = RemoteViews(context.packageName, R.layout.widget_today_item)
        views.setTextViewText(R.id.widget_item_title, task.title)

        val meta = if (task.effectiveTriggerMillis != null) {
            TimeFormatters.formatDueSummary(task.dueTimeMillis, task.hasExactTime, task.snoozedUntilMillis)
        } else {
            "Priority: ${task.priority.label}"
        }
        views.setTextViewText(R.id.widget_item_meta, meta)

        val isAlarm = task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
        views.setViewVisibility(R.id.widget_item_badge, if (isAlarm) View.VISIBLE else View.GONE)

        val completeFillIn = Intent().apply {
            putExtra(TodayListWidgetProvider.EXTRA_TASK_ID, task.id)
            putExtra(TodayListWidgetProvider.EXTRA_OPEN_ONLY, false)
        }
        views.setOnClickFillInIntent(R.id.widget_item_check, completeFillIn)

        val openFillIn = Intent().apply {
            putExtra(TodayListWidgetProvider.EXTRA_TASK_ID, task.id)
            putExtra(TodayListWidgetProvider.EXTRA_OPEN_ONLY, true)
        }
        views.setOnClickFillInIntent(R.id.widget_item_body, openFillIn)

        return views
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = tasks.getOrNull(position)?.id ?: position.toLong()
    override fun hasStableIds(): Boolean = true
}
