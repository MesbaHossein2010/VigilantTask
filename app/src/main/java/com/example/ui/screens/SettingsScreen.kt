package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.alarm.VigilNotificationHelper
import com.example.data.importdata.ImportedGoogleTaskDraft
import com.example.data.local.AlarmSettings
import com.example.data.local.DeliveryMode
import com.example.data.local.DismissMode
import com.example.data.local.TaskWithDetails
import com.example.data.local.ThemeMode
import com.example.data.local.TimeoutAction
import com.example.data.local.VibrationPattern
import com.example.data.local.VigilSoundCatalog
import com.example.ui.components.GoogleTasksImportSheet
import com.example.ui.components.SoundPickerDialog
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.OemAutoStartHelper
import com.example.util.TimeFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = VigilThemeTokens.colors

    var showDefaultAlarmSoundPicker by remember { mutableStateOf(false) }
    var showDefaultNotifSoundPicker by remember { mutableStateOf(false) }
    var showAccessibilityDialog by remember { mutableStateOf(false) }
    var showGoogleTasksImport by remember { mutableStateOf(false) }
    var autoStartHint by remember { mutableStateOf<String?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var accessibilityEnabled by remember {
        mutableStateOf(com.example.guard.VigilGuardBridge.isAccessibilityServiceEnabled(context))
    }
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
                accessibilityEnabled = com.example.guard.VigilGuardBridge.isAccessibilityServiceEnabled(context)
                activityGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACTIVITY_RECOGNITION,
                    ) == PackageManager.PERMISSION_GRANTED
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

    val hasNotifPerm = VigilNotificationHelper.hasNotificationPermission(context)
    val canExact = VigilNotificationHelper.canScheduleExactAlarms(context)
    val canFsi = VigilNotificationHelper.canUseFullScreenIntent(context)
    val isBatteryUnrestricted = VigilNotificationHelper.isIgnoringBatteryOptimizations(context)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column {
                Text(
                    text = "CUSTOMIZATION",
                    style = MonoTimeStyle,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        // System Readiness & Diagnostics
        item {
            SettingsCard(title = "Alarm Readiness", icon = Icons.Rounded.Shield, accent = semantic.success) {
                DiagnosticRow(
                    label = "Notifications",
                    isGranted = hasNotifPerm,
                    description = "Required for pre-reminders & pinned alerts",
                    onFix = {
                        if (!hasNotifPerm) onRequestNotificationPermission()
                        else runCatching { context.startActivity(VigilNotificationHelper.notificationSettingsIntent(context)) }
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DiagnosticRow(
                    label = "Exact Alarms",
                    isGranted = canExact,
                    description = "Fires tasks at the exact minute, bypassing Doze",
                    onFix = { runCatching { context.startActivity(VigilNotificationHelper.exactAlarmSettingsIntent(context)) } },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DiagnosticRow(
                    label = "Full-Screen Alerts",
                    isGranted = canFsi,
                    description = "Allows high-priority alarms to wake your screen",
                    onFix = { runCatching { context.startActivity(VigilNotificationHelper.fullScreenIntentSettingsIntent(context)) } },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DiagnosticRow(
                    label = "Unrestricted Battery",
                    isGranted = isBatteryUnrestricted,
                    description = "Prevents Android from throttling pre-reminders or widgets in background",
                    onFix = { runCatching { context.startActivity(VigilNotificationHelper.batteryOptimizationSettingsIntent()) } },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Background Auto-Start (${OemAutoStartHelper.deviceBrandLabel()})",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = autoStartHint ?: OemAutoStartHelper.manufacturerTip(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = {
                            val result = OemAutoStartHelper.openAutoStartSettings(context)
                            autoStartHint = "Opened ${result.destinationLabel}. Enable Auto-Start / Unrestricted background activity for Vigil."
                        },
                    ) {
                        Text("Open")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DiagnosticRow(
                    label = "Accessibility Guard",
                    isGranted = accessibilityEnabled,
                    description = "Makes ringing alarms non-exitable & blocks distracting apps during Focus Lock",
                    onFix = { showAccessibilityDialog = true },
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DiagnosticRow(
                        label = "Physical Activity (Steps)",
                        isGranted = activityGranted,
                        description = "Enables accurate hardware step sensor for Focus Walk Steps unlock challenges",
                        onFix = {
                            activityPermLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                        },
                    )
                }
                Text(
                    text = "Tip: Test Alarm always runs full real alarm lockdown (Back/Home/Recents guard + Screen Pinning) so you can verify your lock setup before relying on a real alarm.",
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
                    Text("Open App Info (Background & Battery)")
                }
            }
        }

        // Appearance
        item {
            SettingsCard(title = "Appearance", icon = Icons.Rounded.Palette, accent = MaterialTheme.colorScheme.primary) {
                Text("Theme mode", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                            label = { Text(mode.label) },
                        )
                    }
                }
                SwitchRow(
                    title = "Material You Dynamic Color",
                    subtitle = "Blend system wallpaper tones on Android 12+",
                    checked = settings.dynamicColor,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(dynamicColor = checked) } },
                )
            }
        }

        // Full-Screen Alarm Behavior
        item {
            SettingsCard(title = "Alarm Audio & Duration", icon = Icons.Rounded.Alarm, accent = semantic.critical) {
                SoundSelectRow(
                    label = "Default alarm sound",
                    soundLabel = VigilSoundCatalog.byKey(settings.defaultAlarmSoundKey).label,
                    onClick = { showDefaultAlarmSoundPicker = true },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Ring duration before timeout", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(30, 60, 120, 300, 600, 0).forEach { sec ->
                        FilterChip(
                            selected = settings.alarmTimeoutSeconds == sec,
                            onClick = { onUpdateSettings { it.copy(alarmTimeoutSeconds = sec) } },
                            label = { Text(TimeFormatters.formatDurationSeconds(sec)) },
                        )
                    }
                }

                Text("When alarm times out", style = MaterialTheme.typography.titleSmall)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TimeoutAction.entries.forEach { action ->
                        val selected = settings.timeoutAction == action
                        Surface(
                            onClick = { onUpdateSettings { it.copy(timeoutAction = action) } },
                            color = if (selected) semantic.critical.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            border = if (selected) BorderStroke(1.2.dp, semantic.critical) else null,
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(action.label, style = MaterialTheme.typography.titleSmall)
                                Text(action.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                Text("Volume fade-in", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Off", 10 to "10s", 15 to "15s", 30 to "30s", 60 to "60s").forEach { (sec, label) ->
                        FilterChip(
                            selected = settings.fadeInSeconds == sec,
                            onClick = { onUpdateSettings { it.copy(fadeInSeconds = sec) } },
                            label = { Text(label) },
                        )
                    }
                }

                Text("Dismissal safeguard", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DismissMode.entries.forEach { dm ->
                        FilterChip(
                            selected = settings.dismissMode == dm,
                            onClick = { onUpdateSettings { it.copy(dismissMode = dm) } },
                            label = { Text(dm.label) },
                        )
                    }
                }

                SwitchRow(
                    title = "Override silent / ring mode",
                    subtitle = "Uses dedicated Alarm audio stream so alerts stay audible",
                    checked = settings.overrideSilentMode,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(overrideSilentMode = c) } },
                )
                SwitchRow(
                    title = "Keep screen awake while ringing",
                    subtitle = "Prevents display timeout until you respond",
                    checked = settings.keepScreenOn,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(keepScreenOn = c) } },
                )
                SwitchRow(
                    title = "Strict alarm guard (no easy exit)",
                    subtitle = "Re-alerts and brings the alarm right back if minimized without Snooze, Complete, or Dismiss",
                    checked = settings.strictAlarmGuard,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(strictAlarmGuard = c) } },
                )
                SwitchRow(
                    title = "Pin screen while ringing (optional)",
                    subtitle = "Also uses Android Screen Pinning on top of Accessibility Guard to block home/recents swipes",
                    checked = settings.pinScreenOnAlarm,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(pinScreenOnAlarm = c) } },
                )
                SwitchRow(
                    title = "Vibration",
                    subtitle = "Vibrate alongside warning audio",
                    checked = settings.vibrationEnabled,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(vibrationEnabled = c) } },
                )
                if (settings.vibrationEnabled) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        VibrationPattern.entries.forEach { vp ->
                            FilterChip(
                                selected = settings.vibrationPattern == vp,
                                onClick = { onUpdateSettings { it.copy(vibrationPattern = vp) } },
                                label = { Text(vp.label) },
                            )
                        }
                    }
                }
            }
        }

        // Snooze & Pre-Reminders
        item {
            SettingsCard(title = "Snooze & Pre-Reminders", icon = Icons.Rounded.Snooze, accent = semantic.medium) {
                Text("Default snooze duration", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3, 5, 10, 15, 20, 30).forEach { min ->
                        FilterChip(
                            selected = settings.defaultSnoozeMinutes == min,
                            onClick = { onUpdateSettings { it.copy(defaultSnoozeMinutes = min) } },
                            label = { Text("${min}m") },
                        )
                    }
                }

                Text("Quick snooze buttons on alarm screen", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3, 5, 10, 15, 20, 30, 45, 60).forEach { min ->
                        val active = settings.snoozePresets.contains(min)
                        FilterChip(
                            selected = active,
                            onClick = {
                                onUpdateSettings { s ->
                                    val next = if (active && s.snoozePresets.size > 1) s.snoozePresets - min
                                    else (s.snoozePresets + min).distinct().sorted()
                                    s.copy(snoozePresets = next)
                                }
                            },
                            label = { Text(TimeFormatters.formatSnoozeChip(min)) },
                        )
                    }
                }

                Text("Max auto-snooze repeats", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 5, 10).forEach { count ->
                        FilterChip(
                            selected = settings.maxAutoSnoozes == count,
                            onClick = { onUpdateSettings { it.copy(maxAutoSnoozes = count) } },
                            label = { Text("${count}×") },
                        )
                    }
                }

                Text("Default pre-reminders for new priority tasks", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 10, 15, 30, 60, 120).forEach { min ->
                        val active = settings.defaultPreReminders.contains(min)
                        FilterChip(
                            selected = active,
                            onClick = {
                                onUpdateSettings { s ->
                                    val next = if (active) s.defaultPreReminders - min
                                    else (s.defaultPreReminders + min).distinct().sortedDescending()
                                    s.copy(defaultPreReminders = next)
                                }
                            },
                            label = { Text(TimeFormatters.formatMinutesChip(min)) },
                        )
                    }
                }

                Text("Default alert mode for new tasks", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DeliveryMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.defaultDeliveryMode == mode,
                            onClick = { onUpdateSettings { it.copy(defaultDeliveryMode = mode) } },
                            label = { Text(mode.label.substringBefore(" ")) },
                        )
                    }
                }
            }
        }

        // Persistent Notifications
        item {
            SettingsCard(title = "Persistent Notifications", icon = Icons.Rounded.NotificationsActive, accent = semantic.low) {
                SoundSelectRow(
                    label = "Default notification sound",
                    soundLabel = VigilSoundCatalog.byKey(settings.defaultNotifSoundKey).label,
                    onClick = { showDefaultNotifSoundPicker = true },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchRow(
                    title = "Resist Clear All button",
                    subtitle = "Pins reminders as ongoing alerts so clearing your shade won't lose them",
                    checked = settings.stickyNotifications,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(stickyNotifications = c) } },
                )
                SwitchRow(
                    title = "Re-post if accidentally swiped",
                    subtitle = "Automatically brings back incomplete pinned reminders until Done or Rescheduled",
                    checked = settings.repostOnSwipe,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(repostOnSwipe = c) } },
                )
                SwitchRow(
                    title = "Confirm before deleting tasks",
                    subtitle = "Show confirmation dialog before deleting tasks & canceling alarms",
                    checked = settings.confirmDelete,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(confirmDelete = c) } },
                )
            }
        }

        // Home Screen Widgets Manager
        item {
            SettingsCard(title = "Home Screen Widgets", icon = Icons.Rounded.Palette, accent = MaterialTheme.colorScheme.secondary) {
                Text(
                    text = "Widgets automatically mirror Vigil's theme & colors (or pick custom colors + opacity per widget). Resize any widget to switch between Compact, Standard, and Expanded layouts with richer task details.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val widgetManager = android.appwidget.AppWidgetManager.getInstance(context)
                val todayIds = widgetManager.getAppWidgetIds(
                    android.content.ComponentName(context, com.example.widget.TodayListWidgetProvider::class.java)
                )
                val nextIds = widgetManager.getAppWidgetIds(
                    android.content.ComponentName(context, com.example.widget.NextAlarmWidgetProvider::class.java)
                )
                val allIds = todayIds.map { it to "Tasks Widget" } + nextIds.map { it to "Next Alarm Widget" }

                if (allIds.isNotEmpty()) {
                    allIds.forEachIndexed { idx, (id, label) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("$label #${idx + 1}", style = MaterialTheme.typography.titleSmall)
                            TextButton(
                                onClick = {
                                    val i = android.content.Intent(context, com.example.widget.WidgetConfigureActivity::class.java).apply {
                                        putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                                    }
                                    context.startActivity(i)
                                }
                            ) {
                                Text("Customize")
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = { com.example.widget.WidgetUpdater.updateAllWidgets(context) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Refresh & Sync All Widgets")
                }
            }
        }

        // Google Tasks Import (Serverless OAuth + Takeout JSON)
        item {
            SettingsCard(
                title = "Google Tasks Import",
                icon = Icons.Rounded.CloudDownload,
                accent = MaterialTheme.colorScheme.secondary,
            ) {
                Text(
                    text = "Import directly from Google Tasks without a server using on-device OAuth or a Google Takeout Tasks.json export. Review every task and assign Vigil priorities, full-screen alarms, and pre-reminders before saving.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                androidx.compose.material3.Button(
                    onClick = { showGoogleTasksImport = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import & Prioritize Tasks")
                }
            }
        }

        // Local Backup & Restore (SAF zero-permission)
        item {
            SettingsCard(title = "Local Backup & Restore", icon = Icons.Rounded.Download, accent = MaterialTheme.colorScheme.primary) {
                Text(
                    text = "Tasks are stored privately on this device. Export a JSON snapshot anytime to back up or move your lists.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { exportLauncher.launch("vigil-tasks-backup.json") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export JSON")
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import JSON")
                    }
                }
            }
        }

        // App Version / Build footer for verifying in-place updates
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Vigil v${com.example.BuildConfig.VERSION_NAME} (Build ${com.example.BuildConfig.VERSION_CODE})",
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

    if (showAccessibilityDialog) {
        com.example.ui.components.AccessibilityDisclosureDialog(
            onOpenSettings = {
                showAccessibilityDialog = false
                runCatching { context.startActivity(com.example.guard.VigilGuardBridge.accessibilitySettingsIntent()) }
            },
            onDismiss = { showAccessibilityDialog = false },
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

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            content()
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    isGranted: Boolean,
    description: String,
    onFix: () -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (isGranted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (isGranted) semantic.success else semantic.medium,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!isGranted) {
            TextButton(onClick = onFix) { Text("Enable") }
        } else {
            Text("OK", style = MonoTimeStyle, color = semantic.success, modifier = Modifier.padding(horizontal = 8.dp))
        }
    }
}

@Composable
private fun SoundSelectRow(
    label: String,
    soundLabel: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text(soundLabel, style = MonoTimeStyle, color = MaterialTheme.colorScheme.primary)
            }
            Text("Change", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
