package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.example.R
import com.example.VigilApplication
import com.example.data.local.DeliveryMode
import com.example.data.local.SubtaskEntity
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.VigilSoundCatalog
import com.example.util.TimeFormatters
import kotlinx.coroutines.runBlocking

class TodayWidgetRemoteViewsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        return TodayWidgetViewsFactory(applicationContext, widgetId)
    }
}

private class TodayWidgetViewsFactory(
    private val context: Context,
    private val appWidgetId: Int,
) : RemoteViewsService.RemoteViewsFactory {

    private var tasks: List<TaskEntity> = emptyList()
    private var listsById: Map<Long, TaskListEntity> = emptyMap()
    private var subtasksByTask: Map<Long, List<SubtaskEntity>> = emptyMap()
    private var config: WidgetConfig = WidgetConfig(appWidgetId)
    private var palette: ResolvedWidgetPalette? = null
    private var sizeTier: WidgetSizeTier = WidgetSizeTier.STANDARD

    override fun onCreate() {}

    override fun onDataSetChanged() {
        val app = context.applicationContext as VigilApplication
        config = WidgetConfigStore.load(context, appWidgetId)
        palette = WidgetPaletteResolver.resolve(context, config)
        sizeTier = WidgetConfigStore.loadSizeTier(context, appWidgetId)

        runBlocking {
            listsById = app.dao.getAllListsSync().associateBy { it.id }
            subtasksByTask = app.dao.getAllSubtasksSync().groupBy { it.taskId }
        }

        tasks = app.dao.getActiveTasksBlocking().filter { t ->
            val listMatch = config.selectedListIds.isEmpty() || config.selectedListIds.contains(t.listId)
            val alarmMatch = !config.showOnlyAlarms || t.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
            listMatch && alarmMatch
        }.take(25)
    }

    override fun onDestroy() {
        tasks = emptyList()
    }

    override fun getCount(): Int = tasks.size

    override fun getViewAt(position: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_today_item)
        val task = tasks.getOrNull(position) ?: return views
        val p = palette ?: WidgetPaletteResolver.resolve(context, config)
        val list = listsById[task.listId]
        val subs = subtasksByTask[task.id].orEmpty()

        // Dynamic rounded card background honoring widget opacity & app palette
        val cardBmp = WidgetPaletteResolver.createRoundedRectBitmap(
            fillColor = p.cardBgWithAlpha,
            cornerRadiusPx = 22f,
            strokeWidthPx = 0f,
            widthPx = 200,
            heightPx = 80,
        )
        views.setImageViewBitmap(R.id.widget_item_bg_img, cardBmp)

        // Priority edge bar color
        val stripColor = when (task.priority) {
            TaskPriority.CRITICAL -> p.critical
            TaskPriority.HIGH -> p.accent
            TaskPriority.MEDIUM -> 0xFFFFB547.toInt()
            TaskPriority.LOW -> p.success
        }
        val stripBmp = WidgetPaletteResolver.createRoundedRectBitmap(
            fillColor = stripColor,
            cornerRadiusPx = 4f,
            strokeWidthPx = 0f,
            widthPx = 16,
            heightPx = 80,
        )
        views.setImageViewBitmap(R.id.widget_item_strip, stripBmp)
        views.setInt(R.id.widget_item_check, "setColorFilter", stripColor)

        // Title
        views.setTextViewText(R.id.widget_item_title, task.title)
        views.setTextColor(R.id.widget_item_title, p.textPrimary)
        views.setTextColor(R.id.widget_item_notes, p.textSecondary)
        views.setTextColor(R.id.widget_item_meta, p.textSecondary)
        views.setTextColor(R.id.widget_item_list_tag, list?.colorHex?.toInt() ?: p.textSecondary)
        views.setTextColor(R.id.widget_item_extra, p.success)
        views.setTextColor(R.id.widget_item_badge, p.accent)

        // Responsive data density by widget size tier
        when (sizeTier) {
            WidgetSizeTier.COMPACT -> {
                views.setViewVisibility(R.id.widget_item_list_tag, View.GONE)
                views.setViewVisibility(R.id.widget_item_notes, View.GONE)
                views.setViewVisibility(R.id.widget_item_extra, View.GONE)
                views.setViewVisibility(R.id.widget_item_badge, View.GONE)

                val compactMeta = task.effectiveTriggerMillis?.let { TimeFormatters.formatClockTime(it) }
                    ?: task.priority.label
                views.setTextViewText(R.id.widget_item_meta, compactMeta)
            }

            WidgetSizeTier.STANDARD -> {
                if (config.showListTag && list != null) {
                    views.setViewVisibility(R.id.widget_item_list_tag, View.VISIBLE)
                    views.setTextViewText(R.id.widget_item_list_tag, list.name.uppercase())
                } else {
                    views.setViewVisibility(R.id.widget_item_list_tag, View.GONE)
                }

                views.setViewVisibility(R.id.widget_item_notes, View.GONE)
                views.setViewVisibility(R.id.widget_item_extra, View.GONE)

                val parts = mutableListOf<String>()
                if (task.effectiveTriggerMillis != null) {
                    parts.add(TimeFormatters.formatDueSummary(task.dueTimeMillis, task.hasExactTime, task.snoozedUntilMillis))
                }
                if (config.showSubtaskCount && subs.isNotEmpty()) {
                    parts.add("${subs.count { it.isCompleted }}/${subs.size} steps")
                }
                if (parts.isEmpty()) parts.add("Priority: ${task.priority.label}")
                views.setTextViewText(R.id.widget_item_meta, parts.joinToString(" · "))

                val isAlarm = task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
                views.setViewVisibility(R.id.widget_item_badge, if (isAlarm) View.VISIBLE else View.GONE)
            }

            WidgetSizeTier.EXPANDED -> {
                // Full rich data view when widget is enlarged!
                if (config.showListTag && list != null) {
                    views.setViewVisibility(R.id.widget_item_list_tag, View.VISIBLE)
                    views.setTextViewText(R.id.widget_item_list_tag, "${list.name.uppercase()} · ${task.priority.label.uppercase()}")
                } else {
                    views.setViewVisibility(R.id.widget_item_list_tag, View.GONE)
                }

                if (config.showNotes && task.notes.isNotBlank()) {
                    views.setViewVisibility(R.id.widget_item_notes, View.VISIBLE)
                    views.setTextViewText(R.id.widget_item_notes, task.notes)
                } else {
                    views.setViewVisibility(R.id.widget_item_notes, View.GONE)
                }

                val metaParts = mutableListOf<String>()
                if (task.effectiveTriggerMillis != null) {
                    metaParts.add(TimeFormatters.formatDueSummary(task.dueTimeMillis, task.hasExactTime, task.snoozedUntilMillis))
                    metaParts.add(TimeFormatters.formatCountdown(task.effectiveTriggerMillis!!))
                } else {
                    metaParts.add("No due date")
                }
                if (config.showSubtaskCount && subs.isNotEmpty()) {
                    metaParts.add("${subs.count { it.isCompleted }}/${subs.size} subtasks")
                }
                views.setTextViewText(R.id.widget_item_meta, metaParts.joinToString(" · "))

                val extraParts = mutableListOf<String>()
                if (config.showPreReminders && task.preReminderMinutes.isNotEmpty()) {
                    extraParts.add("Pre: " + task.preReminderMinutes.joinToString(", ") { "${it}m" })
                }
                if (config.showSoundBadge && (task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM || task.customSoundUri != null)) {
                    extraParts.add(VigilSoundCatalog.displayLabel(task.soundKey, task.customSoundUri, task.customSoundLabel))
                }
                if (extraParts.isNotEmpty()) {
                    views.setViewVisibility(R.id.widget_item_extra, View.VISIBLE)
                    views.setTextViewText(R.id.widget_item_extra, extraParts.joinToString(" · "))
                } else {
                    views.setViewVisibility(R.id.widget_item_extra, View.GONE)
                }

                val isAlarm = task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
                views.setViewVisibility(R.id.widget_item_badge, if (isAlarm) View.VISIBLE else View.GONE)
            }
        }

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
