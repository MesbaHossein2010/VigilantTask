package com.example.data.local

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Cake
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.LocalDining
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.vector.ImageVector

enum class TaskIconGroup {
    TASK,
    REMINDER,
}

data class TaskIconOption(
    val key: String,
    val label: String,
    val group: TaskIconGroup,
    val icon: ImageVector,
    val suggestedColorHex: Long,
)

object TaskIconCatalog {

    val taskIcons: List<TaskIconOption> = listOf(
        TaskIconOption("work", "Work", TaskIconGroup.TASK, Icons.Rounded.Work, 0xFF3B82F6L),
        TaskIconOption("code", "Code", TaskIconGroup.TASK, Icons.Rounded.Code, 0xFF6366F1L),
        TaskIconOption("study", "Study", TaskIconGroup.TASK, Icons.Rounded.School, 0xFF8B5CF6L),
        TaskIconOption("fitness", "Fitness", TaskIconGroup.TASK, Icons.Rounded.FitnessCenter, 0xFF10B981L),
        TaskIconOption("shopping", "Shop", TaskIconGroup.TASK, Icons.Rounded.ShoppingBag, 0xFFF59E0BL),
        TaskIconOption("clean", "Clean", TaskIconGroup.TASK, Icons.Rounded.CleaningServices, 0xFF06B6D4L),
        TaskIconOption("money", "Money", TaskIconGroup.TASK, Icons.Rounded.AccountBalanceWallet, 0xFF059669L),
        TaskIconOption("call", "Call", TaskIconGroup.TASK, Icons.Rounded.Call, 0xFF22C55EL),
        TaskIconOption("mail", "Mail", TaskIconGroup.TASK, Icons.Rounded.Email, 0xFF0EA5E9L),
        TaskIconOption("book", "Read", TaskIconGroup.TASK, Icons.Rounded.AutoStories, 0xFFD97706L),
        TaskIconOption("star", "Focus", TaskIconGroup.TASK, Icons.Rounded.Star, 0xFFEAB308L),
        TaskIconOption("bolt", "Quick", TaskIconGroup.TASK, Icons.Rounded.Bolt, 0xFFF97316L),
        TaskIconOption("wrench", "Fix", TaskIconGroup.TASK, Icons.Rounded.Build, 0xFF64748BL),
        TaskIconOption("heart", "Health", TaskIconGroup.TASK, Icons.Rounded.Favorite, 0xFFEF4444L),
        TaskIconOption("food", "Meal", TaskIconGroup.TASK, Icons.Rounded.LocalDining, 0xFFEA580CL),
        TaskIconOption("laptop", "PC", TaskIconGroup.TASK, Icons.Rounded.Laptop, 0xFF4F46E5L),
    )

    val reminderIcons: List<TaskIconOption> = listOf(
        TaskIconOption("bell", "Bell", TaskIconGroup.REMINDER, Icons.Rounded.Notifications, 0xFF0E7C7BL),
        TaskIconOption("event", "Event", TaskIconGroup.REMINDER, Icons.Rounded.Event, 0xFF3B82F6L),
        TaskIconOption("cake", "Birthday", TaskIconGroup.REMINDER, Icons.Rounded.Cake, 0xFFEC4899L),
        TaskIconOption("flight", "Travel", TaskIconGroup.REMINDER, Icons.Rounded.Flight, 0xFF0EA5E9L),
        TaskIconOption("meds", "Meds", TaskIconGroup.REMINDER, Icons.Rounded.Medication, 0xFFEF4444L),
        TaskIconOption("trophy", "Match", TaskIconGroup.REMINDER, Icons.Rounded.EmojiEvents, 0xFFF59E0BL),
        TaskIconOption("music", "Music", TaskIconGroup.REMINDER, Icons.Rounded.MusicNote, 0xFF8B5CF6L),
        TaskIconOption("movie", "Show", TaskIconGroup.REMINDER, Icons.Rounded.Movie, 0xFFD946EFL),
        TaskIconOption("sun", "Morning", TaskIconGroup.REMINDER, Icons.Rounded.WbSunny, 0xFFF97316L),
        TaskIconOption("moon", "Night", TaskIconGroup.REMINDER, Icons.Rounded.Bedtime, 0xFF6366F1L),
        TaskIconOption("gift", "Gift", TaskIconGroup.REMINDER, Icons.Rounded.CardGiftcard, 0xFFE11D48L),
        TaskIconOption("clock", "Check-in", TaskIconGroup.REMINDER, Icons.Rounded.Schedule, 0xFF14B8A6L),
        TaskIconOption("umbrella", "Weather", TaskIconGroup.REMINDER, Icons.Rounded.Umbrella, 0xFF0284C7L),
        TaskIconOption("car", "Ride", TaskIconGroup.REMINDER, Icons.Rounded.DirectionsCar, 0xFF475569L),
        TaskIconOption("coffee", "Break", TaskIconGroup.REMINDER, Icons.Rounded.Coffee, 0xFF92400EL),
        TaskIconOption("globe", "Global", TaskIconGroup.REMINDER, Icons.Rounded.Public, 0xFF0D9488L),
    )

    val allIcons: List<TaskIconOption> = taskIcons + reminderIcons

    val colorSwatches: List<Long> = listOf(
        0xFF0E7C7BL, // Teal
        0xFF3B82F6L, // Blue
        0xFF6366F1L, // Indigo
        0xFF8B5CF6L, // Violet
        0xFFD946EFL, // Fuchsia
        0xFFEC4899L, // Pink
        0xFFEF4444L, // Red
        0xFFF97316L, // Orange
        0xFFF59E0BL, // Amber
        0xFF10B981L, // Emerald
        0xFF06B6D4L, // Cyan
        0xFF64748BL, // Slate
    )

    fun optionsFor(isReminder: Boolean): List<TaskIconOption> =
        if (isReminder) reminderIcons + taskIcons else taskIcons + reminderIcons

    fun byKey(key: String?): TaskIconOption? {
        if (key.isNullOrBlank()) return null
        val normalized = key.trim().lowercase()
        return allIcons.firstOrNull { it.key == normalized }
    }

    fun resolveIcon(key: String?, isReminder: Boolean): ImageVector {
        byKey(key)?.let { return it.icon }
        return if (isReminder) Icons.Rounded.Notifications else Icons.Rounded.Star
    }

    /** Short symbol hint for Canvas-free RemoteViews fallback if ever needed. */
    fun shortLabel(key: String?): String = byKey(key)?.label ?: "Auto"

    val validKeysCsv: String = allIcons.joinToString(", ") { it.key }
}
