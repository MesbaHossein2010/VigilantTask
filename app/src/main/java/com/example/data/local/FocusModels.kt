package com.example.data.local

import androidx.compose.runtime.Immutable

enum class FocusMode(
    val label: String,
    val description: String,
) {
    STRICT_LOCKDOWN(
        label = "Full Phone Lockdown",
        description = "Blocks leaving Vigil completely. Home, Recents, and other apps bounce right back to Focus Lock.",
    ),
    BLOCK_SELECTED_APPS(
        label = "Block Selected Apps",
        description = "Use Home, Phone, and unlocked apps freely. Opening any blocked app shows a steady blocking screen until your timer ends.",
    );

    companion object {
        fun fromName(name: String): FocusMode =
            entries.firstOrNull { it.name == name } ?: STRICT_LOCKDOWN
    }
}

enum class MathDifficulty(
    val label: String,
    val example: String,
) {
    HARD("Hard", "17 × 8 + 34"),
    BRUTAL("Brutal", "(14 × 9) + (12 × 7) − 19"),
    INSANE("Insane", "23 × 17 − (14 × 9) + 41");

    companion object {
        fun fromName(name: String): MathDifficulty =
            entries.firstOrNull { it.name == name } ?: HARD
    }
}

enum class UnlockChallengeType(
    val label: String,
    val shortLabel: String,
    val description: String,
) {
    WALK_STEPS(
        label = "Walk Steps",
        shortLabel = "Steps",
        description = "Walk 100–600 real verified steps. Twists & shakes are rejected by the gait tracker.",
    ),
    OUTDOOR_PHOTO(
        label = "Outdoor / Daylight Photos",
        shortLabel = "Photos",
        description = "Take 1–4 distinct bright photos verified for daylight luminance and scene texture.",
    ),
    MATH_GAUNTLET(
        label = "Math Gauntlet",
        shortLabel = "Math",
        description = "Solve 5–20 Hard, Brutal, or Insane problems in a row. One mistake resets streak to 0.",
    ),
    TYPING_PLEDGE(
        label = "Strict Typing Pledge",
        shortLabel = "Pledge",
        description = "Type a 3–5 sentence commitment accurately (no paste; optional reset on 3 typos).",
    );

    companion object {
        fun fromName(name: String): UnlockChallengeType =
            entries.firstOrNull { it.name == name } ?: WALK_STEPS
    }
}

@Immutable
data class FocusSessionState(
    val isActive: Boolean = false,
    val activePresetId: Long? = null,
    val label: String = "Deep Focus",
    val startTimeMillis: Long = 0L,
    val endTimeMillis: Long = 0L,
    val durationMinutes: Int = 45,
    val focusMode: FocusMode = FocusMode.STRICT_LOCKDOWN,
    val blockedPackages: Set<String> = emptySet(),
    val blockSettingsDuringFocus: Boolean = true,
    val challengeType: UnlockChallengeType = UnlockChallengeType.WALK_STEPS,
    val stepTarget: Int = 150,
    val mathProblemCount: Int = 6,
    val mathDifficulty: MathDifficulty = MathDifficulty.HARD,
    val photoCountTarget: Int = 2,
    val photoMinBrightnessPct: Int = 50,
    val photoMinDetailPct: Int = 20,
    val pledgeSentenceCount: Int = 3,
    val customPledgeText: String = "",
    val strictPledgeResetOnTypo: Boolean = true,
    val pinScreen: Boolean = false,
    val strictGuard: Boolean = true,
) {
    fun remainingMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        (endTimeMillis - nowMillis).coerceAtLeast(0L)

    fun progress(nowMillis: Long = System.currentTimeMillis()): Float {
        val total = (endTimeMillis - startTimeMillis).coerceAtLeast(1L)
        return ((nowMillis - startTimeMillis).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    fun buildTargetPledgeText(): String {
        val custom = customPledgeText.trim()
        if (custom.length >= FocusLimits.MIN_CUSTOM_PLEDGE_CHARS) return custom
        return FocusPledges.buildMultiSentencePledge(pledgeSentenceCount.coerceAtLeast(FocusLimits.MIN_PLEDGE_SENTENCES))
    }
}

object FocusLimits {
    const val MIN_STEPS = 100
    const val MAX_STEPS = 600
    const val MIN_MATH_PROBLEMS = 5
    const val MAX_MATH_PROBLEMS = 20
    const val MIN_PHOTO_BRIGHTNESS = 40
    const val MAX_PHOTO_BRIGHTNESS = 80
    const val MIN_PHOTO_DETAIL = 14
    const val MAX_PHOTO_DETAIL = 45
    const val MIN_PLEDGE_SENTENCES = 3
    const val MAX_PLEDGE_SENTENCES = 5
    const val MIN_CUSTOM_PLEDGE_CHARS = 100
}

@Immutable
data class FocusStats(
    val completedSessions: Int = 0,
    val totalFocusedMinutes: Int = 0,
    val currentStreakDays: Int = 0,
    val lastCompletedDayKey: String = "",
    val earlyExits: Int = 0,
)

object FocusPledges {
    val sentences = listOf(
        "I am choosing to interrupt my focus session early instead of completing my commitment to deep work.",
        "Breaking focus now trades long-term progress for a brief distraction that can wait until later.",
        "I acknowledge that my future self counts on the discipline I practice in this exact moment.",
        "Every minute I protect without distraction compounds into results that unfocused effort cannot buy.",
        "If this interruption is not truly urgent, I am giving away control of my time and attention.",
    )

    fun buildMultiSentencePledge(count: Int): String =
        sentences.take(count.coerceIn(FocusLimits.MIN_PLEDGE_SENTENCES, sentences.size)).joinToString(" ")
}
