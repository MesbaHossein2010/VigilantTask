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
    /** Private text description for AI assistants (shape, meaning, and best task/reminder contexts). */
    val aiDescription: String,
)

object TaskIconCatalog {

    val taskIcons: List<TaskIconOption> = listOf(
        TaskIconOption(
            "work", "Work", TaskIconGroup.TASK, Icons.Rounded.Work, 0xFF3B82F6L,
            "Briefcase shape. Represents job, career, office, meetings, reports, slides, client tasks, deadlines, and professional admin.",
        ),
        TaskIconOption(
            "code", "Code", TaskIconGroup.TASK, Icons.Rounded.Code, 0xFF6366F1L,
            "Angle brackets < > shape. Represents programming, software engineering, debugging, GitHub, PR reviews, APIs, deployments, and technical dev work.",
        ),
        TaskIconOption(
            "study", "Study", TaskIconGroup.TASK, Icons.Rounded.School, 0xFF8B5CF6L,
            "Graduation cap shape. Represents school, college, university, homework, exams, quizzes, lectures, flashcards, language practice (e.g. Duolingo), and courses.",
        ),
        TaskIconOption(
            "fitness", "Fitness", TaskIconGroup.TASK, Icons.Rounded.FitnessCenter, 0xFF10B981L,
            "Dumbbell barbell shape. Represents gym, workout, lifting, running, cardio, yoga, stretching, sports practice, and physical training.",
        ),
        TaskIconOption(
            "shopping", "Shop", TaskIconGroup.TASK, Icons.Rounded.ShoppingBag, 0xFFF59E0BL,
            "Shopping bag with handle shape. Represents groceries, supermarket runs, buying items, errands, ordering online, returns, and retail pickup.",
        ),
        TaskIconOption(
            "clean", "Clean", TaskIconGroup.TASK, Icons.Rounded.CleaningServices, 0xFF06B6D4L,
            "Spray bottle / sparkle broom shape. Represents household chores, cleaning, tidying desk/room, vacuuming, dishes, laundry, trash, and organizing.",
        ),
        TaskIconOption(
            "money", "Money", TaskIconGroup.TASK, Icons.Rounded.AccountBalanceWallet, 0xFF059669L,
            "Wallet shape. Represents finances, rent, bills, invoices, banking, taxes, budgets, subscriptions, expenses, and payments.",
        ),
        TaskIconOption(
            "call", "Call", TaskIconGroup.TASK, Icons.Rounded.Call, 0xFF22C55EL,
            "Phone handset shape. Represents calling someone, phone appointments, checking in with family/friends, customer support, and voice follow-ups.",
        ),
        TaskIconOption(
            "mail", "Mail", TaskIconGroup.TASK, Icons.Rounded.Email, 0xFF0EA5E9L,
            "Envelope shape. Represents emails, inbox zero, replying to messages, sending documents/applications, letters, and digital correspondence.",
        ),
        TaskIconOption(
            "book", "Read", TaskIconGroup.TASK, Icons.Rounded.AutoStories, 0xFFD97706L,
            "Open book shape. Represents reading books/articles, journaling, writing notes, research, documentation, and quiet study reading.",
        ),
        TaskIconOption(
            "star", "Focus", TaskIconGroup.TASK, Icons.Rounded.Star, 0xFFEAB308L,
            "Five-point star shape. Represents top-priority goals, key milestones, personal highlights, deep-work focus blocks, and standout important tasks.",
        ),
        TaskIconOption(
            "bolt", "Quick", TaskIconGroup.TASK, Icons.Rounded.Bolt, 0xFFF97316L,
            "Lightning bolt shape. Represents fast 2-minute actions, quick wins, urgent pings, energy bursts, charging devices, and immediate chores.",
        ),
        TaskIconOption(
            "wrench", "Fix", TaskIconGroup.TASK, Icons.Rounded.Build, 0xFF64748BL,
            "Wrench tool shape. Represents repairs, maintenance, hardware fixes, troubleshooting, bike/car tune-ups, DIY, and system upkeep.",
        ),
        TaskIconOption(
            "heart", "Health", TaskIconGroup.TASK, Icons.Rounded.Favorite, 0xFFEF4444L,
            "Solid heart shape. Represents general health, doctor/dentist visits, mental wellness, therapy, hydration, self-care, sleep, and loved ones.",
        ),
        TaskIconOption(
            "food", "Meal", TaskIconGroup.TASK, Icons.Rounded.LocalDining, 0xFFEA580CL,
            "Fork and knife shape. Represents cooking, meal prep, dinner/lunch/breakfast, baking, nutrition, grocery dishes, and restaurant plans.",
        ),
        TaskIconOption(
            "laptop", "PC", TaskIconGroup.TASK, Icons.Rounded.Laptop, 0xFF4F46E5L,
            "Open laptop computer shape. Represents computer tasks, backups, software updates, video editing, design work, spreadsheets, and online forms.",
        ),
    )

    val reminderIcons: List<TaskIconOption> = listOf(
        TaskIconOption(
            "bell", "Bell", TaskIconGroup.REMINDER, Icons.Rounded.Notifications, 0xFF0E7C7BL,
            "Classic ringing bell shape. Represents general time alerts, announcements, simple notices, and neutral reminders when no narrower symbol fits.",
        ),
        TaskIconOption(
            "event", "Event", TaskIconGroup.REMINDER, Icons.Rounded.Event, 0xFF3B82F6L,
            "Calendar page shape. Represents scheduled events, appointments, webinars, conferences, ceremonies, bookings, and dates to remember.",
        ),
        TaskIconOption(
            "cake", "Birthday", TaskIconGroup.REMINDER, Icons.Rounded.Cake, 0xFFEC4899L,
            "Birthday cake with candle shape. Represents birthdays, anniversaries, celebrations, parties, and yearly personal milestones.",
        ),
        TaskIconOption(
            "flight", "Travel", TaskIconGroup.REMINDER, Icons.Rounded.Flight, 0xFF0EA5E9L,
            "Airplane silhouette shape. Represents flights, airport departures, boarding, check-in, trips, vacations, trains, and long-distance travel.",
        ),
        TaskIconOption(
            "meds", "Meds", TaskIconGroup.REMINDER, Icons.Rounded.Medication, 0xFFEF4444L,
            "Medicine pill / prescription bottle shape. Represents taking medications, vitamins, supplements, prescriptions, and dose times.",
        ),
        TaskIconOption(
            "trophy", "Match", TaskIconGroup.REMINDER, Icons.Rounded.EmojiEvents, 0xFFF59E0BL,
            "Trophy cup shape. Represents sports matches, games, tournaments, award shows, competitions, races, and big winning moments.",
        ),
        TaskIconOption(
            "music", "Music", TaskIconGroup.REMINDER, Icons.Rounded.MusicNote, 0xFF8B5CF6L,
            "Eighth music note shape. Represents concerts, album drops, music practice, playlists, recitals, podcasts, and audio livestreams.",
        ),
        TaskIconOption(
            "movie", "Show", TaskIconGroup.REMINDER, Icons.Rounded.Movie, 0xFFD946EFL,
            "Movie clapperboard shape. Represents movies, TV show premieres, cinema tickets, streaming releases, theater, and entertainment nights.",
        ),
        TaskIconOption(
            "sun", "Morning", TaskIconGroup.REMINDER, Icons.Rounded.WbSunny, 0xFFF97316L,
            "Radiating sun shape. Represents morning routines, wake-ups, sunrise, daylight reminders, vitamin D, outdoors, and morning check-ins.",
        ),
        TaskIconOption(
            "moon", "Night", TaskIconGroup.REMINDER, Icons.Rounded.Bedtime, 0xFF6366F1L,
            "Crescent moon with stars shape. Represents bedtime, wind-down, night routines, sleep goals, quiet hours, and evening streaks/resets.",
        ),
        TaskIconOption(
            "gift", "Gift", TaskIconGroup.REMINDER, Icons.Rounded.CardGiftcard, 0xFFE11D48L,
            "Wrapped gift box with bow shape. Represents buying/giving presents, holidays, surprises, package deliveries, and special gestures.",
        ),
        TaskIconOption(
            "clock", "Check-in", TaskIconGroup.REMINDER, Icons.Rounded.Schedule, 0xFF14B8A6L,
            "Round clock face shape. Represents hourly check-ins, posture/eye breaks, stand-up reminders, timers, door opening/closing times, and sharp moments.",
        ),
        TaskIconOption(
            "umbrella", "Weather", TaskIconGroup.REMINDER, Icons.Rounded.Umbrella, 0xFF0284C7L,
            "Open umbrella shape. Represents rain forecasts, weather warnings, outdoor plans, packing gear, bringing an umbrella, and seasonal shifts.",
        ),
        TaskIconOption(
            "car", "Ride", TaskIconGroup.REMINDER, Icons.Rounded.DirectionsCar, 0xFF475569L,
            "Front-view car shape. Represents driving, commutes, pickups/drop-offs, rideshares, parking meters, road trips, and fuel/service times.",
        ),
        TaskIconOption(
            "coffee", "Break", TaskIconGroup.REMINDER, Icons.Rounded.Coffee, 0xFF92400EL,
            "Steaming coffee mug shape. Represents coffee/tea breaks, casual catch-ups, cafe meetups, pauses between work blocks, and afternoon recharge.",
        ),
        TaskIconOption(
            "globe", "Global", TaskIconGroup.REMINDER, Icons.Rounded.Public, 0xFF0D9488L,
            "Globe / Earth shape. Represents international calls, timezone conversions, world events, product launches, holidays, and news/releases.",
        ),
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

    /** Formats a Long ARGB color into "#RRGGBB" uppercase string. */
    fun toHexRgb(colorHex: Long): String = String.format("#%06X", colorHex and 0xFFFFFFL)

    /** Short symbol hint for Canvas-free RemoteViews fallback if ever needed. */
    fun shortLabel(key: String?): String = byKey(key)?.label ?: "Auto"

    val validKeysCsv: String = allIcons.joinToString(", ") { it.key }

    /**
     * Private catalog reference injected into Vigil AI system instructions so text-only
     * models (including free-tier APIs) know each icon's visual shape, meaning, best
     * contexts, and harmonious default hex color.
     */
    val aiCatalogPromptBlock: String = buildString {
        appendLine("TASK ICONS (best for actionable tasks & nagging habits):")
        taskIcons.forEach { opt ->
            appendLine("- ${opt.key} (default ${toHexRgb(opt.suggestedColorHex)}): ${opt.aiDescription}")
        }
        appendLine("REMINDER ICONS (best for pure time-based reminders):")
        reminderIcons.forEach { opt ->
            appendLine("- ${opt.key} (default ${toHexRgb(opt.suggestedColorHex)}): ${opt.aiDescription}")
        }
    }.trimEnd()
}
