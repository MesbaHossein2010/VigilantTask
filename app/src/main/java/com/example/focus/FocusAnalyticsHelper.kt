package com.example.focus

import com.example.data.local.FocusPresetEntity
import com.example.data.local.FocusSessionRecordEntity
import java.util.Calendar
import java.util.Locale

enum class FocusStatsRange(val label: String) {
    TODAY("Today"),
    WEEK("This Week"),
    MONTH("This Month"),
}

data class FocusTopicBreakdown(
    val key: String,
    val label: String,
    val presetId: Long?,
    val colorHex: Long,
    val totalMinutes: Int,
    val sessionCount: Int,
    val completedCount: Int,
)

data class FocusRangeSummary(
    val range: FocusStatsRange,
    val totalMinutes: Int,
    val completedSessions: Int,
    val earlyExitSessions: Int,
    val breakdown: List<FocusTopicBreakdown>,
    val sessions: List<FocusSessionRecordEntity>,
)

object FocusAnalyticsHelper {

    private val fallbackPalette = listOf(
        0xFF0E7C7BL, // Teal
        0xFFD94E28L, // Terracotta
        0xFF3A5BA0L, // Indigo
        0xFFB45309L, // Amber
        0xFF6D28D9L, // Violet
        0xFF0F766EL, // Emerald
    )

    fun startOfRangeMillis(range: FocusStatsRange, nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        when (range) {
            FocusStatsRange.TODAY -> Unit
            FocusStatsRange.WEEK -> {
                // Start of calendar week (Monday if locale uses Sunday, keep consistent via Locale/firstDayOfWeek)
                cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
                if (cal.timeInMillis > nowMillis) {
                    cal.add(Calendar.WEEK_OF_YEAR, -1)
                }
            }
            FocusStatsRange.MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
            }
        }
        return cal.timeInMillis
    }

    fun summarize(
        records: List<FocusSessionRecordEntity>,
        presets: List<FocusPresetEntity>,
        range: FocusStatsRange,
        nowMillis: Long = System.currentTimeMillis(),
    ): FocusRangeSummary {
        val since = startOfRangeMillis(range, nowMillis)
        val filtered = records
            .filter { it.startedAtMillis >= since }
            .sortedByDescending { it.startedAtMillis }
        val presetColorByName = presets.associate { it.name.trim().lowercase(Locale.US) to it.colorHex }

        val grouped = filtered.groupBy { rec ->
            rec.label.trim().lowercase(Locale.US).ifBlank { "deep focus" }
        }

        val breakdown = grouped.entries.map { (normalizedKey, list) ->
            // Prefer the most recent session's display casing
            val displayLabel = list.first().label.trim().ifBlank { "Deep Focus" }
            val resolvedColor = presetColorByName[normalizedKey] ?: fallbackColorFor(displayLabel)
            val matchingPresetId = presets.firstOrNull {
                it.name.trim().equals(normalizedKey, ignoreCase = true)
            }?.id
            FocusTopicBreakdown(
                key = normalizedKey,
                label = displayLabel,
                presetId = matchingPresetId,
                colorHex = resolvedColor,
                totalMinutes = list.sumOf { it.durationMinutes },
                sessionCount = list.size,
                completedCount = list.count { it.completedNaturally },
            )
        }.sortedWith(
            compareByDescending<FocusTopicBreakdown> { it.totalMinutes }
                .thenBy { it.label.lowercase(Locale.US) }
        )

        return FocusRangeSummary(
            range = range,
            totalMinutes = filtered.sumOf { it.durationMinutes },
            completedSessions = filtered.count { it.completedNaturally },
            earlyExitSessions = filtered.count { !it.completedNaturally },
            breakdown = breakdown,
            sessions = filtered,
        )
    }

    fun formatMinutes(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        val h = safe / 60
        val m = safe % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    fun formatAiSummary(
        records: List<FocusSessionRecordEntity>,
        presets: List<FocusPresetEntity>,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        return FocusStatsRange.entries.joinToString("\n") { range ->
            val s = summarize(records, presets, range, nowMillis)
            val topics = if (s.breakdown.isEmpty()) {
                "none"
            } else {
                s.breakdown.take(10).joinToString(", ") {
                    "\"${it.label}\"=${formatMinutes(it.totalMinutes)} (${it.sessionCount}x)"
                }
            }
            "  ${range.label.uppercase(Locale.US)}: total=${formatMinutes(s.totalMinutes)} | completed=${s.completedSessions} | earlyExits=${s.earlyExitSessions} | byTopic=[$topics]"
        }
    }

    private fun fallbackColorFor(label: String): Long {
        val idx = kotlin.math.abs(label.lowercase(Locale.US).hashCode()) % fallbackPalette.size
        return fallbackPalette[idx]
    }
}
