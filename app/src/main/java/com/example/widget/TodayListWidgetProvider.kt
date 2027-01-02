package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.VigilApplication
import com.example.data.local.DeliveryMode
import com.example.util.TimeFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TodayListWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                appWidgetIds.forEach { widgetId ->
                    updateWidgetInternal(context, appWidgetManager, widgetId)
                }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                updateWidgetInternal(context, appWidgetManager, appWidgetId)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { WidgetConfigStore.delete(context, it) }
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
                        com.example.alarm.AlarmAudioPlayer.playCompletionChimeIfEnabled(
                            context,
                            app.settingsRepository,
                        )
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

        suspend fun updateWidgetInternal(
            context: Context,
            appWidgetManager: AppWidgetManager,
            widgetId: Int,
        ) {
            val app = context.applicationContext as VigilApplication
            val config = WidgetConfigStore.load(context, widgetId)
            val palette = WidgetPaletteResolver.resolve(context, config)

            val options = appWidgetManager.getAppWidgetOptions(widgetId)
            val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 160)
            val tier = WidgetSizeTier.fromDimensions(minW, minH, isNextAlarm = false)
            WidgetConfigStore.saveSizeTier(context, widgetId, tier)

            val allLists = app.dao.getAllListsSync()
            val selectedNames = if (config.selectedListIds.isEmpty()) {
                "All Lists"
            } else {
                allLists.filter { config.selectedListIds.contains(it.id) }.joinToString(", ") { it.name }
                    .ifBlank { "All Lists" }
            }

            val tasks = app.dao.getActiveTasksBlocking().filter { t ->
                val listMatch = config.selectedListIds.isEmpty() || config.selectedListIds.contains(t.listId)
                val alarmMatch = !config.showOnlyAlarms || t.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
                listMatch && alarmMatch
            }
            val nextAlarm = tasks.firstOrNull {
                it.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM && it.effectiveTriggerMillis != null
            }

            val views = RemoteViews(context.packageName, R.layout.widget_today_list)

            // Render crisp aspect-ratio-accurate background with custom corner shape + radius
            val bgBmp = WidgetPaletteResolver.createWidgetBackgroundBitmap(
                context = context,
                fillColor = palette.bgWithAlpha,
                strokeColor = palette.borderWithAlpha,
                shape = config.cornerShape,
                cornerRadiusDp = config.cornerRadiusDp,
                widthDp = minW,
                heightDp = minH,
            )
            views.setImageViewBitmap(R.id.widget_bg_image, bgBmp)

            // Apply shape-safe inner padding so header text & buttons never poke past cut corners
            val density = context.resources.displayMetrics.density
            val safePadPx = (WidgetPaletteResolver.computeSafeInnerPaddingDp(
                config,
                isCompact = tier == WidgetSizeTier.COMPACT,
            ) * density).toInt()
            views.setViewPadding(R.id.widget_content_container, safePadPx, safePadPx, safePadPx, safePadPx)

            val addBg = WidgetPaletteResolver.createCircleBitmap(palette.accent)
            views.setImageViewBitmap(R.id.widget_add_bg_img, addBg)

            // Apply dynamic palette text colors
            views.setTextColor(R.id.widget_label, palette.accent)
            views.setTextColor(R.id.widget_count, palette.textPrimary)
            views.setTextColor(R.id.widget_next_chip, palette.textSecondary)
            views.setTextColor(R.id.widget_empty_view, palette.textSecondary)
            views.setInt(R.id.widget_config_button, "setColorFilter", palette.textSecondary)

            // Responsive header visibility & density
            val headerVis = if (config.showHeader) View.VISIBLE else View.GONE
            views.setViewVisibility(R.id.widget_header_row, headerVis)

            val titleLabel = config.customTitle.trim().takeIf { it.isNotEmpty() }
                ?: if (config.showOnlyAlarms) "ALARMS · $selectedNames" else "VIGIL · $selectedNames"
            views.setTextViewText(R.id.widget_label, titleLabel.uppercase())

            views.setTextViewText(
                R.id.widget_count,
                when {
                    tasks.isEmpty() -> "All caught up"
                    tier == WidgetSizeTier.COMPACT -> "${tasks.size} tasks"
                    tasks.size == 1 -> "1 active task"
                    else -> "${tasks.size} active tasks"
                }
            )

            // Expanded size shows extra next-alarm summary right in header
            if (tier == WidgetSizeTier.EXPANDED && nextAlarm?.effectiveTriggerMillis != null) {
                val trig = nextAlarm.effectiveTriggerMillis!!
                views.setViewVisibility(R.id.widget_next_chip, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_next_chip,
                    "Next alarm: ${nextAlarm.title} · ${TimeFormatters.formatClockTime(trig)} (${TimeFormatters.formatCountdown(trig)})"
                )
            } else {
                views.setViewVisibility(R.id.widget_next_chip, View.GONE)
            }

            // Hide config gear only on ultra-tiny compact widths so header stays clean
            views.setViewVisibility(
                R.id.widget_config_button,
                if (tier == WidgetSizeTier.COMPACT) View.GONE else View.VISIBLE
            )

            val showTimeline = config.displayMode == WidgetDisplayMode.TIMELINE_ONLY || config.displayMode == WidgetDisplayMode.BOTH
            val showTasks = config.displayMode == WidgetDisplayMode.TASKS_ONLY || config.displayMode == WidgetDisplayMode.BOTH

            if (showTimeline) {
                val timelineSizeDp = if (config.displayMode == WidgetDisplayMode.TIMELINE_ONLY) {
                    minOf(minW, minH).coerceIn(130, 280)
                } else {
                    minOf(minW - 28, 176).coerceIn(120, 176)
                }
                val timelineBmp = DayTimelineBitmapRenderer.render(
                    context = context,
                    tasks = tasks,
                    palette = palette,
                    sizeDp = timelineSizeDp,
                )
                views.setImageViewBitmap(R.id.widget_timeline_image, timelineBmp)
                views.setViewVisibility(R.id.widget_timeline_image, View.VISIBLE)
                val timelineHeightPx = (timelineSizeDp * density).toInt()
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    if (config.displayMode == WidgetDisplayMode.TIMELINE_ONLY) {
                        views.setViewLayoutHeight(R.id.widget_timeline_image, 0f, android.util.TypedValue.COMPLEX_UNIT_PX)
                        views.setViewLayoutMargin(R.id.widget_timeline_image, RemoteViews.MARGIN_BOTTOM, 0f, android.util.TypedValue.COMPLEX_UNIT_PX)
                    } else {
                        views.setViewLayoutHeight(R.id.widget_timeline_image, timelineHeightPx.toFloat(), android.util.TypedValue.COMPLEX_UNIT_PX)
                    }
                }
            } else {
                views.setViewVisibility(R.id.widget_timeline_image, View.GONE)
            }

            if (showTasks) {
                views.setViewVisibility(R.id.widget_task_list, View.VISIBLE)
                val serviceIntent = Intent(context, TodayWidgetRemoteViewsService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    // Unique URI per tier + display mode + opacity + theme forces RemoteViewsFactory re-bind cleanly
                    data = Uri.parse(
                        "vigil://widget/$widgetId/${tier.name}/${config.displayMode.name}/${config.opacityPercent}/${config.cornerShape.name}/${config.cornerRadiusDp}/${palette.bgWithAlpha}/${config.selectedListIds.joinToString("-")}/${config.showNotes}/${config.showPreReminders}/${config.showSoundBadge}/${config.showOnlyAlarms}"
                    )
                }
                @Suppress("DEPRECATION")
                views.setRemoteAdapter(R.id.widget_task_list, serviceIntent)
                views.setEmptyView(R.id.widget_task_list, R.id.widget_empty_view)
            } else {
                views.setViewVisibility(R.id.widget_task_list, View.GONE)
                views.setViewVisibility(R.id.widget_empty_view, View.GONE)
            }

            // Click intents
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPendingIntent = PendingIntent.getActivity(
                context, widgetId * 10 + 1, openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_header, openPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_timeline_image, openPendingIntent)

            val quickAddIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_QUICK_ADD, true)
            }
            views.setOnClickPendingIntent(
                R.id.widget_add_button,
                PendingIntent.getActivity(
                    context, widgetId * 10 + 2, quickAddIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )

            val configIntent = Intent(context, WidgetConfigureActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            views.setOnClickPendingIntent(
                R.id.widget_config_button,
                PendingIntent.getActivity(
                    context, widgetId * 10 + 4, configIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )

            val itemClickIntent = Intent(context, TodayListWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_TASK
            }
            views.setPendingIntentTemplate(
                R.id.widget_task_list,
                PendingIntent.getBroadcast(
                    context, widgetId * 10 + 3, itemClickIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
            )

            appWidgetManager.updateAppWidget(widgetId, views)
            @Suppress("DEPRECATION")
            appWidgetManager.notifyAppWidgetViewDataChanged(widgetId, R.id.widget_task_list)
        }
    }
}
