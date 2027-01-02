package com.example.widget

import android.content.Context
import android.content.SharedPreferences

enum class WidgetSizeTier {
    COMPACT,
    STANDARD,
    EXPANDED;

    companion object {
        fun fromDimensions(minWidthDp: Int, minHeightDp: Int, isNextAlarm: Boolean = false): WidgetSizeTier {
            return if (isNextAlarm) {
                when {
                    minWidthDp < 200 && minHeightDp < 100 -> COMPACT
                    minWidthDp >= 310 || minHeightDp >= 115 -> EXPANDED
                    else -> STANDARD
                }
            } else {
                when {
                    minWidthDp < 200 || minHeightDp < 120 -> COMPACT
                    minWidthDp >= 310 && minHeightDp >= 200 -> EXPANDED
                    else -> STANDARD
                }
            }
        }
    }
}

enum class WidgetCornerShape(val label: String, val description: String) {
    ROUNDED("Rounded", "Smooth curved corners"),
    CHAMFER("Beveled Cut", "Crisp angled corner cuts"),
    SCALLOP("Notched", "Inverted ticket-style cuts"),
    SQUARE("Sharp", "Straight square corners");

    companion object {
        fun fromName(name: String?): WidgetCornerShape =
            entries.firstOrNull { it.name == name } ?: ROUNDED
    }
}

enum class WidgetDisplayMode(val label: String, val description: String) {
    TASKS_ONLY("Tasks", "Classic scrollable task list"),
    TIMELINE_ONLY("Timeline", "24-hour circular day clock"),
    BOTH("Both", "Timeline clock above task list");

    companion object {
        fun fromName(name: String?): WidgetDisplayMode =
            entries.firstOrNull { it.name == name } ?: TASKS_ONLY
    }
}

data class WidgetConfig(
    val appWidgetId: Int,
    val selectedListIds: Set<Long> = emptySet(), // empty = All lists
    val followAppTheme: Boolean = true,
    val customBgColor: Int = 0xFF141A24.toInt(),
    val customAccentColor: Int = 0xFFFF6B4A.toInt(),
    val opacityPercent: Int = 94, // 0..100
    val cornerShape: WidgetCornerShape = WidgetCornerShape.ROUNDED,
    val cornerRadiusDp: Int = 20, // 0..36 dp
    val showHeader: Boolean = true,
    val showNotes: Boolean = true,
    val showPreReminders: Boolean = true,
    val showSoundBadge: Boolean = true,
    val showSubtaskCount: Boolean = true,
    val showListTag: Boolean = true,
    val showOnlyAlarms: Boolean = false,
    val customTitle: String = "",
    val displayMode: WidgetDisplayMode = WidgetDisplayMode.TASKS_ONLY,
)

object WidgetConfigStore {
    private const val PREFS_NAME = "vigil_widget_configs"

    // Shared snapshot of the app's active theme settings for instant sync reads from RemoteViews
    private const val KEY_APP_THEME_MODE = "app_theme_mode"
    private const val KEY_APP_PALETTE = "app_palette"
    private const val KEY_APP_DYNAMIC_COLOR = "app_dynamic_color"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveAppThemeSnapshotIfChanged(
        context: Context,
        themeModeName: String,
        dynamicColor: Boolean,
        appPaletteName: String = "CLASSIC",
    ): Boolean {
        val sp = prefs(context)
        val prevTheme = sp.getString(KEY_APP_THEME_MODE, null)
        val prevPalette = sp.getString(KEY_APP_PALETTE, null)
        val prevDynamic = if (sp.contains(KEY_APP_DYNAMIC_COLOR)) sp.getBoolean(KEY_APP_DYNAMIC_COLOR, false) else null
        if (prevTheme == themeModeName && prevPalette == appPaletteName && prevDynamic == dynamicColor) {
            return false
        }
        sp.edit()
            .putString(KEY_APP_THEME_MODE, themeModeName)
            .putString(KEY_APP_PALETTE, appPaletteName)
            .putBoolean(KEY_APP_DYNAMIC_COLOR, dynamicColor)
            .apply()
        return true
    }

    fun saveAppThemeSnapshot(
        context: Context,
        themeModeName: String,
        dynamicColor: Boolean,
        appPaletteName: String = "CLASSIC",
    ) {
        saveAppThemeSnapshotIfChanged(context, themeModeName, dynamicColor, appPaletteName)
    }

    fun getAppThemeMode(context: Context): String =
        prefs(context).getString(KEY_APP_THEME_MODE, "SYSTEM") ?: "SYSTEM"

    fun getAppPalette(context: Context): String =
        prefs(context).getString(KEY_APP_PALETTE, "CLASSIC") ?: "CLASSIC"

    fun getAppDynamicColor(context: Context): Boolean =
        prefs(context).getBoolean(KEY_APP_DYNAMIC_COLOR, false)

    fun save(context: Context, config: WidgetConfig) {
        val p = "w_${config.appWidgetId}_"
        prefs(context).edit()
            .putString("${p}lists", config.selectedListIds.joinToString(","))
            .putBoolean("${p}follow_theme", config.followAppTheme)
            .putInt("${p}bg", config.customBgColor)
            .putInt("${p}accent", config.customAccentColor)
            .putInt("${p}opacity", config.opacityPercent.coerceIn(0, 100))
            .putString("${p}corner_shape", config.cornerShape.name)
            .putInt("${p}corner_radius", config.cornerRadiusDp.coerceIn(0, 36))
            .putBoolean("${p}show_header", config.showHeader)
            .putBoolean("${p}show_notes", config.showNotes)
            .putBoolean("${p}show_pre", config.showPreReminders)
            .putBoolean("${p}show_sound", config.showSoundBadge)
            .putBoolean("${p}show_subtasks", config.showSubtaskCount)
            .putBoolean("${p}show_list_tag", config.showListTag)
            .putBoolean("${p}only_alarms", config.showOnlyAlarms)
            .putString("${p}title", config.customTitle)
            .putString("${p}display_mode", config.displayMode.name)
            .apply()
    }

    fun load(context: Context, appWidgetId: Int): WidgetConfig {
        val sp = prefs(context)
        val p = "w_${appWidgetId}_"
        val listCsv = sp.getString("${p}lists", "") ?: ""
        val ids = listCsv.split(",")
            .mapNotNull { it.trim().toLongOrNull() }
            .toSet()

        return WidgetConfig(
            appWidgetId = appWidgetId,
            selectedListIds = ids,
            followAppTheme = sp.getBoolean("${p}follow_theme", true),
            customBgColor = sp.getInt("${p}bg", 0xFF141A24.toInt()),
            customAccentColor = sp.getInt("${p}accent", 0xFFFF6B4A.toInt()),
            opacityPercent = sp.getInt("${p}opacity", 94).coerceIn(0, 100),
            cornerShape = WidgetCornerShape.fromName(sp.getString("${p}corner_shape", WidgetCornerShape.ROUNDED.name)),
            cornerRadiusDp = sp.getInt("${p}corner_radius", 20).coerceIn(0, 36),
            showHeader = sp.getBoolean("${p}show_header", true),
            showNotes = sp.getBoolean("${p}show_notes", true),
            showPreReminders = sp.getBoolean("${p}show_pre", true),
            showSoundBadge = sp.getBoolean("${p}show_sound", true),
            showSubtaskCount = sp.getBoolean("${p}show_subtasks", true),
            showListTag = sp.getBoolean("${p}show_list_tag", true),
            showOnlyAlarms = sp.getBoolean("${p}only_alarms", false),
            customTitle = sp.getString("${p}title", "") ?: "",
            displayMode = WidgetDisplayMode.fromName(sp.getString("${p}display_mode", WidgetDisplayMode.TASKS_ONLY.name)),
        )
    }

    fun delete(context: Context, appWidgetId: Int) {
        val p = "w_${appWidgetId}_"
        val editor = prefs(context).edit()
        listOf(
            "lists", "follow_theme", "bg", "accent", "opacity",
            "corner_shape", "corner_radius",
            "show_header", "show_notes", "show_pre", "show_sound",
            "show_subtasks", "show_list_tag", "only_alarms", "title", "display_mode", "tier"
        ).forEach { editor.remove("$p$it") }
        editor.apply()
    }

    fun saveSizeTier(context: Context, appWidgetId: Int, tier: WidgetSizeTier) {
        prefs(context).edit().putString("w_${appWidgetId}_tier", tier.name).apply()
    }

    fun loadSizeTier(context: Context, appWidgetId: Int): WidgetSizeTier {
        val name = prefs(context).getString("w_${appWidgetId}_tier", WidgetSizeTier.STANDARD.name)
        return WidgetSizeTier.entries.firstOrNull { it.name == name } ?: WidgetSizeTier.STANDARD
    }
}
