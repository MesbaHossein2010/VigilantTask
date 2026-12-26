package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.example.R
import com.example.VigilApplication
import com.example.alarm.VigilNotificationHelper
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

private sealed interface WidgetListItem {
    data class FlapHeader(
        val title: String,
        val count: Int,
        val isOverdue: Boolean,
        val accentColor: Int,
    ) : WidgetListItem

    data class TaskItem(val task: TaskEntity) : WidgetListItem
}

private class TodayWidgetViewsFactory(
    private val context: Context,
    private val appWidgetId: Int,
) : RemoteViewsService.RemoteViewsFactory {

    private var items: List<WidgetListItem> = emptyList()
    private var listsById: Map<Long, TaskListEntity> = emptyMap()
    private var subtasksByTask: Map<Long, List<SubtaskEntity>> = emptyMap()
    private var config: WidgetConfig = WidgetConfig(appWidgetId)
    private var palette: ResolvedWidgetPalette? = null
    private var sizeTier: WidgetSizeTier = WidgetSizeTier.STANDARD
    private var activeNotifiedIds: Set<Long> = emptySet()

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

        val now = System.currentTimeMillis()
        val startOfToday = TimeFormatters.startOfTodayMillis(now)
        val endOfToday = TimeFormatters.endOfTodayMillis(now)
        val endOfTomorrow = TimeFormatters.endOfTomorrowMillis(now)
        val p = palette ?: WidgetPaletteResolver.resolve(context, config)
        activeNotifiedIds = VigilNotificationHelper.getActiveNotifiedTaskIds(context)

        val activeTasks = app.dao.getActiveTasksBlocking().filter { t ->
            val listMatch = config.selectedListIds.isEmpty() || config.selectedListIds.contains(t.listId)
            val alarmMatch = !config.showOnlyAlarms || t.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
            listMatch && alarmMatch
        }

        val overdue = activeTasks.filter {
            val trig = it.effectiveTriggerMillis
            val isNotifiedToday = it.id in activeNotifiedIds && trig != null && trig in startOfToday..endOfToday
            val expiredNag = it.isNagging && it.nagMissed
            !it.isCompleted && (expiredNag || (!it.isNagging && trig != null && trig < now && !isNotifiedToday))
        }.sortedBy { it.effectiveTriggerMillis ?: 0L }

        val today = activeTasks.filter {
            val trig = it.effectiveTriggerMillis
            val isNotifiedToday = it.id in activeNotifiedIds && trig != null && trig in startOfToday..endOfToday
            !it.isCompleted && !it.isNagging && (trig == null || trig in now..endOfToday || isNotifiedToday)
        }.sortedBy { it.effectiveTriggerMillis ?: Long.MAX_VALUE }

        val tomorrow = activeTasks.filter {
            val trig = it.effectiveTriggerMillis
            !it.isCompleted && !it.isNagging && trig != null && trig > endOfToday && trig <= endOfTomorrow
        }.sortedBy { it.effectiveTriggerMillis ?: 0L }

        val upcoming = activeTasks.filter {
            val trig = it.effectiveTriggerMillis
            !it.isCompleted && !it.isNagging && trig != null && trig > endOfTomorrow
        }.sortedBy { it.effectiveTriggerMillis ?: 0L }

        val nagging = activeTasks.filter {
            !it.isCompleted && it.isNagging && !it.nagMissed
        }.sortedByDescending { it.priorityLevel }

        val builtItems = mutableListOf<WidgetListItem>()

        if (overdue.isNotEmpty()) {
            builtItems.add(WidgetListItem.FlapHeader("OVERDUE", overdue.size, isOverdue = true, accentColor = p.critical))
            overdue.forEach { builtItems.add(WidgetListItem.TaskItem(it)) }
        }
        if (today.isNotEmpty()) {
            builtItems.add(WidgetListItem.FlapHeader("TODAY", today.size, isOverdue = false, accentColor = p.accent))
            today.forEach { builtItems.add(WidgetListItem.TaskItem(it)) }
        }
        if (nagging.isNotEmpty()) {
            builtItems.add(WidgetListItem.FlapHeader("NAGGING TASKS", nagging.size, isOverdue = false, accentColor = p.critical))
            nagging.forEach { builtItems.add(WidgetListItem.TaskItem(it)) }
        }
        if (tomorrow.isNotEmpty()) {
            builtItems.add(WidgetListItem.FlapHeader("TOMORROW", tomorrow.size, isOverdue = false, accentColor = p.textSecondary))
            tomorrow.forEach { builtItems.add(WidgetListItem.TaskItem(it)) }
        }
        if (upcoming.isNotEmpty()) {
            builtItems.add(WidgetListItem.FlapHeader("UPCOMING", upcoming.size, isOverdue = false, accentColor = p.textSecondary))
            upcoming.forEach { builtItems.add(WidgetListItem.TaskItem(it)) }
        }

        items = builtItems.take(35)
    }

    override fun onDestroy() {
        items = emptyList()
    }

    override fun getCount(): Int = items.size

    override fun getViewAt(position: Int): RemoteViews {
        val item = items.getOrNull(position) ?: return RemoteViews(context.packageName, R.layout.widget_today_item)
        val p = palette ?: WidgetPaletteResolver.resolve(context, config)

        when (item) {
            is WidgetListItem.FlapHeader -> {
                val views = RemoteViews(context.packageName, R.layout.widget_section_flap)
                views.setTextViewText(R.id.widget_flap_title, item.title)
                views.setTextColor(R.id.widget_flap_title, item.accentColor)
                views.setTextViewText(R.id.widget_flap_count, "${item.count}")
                views.setTextColor(R.id.widget_flap_count, p.textSecondary)
                return views
            }

            is WidgetListItem.TaskItem -> {
                val views = RemoteViews(context.packageName, R.layout.widget_today_item)
                val task = item.task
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

                // Nagging task progress bar (matches in-app TaskCard progress bar)
                val nowMs = System.currentTimeMillis()
                val isNagResting = task.isNagging && !task.isCompleted && !task.nagMissed &&
                    task.nagWindowStartMillis != null && task.nagWindowStartMillis > nowMs + 5_000L
                val showNagProgressBar = task.isNagging && !task.isCompleted && !task.nagMissed &&
                    !isNagResting && task.expirationTimeMillis != null
                if (showNagProgressBar) {
                    val nagProgress = TimeFormatters.nagWindowProgress(
                        nowMs,
                        task.nagWindowStartMillis,
                        task.expirationTimeMillis,
                    )
                    val nagBarColor = when {
                        nagProgress >= 0.85f -> p.critical
                        nagProgress >= 0.50f -> 0xFFFFB547.toInt()
                        else -> p.accent
                    }
                    val trackColor = if (p.isDark) 0x38FFFFFF else 0x26000000
                    val barBmp = WidgetPaletteResolver.createProgressBarBitmap(
                        progress = nagProgress,
                        trackColor = trackColor,
                        fillColor = nagBarColor,
                    )
                    views.setViewVisibility(R.id.widget_item_nag_progress, View.VISIBLE)
                    views.setImageViewBitmap(R.id.widget_item_nag_progress, barBmp)
                } else {
                    views.setViewVisibility(R.id.widget_item_nag_progress, View.GONE)
                }

                // Responsive data density by widget size tier (priority is shown via color strip only)
                when (sizeTier) {
                    WidgetSizeTier.COMPACT -> {
                        views.setViewVisibility(R.id.widget_item_list_tag, View.GONE)
                        views.setViewVisibility(R.id.widget_item_notes, View.GONE)
                        views.setViewVisibility(R.id.widget_item_extra, View.GONE)
                        views.setViewVisibility(R.id.widget_item_badge, View.GONE)

                        val compactMeta = when {
                            task.isNagging && task.nagMissed -> "Expired"
                            task.isNagging && isNagResting -> "Opens ${TimeFormatters.formatClockTime(task.nagWindowStartMillis!!)}"
                            task.isNagging && task.expirationTimeMillis != null ->
                                TimeFormatters.formatRemainingWindow(task.expirationTimeMillis, nowMs)
                            task.isNagging -> "Nagging"
                            else -> task.effectiveTriggerMillis?.let { TimeFormatters.formatClockTime(it) } ?: "Scheduled"
                        }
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
                        if (task.id in activeNotifiedIds) {
                            parts.add(if (task.deliveryMode == DeliveryMode.PERSISTENT) "Pinned" else "Notified")
                        }
                        if (task.isNagging) {
                            when {
                                task.nagMissed -> parts.add("Expired")
                                isNagResting -> parts.add("Opens ${TimeFormatters.formatDateTimeCompact(task.nagWindowStartMillis!!, nowMs)}")
                                task.expirationTimeMillis != null -> {
                                    parts.add(TimeFormatters.formatRemainingWindow(task.expirationTimeMillis, nowMs))
                                    if (task.nextNagAtMillis != null && task.nextNagAtMillis > nowMs) {
                                        parts.add("Next ${TimeFormatters.formatCountdown(task.nextNagAtMillis, nowMs)}")
                                    }
                                }
                                else -> parts.add("Open-ended")
                            }
                        } else if (task.effectiveTriggerMillis != null) {
                            parts.add(TimeFormatters.formatDueSummary(task.dueTimeMillis, task.hasExactTime, task.snoozedUntilMillis))
                        }
                        if (!task.isNagging && config.showSubtaskCount && subs.isNotEmpty()) {
                            parts.add("${subs.count { it.isCompleted }}/${subs.size} steps")
                        }
                        if (parts.isEmpty()) parts.add("Scheduled")
                        views.setTextViewText(R.id.widget_item_meta, parts.joinToString(" · "))

                        val isAlarm = task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
                        views.setViewVisibility(R.id.widget_item_badge, if (isAlarm) View.VISIBLE else View.GONE)
                    }

                    WidgetSizeTier.EXPANDED -> {
                        if (config.showListTag && list != null) {
                            views.setViewVisibility(R.id.widget_item_list_tag, View.VISIBLE)
                            views.setTextViewText(R.id.widget_item_list_tag, list.name.uppercase())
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
                        if (task.id in activeNotifiedIds) {
                            metaParts.add(if (task.deliveryMode == DeliveryMode.PERSISTENT) "Pinned in shade" else "In notifications")
                        }
                        if (task.isNagging) {
                            when {
                                task.nagMissed -> metaParts.add("Expired")
                                isNagResting -> metaParts.add("Opens ${TimeFormatters.formatDateTimeCompact(task.nagWindowStartMillis!!, nowMs)}")
                                task.expirationTimeMillis != null -> {
                                    metaParts.add(TimeFormatters.formatRemainingWindow(task.expirationTimeMillis, nowMs))
                                    if (task.nextNagAtMillis != null && task.nextNagAtMillis > nowMs) {
                                        metaParts.add("Next ${TimeFormatters.formatCountdown(task.nextNagAtMillis, nowMs)}")
                                    }
                                }
                                else -> metaParts.add("Open-ended nudge")
                            }
                            if (task.recurrence != com.example.data.local.RecurrenceType.NONE) {
                                metaParts.add(task.recurrence.label)
                                if (task.streakCount > 0) metaParts.add("${task.streakCount} streak")
                            }
                        } else if (task.effectiveTriggerMillis != null) {
                            metaParts.add(TimeFormatters.formatDueSummary(task.dueTimeMillis, task.hasExactTime, task.snoozedUntilMillis))
                            metaParts.add(TimeFormatters.formatCountdown(task.effectiveTriggerMillis!!))
                            if (task.isRenotifyOverdue) metaParts.add("Re-notify ${TimeFormatters.formatIntervalCompact(task.renotifyIntervalMinutes)}")
                        } else {
                            metaParts.add("Scheduled")
                        }
                        if (!task.isNagging && config.showSubtaskCount && subs.isNotEmpty()) {
                            metaParts.add("${subs.count { it.isCompleted }}/${subs.size} subtasks")
                        }
                        views.setTextViewText(R.id.widget_item_meta, metaParts.joinToString(" · "))

                        val extraParts = mutableListOf<String>()
                        if (!task.isNagging && config.showPreReminders && task.preReminderMinutes.isNotEmpty()) {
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
        }
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 2

    override fun getItemId(position: Int): Long {
        return when (val item = items.getOrNull(position)) {
            is WidgetListItem.FlapHeader -> item.title.hashCode().toLong()
            is WidgetListItem.TaskItem -> item.task.id
            null -> position.toLong()
        }
    }

    override fun hasStableIds(): Boolean = true
}
