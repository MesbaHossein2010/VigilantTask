package com.example.data.local

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Seeds realistic showcase Tasks, Reminders, and Nagging Tasks ONLY when the
 * gitignored local asset marker `ai_studio_preview.flag` is present in the APK.
 *
 * That way the Google AI Studio Streaming Emulator shows a populated 24-hour
 * Day Timeline, Past flap, custom icons/colors, and nagging arc bands immediately,
 * while GitHub builds and phone installs stay completely untouched and clean.
 */
object LocalPreviewSeeder {

    private const val FLAG_ASSET_NAME = "ai_studio_preview.flag"
    private const val PREFS_NAME = "vigil_local_preview"
    private const val KEY_SEEDED = "preview_seeded_v1"

    suspend fun seedIfEnabled(context: Context, dao: VigilDao) = withContext(Dispatchers.IO) {
        val hasFlag = runCatching {
            context.assets.list("")?.contains(FLAG_ASSET_NAME) == true
        }.getOrDefault(false)
        if (!hasFlag) return@withContext

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SEEDED, false)) return@withContext

        // Only populate on an empty database so we never mix with real user entries.
        if (dao.getAllTasksSync().isNotEmpty()) {
            prefs.edit().putBoolean(KEY_SEEDED, true).apply()
            return@withContext
        }

        val lists = dao.getAllListsSync()
        val defaultListId = lists.firstOrNull { it.isDefault }?.id
            ?: lists.firstOrNull()?.id
            ?: dao.insertList(
                TaskListEntity(name = "My Tasks", colorHex = 0xFF3B82F6L, isDefault = true, sortOrder = 0)
            )
        val personalListId = lists.firstOrNull { it.name.equals("Personal", ignoreCase = true) }?.id
            ?: dao.insertList(
                TaskListEntity(name = "Personal", colorHex = 0xFF10B981L, isDefault = false, sortOrder = 1)
            )
        val workListId = lists.firstOrNull { it.name.equals("Work", ignoreCase = true) }?.id
            ?: dao.insertList(
                TaskListEntity(name = "Work", colorHex = 0xFF6366F1L, isDefault = false, sortOrder = 2)
            )

        val now = System.currentTimeMillis()
        val startOfToday = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val endOfToday = startOfToday + 24L * 3_600_000L - 60_000L

        fun todayAt(hour: Int, minute: Int): Long = Calendar.getInstance().apply {
            timeInMillis = startOfToday
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        fun dayOffsetAt(days: Int, hour: Int, minute: Int): Long = Calendar.getInstance().apply {
            timeInMillis = startOfToday
            add(Calendar.DAY_OF_YEAR, days)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        // Pick evenly spread upcoming clock times later today so the ring always looks balanced
        val remainingTodayMs = (endOfToday - now).coerceAtLeast(30L * 60_000L)
        fun upcomingToday(fraction: Double): Long {
            val raw = now + (remainingTodayMs * fraction).toLong()
            val rounded = ((raw + 300_000L) / 300_000L) * 300_000L // clean 5-min marks
            return rounded.coerceIn(now + 15L * 60_000L, endOfToday - 5L * 60_000L)
        }

        // Earlier today past items (appear dimmed gray on timeline & inside Past flap)
        val pastMorningTime = minOf(todayAt(7, 30), now - 90L * 60_000L).coerceAtLeast(startOfToday + 30L * 60_000L)
        val pastEmailTime = minOf(todayAt(9, 0), now - 45L * 60_000L).coerceAtLeast(startOfToday + 60L * 60_000L)

        // 1. Passed Reminder (shared Past flap, "Passed" badge, no strike-through)
        dao.insertTask(
            TaskEntity(
                listId = personalListId,
                title = "Morning coffee & stretch",
                notes = "Start the day calmly before opening messages.",
                priorityLevel = TaskPriority.LOW.level,
                dueTimeMillis = pastMorningTime,
                hasExactTime = true,
                deliveryModeName = DeliveryMode.STANDARD.name,
                isReminder = true,
                iconKey = "coffee",
                iconColorHex = 0xFF92400EL,
                isCompleted = true,
                completedAt = pastMorningTime + 60_000L,
            )
        )

        // 2. Completed Task (shared Past flap, checked + strike-through)
        dao.insertTask(
            TaskEntity(
                listId = workListId,
                title = "Reply to Maya's email",
                notes = "Confirmed timeline feedback and next preview drop.",
                priorityLevel = TaskPriority.LOW.level,
                dueTimeMillis = pastEmailTime,
                hasExactTime = true,
                deliveryModeName = DeliveryMode.STANDARD.name,
                iconKey = "mail",
                iconColorHex = 0xFF0EA5E9L,
                isCompleted = true,
                completedAt = pastEmailTime + 120_000L,
            )
        )

        // 3. Active Nagging Task (daily streak arc band + starred halo)
        dao.insertTask(
            TaskEntity(
                listId = personalListId,
                title = "Practice Duolingo streak",
                notes = "Window resets at midnight — keep the streak alive!",
                priorityLevel = TaskPriority.MEDIUM.level,
                isStarred = true,
                deliveryModeName = DeliveryMode.PERSISTENT.name,
                recurrenceName = RecurrenceType.DAILY.name,
                isNagging = true,
                nagWindowStartMillis = (now - 2L * 3_600_000L).coerceAtLeast(startOfToday + 10L * 60_000L),
                expirationTimeMillis = todayAt(23, 59),
                nextNagAtMillis = upcomingToday(0.32),
                streakCount = 5,
                iconKey = "bolt",
                iconColorHex = 0xFFF97316L,
            )
        )

        // 4. Gentle Nagging Task
        dao.insertTask(
            TaskEntity(
                listId = personalListId,
                title = "Drink 2L water",
                notes = "Small sips across the day.",
                priorityLevel = TaskPriority.LOW.level,
                deliveryModeName = DeliveryMode.STANDARD.name,
                recurrenceName = RecurrenceType.DAILY.name,
                isNagging = true,
                nagWindowStartMillis = todayAt(8, 0).coerceAtMost(now - 30L * 60_000L).coerceAtLeast(startOfToday + 5L * 60_000L),
                expirationTimeMillis = todayAt(21, 0).coerceAtLeast(now + 2L * 3_600_000L).coerceAtMost(endOfToday),
                nextNagAtMillis = upcomingToday(0.18),
                streakCount = 3,
                iconKey = "heart",
                iconColorHex = 0xFF06B6D4L,
            )
        )

        // 5. Overdue regular Task (shows Reminders stay OUT of Overdue!)
        dao.insertTask(
            TaskEntity(
                listId = defaultListId,
                title = "Pay internet bill",
                notes = "Auto-pay wasn't enabled this month.",
                priorityLevel = TaskPriority.HIGH.level,
                dueTimeMillis = dayOffsetAt(-1, 18, 0),
                hasExactTime = true,
                deliveryModeName = DeliveryMode.STANDARD.name,
                isRenotifyOverdue = true,
                renotifyIntervalMinutes = 60,
                iconKey = "money",
                iconColorHex = 0xFF059669L,
            )
        )

        // 6. Pinned + Starred Task today with subtasks (outer outline ring + halo on timeline)
        val designId = dao.insertTask(
            TaskEntity(
                listId = workListId,
                title = "Team design review",
                notes = "Walk through the new circular timeline & Reminders.",
                priorityLevel = TaskPriority.HIGH.level,
                isStarred = true,
                dueTimeMillis = upcomingToday(0.15),
                hasExactTime = true,
                deliveryModeName = DeliveryMode.PERSISTENT.name,
                preRemindersCsv = "30,10",
                iconKey = "work",
                iconColorHex = 0xFF3B82F6L,
            )
        )
        dao.insertSubtasks(
            listOf(
                SubtaskEntity(taskId = designId, title = "Share prototype preview", isCompleted = true, sortOrder = 0),
                SubtaskEntity(taskId = designId, title = "Collect feedback on icons", isCompleted = false, sortOrder = 1),
            )
        )

        // 7. Pinned Reminder today (rounded square + outer outline ring on timeline)
        dao.insertTask(
            TaskEntity(
                listId = personalListId,
                title = "Take afternoon vitamins",
                notes = "Pure reminder — tap Got it when seen.",
                priorityLevel = TaskPriority.MEDIUM.level,
                dueTimeMillis = upcomingToday(0.38),
                hasExactTime = true,
                deliveryModeName = DeliveryMode.PERSISTENT.name,
                recurrenceName = RecurrenceType.DAILY.name,
                preRemindersCsv = "10",
                isReminder = true,
                iconKey = "meds",
                iconColorHex = 0xFFEF4444L,
            )
        )

        // 8. Standard Reminder today
        dao.insertTask(
            TaskEntity(
                listId = personalListId,
                title = "Dentist check-in",
                notes = "Arrive 10 minutes early at Suite 204.",
                priorityLevel = TaskPriority.MEDIUM.level,
                dueTimeMillis = upcomingToday(0.56),
                hasExactTime = true,
                deliveryModeName = DeliveryMode.STANDARD.name,
                preRemindersCsv = "60,15",
                isReminder = true,
                iconKey = "event",
                iconColorHex = 0xFF8B5CF6L,
            )
        )

        // 9. Critical Full-Screen Alarm Task today
        dao.insertTask(
            TaskEntity(
                listId = workListId,
                title = "Ship release notes draft",
                notes = "Final check before promoting preview build.",
                priorityLevel = TaskPriority.CRITICAL.level,
                dueTimeMillis = upcomingToday(0.74),
                hasExactTime = true,
                deliveryModeName = DeliveryMode.FULL_SCREEN_ALARM.name,
                preRemindersCsv = "30,5",
                iconKey = "code",
                iconColorHex = 0xFF6366F1L,
            )
        )

        // 10. Regular Task with subtasks today
        val shopId = dao.insertTask(
            TaskEntity(
                listId = personalListId,
                title = "Pick up groceries",
                notes = "Stop by the corner market on the way home.",
                priorityLevel = TaskPriority.MEDIUM.level,
                dueTimeMillis = upcomingToday(0.90),
                hasExactTime = true,
                deliveryModeName = DeliveryMode.STANDARD.name,
                iconKey = "shopping",
                iconColorHex = 0xFFF59E0BL,
            )
        )
        dao.insertSubtasks(
            listOf(
                SubtaskEntity(taskId = shopId, title = "Milk & oats", sortOrder = 0),
                SubtaskEntity(taskId = shopId, title = "Fresh apples", sortOrder = 1),
            )
        )

        // 11. Tomorrow Starred Reminder
        dao.insertTask(
            TaskEntity(
                listId = personalListId,
                title = "Sam's birthday",
                notes = "Send a message in the morning!",
                priorityLevel = TaskPriority.MEDIUM.level,
                isStarred = true,
                dueTimeMillis = dayOffsetAt(1, 9, 0),
                hasExactTime = true,
                deliveryModeName = DeliveryMode.STANDARD.name,
                recurrenceName = RecurrenceType.YEARLY.name,
                preRemindersCsv = "60",
                isReminder = true,
                iconKey = "cake",
                iconColorHex = 0xFFEC4899L,
            )
        )

        // 12. Tomorrow Task
        dao.insertTask(
            TaskEntity(
                listId = personalListId,
                title = "Evening gym session",
                notes = "Upper body & 20 min cardio.",
                priorityLevel = TaskPriority.MEDIUM.level,
                dueTimeMillis = dayOffsetAt(1, 18, 30),
                hasExactTime = true,
                deliveryModeName = DeliveryMode.STANDARD.name,
                recurrenceName = RecurrenceType.WEEKLY.name,
                iconKey = "fitness",
                iconColorHex = 0xFF10B981L,
            )
        )

        // 13. Upcoming Alarm Reminder
        dao.insertTask(
            TaskEntity(
                listId = defaultListId,
                title = "Flight to Sydney",
                notes = "Terminal 1 · Gate B14.",
                priorityLevel = TaskPriority.HIGH.level,
                isStarred = true,
                dueTimeMillis = dayOffsetAt(3, 14, 15),
                hasExactTime = true,
                deliveryModeName = DeliveryMode.FULL_SCREEN_ALARM.name,
                preRemindersCsv = "120,60",
                isReminder = true,
                iconKey = "flight",
                iconColorHex = 0xFF0EA5E9L,
            )
        )

        prefs.edit().putBoolean(KEY_SEEDED, true).apply()
    }
}
