package com.example.data.repository

import com.example.data.local.FocusPresetEntity
import com.example.data.local.FocusSessionRecordEntity
import com.example.data.local.SubtaskEntity
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.VigilDao
import org.json.JSONArray
import org.json.JSONObject

object TaskBackupManager {

    suspend fun exportToJson(dao: VigilDao): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val listsArr = JSONArray()
        dao.getAllListsSync().forEach { list ->
            listsArr.put(
                JSONObject().apply {
                    put("id", list.id)
                    put("name", list.name)
                    put("colorHex", list.colorHex)
                    put("iconName", list.iconName)
                    put("sortOrder", list.sortOrder)
                    put("isDefault", list.isDefault)
                    put("createdAt", list.createdAt)
                }
            )
        }
        root.put("lists", listsArr)

        val tasksArr = JSONArray()
        dao.getAllTasksSync().forEach { task ->
            tasksArr.put(
                JSONObject().apply {
                    put("id", task.id)
                    put("listId", task.listId)
                    put("title", task.title)
                    put("notes", task.notes)
                    put("priorityLevel", task.priorityLevel)
                    put("isStarred", task.isStarred)
                    put("isCompleted", task.isCompleted)
                    put("completedAt", task.completedAt ?: JSONObject.NULL)
                    put("dueTimeMillis", task.dueTimeMillis ?: JSONObject.NULL)
                    put("hasExactTime", task.hasExactTime)
                    put("deliveryModeName", task.deliveryModeName)
                    put("preRemindersCsv", task.preRemindersCsv)
                    put("soundKey", task.soundKey)
                    put("customSoundUri", task.customSoundUri ?: JSONObject.NULL)
                    put("customSoundLabel", task.customSoundLabel ?: JSONObject.NULL)
                    put("alarmVolumePercent", task.alarmVolumePercent)
                    put("customAlarmTimeoutSec", task.customAlarmTimeoutSec ?: JSONObject.NULL)
                    put("customDismissModeName", task.customDismissModeName ?: JSONObject.NULL)
                    put("recurrenceName", task.recurrenceName)
                    put("recurrenceIntervalDays", task.recurrenceIntervalDays)
                    put("isNagging", task.isNagging)
                    put("naggingMode", task.naggingMode)
                    put("expirationTimeMillis", task.expirationTimeMillis ?: JSONObject.NULL)
                    put("nagWindowStartMillis", task.nagWindowStartMillis ?: JSONObject.NULL)
                    put("nextNagAtMillis", task.nextNagAtMillis ?: JSONObject.NULL)
                    put("nagMissed", task.nagMissed)
                    put("nagTotalCount", task.nagTotalCount)
                    put("nagSimpleEnd", task.nagSimpleEnd)
                    put("nagPinnedEnd", task.nagPinnedEnd)
                    put("nagNextIndex", task.nagNextIndex)
                    put("customNagScheduleJson", task.customNagScheduleJson)
                    put("streakCount", task.streakCount)
                    put("lastStreakDateKey", task.lastStreakDateKey)
                    put("isRenotifyOverdue", task.isRenotifyOverdue)
                    put("renotifyIntervalMinutes", task.renotifyIntervalMinutes)
                    put("snoozedUntilMillis", task.snoozedUntilMillis ?: JSONObject.NULL)
                    put("snoozeCount", task.snoozeCount)
                    put("isReminder", task.isReminder)
                    put("iconKey", task.iconKey)
                    put("iconColorHex", task.iconColorHex ?: JSONObject.NULL)
                    put("createdAt", task.createdAt)
                    put("updatedAt", task.updatedAt)
                }
            )
        }
        root.put("tasks", tasksArr)

        val subtasksArr = JSONArray()
        dao.getAllSubtasksSync().forEach { sub ->
            subtasksArr.put(
                JSONObject().apply {
                    put("id", sub.id)
                    put("taskId", sub.taskId)
                    put("title", sub.title)
                    put("isCompleted", sub.isCompleted)
                    put("sortOrder", sub.sortOrder)
                }
            )
        }
        root.put("subtasks", subtasksArr)

        val focusPresetsArr = JSONArray()
        dao.getFocusPresetsSync().forEach { p ->
            focusPresetsArr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("colorHex", p.colorHex)
                    put("durationMinutes", p.durationMinutes)
                    put("focusModeName", p.focusModeName)
                    put("blockedPackagesCsv", p.blockedPackagesCsv)
                    put("blockSettingsDuringFocus", p.blockSettingsDuringFocus)
                    put("challengeTypeName", p.challengeTypeName)
                    put("stepTarget", p.stepTarget)
                    put("mathProblemCount", p.mathProblemCount)
                    put("mathDifficultyName", p.mathDifficultyName)
                    put("photoCountTarget", p.photoCountTarget)
                    put("photoMinBrightnessPct", p.photoMinBrightnessPct)
                    put("photoMinDetailPct", p.photoMinDetailPct)
                    put("pledgeSentenceCount", p.pledgeSentenceCount)
                    put("customPledgeText", p.customPledgeText)
                    put("strictPledgeResetOnTypo", p.strictPledgeResetOnTypo)
                    put("pinScreen", p.pinScreen)
                    put("strictGuard", p.strictGuard)
                    put("createdAt", p.createdAt)
                    put("updatedAt", p.updatedAt)
                }
            )
        }
        root.put("focusPresets", focusPresetsArr)

        val focusSessionsArr = JSONArray()
        dao.getAllFocusSessionRecordsSync().forEach { s ->
            focusSessionsArr.put(
                JSONObject().apply {
                    put("presetId", s.presetId ?: JSONObject.NULL)
                    put("label", s.label)
                    put("durationMinutes", s.durationMinutes)
                    put("plannedMinutes", s.plannedMinutes)
                    put("completedNaturally", s.completedNaturally)
                    put("focusModeName", s.focusModeName)
                    put("challengeTypeName", s.challengeTypeName)
                    put("startedAtMillis", s.startedAtMillis)
                    put("endedAtMillis", s.endedAtMillis)
                }
            )
        }
        root.put("focusSessions", focusSessionsArr)

        return root.toString(2)
    }

    suspend fun importFromJson(dao: VigilDao, json: String): Result<Int> = runCatching {
        val root = JSONObject(json)
        val listsArr = root.optJSONArray("lists") ?: JSONArray()
        val tasksArr = root.optJSONArray("tasks") ?: JSONArray()
        val subtasksArr = root.optJSONArray("subtasks") ?: JSONArray()

        val listIdMap = mutableMapOf<Long, Long>()
        val existingLists = dao.getAllListsSync()

        for (i in 0 until listsArr.length()) {
            val obj = listsArr.getJSONObject(i)
            val oldId = obj.getLong("id")
            val name = obj.getString("name")
            val match = existingLists.firstOrNull { it.name.equals(name, ignoreCase = true) }
            val newId = match?.id ?: dao.insertList(
                TaskListEntity(
                    name = name,
                    colorHex = obj.optLong("colorHex", 0xFF14213DL),
                    iconName = obj.optString("iconName", "list"),
                    sortOrder = obj.optInt("sortOrder", i),
                    isDefault = false,
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                )
            )
            listIdMap[oldId] = newId
        }

        val fallbackListId = dao.getAllListsSync().firstOrNull()?.id ?: dao.insertList(
            TaskListEntity(name = "My Tasks", colorHex = 0xFF14213DL, isDefault = true)
        )

        val taskIdMap = mutableMapOf<Long, Long>()
        for (i in 0 until tasksArr.length()) {
            val obj = tasksArr.getJSONObject(i)
            val oldTaskId = obj.getLong("id")
            val mappedListId = listIdMap[obj.optLong("listId", -1L)] ?: fallbackListId
            val importedNagging = obj.optBoolean("isNagging", false)
            val importedReminder = !importedNagging && obj.optBoolean("isReminder", false)
            val importedIconKey = obj.optString("iconKey", "")
            val importedIconColor = if (obj.isNull("iconColorHex")) null else obj.optLong("iconColorHex")
            val newTaskId = dao.insertTask(
                TaskEntity(
                    listId = mappedListId,
                    title = obj.getString("title"),
                    notes = obj.optString("notes", ""),
                    priorityLevel = obj.optInt("priorityLevel", 1),
                    isStarred = obj.optBoolean("isStarred", false),
                    isCompleted = obj.optBoolean("isCompleted", false),
                    completedAt = if (obj.isNull("completedAt")) null else obj.getLong("completedAt"),
                    dueTimeMillis = if (importedNagging || obj.isNull("dueTimeMillis")) null else obj.getLong("dueTimeMillis"),
                    hasExactTime = if (importedNagging) false else obj.optBoolean("hasExactTime", true),
                    deliveryModeName = obj.optString("deliveryModeName", "PERSISTENT"),
                    preRemindersCsv = if (importedNagging) "" else obj.optString("preRemindersCsv", ""),
                    soundKey = obj.optString("soundKey", "siren_pulse"),
                    customSoundUri = if (obj.isNull("customSoundUri")) null else obj.getString("customSoundUri"),
                    customSoundLabel = if (obj.isNull("customSoundLabel")) null else obj.getString("customSoundLabel"),
                    alarmVolumePercent = obj.optInt("alarmVolumePercent", 60).coerceIn(5, 100),
                    customAlarmTimeoutSec = if (obj.isNull("customAlarmTimeoutSec")) null else obj.getInt("customAlarmTimeoutSec"),
                    customDismissModeName = if (obj.isNull("customDismissModeName")) null else obj.getString("customDismissModeName"),
                    recurrenceName = obj.optString("recurrenceName", "NONE"),
                    recurrenceIntervalDays = obj.optInt("recurrenceIntervalDays", 1),
                    isNagging = importedNagging,
                    naggingMode = obj.optString("naggingMode", "ACCELERATING"),
                    expirationTimeMillis = if (!importedNagging || obj.isNull("expirationTimeMillis")) null else obj.getLong("expirationTimeMillis"),
                    nagWindowStartMillis = if (!importedNagging || obj.isNull("nagWindowStartMillis")) null else obj.getLong("nagWindowStartMillis"),
                    nextNagAtMillis = if (!importedNagging || obj.isNull("nextNagAtMillis")) null else obj.getLong("nextNagAtMillis"),
                    nagMissed = importedNagging && obj.optBoolean("nagMissed", false),
                    nagTotalCount = obj.optInt("nagTotalCount", 8).coerceIn(1, 30),
                    nagSimpleEnd = obj.optInt("nagSimpleEnd", 5).coerceIn(0, 30),
                    nagPinnedEnd = obj.optInt("nagPinnedEnd", 7).coerceIn(0, 30),
                    nagNextIndex = if (importedNagging) obj.optInt("nagNextIndex", 0).coerceAtLeast(0) else 0,
                    customNagScheduleJson = if (importedNagging) obj.optString("customNagScheduleJson", "") else "",
                    streakCount = obj.optInt("streakCount", 0),
                    lastStreakDateKey = obj.optString("lastStreakDateKey", ""),
                    isRenotifyOverdue = if (importedNagging || importedReminder) false else obj.optBoolean("isRenotifyOverdue", false),
                    renotifyIntervalMinutes = obj.optInt("renotifyIntervalMinutes", 30).coerceIn(1, 1440),
                    snoozedUntilMillis = if (obj.isNull("snoozedUntilMillis")) null else obj.getLong("snoozedUntilMillis"),
                    snoozeCount = obj.optInt("snoozeCount", 0),
                    isReminder = importedReminder,
                    iconKey = importedIconKey,
                    iconColorHex = importedIconColor,
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                )
            )
            taskIdMap[oldTaskId] = newTaskId
        }

        val subsToInsert = mutableListOf<SubtaskEntity>()
        for (i in 0 until subtasksArr.length()) {
            val obj = subtasksArr.getJSONObject(i)
            val newTaskId = taskIdMap[obj.optLong("taskId", -1L)] ?: continue
            subsToInsert.add(
                SubtaskEntity(
                    taskId = newTaskId,
                    title = obj.getString("title"),
                    isCompleted = obj.optBoolean("isCompleted", false),
                    sortOrder = obj.optInt("sortOrder", i),
                )
            )
        }
        if (subsToInsert.isNotEmpty()) {
            dao.insertSubtasks(subsToInsert)
        }

        val presetIdMap = mutableMapOf<Long, Long>()
        val focusPresetsArr = root.optJSONArray("focusPresets")
        if (focusPresetsArr != null) {
            for (i in 0 until focusPresetsArr.length()) {
                val obj = focusPresetsArr.getJSONObject(i)
                val oldId = obj.optLong("id", -1L)
                val newId = dao.insertFocusPreset(
                    FocusPresetEntity(
                        name = obj.optString("name", "Focus Preset").take(40),
                        colorHex = obj.optLong("colorHex", 0xFF0E7C7BL),
                        durationMinutes = obj.optInt("durationMinutes", 45).coerceIn(5, 240),
                        focusModeName = obj.optString("focusModeName", "BLOCK_SELECTED_APPS"),
                        blockedPackagesCsv = obj.optString("blockedPackagesCsv", ""),
                        blockSettingsDuringFocus = obj.optBoolean("blockSettingsDuringFocus", true),
                        challengeTypeName = obj.optString("challengeTypeName", "WALK_STEPS"),
                        stepTarget = obj.optInt("stepTarget", 150),
                        mathProblemCount = obj.optInt("mathProblemCount", 6),
                        mathDifficultyName = obj.optString("mathDifficultyName", "HARD"),
                        photoCountTarget = obj.optInt("photoCountTarget", 2),
                        photoMinBrightnessPct = obj.optInt("photoMinBrightnessPct", 50),
                        photoMinDetailPct = obj.optInt("photoMinDetailPct", 20),
                        pledgeSentenceCount = obj.optInt("pledgeSentenceCount", 3),
                        customPledgeText = obj.optString("customPledgeText", ""),
                        strictPledgeResetOnTypo = obj.optBoolean("strictPledgeResetOnTypo", true),
                        pinScreen = obj.optBoolean("pinScreen", false),
                        strictGuard = obj.optBoolean("strictGuard", true),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                    )
                )
                if (oldId > 0L) presetIdMap[oldId] = newId
            }
        }

        val focusSessionsArr = root.optJSONArray("focusSessions")
        if (focusSessionsArr != null) {
            for (i in 0 until focusSessionsArr.length()) {
                val obj = focusSessionsArr.getJSONObject(i)
                val oldPresetId = if (obj.isNull("presetId")) null else obj.optLong("presetId")
                val mappedPresetId = oldPresetId?.let { presetIdMap[it] }
                dao.insertFocusSessionRecord(
                    FocusSessionRecordEntity(
                        presetId = mappedPresetId,
                        label = obj.optString("label", "Deep Focus"),
                        durationMinutes = obj.optInt("durationMinutes", 1).coerceAtLeast(1),
                        plannedMinutes = obj.optInt("plannedMinutes", 1).coerceAtLeast(1),
                        completedNaturally = obj.optBoolean("completedNaturally", true),
                        focusModeName = obj.optString("focusModeName", "BLOCK_SELECTED_APPS"),
                        challengeTypeName = obj.optString("challengeTypeName", "WALK_STEPS"),
                        startedAtMillis = obj.optLong("startedAtMillis", System.currentTimeMillis()),
                        endedAtMillis = obj.optLong("endedAtMillis", System.currentTimeMillis()),
                    )
                )
            }
        }

        tasksArr.length()
    }
}
