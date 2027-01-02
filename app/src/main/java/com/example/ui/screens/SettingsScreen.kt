package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.alarm.VigilNotificationHelper
import com.example.data.importdata.ImportedGoogleTaskDraft
import com.example.data.local.AlarmSettings
import com.example.data.local.TaskWithDetails
import com.example.data.local.UpdateChannel
import com.example.data.local.WebSearchBackend
import com.example.guard.VigilGuardBridge
import com.example.ui.components.GoogleTasksImportSheet
import com.example.ui.components.PermissionGuideDialog
import com.example.ui.components.PermissionGuideSpec
import com.example.ui.components.SoundPickerDialog
import com.example.ui.components.UpdateProgressPanel
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.GitHubReleaseInfo
import com.example.util.GitHubUpdateChecker
import com.example.util.OemAutoStartHelper
import com.example.util.UpdateCheckResult
import com.example.util.UpdateProgress
import com.example.util.UpdateStage
import com.example.util.VigilDiagnostics
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.runtime.collectAsState
import com.example.ai.GeminiApiKeyStore
import com.example.ai.TAVILY_KEY_URL
import com.example.ui.components.AiApiKeySetupForm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
) {
    PERMISSIONS(
        title = "Permissions & Setup",
        subtitle = "Alarm reliability, Auto-Start, Focus guard & step sensor",
        icon = Icons.Rounded.Shield,
    ),
    ALARMS(
        title = "Alarms & Notifications",
        subtitle = "Sounds, ring duration, snooze & sticky alerts",
        icon = Icons.Rounded.Alarm,
    ),
    APPEARANCE(
        title = "Appearance & Widgets",
        subtitle = "Theme colors, completion sound & widget shapes",
        icon = Icons.Rounded.Palette,
    ),
    AI(
        title = "Vigil AI & API Key",
        subtitle = "AI button visibility, Gemini or compatible API key & tutorial",
        icon = Icons.Rounded.AutoAwesome,
    ),
    DATA(
        title = "Data & Import",
        subtitle = "Google Tasks import & local JSON backup",
        icon = Icons.Rounded.CloudDownload,
    ),
    UPDATES(
        title = "Updates & Diagnostics",
        subtitle = "In-app updates, release channel & bug report logs",
        icon = Icons.Rounded.BugReport,
    ),
    ABOUT(
        title = "About & Credits",
        subtitle = "Developer BrightLantern, GitHub, Telegram & Buy Me a Coffee",
        icon = Icons.Rounded.Info,
    ),
}

@Composable
fun SettingsScreen(
    settings: AlarmSettings,
    existingTasks: List<TaskWithDetails>,
    onUpdateSettings: ((AlarmSettings) -> AlarmSettings) -> Unit,
    onTestAlarm: () -> Unit,
    onTestPersistent: () -> Unit,
    onExportJson: suspend () -> String,
    onImportJson: (String) -> Unit,
    onImportGoogleTasks: (List<ImportedGoogleTaskDraft>) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    openOemGuideToken: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = VigilThemeTokens.colors
    val uriHandler = LocalUriHandler.current

    var selectedCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var activeGuide by remember { mutableStateOf<PermissionGuideSpec?>(null) }
    var oemLockHint by remember { mutableStateOf<String?>(null) }
    var showDefaultAlarmSoundPicker by remember { mutableStateOf(false) }
    var showDefaultNotifSoundPicker by remember { mutableStateOf(false) }
    var showCompletionSoundPicker by remember { mutableStateOf(false) }
    var showGoogleTasksImport by remember { mutableStateOf(false) }
    var autoStartHint by remember { mutableStateOf<String?>(null) }
    var oemLockConfirmed by remember { mutableStateOf(OemAutoStartHelper.isLockScreenConfirmed(context)) }
    var autoStartConfirmed by remember { mutableStateOf(OemAutoStartHelper.isAutoStartConfirmed(context)) }
    var batteryConfirmed by remember { mutableStateOf(OemAutoStartHelper.isBatteryConfirmed(context)) }

    BackHandler(enabled = selectedCategory != null) {
        selectedCategory = null
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableStateOf(0) }
    var accessibilityEnabled by remember { mutableStateOf(VigilGuardBridge.isAccessibilityServiceEnabled(context)) }
    var activityGranted by remember {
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
        activityGranted = granted
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityEnabled = VigilGuardBridge.isAccessibilityServiceEnabled(context)
                activityGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACTIVITY_RECOGNITION,
                    ) == PackageManager.PERMISSION_GRANTED
                oemLockConfirmed = OemAutoStartHelper.isLockScreenConfirmed(context)
                autoStartConfirmed = OemAutoStartHelper.isAutoStartConfirmed(context)
                batteryConfirmed = OemAutoStartHelper.isBatteryConfirmed(context)
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = onExportJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val content = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }
                if (!content.isNullOrBlank()) {
                    onImportJson(content)
                }
            }
        }
    }

    val hasNotifPerm = remember(refreshTick) { VigilNotificationHelper.hasNotificationPermission(context) }
    val canExact = remember(refreshTick) { VigilNotificationHelper.canScheduleExactAlarms(context) }
    val canFsi = remember(refreshTick) { VigilNotificationHelper.canUseFullScreenIntent(context) }
    val isBatteryUnrestricted = remember(refreshTick) { VigilNotificationHelper.isIgnoringBatteryOptimizations(context) }
    val batteryReady = isBatteryUnrestricted || batteryConfirmed
    val showOemLockScreenRow = remember { OemAutoStartHelper.needsOemLockScreenPopupPermission() }
    val showAutoStartRow = remember { OemAutoStartHelper.needsOemAutoStartPermission() }

    val coreChecks = listOfNotNull(
        hasNotifPerm,
        canExact,
        canFsi,
        if (showOemLockScreenRow) oemLockConfirmed else null,
        batteryReady,
        if (showAutoStartRow) autoStartConfirmed else null,
        accessibilityEnabled,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) activityGranted else null,
    )
    val grantedCount = coreChecks.count { it }
    val missingCount = coreChecks.size - grantedCount
    val aiButtonDismissed by remember {
        GeminiApiKeyStore.observeAiButtonDismissed(context)
    }.collectAsState()
    val hasSavedAiKey by remember {
        GeminiApiKeyStore.observeHasKey(context)
    }.collectAsState()

    val notificationGuide = PermissionGuideSpec(
        title = "Notifications",
        isGranted = hasNotifPerm,
        icon = Icons.Rounded.NotificationsActive,
        shortSummary = "Shows reminders, pinned alerts & Focus timer updates",
        whyWeNeedIt = "Without Notifications enabled, Android silently hides pre-reminders, pinned Clear-All-resistant tasks, and your Focus countdown banner.",
        howToEnableSteps = listOf(
            "Tap \"Allow\" or \"Open Settings\" below.",
            "Toggle \"Allow notifications\" ON.",
            "Keep Vigil's alarm and pinned reminder channels enabled.",
        ),
        actionLabel = if (!hasNotifPerm) "Allow / Open Settings" else "Open Settings",
        onOpenAction = {
            if (!hasNotifPerm) onRequestNotificationPermission()
            else runCatching { context.startActivity(VigilNotificationHelper.notificationSettingsIntent(context)) }
        },
    )

    val exactAlarmGuide = PermissionGuideSpec(
        title = "Exact Alarms",
        isGranted = canExact,
        icon = Icons.Rounded.Alarm,
        shortSummary = "Rings at the exact minute instead of being delayed",
        whyWeNeedIt = "Android batches normal reminders to save battery, which can make them ring 5–15 minutes late. Exact Alarms lets Vigil wake your phone at the precise minute you picked.",
        howToEnableSteps = listOf(
            "Tap \"Open Settings\" below.",
            "Find Vigil in the Alarms & Reminders list (if shown).",
            "Switch \"Allow setting alarms and reminders\" ON.",
        ),
        onOpenAction = {
            runCatching { context.startActivity(VigilNotificationHelper.exactAlarmSettingsIntent(context)) }
        },
    )

    val fullScreenGuide = PermissionGuideSpec(
        title = "Full-Screen Alerts",
        isGranted = canFsi,
        icon = Icons.Rounded.Fullscreen,
        shortSummary = "Wakes your lock screen for urgent alarms",
        whyWeNeedIt = "Allows Full-Screen Alarm tasks to turn on your display and pop up right over your lock screen without unlocking first. Android 14+ may turn this off by default for direct APK installs.",
        howToEnableSteps = listOf(
            "Tap \"Open Settings\" below.",
            "Turn ON \"Allow full-screen notifications\" for Vigil.",
            "On Xiaomi, Oppo, Vivo, or Realme phones, also open App Info → Other permissions and enable \"Show on Lock screen\" and \"Display pop-up windows while running in background\".",
        ),
        onOpenAction = {
            runCatching { context.startActivity(VigilNotificationHelper.fullScreenIntentSettingsIntent(context)) }
        },
    )

    val batteryGuide = PermissionGuideSpec(
        title = "Unrestricted Battery",
        isGranted = batteryReady,
        statusBadgeText = when {
            isBatteryUnrestricted -> "Enabled"
            batteryConfirmed -> "Confirmed"
            else -> "Action Needed"
        },
        icon = Icons.Rounded.BatteryChargingFull,
        shortSummary = "Stops Android from putting Vigil to sleep",
        whyWeNeedIt = "Battery Saver can kill background timers, pre-reminders, and home screen widget refreshes when your screen is off.",
        howToEnableSteps = listOf(
            "Tap \"Open Settings\" below.",
            "Find Vigil (or select \"All apps\" at the top).",
            "Choose \"Don't optimize\" or \"Unrestricted\".",
        ),
        note = if (!isBatteryUnrestricted && OemAutoStartHelper.needsOemAutoStartPermission()) {
            "On ${OemAutoStartHelper.deviceBrandLabel()} phones, setting Battery Saver to \"No restrictions\" may not update Android's check automatically — tap below once you've set it."
        } else null,
        isManuallyConfirmed = batteryConfirmed && !isBatteryUnrestricted,
        manualConfirmLabel = "I set it to Unrestricted / No restrictions",
        onToggleManualConfirm = if (isBatteryUnrestricted) null else {
            {
                val next = !batteryConfirmed
                OemAutoStartHelper.setBatteryConfirmed(context, next)
                batteryConfirmed = next
            }
        },
        onOpenAction = {
            runCatching { context.startActivity(VigilNotificationHelper.batteryOptimizationSettingsIntent()) }
        },
    )

    val oemLockScreenGuide = PermissionGuideSpec(
        title = "Lock Screen & Pop-up (${OemAutoStartHelper.deviceBrandLabel()})",
        isGranted = oemLockConfirmed,
        statusBadgeText = if (oemLockConfirmed) "Confirmed" else "Action Needed",
        icon = Icons.Rounded.Fullscreen,
        shortSummary = OemAutoStartHelper.oemLockScreenPopupSummary(),
        whyWeNeedIt = "Certain phone brands (${OemAutoStartHelper.deviceBrandLabel()} and similar ROMs) add private lock-screen and background pop-up switches on top of Android. Without them, alarms can stay hidden behind your lock screen until you unlock manually. Android does not let apps detect these switches automatically.",
        howToEnableSteps = OemAutoStartHelper.oemLockScreenPopupSteps(),
        note = "Android hides this private switch from apps — tap \"I turned this on\" after enabling it so this item shows a green check.",
        isManuallyConfirmed = oemLockConfirmed,
        manualConfirmLabel = "I turned this on",
        onToggleManualConfirm = {
            val next = !oemLockConfirmed
            OemAutoStartHelper.setLockScreenConfirmed(context, next)
            if (next) OemAutoStartHelper.setLockScreenBannerDismissed(context, true)
            oemLockConfirmed = next
        },
        onOpenAction = {
            val result = OemAutoStartHelper.openOemLockScreenPopupSettings(context)
            oemLockHint = "Opened ${result.destinationLabel}. After enabling it, tap here and choose \"I turned this on\"."
        },
    )

    LaunchedEffect(openOemGuideToken) {
        if (openOemGuideToken > 0 && showOemLockScreenRow) {
            selectedCategory = SettingsCategory.PERMISSIONS
            activeGuide = oemLockScreenGuide
        }
    }

    val autoStartGuide = PermissionGuideSpec(
        title = "Background Auto-Start",
        isGranted = autoStartConfirmed,
        statusBadgeText = if (autoStartConfirmed) "Confirmed" else "Action Needed",
        icon = Icons.Rounded.PowerSettingsNew,
        shortSummary = "Keeps alarms alive on ${OemAutoStartHelper.deviceBrandLabel()} phones",
        whyWeNeedIt = "Many phone brands add an extra background blocker on top of Android. Without Auto-Start, alarms and reminders can stop firing after clearing recent apps or rebooting.",
        howToEnableSteps = listOf(
            "Tap \"Open Settings\" below to jump to ${OemAutoStartHelper.deviceBrandLabel()}'s startup manager.",
            "Find Vigil in the list and turn \"Auto-start\" / \"Auto-launch\" ON.",
            "If shown, also allow \"Run in background\" or add Vigil to \"Never sleeping apps\".",
        ),
        note = "${OemAutoStartHelper.manufacturerTip()} Android hides this private switch from apps — tap \"I turned this on\" after enabling it.",
        isManuallyConfirmed = autoStartConfirmed,
        manualConfirmLabel = "I turned this on",
        onToggleManualConfirm = {
            val next = !autoStartConfirmed
            OemAutoStartHelper.setAutoStartConfirmed(context, next)
            autoStartConfirmed = next
        },
        onOpenAction = {
            val result = OemAutoStartHelper.openAutoStartSettings(context)
            autoStartHint = "Opened ${result.destinationLabel}. After enabling it, tap here and choose \"I turned this on\"."
        },
    )

    val accessibilityGuide = PermissionGuideSpec(
        title = "Accessibility Guard",
        isGranted = accessibilityEnabled,
        icon = Icons.Rounded.AccessibilityNew,
        shortSummary = "Locks ringing alarms & blocks apps during Focus Lock",
        whyWeNeedIt = "Optional power feature that keeps ringing alarms (including Test Alarm Lock) from being swiped away and blocks distracting apps during Focus sessions. Incoming & outgoing phone calls are always allowed.",
        howToEnableSteps = listOf(
            "Tap \"Open Settings\" below.",
            "Open \"Installed apps\" or \"Downloaded apps\".",
            "Tap \"Vigil Alarm & Focus Guard\" and toggle it ON.",
            "If Android shows \"Restricted setting\", open App Info → ⋮ menu → \"Allow restricted settings\" first.",
        ),
        note = "Privacy: Only checks the foreground app package name locally. Never reads screen text, passwords, or messages.",
        onOpenAction = {
            runCatching { context.startActivity(VigilGuardBridge.accessibilitySettingsIntent()) }
        },
    )

    val activityGuide = PermissionGuideSpec(
        title = "Physical Activity (Steps)",
        isGranted = activityGranted,
        icon = Icons.Rounded.DirectionsWalk,
        shortSummary = "Uses your phone's step chip for Walk Steps unlock",
        whyWeNeedIt = "Allows the Focus Lock Walk Steps challenge to fuse your phone's low-power hardware step detector with Vigil's adaptive Butterworth pedometer for maximum accuracy.",
        howToEnableSteps = listOf(
            "Tap \"Allow Permission\" below.",
            "Choose \"Allow\" when Android asks for Physical activity access.",
        ),
        actionLabel = "Allow Permission",
        note = "Even without this permission, Vigil's software Butterworth pedometer still works using the accelerometer.",
        onOpenAction = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                activityPermLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            }
        },
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val current = selectedCategory
        if (current == null) {
            // Categorized Settings Hub
            item {
                Column {
                    Text("CUSTOMIZATION", style = MonoTimeStyle, color = MaterialTheme.colorScheme.secondary)
                    Text("Settings", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground)
                }
            }

            if (missingCount > 0) {
                item {
                    Surface(
                        onClick = { selectedCategory = SettingsCategory.PERMISSIONS },
                        color = semantic.medium.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, semantic.medium.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_setup_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = semantic.medium)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Finish setup · $missingCount item${if (missingCount == 1) "" else "s"} need attention",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "Tap to see what each permission is for and how to turn it on.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Open Permissions")
                        }
                    }
                }
            }

            SettingsCategory.entries.forEach { category ->
                item(key = category.name) {
                    val badgeText = when (category) {
                        SettingsCategory.PERMISSIONS -> if (missingCount == 0) "All ready" else "$grantedCount/${coreChecks.size} ready"
                        SettingsCategory.AI -> when {
                            aiButtonDismissed -> "Hidden"
                            hasSavedAiKey -> "Ready"
                            else -> "Setup"
                        }
                        else -> null
                    }
                    val badgeColor = when {
                        category == SettingsCategory.PERMISSIONS && missingCount == 0 -> semantic.success
                        category == SettingsCategory.PERMISSIONS -> semantic.medium
                        category == SettingsCategory.AI && aiButtonDismissed -> MaterialTheme.colorScheme.onSurfaceVariant
                        category == SettingsCategory.AI && hasSavedAiKey -> semantic.success
                        category == SettingsCategory.AI -> semantic.medium
                        else -> MaterialTheme.colorScheme.primary
                    }
                    val accent = when (category) {
                        SettingsCategory.PERMISSIONS -> semantic.success
                        SettingsCategory.ALARMS -> semantic.critical
                        SettingsCategory.APPEARANCE -> MaterialTheme.colorScheme.primary
                        SettingsCategory.AI -> MaterialTheme.colorScheme.primary
                        SettingsCategory.DATA -> MaterialTheme.colorScheme.secondary
                        SettingsCategory.UPDATES -> semantic.success
                        SettingsCategory.ABOUT -> MaterialTheme.colorScheme.tertiary
                    }
                    SettingsCategoryHubCard(
                        category = category,
                        accent = accent,
                        badgeText = badgeText,
                        badgeColor = badgeColor,
                        onClick = { selectedCategory = category },
                    )
                }
            }

            // App Version / Build footer
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Vigil v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Signed for in-place updates · data & alarms preserved",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            // Focused Category Detail Header with Back button
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { selectedCategory = null },
                        modifier = Modifier.testTag("settings_back_to_hub"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Settings")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("SETTINGS", style = MonoTimeStyle, color = MaterialTheme.colorScheme.secondary)
                        Text(current.title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
                    }
                }
            }

            when (current) {
                SettingsCategory.PERMISSIONS -> {
                    item {
                        SettingsCard(
                            title = "Permissions & Readiness",
                            icon = Icons.Rounded.Shield,
                            accent = if (missingCount == 0) semantic.success else semantic.medium,
                        ) {
                            Text(
                                text = "Tap any item below to read why Vigil needs it and step-by-step instructions before opening Android Settings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            GuidedPermissionRow(
                                label = notificationGuide.title,
                                isGranted = hasNotifPerm,
                                description = notificationGuide.shortSummary,
                                onShowGuide = { activeGuide = notificationGuide },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            GuidedPermissionRow(
                                label = exactAlarmGuide.title,
                                isGranted = canExact,
                                description = exactAlarmGuide.shortSummary,
                                onShowGuide = { activeGuide = exactAlarmGuide },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            GuidedPermissionRow(
                                label = fullScreenGuide.title,
                                isGranted = canFsi,
                                description = fullScreenGuide.shortSummary,
                                onShowGuide = { activeGuide = fullScreenGuide },
                            )
                            if (showOemLockScreenRow) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                GuidedPermissionRow(
                                    label = oemLockScreenGuide.title,
                                    isGranted = oemLockConfirmed,
                                    statusText = "Done",
                                    description = if (oemLockConfirmed) {
                                        "Confirmed by you · tap to review"
                                    } else {
                                        oemLockHint ?: oemLockScreenGuide.shortSummary
                                    },
                                    buttonLabel = if (oemLockConfirmed) "Done" else "Guide",
                                    onShowGuide = { activeGuide = oemLockScreenGuide },
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            GuidedPermissionRow(
                                label = batteryGuide.title,
                                isGranted = batteryReady,
                                statusText = if (isBatteryUnrestricted) "OK" else "Done",
                                description = if (batteryConfirmed && !isBatteryUnrestricted) {
                                    "Confirmed by you · tap to review"
                                } else {
                                    batteryGuide.shortSummary
                                },
                                onShowGuide = { activeGuide = batteryGuide },
                            )
                            if (showAutoStartRow) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                GuidedPermissionRow(
                                    label = "Background Auto-Start (${OemAutoStartHelper.deviceBrandLabel()})",
                                    isGranted = autoStartConfirmed,
                                    statusText = "Done",
                                    description = if (autoStartConfirmed) {
                                        "Confirmed by you · tap to review"
                                    } else {
                                        autoStartHint ?: autoStartGuide.shortSummary
                                    },
                                    buttonLabel = if (autoStartConfirmed) "Done" else "Guide",
                                    onShowGuide = { activeGuide = autoStartGuide },
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            GuidedPermissionRow(
                                label = accessibilityGuide.title,
                                isGranted = accessibilityEnabled,
                                description = accessibilityGuide.shortSummary,
                                onShowGuide = { activeGuide = accessibilityGuide },
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                GuidedPermissionRow(
                                    label = activityGuide.title,
                                    isGranted = activityGranted,
                                    description = activityGuide.shortSummary,
                                    onShowGuide = { activeGuide = activityGuide },
                                )
                            }
                        }
                    }

                    item {
                        SettingsCard(
                            title = "Test Your Setup",
                            icon = Icons.Rounded.CheckCircle,
                            accent = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                text = "Test Alarm Lock runs full real alarm lockdown (Back/Home/Recents guard + Screen Pinning) so you can verify your setup safely. Incoming & outgoing phone calls remain allowed during Focus Lock.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onTestAlarm, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                                    Text("Test Alarm Lock", maxLines = 1)
                                }
                                OutlinedButton(onClick = onTestPersistent, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                                    Text("Test Pin", maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = { runCatching { context.startActivity(VigilNotificationHelper.appDetailsSettingsIntent(context)) } },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Open App Info (Restricted Settings & Battery)")
                            }
                        }
                    }
                }

                SettingsCategory.ALARMS -> {
                    item {
                        AlarmAudioCard(
                            settings = settings,
                            onUpdateSettings = onUpdateSettings,
                            onPickAlarmSound = { showDefaultAlarmSoundPicker = true },
                        )
                    }
                    item {
                        SnoozeAndPreRemindersCard(
                            settings = settings,
                            onUpdateSettings = onUpdateSettings,
                        )
                    }
                    item {
                        PersistentNotificationsCard(
                            settings = settings,
                            onUpdateSettings = onUpdateSettings,
                            onPickNotifSound = { showDefaultNotifSoundPicker = true },
                        )
                    }
                }

                SettingsCategory.APPEARANCE -> {
                    item {
                        AppearanceCard(
                            settings = settings,
                            onUpdateSettings = onUpdateSettings,
                        )
                    }
                    item {
                        TaskCompletionSoundCard(
                            settings = settings,
                            onUpdateSettings = onUpdateSettings,
                            onPickCompletionSound = { showCompletionSoundPicker = true },
                        )
                    }
                    item {
                        WidgetsManagerCard()
                    }
                }

                SettingsCategory.AI -> {
                    item {
                        SettingsCard(
                            title = "Vigil AI & API Key",
                            icon = Icons.Rounded.AutoAwesome,
                            accent = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                text = "Bring your own free Gemini API key — or connect any OpenAI-compatible provider (OpenRouter, Groq, OpenAI, or self-hosted). Direct HTTPS with no Firebase, no reCAPTCHA, and no VPN blocks.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Show AI Button on Tasks screen",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = if (aiButtonDismissed) {
                                            "Currently hidden. Toggle on or save a key to bring it back."
                                        } else {
                                            "Visible next to New Task button."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = !aiButtonDismissed,
                                    onCheckedChange = { show ->
                                        GeminiApiKeyStore.setAiButtonDismissed(context, !show)
                                    },
                                    modifier = Modifier.testTag("settings_ai_button_visibility_switch"),
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            AiApiKeySetupForm(
                                showTutorial = true,
                                tutorialInitiallyExpanded = !hasSavedAiKey,
                                tagPrefix = "settings_ai_setup",
                            )
                        }
                    }
                    item {
                        AiCustomInstructionsCard(
                            savedInstructions = settings.assistantCustomInstructions,
                            clarifyEnabled = settings.assistantClarifyEnabled,
                            onToggleClarify = { enabled ->
                                onUpdateSettings { it.copy(assistantClarifyEnabled = enabled) }
                            },
                            webSearchEnabled = settings.assistantWebSearchEnabled,
                            onToggleWebSearch = { enabled ->
                                onUpdateSettings { it.copy(assistantWebSearchEnabled = enabled) }
                            },
                            webSearchOrder = settings.assistantWebSearchOrder,
                            webSearchDisabled = settings.assistantWebSearchDisabled,
                            onUpdateWebSearchOrder = { newOrder ->
                                onUpdateSettings { it.copy(assistantWebSearchOrder = newOrder.map { b -> b.name }) }
                            },
                            onToggleWebSearchBackend = { backend, enabled ->
                                onUpdateSettings { current ->
                                    val next = current.assistantWebSearchDisabled.toMutableSet()
                                    if (enabled) next.remove(backend.name) else next.add(backend.name)
                                    current.copy(assistantWebSearchDisabled = next)
                                }
                            },
                            onSave = { updated ->
                                onUpdateSettings { it.copy(assistantCustomInstructions = updated.trim().take(2000)) }
                            },
                        )
                    }
                }

                SettingsCategory.DATA -> {
                    item {
                        GoogleTasksImportCard(onOpenImport = { showGoogleTasksImport = true })
                    }
                    item {
                        LocalBackupCard(
                            onExport = { exportLauncher.launch("vigil-tasks-backup.json") },
                            onImport = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                        )
                    }
                }

                SettingsCategory.UPDATES -> {
                    item {
                        InAppUpdatesCard(
                            settings = settings,
                            onUpdateSettings = onUpdateSettings,
                        )
                    }
                    item {
                        DiagnosticLogsCard(settings = settings)
                    }
                }

                SettingsCategory.ABOUT -> {
                    item {
                        SettingsCard(
                            title = "About Vigil & Credits",
                            icon = Icons.Rounded.Info,
                            accent = MaterialTheme.colorScheme.tertiary,
                        ) {
                            Text(
                                text = "Vigil is an uncompromising open-source focus lockdown and exact task alarm manager built to conquer distractions and protect your time.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Developer: BrightLantern\nRepository: github.com/MesbaHossein2010/VigilantTask\nSupport & Feedback: t.me/MesbaHossein",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { uriHandler.openUri("https://github.com/MesbaHossein2010/VigilantTask") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("GitHub", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { uriHandler.openUri("https://t.me/MesbaHossein") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Telegram", maxLines = 1)
                                }
                            }
                        }
                    }

                    item {
                        SettingsCard(
                            title = "Buy Me a Coffee",
                            icon = Icons.Rounded.LocalCafe,
                            accent = MaterialTheme.colorScheme.secondary,
                        ) {
                            Text(
                                text = "Vigil is free and open-source. If it helps protect your focus or keeps important alarms from slipping, you can support BrightLantern by reaching out on Telegram to arrange a coffee or donation.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = { uriHandler.openUri("https://t.me/MesbaHossein") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("about_donate_telegram_button"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocalCafe,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Continue to Telegram (@MesbaHossein)")
                            }
                        }
                    }
                }
            }
        }
    }

    activeGuide?.let { guide ->
        PermissionGuideDialog(
            spec = guide,
            onDismiss = { activeGuide = null },
        )
    }

    if (showDefaultAlarmSoundPicker) {
        SoundPickerDialog(
            title = "Default Alarm Sound",
            selectedSoundKey = settings.defaultAlarmSoundKey,
            allowCustomDeviceAudio = false,
            onSelectBundled = { key -> onUpdateSettings { it.copy(defaultAlarmSoundKey = key) } },
            onDismiss = { showDefaultAlarmSoundPicker = false },
        )
    }

    if (showDefaultNotifSoundPicker) {
        SoundPickerDialog(
            title = "Default Notification Sound",
            selectedSoundKey = settings.defaultNotifSoundKey,
            allowCustomDeviceAudio = false,
            onSelectBundled = { key -> onUpdateSettings { it.copy(defaultNotifSoundKey = key) } },
            onDismiss = { showDefaultNotifSoundPicker = false },
        )
    }

    if (showCompletionSoundPicker) {
        SoundPickerDialog(
            title = "Task Completion Sound",
            subtitle = "Tap play to preview. Played only when you complete a task, finish Focus, or tap the widget circle (never when dismissing or snoozing).",
            soundOptions = com.example.data.local.VigilCompletionSounds.options,
            selectedSoundKey = settings.taskCompletionSoundKey,
            allowCustomDeviceAudio = false,
            onSelectBundled = { key -> onUpdateSettings { it.copy(taskCompletionSoundKey = key) } },
            onDismiss = { showCompletionSoundPicker = false },
        )
    }

    if (showGoogleTasksImport) {
        GoogleTasksImportSheet(
            existingTasks = existingTasks,
            onConfirmImport = onImportGoogleTasks,
            onDismiss = { showGoogleTasksImport = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiCustomInstructionsCard(
    savedInstructions: String,
    clarifyEnabled: Boolean,
    onToggleClarify: (Boolean) -> Unit,
    webSearchEnabled: Boolean,
    onToggleWebSearch: (Boolean) -> Unit,
    webSearchOrder: List<String>,
    webSearchDisabled: Set<String>,
    onUpdateWebSearchOrder: (List<WebSearchBackend>) -> Unit,
    onToggleWebSearchBackend: (WebSearchBackend, Boolean) -> Unit,
    onSave: (String) -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val activeProvider by GeminiApiKeyStore.providerFlow.collectAsState()
    val hasTavilyKey by GeminiApiKeyStore.observeHasTavilyKey(context).collectAsState()
    val isGemini = activeProvider == com.example.ai.AiProvider.GEMINI
    val orderedBackends = remember(webSearchOrder) { WebSearchBackend.normalizeOrder(webSearchOrder) }
    val disabledBackends = remember(webSearchDisabled) { WebSearchBackend.normalizeDisabled(webSearchDisabled) }
    val firstReadyBackend = remember(orderedBackends, disabledBackends, hasTavilyKey, isGemini) {
        orderedBackends.firstOrNull { backend ->
            if (backend in disabledBackends) return@firstOrNull false
            when (backend) {
                WebSearchBackend.TAVILY -> hasTavilyKey
                WebSearchBackend.DUCKDUCKGO -> true
                WebSearchBackend.GEMINI_GROUNDING -> isGemini
            }
        }
    }
    var tavilyExpanded by remember { mutableStateOf(false) }
    var tavilyDraft by remember { mutableStateOf("") }
    var tavilyMessage by remember { mutableStateOf<String?>(null) }
    var tavilyIsError by remember { mutableStateOf(false) }
    val tavilyMasked = remember(hasTavilyKey) { GeminiApiKeyStore.maskedTavilyPreview(context) }
    var draft by remember(savedInstructions) { mutableStateOf(savedInstructions) }
    var showSavedBanner by remember { mutableStateOf(false) }
    val hasChanges = draft.trim() != savedInstructions.trim()
    val semantic = VigilThemeTokens.colors

    val quickSnippets = remember {
        listOf(
            "Ask if list is unclear",
            "Prefer 8:30 AM defaults",
            "Keep replies super brief",
            "Ask before alarms",
        )
    }

    LaunchedEffect(showSavedBanner) {
        if (showSavedBanner) {
            kotlinx.coroutines.delay(2500L)
            showSavedBanner = false
        }
    }

    SettingsCard(
        title = "Behavior & Custom Instructions",
        icon = Icons.Rounded.Tune,
        accent = MaterialTheme.colorScheme.secondary,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Ask clarifying questions",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (clarifyEnabled) {
                        "Rarely asks with quick chips when a required detail truly can't be guessed."
                    } else {
                        "Off — AI always guesses or uses sensible defaults right away."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = clarifyEnabled,
                onCheckedChange = onToggleClarify,
                modifier = Modifier.testTag("settings_ai_clarify_switch"),
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Live web search",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = when {
                        !webSearchEnabled -> "Off — AI relies only on your prompt and asks if a date is unknown."
                        firstReadyBackend != null -> "On — starts with ${firstReadyBackend.displayName}, falling back in the order below."
                        else -> "On — enable or configure at least one search source below."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = webSearchEnabled,
                onCheckedChange = onToggleWebSearch,
                modifier = Modifier.testTag("settings_ai_web_search_switch"),
            )
        }

        if (webSearchEnabled) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Search priority (checked top to bottom)",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                orderedBackends.forEachIndexed { index, backend ->
                    val isEnabled = backend !in disabledBackends
                    val statusText = when {
                        !isEnabled -> "Turned off — skipped"
                        backend == WebSearchBackend.TAVILY && !hasTavilyKey -> "No key saved — skipped (free, 1,000/mo)"
                        backend == WebSearchBackend.TAVILY -> "Key saved ($tavilyMasked)"
                        backend == WebSearchBackend.DUCKDUCKGO -> "Free, zero key — built-in browser search"
                        backend == WebSearchBackend.GEMINI_GROUNDING && !isGemini -> "Needs Gemini provider — skipped"
                        else -> "Uses Gemini key (requires billing)"
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isEnabled) {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        },
                        border = BorderStroke(
                            1.dp,
                            if (backend == firstReadyBackend) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_ai_search_priority_${backend.name.lowercase()}"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 2.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (backend == firstReadyBackend) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    modifier = Modifier.size(24.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "${index + 1}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (backend == firstReadyBackend) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = backend.displayName,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isEnabled) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (backend == WebSearchBackend.TAVILY && hasTavilyKey && isEnabled) {
                                            semantic.success
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = isEnabled,
                                    onCheckedChange = { checked -> onToggleWebSearchBackend(backend, checked) },
                                    modifier = Modifier.testTag("settings_ai_search_toggle_${backend.name.lowercase()}"),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (backend == firstReadyBackend) "Checked first" else "",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 34.dp),
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            val mutable = orderedBackends.toMutableList()
                                            val prev = mutable[index - 1]
                                            mutable[index - 1] = backend
                                            mutable[index] = prev
                                            onUpdateWebSearchOrder(mutable)
                                        },
                                        enabled = index > 0,
                                        modifier = Modifier.testTag("settings_ai_search_up_${backend.name.lowercase()}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowUp,
                                            contentDescription = "Move ${backend.displayName} up",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val mutable = orderedBackends.toMutableList()
                                            val next = mutable[index + 1]
                                            mutable[index + 1] = backend
                                            mutable[index] = next
                                            onUpdateWebSearchOrder(mutable)
                                        },
                                        enabled = index < orderedBackends.lastIndex,
                                        modifier = Modifier.testTag("settings_ai_search_down_${backend.name.lowercase()}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Move ${backend.displayName} down",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasTavilyKey) "Tavily key saved ($tavilyMasked)" else "Optional: Free Tavily search key",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                color = if (hasTavilyKey) semantic.success else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "1,000 searches/mo free, no card. More reliable than free built-in search.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { tavilyExpanded = !tavilyExpanded },
                            modifier = Modifier.testTag("settings_ai_tavily_toggle"),
                        ) {
                            Text(if (tavilyExpanded) "Hide" else if (hasTavilyKey) "Manage" else "Add")
                        }
                    }

                    if (tavilyExpanded) {
                        OutlinedTextField(
                            value = tavilyDraft,
                            onValueChange = {
                                tavilyDraft = it
                                tavilyMessage = null
                            },
                            label = { Text("Tavily API key (tvly-...)") },
                            singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_ai_tavily_key_input"),
                        )
                        if (!tavilyMessage.isNullOrBlank()) {
                            Text(
                                text = tavilyMessage.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (tavilyIsError) MaterialTheme.colorScheme.error else semantic.success,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = { runCatching { uriHandler.openUri(TAVILY_KEY_URL) } },
                                modifier = Modifier.testTag("settings_ai_tavily_get_key"),
                            ) {
                                Text("Get free key")
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (hasTavilyKey) {
                                    TextButton(
                                        onClick = {
                                            GeminiApiKeyStore.clearTavilyKey(context)
                                            tavilyDraft = ""
                                            tavilyIsError = false
                                            tavilyMessage = "Removed Tavily key. Using free fallback."
                                        },
                                        modifier = Modifier.testTag("settings_ai_tavily_clear"),
                                    ) {
                                        Text("Clear")
                                    }
                                }
                                Button(
                                    onClick = {
                                        GeminiApiKeyStore.saveTavilyKey(context, tavilyDraft)
                                            .onSuccess { masked ->
                                                tavilyDraft = ""
                                                tavilyIsError = false
                                                tavilyMessage = "Saved ($masked)."
                                            }
                                            .onFailure { err ->
                                                tavilyIsError = true
                                                tavilyMessage = err.message ?: "Invalid key."
                                            }
                                    },
                                    enabled = tavilyDraft.isNotBlank(),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("settings_ai_tavily_save"),
                                ) {
                                    Text("Save")
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Text(
            text = "Guide how Vigil AI creates, organizes, and talks about your tasks. Applies to both chat and voice commands.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = draft,
            onValueChange = { if (it.length <= 2000) draft = it },
            label = { Text("Instructions for Vigil AI") },
            placeholder = {
                Text("e.g., Put errands in Shopping. Use short replies. Ask before creating full-screen alarms.")
            },
            minLines = 3,
            maxLines = 6,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_ai_custom_instructions_input"),
            supportingText = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (showSavedBanner) "Saved" else "Local only · sent with AI requests",
                        color = if (showSavedBanner) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("${draft.length} / 2000")
                }
            },
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            quickSnippets.forEach { snippet ->
                FilterChip(
                    selected = draft.contains(snippet, ignoreCase = true),
                    onClick = {
                        if (!draft.contains(snippet, ignoreCase = true)) {
                            val next = if (draft.isBlank()) {
                                "- $snippet."
                            } else {
                                "${draft.trimEnd()}\n- $snippet."
                            }
                            if (next.length <= 2000) draft = next
                        }
                    },
                    label = { Text(snippet) },
                    modifier = Modifier.testTag("settings_ai_instruction_chip"),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (draft.isNotEmpty() || savedInstructions.isNotEmpty()) {
                TextButton(
                    onClick = {
                        draft = ""
                        onSave("")
                        showSavedBanner = true
                    },
                    modifier = Modifier.testTag("settings_ai_custom_instructions_clear"),
                ) {
                    Text("Clear")
                }
                Spacer(modifier = Modifier.width(8.dp))
            }
            Button(
                onClick = {
                    onSave(draft)
                    showSavedBanner = true
                },
                enabled = hasChanges,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("settings_ai_custom_instructions_save"),
            ) {
                Text("Save")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsCategoryHubCard(
    category: SettingsCategory,
    accent: Color,
    badgeText: String?,
    badgeColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_category_${category.name.lowercase()}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = category.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    if (badgeText != null) {
                        Surface(
                            color = badgeColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(99.dp),
                        ) {
                            Text(
                                text = badgeText,
                                style = MonoTimeStyle,
                                color = badgeColor,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = category.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open ${category.title}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InAppUpdatesCard(
    settings: AlarmSettings,
    onUpdateSettings: ((AlarmSettings) -> AlarmSettings) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val semantic = VigilThemeTokens.colors

    var updateStatus by remember { mutableStateOf<String?>(null) }
    var updateError by remember { mutableStateOf(false) }
    var latestRelease by remember { mutableStateOf<GitHubReleaseInfo?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateProgress by remember {
        mutableStateOf(UpdateProgress(stage = UpdateStage.IDLE, message = ""))
    }
    val hasUpdate = latestRelease?.isNewerThan(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME) == true

    fun applyResult(result: UpdateCheckResult) {
        when (result) {
            is UpdateCheckResult.Success -> {
                latestRelease = result.release
                updateError = false
                updateStatus = if (result.release.isNewerThan(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)) {
                    "Update available: ${result.release.displayLabel}"
                } else {
                    "You are on the latest version (v${BuildConfig.VERSION_NAME} · Build ${BuildConfig.VERSION_CODE})"
                }
            }
            is UpdateCheckResult.Error -> {
                latestRelease = null
                updateError = true
                updateStatus = result.message
            }
        }
    }

    fun runUpdate(forceRedownload: Boolean) {
        val release = latestRelease ?: return
        scope.launch {
            updateError = false
            GitHubUpdateChecker.downloadAndInstall(
                context = context,
                release = release,
                forceRedownload = forceRedownload,
            ) { next ->
                updateProgress = next
            }
        }
    }

    LaunchedEffect(settings.updateChannel) {
        isCheckingUpdate = true
        latestRelease = null
        updateError = false
        updateStatus = "Checking ${settings.updateChannel.label} releases..."
        val result = GitHubUpdateChecker.fetchLatestRelease(settings.updateChannel)
        isCheckingUpdate = false
        applyResult(result)
    }

    SettingsCard(
        title = "In-App Updates",
        icon = Icons.Rounded.CloudDownload,
        accent = semantic.success,
    ) {
        val currentChannelLabel = if (BuildConfig.RELEASE_CHANNEL.equals("preview", true)) {
            "Unstable"
        } else {
            "Stable"
        }
        Text(
            text = "Installed: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) · $currentChannelLabel build",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Release channel selector (Stable as primary, Unstable hidden/discreetly at the bottom)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val isPreview = settings.updateChannel == UpdateChannel.PREVIEW
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Update Channel",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (isPreview) "Unstable Preview Channel active" else UpdateChannel.STABLE.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (isPreview) {
                    Button(
                        onClick = {
                            onUpdateSettings {
                                it.copy(
                                    updateChannel = UpdateChannel.STABLE,
                                    updateIgnoredVersionKey = "",
                                    updateRemindAfterMillis = 0L,
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("update_channel_stable"),
                    ) {
                        Text("Switch to Stable", maxLines = 1)
                    }
                } else {
                    Button(
                        onClick = { },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("update_channel_stable"),
                    ) {
                        Text("Stable (Active)", maxLines = 1)
                    }
                }
            }

            // Discreet, small toggle at the bottom for Unstable / Preview channel so normal users don't click it by accident
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        val nextChannel = if (isPreview) UpdateChannel.STABLE else UpdateChannel.PREVIEW
                        onUpdateSettings {
                            it.copy(
                                updateChannel = nextChannel,
                                updateIgnoredVersionKey = "",
                                updateRemindAfterMillis = 0L,
                            )
                        }
                    },
                    modifier = Modifier.testTag("toggle_preview_channel_btn"),
                ) {
                    Text(
                        text = if (isPreview) "Preview Channel active (Tap to switch to Stable)" else "Switch to Unstable Channel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (isPreview) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = semantic.medium.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, semantic.medium.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("unstable_channel_warning"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = "Warning",
                            tint = semantic.medium,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Warning: Unstable test builds",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = semantic.medium,
                            )
                            Text(
                                text = "Unstable releases may be buggy or incomplete. Only use for testing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        if (updateStatus != null) {
            Text(
                text = updateStatus!!,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = when {
                    updateError -> semantic.critical
                    hasUpdate && latestRelease?.isPrerelease == true -> semantic.medium
                    hasUpdate -> semantic.success
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
        }
        if (latestRelease?.releaseNotes?.isNotBlank() == true) {
            Text(
                text = latestRelease!!.releaseNotes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
            )
        }
        UpdateProgressPanel(
            progress = updateProgress,
            fallbackApkUrl = latestRelease?.apkDownloadUrl,
            onRetryInstaller = { runUpdate(false) },
            onRetryDownload = { runUpdate(true) },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        isCheckingUpdate = true
                        updateError = false
                        updateProgress = UpdateProgress(stage = UpdateStage.IDLE, message = "")
                        updateStatus = "Checking ${settings.updateChannel.label} releases..."
                        val result = GitHubUpdateChecker.fetchLatestRelease(settings.updateChannel)
                        isCheckingUpdate = false
                        applyResult(result)
                    }
                },
                enabled = !isCheckingUpdate && !updateProgress.isBusy,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(if (isCheckingUpdate) "Checking..." else "Check for Updates", maxLines = 1)
            }

            val apkUrl = latestRelease?.apkDownloadUrl
            if (apkUrl != null && hasUpdate &&
                (updateProgress.stage == UpdateStage.IDLE || updateProgress.isBusy)
            ) {
                Button(
                    onClick = { runUpdate(false) },
                    enabled = !updateProgress.isBusy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        when (updateProgress.stage) {
                            UpdateStage.CONNECTING -> "Connecting..."
                            UpdateStage.VERIFYING -> "Verifying..."
                            UpdateStage.SAVING -> "Saving..."
                            UpdateStage.DOWNLOADING -> "Downloading..."
                            else -> "Install Update"
                        },
                        maxLines = 1,
                    )
                }
            }
        }
        if (updateError) {
            OutlinedButton(
                onClick = { uriHandler.openUri(GitHubUpdateChecker.RELEASES_PAGE_URL) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Open GitHub Releases in Browser")
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Automatic update notifications", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Periodically check GitHub and notify you only when a new Stable release is ready",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.autoCheckUpdatesEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(autoCheckUpdatesEnabled = enabled) }
                },
            )
        }
        if (settings.updateIgnoredVersionKey.isNotBlank()) {
            OutlinedButton(
                onClick = {
                    onUpdateSettings {
                        it.copy(
                            updateIgnoredVersionKey = "",
                            updateRemindAfterMillis = 0L,
                            updateLastNotifiedVersionKey = "",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Reset dismissed update prompt")
            }
        }
    }
}

@Composable
private fun DiagnosticLogsCard(
    settings: AlarmSettings,
) {
    val context = LocalContext.current
    val semantic = VigilThemeTokens.colors

    var copiedHint by remember { mutableStateOf<String?>(null) }
    var logCount by remember { mutableStateOf(VigilDiagnostics.entryCount()) }

    SettingsCard(
        title = "Diagnostic Logs",
        icon = Icons.Rounded.BugReport,
        accent = MaterialTheme.colorScheme.primary,
    ) {
        Text(
            text = "Copy or share device model, Android version, permission status, AI provider state, and recent error/crash logs for bug reports. No tasks, notes, API keys, or chat messages are included.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "$logCount event${if (logCount == 1) "" else "s"} stored locally",
            style = MonoTimeStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (copiedHint != null) {
            Text(
                text = copiedHint!!,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = semantic.success,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    val len = VigilDiagnostics.copyReportToClipboard(context, settings)
                    logCount = VigilDiagnostics.entryCount()
                    copiedHint = "Copied diagnostic report ($len chars) to clipboard."
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("about_copy_logs_button"),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy Logs", maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    VigilDiagnostics.shareReport(context, settings)
                    copiedHint = null
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("about_share_logs_button"),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share", maxLines = 1)
            }
        }
        OutlinedButton(
            onClick = {
                VigilDiagnostics.clear(context)
                logCount = VigilDiagnostics.entryCount()
                copiedHint = "Cleared previous logs."
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("about_clear_logs_button"),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Clear Stored Logs")
        }
    }
}
