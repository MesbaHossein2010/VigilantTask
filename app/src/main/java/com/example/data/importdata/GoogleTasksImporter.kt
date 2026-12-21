package com.example.data.importdata

import com.example.data.local.DeliveryMode
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Editable staging item representing a task imported from Google Tasks (via live OAuth REST API
 * or a Google Takeout `Tasks.json` export). Users assign Vigil priority, delivery mode, and
 * pre-reminders inside the app before committing items into Room and scheduling alarms.
 */
data class ImportedGoogleTaskDraft(
    val googleId: String,
    val listName: String,
    val title: String,
    val notes: String = "",
    val dueTimeMillis: Long? = null,
    val hasExactTime: Boolean = false,
    val isCompleted: Boolean = false,
    val subtasks: List<String> = emptyList(),
    val selected: Boolean = true,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val deliveryMode: DeliveryMode = DeliveryMode.PERSISTENT,
    val preReminderMinutes: List<Int> = listOf(30),
    val isDuplicate: Boolean = false,
)

data class GoogleTasksImportSummary(
    val importedCount: Int,
    val createdListCount: Int,
    val skippedCount: Int,
)

/**
 * Serverless Google Tasks importer.
 *
 * - Primary mode: Uses Android Play Services `Identity.getAuthorizationClient` with
 *   `https://www.googleapis.com/auth/tasks.readonly` and calls the Google Tasks REST v1 API
 *   directly on-device (no backend server required).
 * - Zero-setup fallback: Parses Google Takeout's `Tasks.json` file directly via Android SAF
 *   document picker so users can import immediately even before configuring an OAuth Client ID
 *   in Google Cloud Console.
 */
object GoogleTasksImporter {

    const val TASKS_READONLY_SCOPE = "https://www.googleapis.com/auth/tasks.readonly"
    const val PACKAGE_NAME = "com.aistudio.vigiltasks.qrmkzv"
    const val DEBUG_SHA1 = "95:BA:29:86:BD:B8:30:75:9A:BD:EC:A1:02:B7:8D:CA:F2:DD:29:F9"

    private const val LISTS_ENDPOINT = "https://tasks.googleapis.com/tasks/v1/users/@me/lists?maxResults=100"
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 15_000

    /**
     * Fetches all Google Task lists and incomplete tasks directly from Google Tasks API v1
     * using an OAuth 2.0 bearer access token obtained on-device.
     */
    suspend fun fetchViaAccessToken(
        accessToken: String,
        existingTasks: List<TaskWithDetails>,
    ): Result<List<ImportedGoogleTaskDraft>> = withContext(Dispatchers.IO) {
        runCatching {
            val listsJson = httpGetJson(LISTS_ENDPOINT, accessToken)
            val listsArray = listsJson.optJSONArray("items") ?: JSONArray()
            val allDrafts = mutableListOf<ImportedGoogleTaskDraft>()

            for (i in 0 until listsArray.length()) {
                val listObj = listsArray.optJSONObject(i) ?: continue
                val listId = listObj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val listTitle = listObj.optString("title").ifBlank { "Google Tasks" }
                val rawTasks = fetchAllTasksInList(listId, accessToken)
                allDrafts += buildDraftsFromRawArray(listTitle, rawTasks, includeCompleted = false)
            }

            markDuplicatesAndAutoPrioritize(allDrafts, existingTasks)
        }
    }

    /**
     * Parses a Google Takeout `Tasks.json` file (nested TaskLists → items) OR a single
     * exported task-list JSON (`kind: "tasks#tasks"`).
     */
    fun parseTakeoutJson(
        jsonText: String,
        existingTasks: List<TaskWithDetails>,
    ): Result<List<ImportedGoogleTaskDraft>> = runCatching {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) error("Selected file is empty.")
        val root = JSONObject(trimmed)
        val drafts = mutableListOf<ImportedGoogleTaskDraft>()

        val kind = root.optString("kind")
        val items = root.optJSONArray("items")
            ?: error("Could not find a valid Google Tasks 'items' array in this file.")

        if (kind == "tasks#tasks") {
            val listName = root.optString("title").ifBlank { "Google Tasks" }
            drafts += buildDraftsFromRawArray(listName, items, includeCompleted = false)
        } else {
            // Standard Google Takeout Tasks.json: kind == "tasks#taskLists"
            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val listItems = obj.optJSONArray("items")
                if (listItems != null) {
                    val listName = obj.optString("title").ifBlank { "Google Tasks" }
                    drafts += buildDraftsFromRawArray(listName, listItems, includeCompleted = false)
                } else if (obj.optString("title").isNotBlank()) {
                    // Graceful fallback if someone exported a flat array of tasks
                    val singleArr = JSONArray().put(obj)
                    drafts += buildDraftsFromRawArray("Google Tasks", singleArr, includeCompleted = false)
                }
            }
        }

        markDuplicatesAndAutoPrioritize(drafts, existingTasks)
    }

    /**
     * Applies smart default Vigil priority, delivery mode, and pre-reminders based on due urgency.
     */
    fun autoAssignPriority(draft: ImportedGoogleTaskDraft): ImportedGoogleTaskDraft {
        val due = draft.dueTimeMillis
        val now = System.currentTimeMillis()
        if (due == null) {
            return draft.copy(
                priority = TaskPriority.LOW,
                deliveryMode = DeliveryMode.STANDARD,
                preReminderMinutes = emptyList(),
            )
        }

        val endOfToday = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        val threeDaysAhead = endOfToday + 3L * 24L * 60L * 60L * 1000L

        return when {
            due <= now -> draft.copy(
                priority = TaskPriority.CRITICAL,
                deliveryMode = DeliveryMode.FULL_SCREEN_ALARM,
                preReminderMinutes = listOf(30, 15, 5),
            )
            due <= endOfToday || (draft.hasExactTime && due <= now + 24L * 60L * 60L * 1000L) -> draft.copy(
                priority = TaskPriority.HIGH,
                deliveryMode = DeliveryMode.FULL_SCREEN_ALARM,
                preReminderMinutes = listOf(30, 15, 5),
            )
            due <= threeDaysAhead -> draft.copy(
                priority = TaskPriority.MEDIUM,
                deliveryMode = DeliveryMode.PERSISTENT,
                preReminderMinutes = listOf(30),
            )
            else -> draft.copy(
                priority = TaskPriority.LOW,
                deliveryMode = DeliveryMode.STANDARD,
                preReminderMinutes = emptyList(),
            )
        }
    }

    fun applyPriorityPreset(
        draft: ImportedGoogleTaskDraft,
        priority: TaskPriority,
    ): ImportedGoogleTaskDraft {
        val mode = DeliveryMode.defaultForPriority(priority)
        val pre = when (priority) {
            TaskPriority.CRITICAL -> listOf(60, 30, 15, 5)
            TaskPriority.HIGH -> listOf(30, 15, 5)
            TaskPriority.MEDIUM -> listOf(30)
            TaskPriority.LOW -> emptyList()
        }
        return draft.copy(
            priority = priority,
            deliveryMode = mode,
            preReminderMinutes = pre,
        )
    }

    private fun markDuplicatesAndAutoPrioritize(
        rawDrafts: List<ImportedGoogleTaskDraft>,
        existingTasks: List<TaskWithDetails>,
    ): List<ImportedGoogleTaskDraft> {
        val existingTitles = existingTasks
            .filter { !it.task.isCompleted }
            .map { normalizeKey(it.task.title) }
            .toSet()

        return rawDrafts.map { draft ->
            val isDup = existingTitles.contains(normalizeKey(draft.title))
            autoAssignPriority(draft).copy(
                isDuplicate = isDup,
                selected = !isDup,
            )
        }.sortedWith(
            compareBy<ImportedGoogleTaskDraft>(
                { it.isDuplicate },
                { it.dueTimeMillis ?: Long.MAX_VALUE },
                { -it.priority.level },
                { it.title.lowercase(Locale.US) },
            )
        )
    }

    private fun normalizeKey(text: String): String =
        text.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")

    private fun buildDraftsFromRawArray(
        listName: String,
        tasksArray: JSONArray,
        includeCompleted: Boolean,
    ): List<ImportedGoogleTaskDraft> {
        data class RawTask(
            val id: String,
            val parentId: String?,
            val title: String,
            val notes: String,
            val dueMillis: Long?,
            val hasExactTime: Boolean,
            val completed: Boolean,
            val position: String,
        )

        val rawList = mutableListOf<RawTask>()
        for (i in 0 until tasksArray.length()) {
            val obj = tasksArray.optJSONObject(i) ?: continue
            val title = obj.optString("title").trim()
            if (title.isEmpty()) continue
            val status = obj.optString("status")
            val completed = status.equals("completed", ignoreCase = true) ||
                obj.has("completed") && obj.optString("completed").isNotBlank()
            if (completed && !includeCompleted) continue

            val id = obj.optString("id").ifBlank { "${listName}_${i}_${title.hashCode()}" }
            val parentId = obj.optString("parent").takeIf { it.isNotBlank() }
            val notes = obj.optString("notes").trim()
            val position = obj.optString("position")
            val parsedDue = parseRfc3339Due(obj.optString("due").takeIf { it.isNotBlank() })

            rawList += RawTask(
                id = id,
                parentId = parentId,
                title = title,
                notes = notes,
                dueMillis = parsedDue?.first,
                hasExactTime = parsedDue?.second ?: false,
                completed = completed,
                position = position,
            )
        }

        val childMap = rawList
            .filter { it.parentId != null }
            .groupBy { it.parentId!! }

        val topLevelIds = rawList.map { it.id }.toSet()

        return rawList
            .filter { it.parentId == null || !topLevelIds.contains(it.parentId) }
            .sortedBy { it.position }
            .map { task ->
                val subs = childMap[task.id]
                    .orEmpty()
                    .sortedBy { it.position }
                    .map { it.title }
                ImportedGoogleTaskDraft(
                    googleId = task.id,
                    listName = listName,
                    title = task.title,
                    notes = task.notes,
                    dueTimeMillis = task.dueMillis,
                    hasExactTime = task.hasExactTime,
                    isCompleted = task.completed,
                    subtasks = subs,
                )
            }
    }

    private fun fetchAllTasksInList(listId: String, accessToken: String): JSONArray {
        val merged = JSONArray()
        var pageToken: String? = null
        var pages = 0
        val encodedListId = URLEncoder.encode(listId, "UTF-8")

        do {
            val url = buildString {
                append("https://tasks.googleapis.com/tasks/v1/lists/")
                append(encodedListId)
                append("/tasks?showCompleted=false&showHidden=false&maxResults=100")
                if (!pageToken.isNullOrBlank()) {
                    append("&pageToken=")
                    append(URLEncoder.encode(pageToken, "UTF-8"))
                }
            }
            val json = httpGetJson(url, accessToken)
            val items = json.optJSONArray("items")
            if (items != null) {
                for (i in 0 until items.length()) {
                    merged.put(items.get(i))
                }
            }
            pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
            pages++
        } while (!pageToken.isNullOrBlank() && pages < 10)

        return merged
    }

    private fun httpGetJson(urlString: String, accessToken: String): JSONObject {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
            }.orEmpty()
            if (code !in 200..299) {
                val errMsg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull()
                error(errMsg?.takeIf { it.isNotBlank() } ?: "Google Tasks API returned HTTP $code")
            }
            JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Parses RFC-3339 timestamps returned by Google Tasks (e.g. `2026-12-22T00:00:00.000Z`).
     * Google Tasks API stores date-only due dates at midnight UTC, so those are mapped to
     * 9:00 AM local time with `hasExactTime = false` so they appear clearly on the right day
     * without waking the user at midnight.
     */
    internal fun parseRfc3339Due(raw: String?): Pair<Long, Boolean>? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
        val isMidnightUtc = cleaned.contains("T00:00:00") && cleaned.endsWith("Z")
        val normalized = cleaned
            .replace(Regex("\\.\\d+(Z|[+-]\\d{2}:\\d{2})$"), "$1")
            .let { if (it.endsWith("Z")) it.dropLast(1) + "+0000" else it }
            .replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")

        val date = listOf(
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd",
        ).firstNotNullOfOrNull { pattern ->
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                sdf.parse(normalized)
            }.getOrNull()
        } ?: return null

        if (isMidnightUtc || !cleaned.contains("T")) {
            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time = date }
            val localCal = Calendar.getInstance().apply {
                set(
                    utcCal.get(Calendar.YEAR),
                    utcCal.get(Calendar.MONTH),
                    utcCal.get(Calendar.DAY_OF_MONTH),
                    9,
                    0,
                    0,
                )
                set(Calendar.MILLISECOND, 0)
            }
            return localCal.timeInMillis to false
        }
        return date.time to true
    }
}
