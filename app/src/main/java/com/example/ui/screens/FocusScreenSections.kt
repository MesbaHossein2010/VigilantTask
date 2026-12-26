package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.FocusLimits
import com.example.data.local.FocusMode
import com.example.data.local.FocusStats
import com.example.data.local.MathDifficulty
import com.example.data.local.UnlockChallengeType
import com.example.guard.InstalledAppsHelper
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FocusSessionTabContent(
    sessionLabel: String,
    durationMinutes: Int,
    focusMode: FocusMode,
    blockedCount: Int,
    selectedChallenge: UnlockChallengeType,
    stepTarget: Int,
    mathCount: Int,
    mathDifficulty: MathDifficulty,
    photoCountTarget: Int,
    pledgeSentences: Int,
    focusStats: FocusStats,
    onLabelChange: (String) -> Unit,
    onDurationChange: (Int) -> Unit,
    onJumpToTab: (FocusSectionTab) -> Unit,
    presetsSection: @Composable () -> Unit = {},
) {
    val durationPresets = listOf(15, 25, 45, 60, 90, 120, 180)
    val labelPresets = listOf("Deep Study", "Work Sprint", "Exam Prep", "No Social")

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Live compact stats row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FocusCompactStat(Icons.Rounded.Verified, "${focusStats.completedSessions}", "Done", Modifier.weight(1f))
            val hrs = focusStats.totalFocusedMinutes / 60
            val mins = focusStats.totalFocusedMinutes % 60
            val focusedText = if (hrs > 0) "${hrs}h ${mins}m" else "${mins}m"
            FocusCompactStat(Icons.Rounded.Schedule, focusedText, "Focused", Modifier.weight(1f))
            FocusCompactStat(Icons.Rounded.LocalFireDepartment, "${focusStats.currentStreakDays}d", "Streak", Modifier.weight(1f))
        }

        presetsSection()

        // Session Timer card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text("TIMER & LABEL", style = MonoTimeStyle, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = sessionLabel,
                    onValueChange = { onLabelChange(it.take(40)) },
                    label = { Text("Focus label") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("focus_label_input"),
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    labelPresets.forEach { preset ->
                        FilterChip(
                            selected = sessionLabel == preset,
                            onClick = { onLabelChange(preset) },
                            label = { Text(preset) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Duration", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (durationMinutes >= 60) {
                            val h = durationMinutes / 60
                            val m = durationMinutes % 60
                            if (m == 0) "${h}h" else "${h}h ${m}m"
                        } else "$durationMinutes min",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                Slider(
                    value = durationMinutes.toFloat(),
                    onValueChange = { onDurationChange(it.roundToInt().coerceIn(5, 240)) },
                    valueRange = 5f..240f,
                    modifier = Modifier.testTag("focus_duration_slider"),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    durationPresets.forEach { min ->
                        FilterChip(
                            selected = durationMinutes == min,
                            onClick = { onDurationChange(min) },
                            label = {
                                val h = min / 60
                                val m = min % 60
                                Text(if (h > 0 && m > 0) "${h}h ${m}m" else if (h > 0) "${h}h" else "${m}m")
                            },
                            modifier = Modifier.testTag("focus_preset_${min}m"),
                        )
                    }
                }
            }
        }

        // Quick Configuration Summary (tap any row to jump directly to its tab)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CURRENT SETUP", style = MonoTimeStyle, color = MaterialTheme.colorScheme.primary)
                SummaryShortcutRow(
                    icon = Icons.Rounded.Apps,
                    title = if (focusMode == FocusMode.STRICT_LOCKDOWN) {
                        "Full Phone Lockdown"
                    } else {
                        "Block $blockedCount selected app${if (blockedCount == 1) "" else "s"}"
                    },
                    actionLabel = "Edit",
                    onClick = { onJumpToTab(FocusSectionTab.APPS) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val challengeSummary = when (selectedChallenge) {
                    UnlockChallengeType.WALK_STEPS -> "Steps · $stepTarget steps"
                    UnlockChallengeType.OUTDOOR_PHOTO -> "Photos · $photoCountTarget daylight"
                    UnlockChallengeType.MATH_GAUNTLET -> "Math · ${mathCount}× ${mathDifficulty.label}"
                    UnlockChallengeType.TYPING_PLEDGE -> "Pledge · $pledgeSentences sentences"
                }
                SummaryShortcutRow(
                    icon = Icons.Rounded.Shield,
                    title = "Unlock: $challengeSummary",
                    actionLabel = "Edit",
                    onClick = { onJumpToTab(FocusSectionTab.UNLOCK) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FocusAppsTabContent(
    focusMode: FocusMode,
    blockedPackages: Set<String>,
    blockSettingsDuringFocus: Boolean,
    onSelectMode: (FocusMode) -> Unit,
    onOpenAppPicker: () -> Unit,
    onRemoveBlockedApp: (String) -> Unit,
    onBlockSettingsChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val semantic = VigilThemeTokens.colors
    val blockedLabels = remember(blockedPackages) {
        blockedPackages
            .map { pkg -> pkg to InstalledAppsHelper.getAppLabel(context, pkg) }
            .sortedBy { it.second.lowercase() }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("BLOCKING MODE", style = MonoTimeStyle, color = MaterialTheme.colorScheme.primary)

                FocusMode.entries.forEach { mode ->
                    val selected = focusMode == mode
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            if (selected) 1.5.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectMode(mode) }
                            .testTag("focus_mode_${mode.name.lowercase()}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (selected) semantic.success else MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }

                if (focusMode == FocusMode.BLOCK_SELECTED_APPS) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Button(
                        onClick = onOpenAppPicker,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("focus_pick_blocked_apps_button"),
                    ) {
                        Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (blockedPackages.isEmpty()) "Choose Apps to Block"
                            else "Manage Blocked Apps (${blockedPackages.size})"
                        )
                    }

                    if (blockedLabels.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            blockedLabels.forEach { (pkg, label) ->
                                InputChip(
                                    selected = true,
                                    onClick = { onRemoveBlockedApp(pkg) },
                                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Remove $label",
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Anti-Cheat Settings Shield", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Blocks Android Settings during Focus so Accessibility Guard can't be switched off.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = blockSettingsDuringFocus,
                        onCheckedChange = onBlockSettingsChange,
                        modifier = Modifier.testTag("focus_settings_shield_switch"),
                    )
                }
            }
        }

        // Concise reassurance banner for how blocking behaves
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = semantic.success.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, semantic.success.copy(alpha = 0.30f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = semantic.success, modifier = Modifier.size(20.dp))
                Text(
                    text = "Instant Focus Shield covers blocked apps, Home, and Recents even on gesture navigation. Allowed apps keep keyboards, share sheets, and popups working smoothly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FocusUnlockTabContent(
    selectedChallenge: UnlockChallengeType,
    stepTarget: Int,
    mathCount: Int,
    mathDifficulty: MathDifficulty,
    photoCountTarget: Int,
    photoMinBrightness: Int,
    photoMinDetail: Int,
    pledgeSentences: Int,
    customPledgeText: String,
    strictPledgeReset: Boolean,
    onSelectChallenge: (UnlockChallengeType) -> Unit,
    onStepTargetChange: (Int) -> Unit,
    onMathCountChange: (Int) -> Unit,
    onMathDifficultyChange: (MathDifficulty) -> Unit,
    onPhotoCountChange: (Int) -> Unit,
    onPhotoBrightnessChange: (Int) -> Unit,
    onPhotoDetailChange: (Int) -> Unit,
    onPledgeSentencesChange: (Int) -> Unit,
    onCustomPledgeChange: (String) -> Unit,
    onStrictPledgeResetChange: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = "Pick ONE early-unlock challenge and tune its difficulty. It locks once your session starts.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Clean 4-option horizontal chip selector instead of 4 giant stacked cards
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            UnlockChallengeType.entries.forEach { challenge ->
                val icon = when (challenge) {
                    UnlockChallengeType.WALK_STEPS -> Icons.AutoMirrored.Rounded.DirectionsWalk
                    UnlockChallengeType.OUTDOOR_PHOTO -> Icons.Rounded.CameraAlt
                    UnlockChallengeType.MATH_GAUNTLET -> Icons.Rounded.Calculate
                    UnlockChallengeType.TYPING_PLEDGE -> Icons.Rounded.Keyboard
                }
                FilterChip(
                    selected = selectedChallenge == challenge,
                    onClick = { onSelectChallenge(challenge) },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(challenge.shortLabel) },
                    modifier = Modifier.testTag("focus_challenge_${challenge.name.lowercase()}"),
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(selectedChallenge.label, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                Text(selectedChallenge.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                when (selectedChallenge) {
                    UnlockChallengeType.WALK_STEPS -> {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Target steps (min 100)", style = MaterialTheme.typography.titleSmall)
                            Text("$stepTarget steps", style = MonoTimeStyle, color = MaterialTheme.colorScheme.secondary)
                        }
                        Slider(
                            value = stepTarget.toFloat(),
                            onValueChange = { onStepTargetChange(((it / 25f).roundToInt() * 25).coerceIn(FocusLimits.MIN_STEPS, FocusLimits.MAX_STEPS)) },
                            valueRange = FocusLimits.MIN_STEPS.toFloat()..FocusLimits.MAX_STEPS.toFloat(),
                            modifier = Modifier.testTag("focus_steps_slider"),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(100, 150, 250, 400, 600).forEach { count ->
                                FilterChip(
                                    selected = stepTarget == count,
                                    onClick = { onStepTargetChange(count) },
                                    label = { Text("$count") },
                                    modifier = Modifier.testTag("focus_steps_$count"),
                                )
                            }
                        }
                    }

                    UnlockChallengeType.OUTDOOR_PHOTO -> {
                        Text("Distinct daylight photos required", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 2, 3, 4).forEach { count ->
                                FilterChip(
                                    selected = photoCountTarget == count,
                                    onClick = { onPhotoCountChange(count) },
                                    label = { Text(if (count == 1) "1 photo" else "$count photos") },
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Min brightness", style = MaterialTheme.typography.labelLarge)
                            Text("$photoMinBrightness%", style = MonoTimeStyle, color = MaterialTheme.colorScheme.secondary)
                        }
                        Slider(
                            value = photoMinBrightness.toFloat(),
                            onValueChange = { onPhotoBrightnessChange(it.roundToInt().coerceIn(FocusLimits.MIN_PHOTO_BRIGHTNESS, FocusLimits.MAX_PHOTO_BRIGHTNESS)) },
                            valueRange = FocusLimits.MIN_PHOTO_BRIGHTNESS.toFloat()..FocusLimits.MAX_PHOTO_BRIGHTNESS.toFloat(),
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Min color/scene detail", style = MaterialTheme.typography.labelLarge)
                            Text("$photoMinDetail%", style = MonoTimeStyle, color = MaterialTheme.colorScheme.secondary)
                        }
                        Slider(
                            value = photoMinDetail.toFloat(),
                            onValueChange = { onPhotoDetailChange(it.roundToInt().coerceIn(FocusLimits.MIN_PHOTO_DETAIL, FocusLimits.MAX_PHOTO_DETAIL)) },
                            valueRange = FocusLimits.MIN_PHOTO_DETAIL.toFloat()..FocusLimits.MAX_PHOTO_DETAIL.toFloat(),
                        )
                    }

                    UnlockChallengeType.MATH_GAUNTLET -> {
                        Text("Difficulty", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MathDifficulty.entries.forEach { diff ->
                                FilterChip(
                                    selected = mathDifficulty == diff,
                                    onClick = { onMathDifficultyChange(diff) },
                                    label = { Text(diff.label) },
                                )
                            }
                        }
                        Text(
                            text = "Example: ${mathDifficulty.example}",
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Consecutive streak (min 5)", style = MaterialTheme.typography.titleSmall)
                            Text("$mathCount in a row", style = MonoTimeStyle, color = MaterialTheme.colorScheme.secondary)
                        }
                        Slider(
                            value = mathCount.toFloat(),
                            onValueChange = { onMathCountChange(it.roundToInt().coerceIn(FocusLimits.MIN_MATH_PROBLEMS, FocusLimits.MAX_MATH_PROBLEMS)) },
                            valueRange = FocusLimits.MIN_MATH_PROBLEMS.toFloat()..FocusLimits.MAX_MATH_PROBLEMS.toFloat(),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(5, 8, 10, 15, 20).forEach { count ->
                                FilterChip(
                                    selected = mathCount == count,
                                    onClick = { onMathCountChange(count) },
                                    label = { Text("${count}×") },
                                    modifier = Modifier.testTag("focus_math_$count"),
                                )
                            }
                        }
                    }

                    UnlockChallengeType.TYPING_PLEDGE -> {
                        Text("Pledge length (min 3 sentences)", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(3, 4, 5).forEach { count ->
                                FilterChip(
                                    selected = customPledgeText.isBlank() && pledgeSentences == count,
                                    onClick = {
                                        onCustomPledgeChange("")
                                        onPledgeSentencesChange(count)
                                    },
                                    label = { Text("$count sentences") },
                                )
                            }
                        }
                        OutlinedTextField(
                            value = customPledgeText,
                            onValueChange = { onCustomPledgeChange(it.take(600)) },
                            label = { Text("Custom pledge (optional, ≥${FocusLimits.MIN_CUSTOM_PLEDGE_CHARS} chars)") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Reset pledge after 3 typos", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Clears typed text on your 3rd mistake.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = strictPledgeReset, onCheckedChange = onStrictPledgeResetChange)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FocusShieldTabContent(
    accessibilityEnabled: Boolean,
    activityRecognitionGranted: Boolean,
    pinScreen: Boolean,
    strictGuard: Boolean,
    onOpenAccessibilityGuide: () -> Unit,
    onRequestStepSensor: () -> Unit,
    onPinScreenChange: (Boolean) -> Unit,
    onStrictGuardChange: (Boolean) -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Readiness Controls
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("REQUIRED PERMISSIONS", style = MonoTimeStyle, color = MaterialTheme.colorScheme.primary)
                PermissionRowCompact(
                    icon = if (accessibilityEnabled) Icons.Rounded.AccessibilityNew else Icons.Rounded.WarningAmber,
                    title = "Accessibility Guard",
                    subtitle = if (accessibilityEnabled) "Active · Instant Focus Shield enabled" else "Turn on to block apps, Home & gestures",
                    granted = accessibilityEnabled,
                    actionLabel = "Enable",
                    testTag = "focus_enable_accessibility_button",
                    onAction = onOpenAccessibilityGuide,
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PermissionRowCompact(
                        icon = Icons.AutoMirrored.Rounded.DirectionsWalk,
                        title = "Hardware Step Sensor",
                        subtitle = if (activityRecognitionGranted) "Ready for Walk Steps unlock" else "Grant before starting Focus Lock",
                        granted = activityRecognitionGranted,
                        actionLabel = "Allow",
                        testTag = "focus_enable_step_sensor_button",
                        onAction = onRequestStepSensor,
                    )
                }
            }
        }

        // Extra Lock Layers
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("EXTRA LOCK LAYERS", style = MonoTimeStyle, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Pin Screen (Lockdown Mode)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Also enables Android Screen Pinning during Full Phone Lockdown.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = pinScreen,
                        onCheckedChange = onPinScreenChange,
                        modifier = Modifier.testTag("focus_pin_screen_switch"),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Strict Re-Surface Guard", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Immediately pulls Focus Lock back if you try to swipe away or tap a widget.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = strictGuard,
                        onCheckedChange = onStrictGuardChange,
                        modifier = Modifier.testTag("focus_strict_guard_switch"),
                    )
                }
            }
        }

        // Phone Calls Always Allowed guarantee
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = semantic.success.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, semantic.success.copy(alpha = 0.30f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Phone, contentDescription = null, tint = semantic.success)
                Column {
                    Text("Phone Calls Always Allowed", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    Text(
                        "Incoming & outgoing cellular calls always break through — even in Full Phone Lockdown.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun FocusCompactStat(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
            Column {
                Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1)
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SummaryShortcutRow(
    icon: ImageVector,
    title: String,
    actionLabel: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun PermissionRowCompact(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    val tint = if (granted) semantic.success else semantic.high
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .background(tint.copy(alpha = 0.16f), CircleShape),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) {
            Text("ON", style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold), color = semantic.success)
        } else {
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag(testTag),
            ) {
                Text(actionLabel)
            }
        }
    }
}
