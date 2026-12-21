package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.FocusLimits
import com.example.data.local.FocusMode
import com.example.data.local.FocusSessionState
import com.example.data.local.FocusStats
import com.example.data.local.MathDifficulty
import com.example.data.local.UnlockChallengeType
import com.example.focus.formatCountdown
import com.example.guard.VigilGuardBridge
import com.example.ui.components.AccessibilityDisclosureDialog
import com.example.ui.components.BlockedAppsPickerSheet
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusScreen(
    focusSession: FocusSessionState,
    focusStats: FocusStats,
    onStartFocus: (FocusSessionState) -> Unit,
    onSaveBlockedPackages: (Set<String>) -> Unit,
    onResumeActiveSession: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var accessibilityEnabled by remember {
        mutableStateOf(VigilGuardBridge.isAccessibilityServiceEnabled(context))
    }
    var activityRecognitionGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACTIVITY_RECOGNITION,
                ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val activityPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        activityRecognitionGranted = granted
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityEnabled = VigilGuardBridge.isAccessibilityServiceEnabled(context)
                activityRecognitionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACTIVITY_RECOGNITION,
                    ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showAccessibilityDialog by remember { mutableStateOf(false) }
    var promptBeforeStart by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }

    var sessionLabel by remember { mutableStateOf(focusSession.label.ifBlank { "Deep Focus" }) }
    var durationMinutes by remember { mutableIntStateOf(focusSession.durationMinutes.coerceIn(5, 240)) }
    var focusMode by remember { mutableStateOf(focusSession.focusMode) }
    var blockedPackages by remember { mutableStateOf(focusSession.blockedPackages) }
    var blockSettingsDuringFocus by remember { mutableStateOf(focusSession.blockSettingsDuringFocus) }

    var selectedChallenge by remember { mutableStateOf(focusSession.challengeType) }
    var stepTarget by remember { mutableIntStateOf(focusSession.stepTarget.coerceIn(FocusLimits.MIN_STEPS, FocusLimits.MAX_STEPS)) }
    var mathCount by remember { mutableIntStateOf(focusSession.mathProblemCount.coerceIn(FocusLimits.MIN_MATH_PROBLEMS, FocusLimits.MAX_MATH_PROBLEMS)) }
    var mathDifficulty by remember { mutableStateOf(focusSession.mathDifficulty) }
    var photoCountTarget by remember { mutableIntStateOf(focusSession.photoCountTarget.coerceIn(1, 4)) }
    var photoMinBrightness by remember { mutableIntStateOf(focusSession.photoMinBrightnessPct.coerceIn(FocusLimits.MIN_PHOTO_BRIGHTNESS, FocusLimits.MAX_PHOTO_BRIGHTNESS)) }
    var photoMinDetail by remember { mutableIntStateOf(focusSession.photoMinDetailPct.coerceIn(FocusLimits.MIN_PHOTO_DETAIL, FocusLimits.MAX_PHOTO_DETAIL)) }
    var pledgeSentences by remember { mutableIntStateOf(focusSession.pledgeSentenceCount.coerceIn(FocusLimits.MIN_PLEDGE_SENTENCES, FocusLimits.MAX_PLEDGE_SENTENCES)) }
    var customPledgeText by remember { mutableStateOf(focusSession.customPledgeText) }
    var strictPledgeReset by remember { mutableStateOf(focusSession.strictPledgeResetOnTypo) }

    var pinScreen by remember { mutableStateOf(focusSession.pinScreen) }
    var strictGuard by remember { mutableStateOf(focusSession.strictGuard) }

    LaunchedEffect(focusSession.blockedPackages) {
        if (focusSession.blockedPackages.isNotEmpty() && blockedPackages.isEmpty()) {
            blockedPackages = focusSession.blockedPackages
        }
    }

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(focusSession.isActive) {
        while (focusSession.isActive) {
            nowMillis = System.currentTimeMillis()
            delay(500L)
        }
    }

    val isCurrentlyActive = focusSession.isActive && focusSession.endTimeMillis > nowMillis
    val durationPresets = listOf(15, 25, 45, 60, 90, 120, 180)
    val labelPresets = listOf("Deep Study", "Work Sprint", "Exam Prep", "No Social")

    val buildConfig: () -> FocusSessionState = {
        FocusSessionState(
            isActive = true,
            label = sessionLabel,
            durationMinutes = durationMinutes,
            focusMode = focusMode,
            blockedPackages = blockedPackages,
            blockSettingsDuringFocus = blockSettingsDuringFocus,
            challengeType = selectedChallenge,
            stepTarget = stepTarget,
            mathProblemCount = mathCount,
            mathDifficulty = mathDifficulty,
            photoCountTarget = photoCountTarget,
            photoMinBrightnessPct = photoMinBrightness,
            photoMinDetailPct = photoMinDetail,
            pledgeSentenceCount = pledgeSentences,
            customPledgeText = customPledgeText,
            strictPledgeResetOnTypo = strictPledgeReset,
            pinScreen = pinScreen,
            strictGuard = strictGuard,
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "FOCUS LOCK",
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Stay On Task",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Lock out distractions with Accessibility Guard. Leaving early requires passing your preselected hard challenge.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Accessibility Guard live status card
            item {
                val okColor = VigilThemeTokens.colors.success
                val warnColor = VigilThemeTokens.colors.high
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (accessibilityEnabled) {
                        okColor.copy(alpha = 0.12f)
                    } else {
                        warnColor.copy(alpha = 0.12f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (accessibilityEnabled) okColor.copy(alpha = 0.45f) else warnColor.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(42.dp)
                                .background(
                                    color = if (accessibilityEnabled) okColor.copy(alpha = 0.2f) else warnColor.copy(alpha = 0.2f),
                                    shape = CircleShape,
                                ),
                        ) {
                            Icon(
                                imageVector = if (accessibilityEnabled) Icons.Rounded.AccessibilityNew else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (accessibilityEnabled) okColor else warnColor,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (accessibilityEnabled) {
                                    "Accessibility Guard Active"
                                } else {
                                    "Enable Accessibility Guard"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (accessibilityEnabled) {
                                    "Blocking apps during Focus & locking ringing alarms on screen."
                                } else {
                                    "Required to block distracting apps & keep Focus/Alarms non-exitable."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!accessibilityEnabled) {
                            Button(
                                onClick = {
                                    promptBeforeStart = false
                                    showAccessibilityDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = warnColor),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("focus_enable_accessibility_button"),
                            ) {
                                Text("Enable")
                            }
                        } else {
                            Text(
                                text = "ON",
                                style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold),
                                color = okColor,
                            )
                        }
                    }
                }
            }

            // Hardware Step Sensor permission card (must be granted BEFORE pinning!)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                item {
                    val okColor = VigilThemeTokens.colors.success
                    val warnColor = VigilThemeTokens.colors.medium
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (activityRecognitionGranted) okColor.copy(alpha = 0.10f) else warnColor.copy(alpha = 0.10f),
                        border = BorderStroke(
                            1.dp,
                            if (activityRecognitionGranted) okColor.copy(alpha = 0.4f) else warnColor.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(42.dp)
                                    .background(
                                        color = if (activityRecognitionGranted) okColor.copy(alpha = 0.2f) else warnColor.copy(alpha = 0.2f),
                                        shape = CircleShape,
                                    ),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.DirectionsWalk,
                                    contentDescription = null,
                                    tint = if (activityRecognitionGranted) okColor else warnColor,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (activityRecognitionGranted) {
                                        "Hardware Step Sensor Ready"
                                    } else {
                                        "Enable Hardware Step Sensor"
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (activityRecognitionGranted) {
                                        "Anti-cheat DSP step detection is active for Walk Steps challenges."
                                    } else {
                                        "Grant Physical Activity here before starting — it can't be enabled while pinned."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!activityRecognitionGranted) {
                                Button(
                                    onClick = {
                                        activityPermLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = warnColor),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("focus_enable_step_sensor_button"),
                                ) {
                                    Text("Allow")
                                }
                            } else {
                                Text(
                                    text = "ON",
                                    style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold),
                                    color = okColor,
                                )
                            }
                        }
                    }
                }
            }

            // Stats row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FocusStatCard(
                        icon = Icons.Rounded.Verified,
                        value = "${focusStats.completedSessions}",
                        label = "Completed",
                        modifier = Modifier.weight(1f),
                    )
                    val hrs = focusStats.totalFocusedMinutes / 60
                    val mins = focusStats.totalFocusedMinutes % 60
                    val focusedText = if (hrs > 0) "${hrs}h ${mins}m" else "${mins}m"
                    FocusStatCard(
                        icon = Icons.Rounded.Schedule,
                        value = focusedText,
                        label = "Focused",
                        modifier = Modifier.weight(1f),
                    )
                    FocusStatCard(
                        icon = Icons.Rounded.LocalFireDepartment,
                        value = "${focusStats.currentStreakDays}d",
                        label = "Streak",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Active session banner
            if (isCurrentlyActive) {
                item {
                    val accent = MaterialTheme.colorScheme.secondary
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "ACTIVE · ${focusSession.label.uppercase()}",
                                    style = MonoTimeStyle,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = formatCountdown(focusSession.remainingMillis(nowMillis)),
                                style = MaterialTheme.typography.displayMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = "${focusSession.focusMode.label} · Unlock: ${focusSession.challengeType.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onResumeActiveSession,
                                colors = ButtonDefaults.buttonColors(containerColor = accent),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("focus_return_active_button"),
                            ) {
                                Text("Return to Locked Session")
                            }
                        }
                    }
                }
            }

            // Focus Mode & Blocked Apps Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "BLOCKING MODE",
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.primary,
                        )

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
                                    .clickable { focusMode = mode }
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
                                        tint = if (selected) VigilThemeTokens.colors.success else MaterialTheme.colorScheme.outline,
                                    )
                                }
                            }
                        }

                        if (focusMode == FocusMode.BLOCK_SELECTED_APPS) {
                            OutlinedButton(
                                onClick = { showAppPicker = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("focus_pick_blocked_apps_button"),
                            ) {
                                Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (blockedPackages.isEmpty()) "Choose Distracting Apps to Block"
                                    else "Manage Blocked Apps (${blockedPackages.size} selected)"
                                )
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
                                    "Blocks Android Settings during Focus so Accessibility can't be turned off to cheat.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = blockSettingsDuringFocus,
                                onCheckedChange = { blockSettingsDuringFocus = it },
                                modifier = Modifier.testTag("focus_settings_shield_switch"),
                            )
                        }
                    }
                }
            }

            // Session Timer Builder
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "SESSION TIMER",
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = sessionLabel,
                            onValueChange = { sessionLabel = it.take(40) },
                            label = { Text("Focus label") },
                            singleLine = true,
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
                                    onClick = { sessionLabel = preset },
                                    label = { Text(preset) },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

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
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        Slider(
                            value = durationMinutes.toFloat(),
                            onValueChange = { durationMinutes = it.roundToInt().coerceIn(5, 240) },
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
                                    onClick = { durationMinutes = min },
                                    label = { Text(if (min >= 60) "${min / 60}h" else "${min}m") },
                                    modifier = Modifier.testTag("focus_preset_${min}m"),
                                )
                            }
                        }
                    }
                }
            }

            // Customizable Hard Unlock Challenges
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "PRESELECTED HARD UNLOCK CHALLENGE",
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Text(
                        text = "Pick ONE challenge below and customize how hard it should be. You can't change it after starting.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )

                    UnlockChallengeType.entries.forEach { challenge ->
                        val selected = selectedChallenge == challenge
                        HardChallengeCard(
                            challenge = challenge,
                            selected = selected,
                            stepTarget = stepTarget,
                            mathCount = mathCount,
                            mathDifficulty = mathDifficulty,
                            photoCountTarget = photoCountTarget,
                            photoMinBrightness = photoMinBrightness,
                            photoMinDetail = photoMinDetail,
                            pledgeSentences = pledgeSentences,
                            customPledgeText = customPledgeText,
                            strictPledgeReset = strictPledgeReset,
                            onSelect = { selectedChallenge = challenge },
                            onStepTargetChange = { stepTarget = it },
                            onMathCountChange = { mathCount = it },
                            onMathDifficultyChange = { mathDifficulty = it },
                            onPhotoCountChange = { photoCountTarget = it },
                            onPhotoBrightnessChange = { photoMinBrightness = it },
                            onPhotoDetailChange = { photoMinDetail = it },
                            onPledgeSentencesChange = { pledgeSentences = it },
                            onCustomPledgeChange = { customPledgeText = it },
                            onStrictPledgeResetChange = { strictPledgeReset = it },
                        )
                    }
                }
            }

            // Extra Fallback Lock Protection
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text("EXTRA LOCK LAYERS", style = MonoTimeStyle, color = MaterialTheme.colorScheme.primary)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text("Pin Screen (Lockdown Mode)", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Also activates Android Screen Pinning during Full Phone Lockdown.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = pinScreen,
                                onCheckedChange = { pinScreen = it },
                                modifier = Modifier.testTag("focus_pin_screen_switch"),
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text("Strict Re-Surface Guard", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Immediately restores Focus Lock if you try to leave Vigil in Lockdown Mode.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = strictGuard,
                                onCheckedChange = { strictGuard = it },
                                modifier = Modifier.testTag("focus_strict_guard_switch"),
                            )
                        }
                    }
                }
            }

            // Primary Commit Button
            item {
                Button(
                    onClick = {
                        if (!accessibilityEnabled) {
                            promptBeforeStart = true
                            showAccessibilityDialog = true
                        } else if (focusMode == FocusMode.BLOCK_SELECTED_APPS && blockedPackages.isEmpty()) {
                            showAppPicker = true
                        } else {
                            onStartFocus(buildConfig())
                        }
                    },
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("focus_start_button"),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isCurrentlyActive) "Restart Focus Session" else "Commit & Start Focus",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }

    if (showAccessibilityDialog) {
        AccessibilityDisclosureDialog(
            secondaryActionLabel = if (promptBeforeStart) "Start Without It" else "Not Now",
            onOpenSettings = {
                showAccessibilityDialog = false
                runCatching { context.startActivity(VigilGuardBridge.accessibilitySettingsIntent()) }
            },
            onDismiss = {
                val shouldLaunch = promptBeforeStart
                promptBeforeStart = false
                showAccessibilityDialog = false
                if (shouldLaunch) {
                    onStartFocus(buildConfig())
                }
            },
        )
    }

    if (showAppPicker) {
        BlockedAppsPickerSheet(
            initialSelection = blockedPackages,
            onSave = { updated ->
                blockedPackages = updated
                onSaveBlockedPackages(updated)
                showAppPicker = false
            },
            onDismiss = { showAppPicker = false },
        )
    }
}

@Composable
private fun FocusStatCard(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HardChallengeCard(
    challenge: UnlockChallengeType,
    selected: Boolean,
    stepTarget: Int,
    mathCount: Int,
    mathDifficulty: MathDifficulty,
    photoCountTarget: Int,
    photoMinBrightness: Int,
    photoMinDetail: Int,
    pledgeSentences: Int,
    customPledgeText: String,
    strictPledgeReset: Boolean,
    onSelect: () -> Unit,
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
    val icon = when (challenge) {
        UnlockChallengeType.WALK_STEPS -> Icons.AutoMirrored.Rounded.DirectionsWalk
        UnlockChallengeType.OUTDOOR_PHOTO -> Icons.Rounded.CameraAlt
        UnlockChallengeType.MATH_GAUNTLET -> Icons.Rounded.Calculate
        UnlockChallengeType.TYPING_PLEDGE -> Icons.Rounded.Keyboard
    }
    val borderColor = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
    val bgColor = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surfaceContainerLow

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onSelect)
            .testTag("focus_challenge_${challenge.name.lowercase()}"),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .background(
                            color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = CircleShape,
                        ),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(challenge.label, style = MaterialTheme.typography.titleMedium)
                    Text(challenge.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (selected) VigilThemeTokens.colors.success else MaterialTheme.colorScheme.outline,
                )
            }

            if (selected) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(10.dp))

                when (challenge) {
                    UnlockChallengeType.WALK_STEPS -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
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
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 2, 3, 4).forEach { count ->
                                FilterChip(
                                    selected = photoCountTarget == count,
                                    onClick = { onPhotoCountChange(count) },
                                    label = { Text(if (count == 1) "1 photo" else "$count photos") },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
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
                        Spacer(modifier = Modifier.height(6.dp))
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
                        Spacer(modifier = Modifier.height(10.dp))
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
                        Spacer(modifier = Modifier.height(6.dp))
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
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = customPledgeText,
                            onValueChange = { onCustomPledgeChange(it.take(600)) },
                            label = { Text("Custom pledge (optional, ≥${FocusLimits.MIN_CUSTOM_PLEDGE_CHARS} chars)") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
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
