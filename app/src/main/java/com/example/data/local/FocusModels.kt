package com.example.data.local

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
        description = "Use study tools & notes normally while Accessibility blocks your chosen social media & distracting apps.",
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
        description = "Walk 50–500 real steps tracked by your motion sensor. Hard to fake, forces movement.",
    ),
    OUTDOOR_PHOTO(
        label = "Outdoor / Daylight Photos",
        shortLabel = "Photos",
        description = "Take 1–3 real bright photos verified for daylight luminance and scene texture.",
    ),
    MATH_GAUNTLET(
        label = "Math Gauntlet",
        shortLabel = "Math",
        description = "Solve 3–15 Hard, Brutal, or Insane arithmetic problems in a row. One mistake resets streak.",
    ),
    TYPING_PLEDGE(
        label = "Strict Typing Pledge",
        shortLabel = "Pledge",
        description = "Type a multi-sentence commitment accurately (no paste; optional reset on 3 typos).",
    );

    companion object {
        fun fromName(name: String): UnlockChallengeType =
            entries.firstOrNull { it.name == name } ?: WALK_STEPS
    }
}

data class FocusSessionState(
    val isActive: Boolean = false,
    val label: String = "Deep Focus",
    val startTimeMillis: Long = 0L,
    val endTimeMillis: Long = 0L,
    val durationMinutes: Int = 45,
    val focusMode: FocusMode = FocusMode.STRICT_LOCKDOWN,
    val blockedPackages: Set<String> = emptySet(),
    val blockSettingsDuringFocus: Boolean = true,
    val challengeType: UnlockChallengeType = UnlockChallengeType.WALK_STEPS,
    val stepTarget: Int = 150,
    val mathProblemCount: Int = 5,
    val mathDifficulty: MathDifficulty = MathDifficulty.HARD,
    val photoCountTarget: Int = 2,
    val photoMinBrightnessPct: Int = 45,
    val photoMinDetailPct: Int = 18,
    val pledgeSentenceCount: Int = 3,
    val customPledgeText: String = "",
    val strictPledgeResetOnTypo: Boolean = true,
    val pinScreen: Boolean = true,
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
        if (custom.length >= 40) return custom
        return FocusPledges.buildMultiSentencePledge(pledgeSentenceCount)
    }
}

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
        sentences.take(count.coerceIn(1, sentences.size)).joinToString(" ")
}
