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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.example.data.local.FocusPresetEntity
import com.example.data.local.FocusSessionRecordEntity
import com.example.data.local.FocusSessionState
import com.example.data.local.FocusStats
import com.example.focus.formatCountdown
import com.example.guard.VigilGuardBridge
import com.example.ui.components.AccessibilityDisclosureDialog
import com.example.ui.components.BlockedAppsPickerSheet
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import kotlinx.coroutines.delay

internal enum class FocusSectionTab(val label: String, val icon: ImageVector) {
    SESSION("Session", Icons.Rounded.Timer),
    APPS("Apps", Icons.Rounded.Apps),
    UNLOCK("Unlock", Icons.Rounded.Shield),
    SHIELD("Guard", Icons.Rounded.VerifiedUser),
    STATS("Stats", Icons.Rounded.BarChart),
}

@Composable
fun FocusScreen(
    focusSession: FocusSessionState,
    focusStats: FocusStats,
    focusPresets: List<FocusPresetEntity> = emptyList(),
    focusHistory: List<FocusSessionRecordEntity> = emptyList(),
    onStartFocus: (FocusSessionState) -> Unit,
    onSaveBlockedPackages: (Set<String>) -> Unit,
    onResumeActiveSession: () -> Unit,
    onSavePreset: (FocusPresetEntity, ((Long) -> Unit)?) -> Unit = { _, _ -> },
    onDeletePreset: (Long, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantic = VigilThemeTokens.colors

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

    var activeTab by remember { mutableStateOf(FocusSectionTab.SESSION) }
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

    var selectedPresetId by remember { mutableStateOf<Long?>(focusSession.activePresetId) }
    var showPresetEditor by remember { mutableStateOf(false) }
    var editingPreset by remember { mutableStateOf<FocusPresetEntity?>(null) }

    LaunchedEffect(focusSession.blockedPackages) {
        if (focusSession.blockedPackages.isNotEmpty() && blockedPackages.isEmpty()) {
            blockedPackages = focusSession.blockedPackages
        }
    }

    val applyPresetToEditor: (FocusPresetEntity) -> Unit = { preset ->
        selectedPresetId = preset.id
        sessionLabel = preset.name
        durationMinutes = preset.durationMinutes.coerceIn(5, 240)
        focusMode = preset.focusMode
        blockedPackages = preset.blockedPackagesSet
        blockSettingsDuringFocus = preset.blockSettingsDuringFocus
        selectedChallenge = preset.challengeType
        stepTarget = preset.stepTarget.coerceIn(FocusLimits.MIN_STEPS, FocusLimits.MAX_STEPS)
        mathCount = preset.mathProblemCount.coerceIn(FocusLimits.MIN_MATH_PROBLEMS, FocusLimits.MAX_MATH_PROBLEMS)
        mathDifficulty = preset.mathDifficulty
        photoCountTarget = preset.photoCountTarget.coerceIn(1, 4)
        photoMinBrightness = preset.photoMinBrightnessPct.coerceIn(FocusLimits.MIN_PHOTO_BRIGHTNESS, FocusLimits.MAX_PHOTO_BRIGHTNESS)
        photoMinDetail = preset.photoMinDetailPct.coerceIn(FocusLimits.MIN_PHOTO_DETAIL, FocusLimits.MAX_PHOTO_DETAIL)
        pledgeSentences = preset.pledgeSentenceCount.coerceIn(FocusLimits.MIN_PLEDGE_SENTENCES, FocusLimits.MAX_PLEDGE_SENTENCES)
        customPledgeText = preset.customPledgeText
        strictPledgeReset = preset.strictPledgeResetOnTypo
        pinScreen = preset.pinScreen
        strictGuard = preset.strictGuard
    }

    var nowSnapshot by remember(focusSession.isActive, focusSession.endTimeMillis) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(focusSession.isActive, focusSession.endTimeMillis) {
        val remaining = focusSession.endTimeMillis - System.currentTimeMillis()
        if (focusSession.isActive && remaining > 0L) {
            delay(remaining + 50L)
            nowSnapshot = System.currentTimeMillis()
        }
    }

    val isCurrentlyActive = focusSession.isActive && focusSession.endTimeMillis > nowSnapshot

    val buildConfig: () -> FocusSessionState = {
        FocusSessionState(
            isActive = true,
            activePresetId = selectedPresetId,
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

    val triggerStartWithConfig: (FocusSessionState) -> Unit = { cfg ->
        if (!accessibilityEnabled) {
            promptBeforeStart = true
            showAccessibilityDialog = true
        } else if (cfg.focusMode == FocusMode.BLOCK_SELECTED_APPS && cfg.blockedPackages.isEmpty()) {
            activeTab = FocusSectionTab.APPS
            showAppPicker = true
        } else {
            onStartFocus(cfg)
        }
    }

    val triggerStart: () -> Unit = { triggerStartWithConfig(buildConfig()) }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Sticky Floating Top Header with always-visible Start / Restart button
        Surface(
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "FOCUS LOCK",
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        val guardOk = accessibilityEnabled
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = if (guardOk) semantic.success.copy(alpha = 0.14f) else semantic.high.copy(alpha = 0.14f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .clickable {
                                    if (!guardOk) {
                                        promptBeforeStart = false
                                        showAccessibilityDialog = true
                                    } else {
                                        activeTab = FocusSectionTab.SHIELD
                                    }
                                },
                        ) {
                            Text(
                                text = if (guardOk) "Guard ON" else "Guard OFF",
                                style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold),
                                color = if (guardOk) semantic.success else semantic.high,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "Focus",
                        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Button(
                    onClick = triggerStart,
                    shape = RoundedCornerShape(99.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("focus_start_button"),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isCurrentlyActive) "Restart" else "Start",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }

        // Clean Segmented Category Tabs — always pinned beneath header
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FocusSectionTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    Surface(
                        onClick = { activeTab = tab },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("focus_tab_${tab.name.lowercase()}"),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 2.dp),
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Scrollable body for the selected category tab only
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!accessibilityEnabled) {
                val warnColor = semantic.high
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = warnColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, warnColor.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .background(warnColor.copy(alpha = 0.2f), CircleShape),
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = warnColor, modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable Accessibility Guard",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            )
                            Text(
                                text = "Needed for the instant Focus Shield that stops app & Home escapes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = {
                                promptBeforeStart = false
                                showAccessibilityDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = warnColor),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("focus_enable_accessibility_button"),
                        ) {
                            Text("Enable")
                        }
                    }
                }
            }

            if (isCurrentlyActive) {
                ActiveFocusBanner(
                    focusSession = focusSession,
                    onResumeActiveSession = onResumeActiveSession,
                )
            }

            when (activeTab) {
                FocusSectionTab.SESSION -> FocusSessionTabContent(
                    sessionLabel = sessionLabel,
                    durationMinutes = durationMinutes,
                    focusMode = focusMode,
                    blockedCount = blockedPackages.size,
                    selectedChallenge = selectedChallenge,
                    stepTarget = stepTarget,
                    mathCount = mathCount,
                    mathDifficulty = mathDifficulty,
                    photoCountTarget = photoCountTarget,
                    pledgeSentences = pledgeSentences,
                    focusStats = focusStats,
                    onLabelChange = { sessionLabel = it },
                    onDurationChange = { durationMinutes = it },
                    onJumpToTab = { activeTab = it },
                    presetsSection = {
                        FocusPresetsSection(
                            presets = focusPresets,
                            selectedPresetId = selectedPresetId,
                            currentConfig = buildConfig(),
                            onApplyPreset = { preset -> applyPresetToEditor(preset) },
                            onQuickStartPreset = { preset ->
                                applyPresetToEditor(preset)
                                triggerStartWithConfig(preset.toSessionConfig().copy(isActive = true))
                            },
                            onCreateNewPreset = {
                                editingPreset = null
                                showPresetEditor = true
                            },
                            onEditPreset = { preset ->
                                applyPresetToEditor(preset)
                                editingPreset = preset
                                showPresetEditor = true
                            },
                            onUpdateSelectedPreset = { preset ->
                                onSavePreset(
                                    FocusPresetEntity.fromSessionConfig(
                                        name = sessionLabel.trim().ifBlank { preset.name },
                                        colorHex = preset.colorHex,
                                        state = buildConfig(),
                                        existingId = preset.id,
                                        createdAt = preset.createdAt,
                                    )
                                ) { savedId -> selectedPresetId = savedId }
                            },
                        )
                    },
                )

                FocusSectionTab.APPS -> FocusAppsTabContent(
                    focusMode = focusMode,
                    blockedPackages = blockedPackages,
                    blockSettingsDuringFocus = blockSettingsDuringFocus,
                    onSelectMode = { focusMode = it },
                    onOpenAppPicker = { showAppPicker = true },
                    onRemoveBlockedApp = { pkg ->
                        val updated = blockedPackages - pkg
                        blockedPackages = updated
                        onSaveBlockedPackages(updated)
                    },
                    onBlockSettingsChange = { blockSettingsDuringFocus = it },
                )

                FocusSectionTab.UNLOCK -> FocusUnlockTabContent(
                    selectedChallenge = selectedChallenge,
                    stepTarget = stepTarget,
                    mathCount = mathCount,
                    mathDifficulty = mathDifficulty,
                    photoCountTarget = photoCountTarget,
                    photoMinBrightness = photoMinBrightness,
                    photoMinDetail = photoMinDetail,
                    pledgeSentences = pledgeSentences,
                    customPledgeText = customPledgeText,
                    strictPledgeReset = strictPledgeReset,
                    onSelectChallenge = { selectedChallenge = it },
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

                FocusSectionTab.SHIELD -> FocusShieldTabContent(
                    accessibilityEnabled = accessibilityEnabled,
                    activityRecognitionGranted = activityRecognitionGranted,
                    pinScreen = pinScreen,
                    strictGuard = strictGuard,
                    onOpenAccessibilityGuide = {
                        promptBeforeStart = false
                        showAccessibilityDialog = true
                    },
                    onRequestStepSensor = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            activityPermLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                        }
                    },
                    onPinScreenChange = { pinScreen = it },
                    onStrictGuardChange = { strictGuard = it },
                )

                FocusSectionTab.STATS -> FocusStatsTabContent(
                    records = focusHistory,
                    presets = focusPresets,
                    onStartFocusClick = { activeTab = FocusSectionTab.SESSION },
                )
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

    if (showPresetEditor) {
        val currentTarget = editingPreset
        val cfg = buildConfig()
        FocusPresetEditorDialog(
            initialName = currentTarget?.name ?: sessionLabel.takeIf { it.isNotBlank() && it != "Deep Focus" }.orEmpty(),
            initialColorHex = currentTarget?.colorHex ?: 0xFF0E7C7BL,
            currentConfig = cfg,
            existingPreset = currentTarget,
            onSave = { name, colorHex ->
                val entity = FocusPresetEntity.fromSessionConfig(
                    name = name,
                    colorHex = colorHex,
                    state = cfg,
                    existingId = currentTarget?.id ?: 0L,
                    createdAt = currentTarget?.createdAt ?: System.currentTimeMillis(),
                )
                onSavePreset(entity) { savedId ->
                    selectedPresetId = savedId
                    sessionLabel = name
                }
                showPresetEditor = false
                editingPreset = null
            },
            onDelete = currentTarget?.let { target ->
                {
                    onDeletePreset(target.id, target.name)
                    if (selectedPresetId == target.id) selectedPresetId = null
                    showPresetEditor = false
                    editingPreset = null
                }
            },
            onDismiss = {
                showPresetEditor = false
                editingPreset = null
            },
        )
    }
}

@Composable
private fun ActiveFocusBanner(
    focusSession: FocusSessionState,
    onResumeActiveSession: () -> Unit,
) {
    var nowMillis by remember(focusSession.isActive, focusSession.endTimeMillis) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(focusSession.isActive, focusSession.endTimeMillis) {
        while (focusSession.isActive && System.currentTimeMillis() < focusSession.endTimeMillis) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val accent = MaterialTheme.colorScheme.secondary
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "ACTIVE · ${focusSession.label.uppercase()}",
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Text(
                    text = formatCountdown(focusSession.remainingMillis(nowMillis)),
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Button(
                onClick = onResumeActiveSession,
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("focus_return_active_button"),
            ) {
                Text("Resume")
            }
        }
    }
}
