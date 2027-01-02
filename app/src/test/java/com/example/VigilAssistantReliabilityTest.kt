package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AppliedActionBadge
import com.example.ai.AssistantAction
import com.example.ai.VigilAssistantEngine
import com.example.ai.reconcileReplyWithOutcomes
import com.example.data.local.DeliveryMode
import com.example.data.local.DismissMode
import com.example.data.local.NaggingMode
import com.example.data.local.TaskIconCatalog
import com.example.data.local.VigilSoundCatalog
import com.example.util.TimeFormatters
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VigilAssistantReliabilityTest {

    private val allowedGeminiSchemaKeywords = setOf(
        "type",
        "description",
        "enum",
        "items",
        "properties",
        "required",
    )

    @Test
    fun geminiStructuredSchemas_containOnlySupportedKeywordsAndAllCreatePropsRequired() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = VigilAssistantEngine(context)
        val rootSchema = engine.schemaForVerification()
        val iconSchema = engine.iconSchemaForVerification()

        val foundKeys = mutableSetOf<String>()
        collectSchemaObjectKeys(rootSchema, foundKeys)
        collectSchemaObjectKeys(iconSchema, foundKeys)

        val unexpected = foundKeys - allowedGeminiSchemaKeywords
        assertTrue("Unexpected Gemini schema keywords found: $unexpected", unexpected.isEmpty())

        val createTaskSchema = rootSchema
            .getJSONObject("properties")
            .getJSONObject("createTasks")
            .getJSONObject("items")
        val createProps = createTaskSchema.getJSONObject("properties").keys().asSequence().toSet()
        val createRequiredArr = createTaskSchema.getJSONArray("required")
        val createRequired = (0 until createRequiredArr.length()).map { createRequiredArr.getString(it) }.toSet()

        assertEquals(
            "Every property in createTaskSchema must also be in required for Gemini decoder reliability",
            createProps,
            createRequired,
        )
    }

    @Test
    fun parseTurnJson_parsesNagCurveSoundsSubtasksAndListActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = VigilAssistantEngine(context)

        val json = """
            {
              "reply": "Added your study nag and updated your errand list.",
              "createTasks": [
                {
                  "title": "Study Physics",
                  "notes": "",
                  "timingMode": "NAGGING",
                  "dueInMinutes": 0,
                  "dueIso": "",
                  "priority": "HIGH",
                  "deliveryMode": "PERSISTENT",
                  "listName": "Study",
                  "isStarred": true,
                  "recurrence": "DAILY",
                  "recurrenceIntervalDays": 1,
                  "preRemindersCsv": "",
                  "soundKey": "Horizon Bell",
                  "alarmVolumePercent": 45,
                  "customAlarmTimeoutSec": 90,
                  "customDismissMode": "HOLD",
                  "isNagging": true,
                  "naggingMode": "STEADY",
                  "nagTotalCount": 10,
                  "nagSimpleEnd": 5,
                  "nagPinnedEnd": 8,
                  "windowStartIso": "",
                  "windowStartInMinutes": 15,
                  "windowDurationMinutes": 240,
                  "expirationIso": "",
                  "customNagSteps": [],
                  "isRenotifyOverdue": false,
                  "renotifyIntervalMinutes": 0,
                  "isReminder": false,
                  "iconKey": "study",
                  "iconColorHex": "#8B5CF6",
                  "subtasks": []
                }
              ],
              "actions": [
                {
                  "type": "update_task",
                  "summary": "Update groceries subtasks and sound",
                  "taskId": 7,
                  "completeSubtasks": ["Buy milk"],
                  "addSubtasks": ["Get bread"],
                  "soundKey": "marimba chime",
                  "isReminder": false
                },
                {
                  "type": "rename_list",
                  "summary": "Rename Errands to Home",
                  "oldName": "Errands",
                  "newName": "Home"
                },
                {
                  "type": "delete_list",
                  "summary": "Delete Temp list",
                  "listName": "Temp",
                  "moveToListName": "Home"
                }
              ],
              "clarification": {"question": "", "fieldHint": "", "options": []},
              "searchQuery": ""
            }
        """.trimIndent()

        val result = engine.parseTurnJson(json)
        assertTrue("Expected no parse warnings, got ${result.parseWarnings}", result.parseWarnings.isEmpty())
        assertEquals(4, result.actions.size)

        val created = result.actions[0] as AssistantAction.CreateTask
        assertEquals("Study Physics", created.title)
        assertTrue(created.isNagging)
        assertEquals(NaggingMode.STEADY, created.naggingMode)
        assertEquals(10, created.nagTotalCount)
        assertEquals(5, created.nagSimpleEnd)
        assertEquals(8, created.nagPinnedEnd)
        assertEquals("horizon_bell", created.soundKey)
        assertEquals(45, created.alarmVolumePercent)
        assertEquals(90, created.customAlarmTimeoutSec)
        assertEquals(DismissMode.HOLD, created.customDismissMode)
        assertEquals(15, created.windowStartInMinutes)
        assertEquals(240, created.windowDurationMinutes)

        val updated = result.actions[1] as AssistantAction.UpdateTask
        assertEquals(7L, updated.taskId)
        assertEquals(listOf("Buy milk"), updated.completeSubtasks)
        assertEquals(listOf("Get bread"), updated.addSubtasks)
        assertEquals("marimba_chime", updated.soundKey)

        val renamed = result.actions[2] as AssistantAction.RenameList
        assertEquals("Errands", renamed.oldName)
        assertEquals("Home", renamed.newName)

        val deletedList = result.actions[3] as AssistantAction.DeleteList
        assertTrue(deletedList.isDestructive)
        assertEquals("Temp", deletedList.name)
        assertEquals("Home", deletedList.moveToListName)
    }

    @Test
    fun parseTurnJson_emitsWarningsForUnsupportedActionAndUnknownSound() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = VigilAssistantEngine(context)

        val json = """
            {
              "reply": "Done!",
              "createTasks": [],
              "actions": [
                {
                  "type": "grant_permission",
                  "summary": "Enable accessibility"
                },
                {
                  "type": "update_task",
                  "taskId": 3,
                  "soundKey": "nonexistent_mp3.wav",
                  "summary": "Set custom audio"
                }
              ],
              "clarification": {"question": "", "fieldHint": "", "options": []},
              "searchQuery": ""
            }
        """.trimIndent()

        val result = engine.parseTurnJson(json)
        assertEquals(2, result.parseWarnings.size)
        assertTrue(result.parseWarnings.any { "Unsupported action" in it })
        assertTrue(result.parseWarnings.any { "Unknown sound" in it })
    }

    @Test
    fun reconcileReplyWithOutcomes_blocksFalseSuccessClaimsAndKeepsHonestReplies() {
        val failedOnly = reconcileReplyWithOutcomes(
            rawReply = "Done! I've converted that task to a reminder.",
            appliedBadges = listOf(AppliedActionBadge("Unsupported setting: foo", succeeded = false)),
            pendingConfirmCount = 0,
            hasClarification = false,
        )
        assertTrue(failedOnly.startsWith("Couldn't apply that in Vigil:"))
        assertFalse(failedOnly.contains("Done!"))

        val emptyFalseClaim = reconcileReplyWithOutcomes(
            rawReply = "Done! I've converted your Rent task into a reminder.",
            appliedBadges = emptyList(),
            pendingConfirmCount = 0,
            hasClarification = false,
        )
        assertTrue(emptyFalseClaim.startsWith("No changes were applied"))

        val honestQaReply = reconcileReplyWithOutcomes(
            rawReply = "Your Study Math preset is set to 45 minutes with Walk Steps.",
            appliedBadges = emptyList(),
            pendingConfirmCount = 0,
            hasClarification = false,
        )
        assertEquals("Your Study Math preset is set to 45 minutes with Walk Steps.", honestQaReply)

        val honestRefusal = reconcileReplyWithOutcomes(
            rawReply = "I cannot grant Accessibility permission for you — open Settings to toggle it.",
            appliedBadges = emptyList(),
            pendingConfirmCount = 0,
            hasClarification = false,
        )
        assertTrue(honestRefusal.contains("Settings"))
    }

    @Test
    fun parseTurnJson_parsesCalibratedCustomNagsAndGranularNagPatches() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = VigilAssistantEngine(context)

        val json = """
            {
              "reply": "Calibrated your Study schedule and updated specific nags on Workout.",
              "createTasks": [
                {
                  "title": "Study",
                  "notes": "",
                  "timingMode": "NAGGING",
                  "dueInMinutes": 0,
                  "dueIso": "",
                  "priority": "HIGH",
                  "deliveryMode": "PERSISTENT",
                  "listName": "",
                  "isStarred": false,
                  "recurrence": "NONE",
                  "recurrenceIntervalDays": 1,
                  "preRemindersCsv": "",
                  "soundKey": "",
                  "alarmVolumePercent": 0,
                  "customAlarmTimeoutSec": -1,
                  "customDismissMode": "INHERIT",
                  "isNagging": true,
                  "naggingMode": "AUTO",
                  "nagTotalCount": 0,
                  "nagSimpleEnd": -1,
                  "nagPinnedEnd": -1,
                  "windowStartIso": "2027-01-03T14:00",
                  "windowStartInMinutes": 0,
                  "windowDurationMinutes": 0,
                  "expirationIso": "2027-01-03T18:05",
                  "customNagSteps": [
                    {"timeIso": "2027-01-03T14:00", "inMinutes": 0, "deliveryMode": "STANDARD"},
                    {"timeIso": "2027-01-03T15:00", "inMinutes": 0, "deliveryMode": "PERSISTENT"},
                    {"timeIso": "2027-01-03T18:00", "inMinutes": 0, "deliveryMode": "FULL_SCREEN_ALARM"}
                  ],
                  "isRenotifyOverdue": false,
                  "renotifyIntervalMinutes": 0,
                  "isReminder": false,
                  "iconKey": "study",
                  "iconColorHex": "#8B5CF6",
                  "subtasks": []
                }
              ],
              "actions": [
                {
                  "type": "update_task",
                  "taskId": 14,
                  "summary": "Adjust individual nags on Workout",
                  "updateCustomNagSteps": [
                    {"index": 3, "matchTimeIso": "", "timeIso": "", "inMinutes": 0, "shiftMinutes": -15, "deliveryMode": "FULL_SCREEN_ALARM"},
                    {"index": 4, "matchTimeIso": "", "timeIso": "2027-01-03T19:30", "inMinutes": 0, "shiftMinutes": 0, "deliveryMode": "KEEP"}
                  ],
                  "removeCustomNagIndices": [2],
                  "addCustomNagSteps": [
                    {"timeIso": "2027-01-03T20:15", "inMinutes": 0, "deliveryMode": "PERSISTENT"}
                  ]
                }
              ],
              "clarification": {"question": "", "fieldHint": "", "options": []},
              "searchQuery": ""
            }
        """.trimIndent()

        val result = engine.parseTurnJson(json)
        assertTrue("Expected no parse warnings, got ${result.parseWarnings}", result.parseWarnings.isEmpty())
        assertEquals(2, result.actions.size)

        val created = result.actions[0] as AssistantAction.CreateTask
        assertTrue(created.isNagging)
        assertEquals(3, created.customNagSteps.size)
        assertEquals(DeliveryMode.STANDARD, created.customNagSteps[0].deliveryMode)
        assertEquals(DeliveryMode.PERSISTENT, created.customNagSteps[1].deliveryMode)
        assertEquals(DeliveryMode.FULL_SCREEN_ALARM, created.customNagSteps[2].deliveryMode)

        val updated = result.actions[1] as AssistantAction.UpdateTask
        assertEquals(14L, updated.taskId)
        assertEquals(2, updated.updateCustomNagSteps.size)
        assertEquals(3, updated.updateCustomNagSteps[0].index)
        assertEquals(-15, updated.updateCustomNagSteps[0].shiftMinutes)
        assertEquals(DeliveryMode.FULL_SCREEN_ALARM, updated.updateCustomNagSteps[0].deliveryMode)
        assertEquals("2027-01-03T19:30", updated.updateCustomNagSteps[1].timeIso)
        assertEquals(null, updated.updateCustomNagSteps[1].deliveryMode)
        assertEquals(listOf(2), updated.removeCustomNagIndices)
        assertEquals(1, updated.addCustomNagSteps.size)
        assertEquals(DeliveryMode.PERSISTENT, updated.addCustomNagSteps[0].deliveryMode)
    }

    @Test
    fun buildContextSnapshot_showsNumberedIndividualNagsForBothAutoCurveAndSuperManual() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = VigilAssistantEngine(context)
        val now = System.currentTimeMillis()
        val list = com.example.data.local.TaskListEntity(id = 1L, name = "My Tasks", colorHex = 0xFF3B82F6L, isDefault = true)

        val autoCurveTask = com.example.data.local.TaskWithDetails(
            task = com.example.data.local.TaskEntity(
                id = 10L,
                listId = 1L,
                title = "Auto Curve Hydration",
                isNagging = true,
                naggingMode = NaggingMode.STEADY.name,
                nagWindowStartMillis = now - 30L * 60_000L,
                expirationTimeMillis = now + 4L * 3_600_000L,
                nagTotalCount = 4,
                nagSimpleEnd = 2,
                nagPinnedEnd = 3,
            ),
            subtasks = emptyList(),
        )
        val manualStepsJson = com.example.util.NagCurveHelper.serializeCustomSteps(
            listOf(
                (now + 15L * 60_000L) to DeliveryMode.FULL_SCREEN_ALARM,
                (now + 90L * 60_000L) to DeliveryMode.STANDARD,
            )
        )
        val manualTask = com.example.data.local.TaskWithDetails(
            task = com.example.data.local.TaskEntity(
                id = 11L,
                listId = 1L,
                title = "Manual Stretching",
                isNagging = true,
                nagWindowStartMillis = now,
                expirationTimeMillis = now + 2L * 3_600_000L,
                customNagScheduleJson = manualStepsJson,
                nextNagAtMillis = now + 15L * 60_000L,
            ),
            subtasks = emptyList(),
        )

        val snapshot = engine.buildContextSnapshot(
            tasks = listOf(autoCurveTask, manualTask),
            lists = listOf(list),
            settings = com.example.data.local.AlarmSettings(nagQuietHoursEnabled = false),
            focusPresets = emptyList(),
            focusHistory = emptyList(),
            recentMessages = emptyList(),
            provider = com.example.ai.AiProvider.GEMINI,
        )

        assertTrue(snapshot.contains("nagMode=AUTO_CURVE(STEADY,4:s2/p3) nags=["))
        assertTrue(snapshot.contains("#4 "))
        assertTrue(snapshot.contains("nagMode=SUPER_MANUAL(2) nags=[#1[NEXT] "))
        assertTrue(snapshot.contains("#2 "))
    }

    @Test
    fun catalogLookupsAndTimeFormatters_resolveReliably() {
        assertEquals("horizon_bell", VigilSoundCatalog.resolveKeyFlexible("horizon_bell"))
        assertEquals("crystal_drop", VigilSoundCatalog.resolveKeyFlexible("Crystal Drop"))
        assertNotNull(TaskIconCatalog.resolveKeyFlexible("Birthday"))
        assertEquals("study", TaskIconCatalog.resolveKeyFlexible("homework"))
        assertTrue(TimeFormatters.formatClockTime(1_700_000_000_000L).isNotBlank())
        assertEquals(DeliveryMode.PERSISTENT.name, DeliveryMode.fromName("PERSISTENT").name)
    }

    private fun collectSchemaObjectKeys(node: Any, out: MutableSet<String>) {
        when (node) {
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    out.add(key)
                    val child = node.get(key)
                    if (key == "properties" && child is JSONObject) {
                        val propNames = child.keys()
                        while (propNames.hasNext()) {
                            collectSchemaObjectKeys(child.get(propNames.next()), out)
                        }
                    } else {
                        collectSchemaObjectKeys(child, out)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectSchemaObjectKeys(node.get(i), out)
                }
            }
        }
    }
}
