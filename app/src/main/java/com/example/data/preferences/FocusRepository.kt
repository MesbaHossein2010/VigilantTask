package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.VigilApplication
import com.example.data.local.FocusLimits
import com.example.data.local.FocusMode
import com.example.data.local.FocusSessionRecordEntity
import com.example.data.local.FocusSessionState
import com.example.data.local.FocusStats
import com.example.data.local.MathDifficulty
import com.example.data.local.UnlockChallengeType
import com.example.guard.VigilGuardBridge
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.focusDataStore: DataStore<Preferences> by preferencesDataStore(name = "vigil_focus")

data class LastNaturalComplete(
    val label: String,
    val durationMinutes: Int,
    val completedAtMillis: Long,
)

class FocusRepository(private val context: Context) {

    private object Keys {
        val IS_ACTIVE = booleanPreferencesKey("focus_active")
        val ACTIVE_PRESET_ID = longPreferencesKey("focus_active_preset_id")
        val LABEL = stringPreferencesKey("focus_label")
        val START_MS = longPreferencesKey("focus_start_ms")
        val END_MS = longPreferencesKey("focus_end_ms")
        val DURATION_MIN = intPreferencesKey("focus_duration_min")
        val FOCUS_MODE = stringPreferencesKey("focus_mode")
        val BLOCKED_PKGS = stringSetPreferencesKey("focus_blocked_pkgs")
        val BLOCK_SETTINGS = booleanPreferencesKey("focus_block_settings")

        val CHALLENGE_TYPE = stringPreferencesKey("focus_challenge_type")
        val STEP_TARGET = intPreferencesKey("focus_step_target")
        val MATH_COUNT = intPreferencesKey("focus_math_count")
        val MATH_DIFFICULTY = stringPreferencesKey("focus_math_difficulty")
        val PHOTO_COUNT = intPreferencesKey("focus_photo_count")
        val PHOTO_MIN_BRIGHTNESS = intPreferencesKey("focus_photo_min_brightness")
        val PHOTO_MIN_DETAIL = intPreferencesKey("focus_photo_min_detail")
        val PLEDGE_SENTENCES = intPreferencesKey("focus_pledge_sentences")
        val CUSTOM_PLEDGE = stringPreferencesKey("focus_custom_pledge")
        val STRICT_PLEDGE_RESET = booleanPreferencesKey("focus_strict_pledge_reset")

        val PIN_SCREEN = booleanPreferencesKey("focus_pin_screen")
        val STRICT_GUARD = booleanPreferencesKey("focus_strict_guard")

        val COMPLETED_SESSIONS = intPreferencesKey("stats_completed_sessions")
        val TOTAL_MINUTES = intPreferencesKey("stats_total_minutes")
        val STREAK_DAYS = intPreferencesKey("stats_streak_days")
        val LAST_DAY_KEY = stringPreferencesKey("stats_last_day_key")
        val EARLY_EXITS = intPreferencesKey("stats_early_exits")

        val LAST_COMPLETE_MS = longPreferencesKey("last_natural_complete_ms")
        val LAST_COMPLETE_LABEL = stringPreferencesKey("last_natural_complete_label")
        val LAST_COMPLETE_MINUTES = intPreferencesKey("last_natural_complete_minutes")
    }

    val sessionFlow: Flow<FocusSessionState> = context.focusDataStore.data.map { p ->
        FocusSessionState(
            isActive = p[Keys.IS_ACTIVE] ?: false,
            activePresetId = p[Keys.ACTIVE_PRESET_ID]?.takeIf { it > 0L },
            label = p[Keys.LABEL] ?: "Deep Focus",
            startTimeMillis = p[Keys.START_MS] ?: 0L,
            endTimeMillis = p[Keys.END_MS] ?: 0L,
            durationMinutes = p[Keys.DURATION_MIN] ?: 45,
            focusMode = FocusMode.fromName(p[Keys.FOCUS_MODE] ?: FocusMode.STRICT_LOCKDOWN.name),
            blockedPackages = p[Keys.BLOCKED_PKGS] ?: emptySet(),
            blockSettingsDuringFocus = p[Keys.BLOCK_SETTINGS] ?: true,
            challengeType = UnlockChallengeType.fromName(p[Keys.CHALLENGE_TYPE] ?: UnlockChallengeType.WALK_STEPS.name),
            stepTarget = (p[Keys.STEP_TARGET] ?: 150).coerceAtLeast(FocusLimits.MIN_STEPS),
            mathProblemCount = (p[Keys.MATH_COUNT] ?: 6).coerceAtLeast(FocusLimits.MIN_MATH_PROBLEMS),
            mathDifficulty = MathDifficulty.fromName(p[Keys.MATH_DIFFICULTY] ?: MathDifficulty.HARD.name),
            photoCountTarget = (p[Keys.PHOTO_COUNT] ?: 2).coerceIn(1, 4),
            photoMinBrightnessPct = (p[Keys.PHOTO_MIN_BRIGHTNESS] ?: 50).coerceIn(FocusLimits.MIN_PHOTO_BRIGHTNESS, FocusLimits.MAX_PHOTO_BRIGHTNESS),
            photoMinDetailPct = (p[Keys.PHOTO_MIN_DETAIL] ?: 20).coerceIn(FocusLimits.MIN_PHOTO_DETAIL, FocusLimits.MAX_PHOTO_DETAIL),
            pledgeSentenceCount = (p[Keys.PLEDGE_SENTENCES] ?: 3).coerceIn(FocusLimits.MIN_PLEDGE_SENTENCES, FocusLimits.MAX_PLEDGE_SENTENCES),
            customPledgeText = p[Keys.CUSTOM_PLEDGE] ?: "",
            strictPledgeResetOnTypo = p[Keys.STRICT_PLEDGE_RESET] ?: true,
            pinScreen = p[Keys.PIN_SCREEN] ?: true,
            strictGuard = p[Keys.STRICT_GUARD] ?: true,
        )
    }

    val statsFlow: Flow<FocusStats> = context.focusDataStore.data.map { p ->
        FocusStats(
            completedSessions = p[Keys.COMPLETED_SESSIONS] ?: 0,
            totalFocusedMinutes = p[Keys.TOTAL_MINUTES] ?: 0,
            currentStreakDays = p[Keys.STREAK_DAYS] ?: 0,
            lastCompletedDayKey = p[Keys.LAST_DAY_KEY] ?: "",
            earlyExits = p[Keys.EARLY_EXITS] ?: 0,
        )
    }

    val lastNaturalCompleteFlow: Flow<LastNaturalComplete?> = context.focusDataStore.data.map { p ->
        val ts = p[Keys.LAST_COMPLETE_MS] ?: 0L
        if (ts <= 0L) null
        else LastNaturalComplete(
            label = p[Keys.LAST_COMPLETE_LABEL] ?: "Deep Focus",
            durationMinutes = (p[Keys.LAST_COMPLETE_MINUTES] ?: 1).coerceAtLeast(1),
            completedAtMillis = ts,
        )
    }

    suspend fun clearLastNaturalComplete() {
        context.focusDataStore.edit { p ->
            p.remove(Keys.LAST_COMPLETE_MS)
            p.remove(Keys.LAST_COMPLETE_LABEL)
            p.remove(Keys.LAST_COMPLETE_MINUTES)
        }
    }

    suspend fun getSession(): FocusSessionState = sessionFlow.first()

    suspend fun saveBlockedPackages(packages: Set<String>) {
        context.focusDataStore.edit { p ->
            p[Keys.BLOCKED_PKGS] = packages
        }
        val current = getSession()
        if (current.isActive) {
            VigilGuardBridge.syncFocusSession(context, current.copy(blockedPackages = packages))
            com.example.guard.VigilGuardAccessibilityService.notifyStateChanged()
        }
    }

    suspend fun startSession(config: FocusSessionState): FocusSessionState {
        val now = System.currentTimeMillis()
        val safeMinutes = config.durationMinutes.coerceIn(1, 480)
        val end = now + (safeMinutes * 60_000L)
        val state = config.copy(
            isActive = true,
            label = config.label.trim().ifBlank { "Deep Focus" },
            startTimeMillis = now,
            endTimeMillis = end,
            durationMinutes = safeMinutes,
            stepTarget = config.stepTarget.coerceIn(FocusLimits.MIN_STEPS, 1500),
            mathProblemCount = config.mathProblemCount.coerceIn(FocusLimits.MIN_MATH_PROBLEMS, 25),
            photoCountTarget = config.photoCountTarget.coerceIn(1, 4),
            photoMinBrightnessPct = config.photoMinBrightnessPct.coerceIn(FocusLimits.MIN_PHOTO_BRIGHTNESS, FocusLimits.MAX_PHOTO_BRIGHTNESS),
            photoMinDetailPct = config.photoMinDetailPct.coerceIn(FocusLimits.MIN_PHOTO_DETAIL, FocusLimits.MAX_PHOTO_DETAIL),
            pledgeSentenceCount = config.pledgeSentenceCount.coerceIn(FocusLimits.MIN_PLEDGE_SENTENCES, FocusLimits.MAX_PLEDGE_SENTENCES),
        )
        context.focusDataStore.edit { p ->
            p[Keys.IS_ACTIVE] = true
            p.remove(Keys.LAST_COMPLETE_MS)
            p.remove(Keys.LAST_COMPLETE_LABEL)
            p.remove(Keys.LAST_COMPLETE_MINUTES)
            val pid = state.activePresetId
            if (pid != null && pid > 0L) p[Keys.ACTIVE_PRESET_ID] = pid else p.remove(Keys.ACTIVE_PRESET_ID)
            p[Keys.LABEL] = state.label
            p[Keys.START_MS] = state.startTimeMillis
            p[Keys.END_MS] = state.endTimeMillis
            p[Keys.DURATION_MIN] = state.durationMinutes
            p[Keys.FOCUS_MODE] = state.focusMode.name
            p[Keys.BLOCKED_PKGS] = state.blockedPackages
            p[Keys.BLOCK_SETTINGS] = state.blockSettingsDuringFocus
            p[Keys.CHALLENGE_TYPE] = state.challengeType.name
            p[Keys.STEP_TARGET] = state.stepTarget
            p[Keys.MATH_COUNT] = state.mathProblemCount
            p[Keys.MATH_DIFFICULTY] = state.mathDifficulty.name
            p[Keys.PHOTO_COUNT] = state.photoCountTarget
            p[Keys.PHOTO_MIN_BRIGHTNESS] = state.photoMinBrightnessPct
            p[Keys.PHOTO_MIN_DETAIL] = state.photoMinDetailPct
            p[Keys.PLEDGE_SENTENCES] = state.pledgeSentenceCount
            p[Keys.CUSTOM_PLEDGE] = state.customPledgeText
            p[Keys.STRICT_PLEDGE_RESET] = state.strictPledgeResetOnTypo
            p[Keys.PIN_SCREEN] = state.pinScreen
            p[Keys.STRICT_GUARD] = state.strictGuard
        }
        VigilGuardBridge.syncFocusSession(context, state)
        com.example.guard.VigilGuardAccessibilityService.notifyStateChanged()
        return state
    }

    suspend fun finishSession(completedNaturally: Boolean) {
        val current = getSession()
        VigilGuardBridge.clearFocusSession(context)
        com.example.guard.VigilGuardAccessibilityService.onFocusSessionStopped()
        if (!current.isActive) return
        val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayKey = dayFmt.format(Date())
        val yesterdayKey = dayFmt.format(Date(System.currentTimeMillis() - 86_400_000L))

        val now = System.currentTimeMillis()
        val elapsedMin = (((now - current.startTimeMillis) / 60_000L).toInt()).coerceAtLeast(0)
        val recordedMinutes = if (completedNaturally) current.durationMinutes else elapsedMin

        context.focusDataStore.edit { p ->
            p[Keys.IS_ACTIVE] = false
            p.remove(Keys.ACTIVE_PRESET_ID)
            if (completedNaturally) {
                p[Keys.COMPLETED_SESSIONS] = (p[Keys.COMPLETED_SESSIONS] ?: 0) + 1
                p[Keys.TOTAL_MINUTES] = (p[Keys.TOTAL_MINUTES] ?: 0) + current.durationMinutes
                p[Keys.LAST_COMPLETE_MS] = now
                p[Keys.LAST_COMPLETE_LABEL] = current.label.trim().ifBlank { "Deep Focus" }
                p[Keys.LAST_COMPLETE_MINUTES] = current.durationMinutes.coerceAtLeast(1)
                val lastDay = p[Keys.LAST_DAY_KEY] ?: ""
                val prevStreak = p[Keys.STREAK_DAYS] ?: 0
                val newStreak = when (lastDay) {
                    todayKey -> prevStreak.coerceAtLeast(1)
                    yesterdayKey -> prevStreak + 1
                    else -> 1
                }
                p[Keys.STREAK_DAYS] = newStreak
                p[Keys.LAST_DAY_KEY] = todayKey
            } else {
                p.remove(Keys.LAST_COMPLETE_MS)
                p.remove(Keys.LAST_COMPLETE_LABEL)
                p.remove(Keys.LAST_COMPLETE_MINUTES)
                if (elapsedMin > 0) {
                    p[Keys.TOTAL_MINUTES] = (p[Keys.TOTAL_MINUTES] ?: 0) + elapsedMin
                }
                p[Keys.EARLY_EXITS] = (p[Keys.EARLY_EXITS] ?: 0) + 1
            }
        }

        if (completedNaturally || recordedMinutes > 0) {
            runCatching {
                val app = context.applicationContext as? VigilApplication ?: return@runCatching
                app.dao.insertFocusSessionRecord(
                    FocusSessionRecordEntity(
                        presetId = current.activePresetId,
                        label = current.label.trim().ifBlank { "Deep Focus" },
                        durationMinutes = recordedMinutes.coerceAtLeast(1),
                        plannedMinutes = current.durationMinutes,
                        completedNaturally = completedNaturally,
                        focusModeName = current.focusMode.name,
                        challengeTypeName = current.challengeType.name,
                        startedAtMillis = current.startTimeMillis.takeIf { it > 0L } ?: now,
                        endedAtMillis = now,
                    )
                )
            }
        }
    }
}
