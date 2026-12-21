package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.VigilApplication
import com.example.data.local.DeliveryMode
import com.example.data.local.VigilSoundCatalog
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

    companion object {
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
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 70)
            val tier = WidgetSizeTier.fromDimensions(minW, minH, isNextAlarm = true)

            val listsById = app.dao.getAllListsSync().associateBy { it.id }
            val nextAlarm = app.dao.getActiveTasksBlocking().firstOrNull { t ->
                val listMatch = config.selectedListIds.isEmpty() || config.selectedListIds.contains(t.listId)
                listMatch && t.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM && t.effectiveTriggerMillis != null
            }

            val layoutId = when (tier) {
                WidgetSizeTier.COMPACT -> R.layout.widget_next_alarm_compact
                WidgetSizeTier.STANDARD -> R.layout.widget_next_alarm
                WidgetSizeTier.EXPANDED -> R.layout.widget_next_alarm_expanded
            }
            val views = RemoteViews(context.packageName, layoutId)

            val bgBmp = WidgetPaletteResolver.createWidgetBackgroundBitmap(
                context = context,
                fillColor = palette.bgWithAlpha,
                strokeColor = palette.borderWithAlpha,
                shape = config.cornerShape,
                cornerRadiusDp = config.cornerRadiusDp,
                widthDp = minW,
                heightDp = minH,
            )
            views.setImageViewBitmap(R.id.widget_next_bg_img, bgBmp)
            val density = context.resources.displayMetrics.density
            val safePadPx = (WidgetPaletteResolver.computeSafeInnerPaddingDp(
                config,
                isCompact = tier == WidgetSizeTier.COMPACT,
            ) * density).toInt()
            val vPadPx = if (tier == WidgetSizeTier.STANDARD) (safePadPx * 0.72f).toInt().coerceAtLeast((8 * density).toInt()) else safePadPx
            views.setViewPadding(R.id.widget_next_content_container, safePadPx, vPadPx, safePadPx, vPadPx)
            views.setInt(R.id.widget_next_icon, "setColorFilter", palette.accent)
            views.setTextColor(R.id.widget_next_title, palette.textPrimary)
            views.setTextColor(R.id.widget_next_time, palette.textSecondary)

            if (tier != WidgetSizeTier.COMPACT) {
                val addBg = WidgetPaletteResolver.createCircleBitmap(palette.accent)
                views.setImageViewBitmap(R.id.widget_next_add_bg, addBg)
                views.setTextColor(R.id.widget_next_label, palette.accent)
                views.setTextColor(R.id.widget_next_extra, palette.textSecondary)
            }

            if (tier == WidgetSizeTier.EXPANDED) {
                views.setTextColor(R.id.widget_next_clock, palette.textPrimary)
                views.setInt(R.id.widget_next_config, "setColorFilter", palette.textSecondary)
                val cfgIntent = Intent(context, WidgetConfigureActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                }
                views.setOnClickPendingIntent(
                    R.id.widget_next_config,
                    PendingIntent.getActivity(
                        context, widgetId * 20 + 3, cfgIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                )
            }

            if (nextAlarm != null && nextAlarm.effectiveTriggerMillis != null) {
                val trig = nextAlarm.effectiveTriggerMillis!!
                val listName = listsById[nextAlarm.listId]?.name ?: "Tasks"
                views.setTextViewText(R.id.widget_next_title, nextAlarm.title)
                if (tier == WidgetSizeTier.COMPACT) {
                    views.setTextViewText(R.id.widget_next_time, TimeFormatters.formatClockTime(trig))
                } else {
                    views.setTextViewText(
                        R.id.widget_next_time,
                        "${TimeFormatters.formatDueSummary(nextAlarm.dueTimeMillis, true, nextAlarm.snoozedUntilMillis)} · ${TimeFormatters.formatCountdown(trig)}",
                    )
                }
                if (tier == WidgetSizeTier.EXPANDED) {
                    views.setTextViewText(R.id.widget_next_clock, TimeFormatters.formatClockTime(trig))
                    val extras = mutableListOf<String>()
                    extras.add(listName)
                    if (config.showPreReminders && nextAlarm.preReminderMinutes.isNotEmpty()) {
                        extras.add("Pre: " + nextAlarm.preReminderMinutes.joinToString(",") { "${it}m" })
                    }
                    if (config.showSoundBadge) {
                        extras.add(VigilSoundCatalog.displayLabel(nextAlarm.soundKey, nextAlarm.customSoundUri, nextAlarm.customSoundLabel))
                    }
                    if (config.showNotes && nextAlarm.notes.isNotBlank()) {
                        extras.add(nextAlarm.notes)
                    }
                    views.setTextViewText(R.id.widget_next_extra, extras.joinToString(" · "))
                    views.setViewVisibility(R.id.widget_next_extra, View.VISIBLE)
                }
            } else {
                views.setTextViewText(R.id.widget_next_title, context.getString(R.string.widget_no_alarm))
                views.setTextViewText(R.id.widget_next_time, if (tier == WidgetSizeTier.COMPACT) "--:--" else context.getString(R.string.widget_tap_to_add))
                if (tier == WidgetSizeTier.EXPANDED) {
                    views.setTextViewText(R.id.widget_next_clock, "--:--")
                    views.setTextViewText(R.id.widget_next_extra, "Schedule a high-priority task with Full-Screen Alarm.")
                }
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (nextAlarm != null) putExtra("extra_task_id", nextAlarm.id)
            }
            views.setOnClickPendingIntent(
                R.id.widget_next_root,
                PendingIntent.getActivity(
                    context, widgetId * 20 + 1, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )

            if (tier != WidgetSizeTier.COMPACT) {
                val addIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(TodayListWidgetProvider.EXTRA_OPEN_QUICK_ADD, true)
                }
                views.setOnClickPendingIntent(
                    R.id.widget_next_add,
                    PendingIntent.getActivity(
                        context, widgetId * 20 + 2, addIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                )
            }

            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
