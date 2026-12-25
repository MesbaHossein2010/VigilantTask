package com.example.focus

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.VigilApplication
import com.example.data.local.FocusMode
import com.example.data.local.FocusSessionState
import com.example.data.local.ThemeMode
import com.example.guard.InstalledAppsHelper
import com.example.guard.VigilGuardBridge
import com.example.ui.theme.AlarmClockStyle
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilTheme
import com.example.ui.theme.VigilThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class FocusLockActivity : ComponentActivity() {

    private var userUnlocked = false
    private var completedShown = false
    private var expectingExternalResult = false
    private var currentSession = FocusSessionState()
    private val blockedAppLabelState = mutableStateOf<String?>(null)
    private val openAllowedAppsSignal = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val app = application as VigilApplication
        consumeBlockedAttemptExtra(intent)

        // Never finish() straight back onto a blocked app underneath!
        // In BLOCK_SELECTED_APPS mode, Back returns cleanly to Home.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    completedShown || userUnlocked || !currentSession.isActive -> finish()
                    currentSession.focusMode == FocusMode.BLOCK_SELECTED_APPS -> {
                        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_HOME)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        runCatching { startActivity(homeIntent) }
                    }
                    // STRICT_LOCKDOWN: swallow Back completely
                }
            }
        })

        val showCompleteExtra = intent.getBooleanExtra(EXTRA_SHOW_COMPLETE, false)
        val completeLabelExtra = intent.getStringExtra(EXTRA_COMPLETE_LABEL)
        val completeMinutesExtra = intent.getIntExtra(EXTRA_COMPLETE_MINUTES, 0)
        if (intent.getBooleanExtra(EXTRA_OPEN_ALLOWED_APPS, false)) {
            openAllowedAppsSignal.value = true
            intent.removeExtra(EXTRA_OPEN_ALLOWED_APPS)
        }

        setContent {
            val settings by app.settingsRepository.settingsFlow.collectAsStateWithLifecycle(
                initialValue = com.example.data.local.AlarmSettings()
            )
            val session by app.focusRepository.sessionFlow.collectAsStateWithLifecycle(
                initialValue = FocusSessionState()
            )
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val blockedAppLabel by blockedAppLabelState

            LaunchedEffect(session) {
                currentSession = session
                if (session.isActive) {
                    VigilGuardBridge.syncFocusSession(this@FocusLockActivity, session)
                    com.example.guard.VigilGuardAccessibilityService.notifyStateChanged()
                }
                val shouldPin = session.isActive &&
                    session.focusMode == FocusMode.STRICT_LOCKDOWN &&
                    session.pinScreen &&
                    !expectingExternalResult &&
                    !completedShown &&
                    !userUnlocked
                if (shouldPin) {
                    runCatching { startLockTask() }
                }
            }

            LaunchedEffect(blockedAppLabel) {
                if (blockedAppLabel != null) {
                    delay(4500L)
                    blockedAppLabelState.value = null
                }
            }

            VigilTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor,
                appPalette = settings.appPalette,
            ) {
                FocusLockScreen(
                    session = session,
                    blockedAppBanner = blockedAppLabel,
                    forcedComplete = showCompleteExtra,
                    forcedCompleteLabel = completeLabelExtra ?: session.label,
                    forcedCompleteMinutes = completeMinutesExtra.takeIf { it > 0 } ?: session.durationMinutes,
                    accessibilityActive = VigilGuardBridge.isAccessibilityServiceEnabled(this@FocusLockActivity),
                    openAllowedAppsInitially = openAllowedAppsSignal.value,
                    onConsumedOpenAllowedApps = { openAllowedAppsSignal.value = false },
                    onTimerFinishedNaturally = {
                        if (!completedShown) {
                            completedShown = true
                            releaseLockTaskSafely()
                            VigilGuardBridge.clearFocusSession(this@FocusLockActivity)
                            com.example.guard.VigilGuardAccessibilityService.onFocusSessionStopped()
                            com.example.alarm.AlarmAudioPlayer.playCompletionChime(this@FocusLockActivity, "tone_horizon_bell")
                            lifecycleScope.launch {
                                app.focusRepository.finishSession(completedNaturally = true)
                                FocusNotificationHelper.cancelFocusEnd(this@FocusLockActivity)
                                FocusNotificationHelper.cancelFocusNotifications(this@FocusLockActivity)
                                FocusNotificationHelper.postFocusCompleteNotification(
                                    this@FocusLockActivity,
                                    session.label,
                                    session.durationMinutes,
                                )
                            }
                        }
                    },
                    onEarlyUnlockCompleted = {
                        userUnlocked = true
                        releaseLockTaskSafely()
                        VigilGuardBridge.clearFocusSession(this@FocusLockActivity)
                        com.example.guard.VigilGuardAccessibilityService.onFocusSessionStopped()
                        lifecycleScope.launch {
                            FocusNotificationHelper.cancelFocusEnd(this@FocusLockActivity)
                            FocusNotificationHelper.cancelAllFocusNotifications(this@FocusLockActivity)
                            app.focusRepository.finishSession(completedNaturally = false)
                            finish()
                        }
                    },
                    onBeforeLaunchExternal = {
                        expectingExternalResult = true
                        VigilGuardBridge.allowTemporaryCameraBypass(this@FocusLockActivity, 120_000L)
                        releaseLockTaskSafely()
                    },
                    onAfterExternalReturn = {
                        expectingExternalResult = false
                        VigilGuardBridge.clearCameraBypass(this@FocusLockActivity)
                        if (
                            currentSession.isActive &&
                            currentSession.focusMode == FocusMode.STRICT_LOCKDOWN &&
                            currentSession.pinScreen &&
                            !userUnlocked &&
                            !completedShown
                        ) {
                            runCatching { startLockTask() }
                        }
                    },
                    onCloseAfterComplete = {
                        userUnlocked = true
                        releaseLockTaskSafely()
                        FocusNotificationHelper.cancelAllFocusNotifications(this@FocusLockActivity)
                        finish()
                    },
                    onLaunchAllowedApp = { pkg ->
                        if (currentSession.blockedPackages.contains(pkg)) return@FocusLockScreen
                        val launchIntent = packageManager.getLaunchIntentForPackage(pkg)?.apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        if (launchIntent != null) {
                            expectingExternalResult = true
                            // Commit synchronously + grace window BEFORE startActivity so splash transitions never bounce
                            VigilGuardBridge.setActiveAllowedApp(this@FocusLockActivity, pkg, graceMillis = 1800L)
                            com.example.guard.VigilGuardAccessibilityService.onAllowedAppLaunched()
                            releaseLockTaskSafely()
                            val launched = runCatching { startActivity(launchIntent) }.isSuccess
                            if (!launched) {
                                expectingExternalResult = false
                                VigilGuardBridge.clearActiveAllowedApp(this@FocusLockActivity)
                            }
                        }
                    },
                    onOpenDialer = {
                        // Do NOT set expectingExternalResult=true here — otherwise swiping away from Phone
                        // would suppress FocusLockActivity's own relaunch guard! VigilGuardAccessibilityService
                        // allows the Dialer & active calls directly and immediately blocks any other app.
                        VigilGuardBridge.allowTemporaryCallBypass(this@FocusLockActivity, 2_500L)
                        com.example.guard.VigilGuardAccessibilityService.hideFocusOverlay()
                        releaseLockTaskSafely()
                        runCatching {
                            startActivity(
                                Intent(Intent.ACTION_DIAL).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                            )
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeBlockedAttemptExtra(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_ALLOWED_APPS, false)) {
            openAllowedAppsSignal.value = true
            intent.removeExtra(EXTRA_OPEN_ALLOWED_APPS)
        }
    }

    private fun consumeBlockedAttemptExtra(intent: Intent?) {
        val pkg = intent?.getStringExtra(EXTRA_BLOCKED_PACKAGE_ATTEMPT) ?: return
        intent.removeExtra(EXTRA_BLOCKED_PACKAGE_ATTEMPT)
        blockedAppLabelState.value = if (pkg == BLOCKED_HOME_SENTINEL) {
            "Home screen / switching apps"
        } else {
            InstalledAppsHelper.getAppLabel(this, pkg)
        }
    }

    override fun onResume() {
        super.onResume()
        // Any time the user lands back in Focus Lock, hide overlay and revoke temporary external app pass
        com.example.guard.VigilGuardAccessibilityService.hideFocusOverlay()
        VigilGuardBridge.clearActiveAllowedApp(this)
        VigilGuardBridge.clearCallBypass(this)
        if (currentSession.isActive) {
            com.example.guard.VigilGuardAccessibilityService.notifyStateChanged()
        }
        if (expectingExternalResult) {
            expectingExternalResult = false
        }
        if (
            currentSession.isActive &&
            currentSession.focusMode == FocusMode.STRICT_LOCKDOWN &&
            currentSession.pinScreen &&
            !expectingExternalResult &&
            !userUnlocked &&
            !completedShown
        ) {
            runCatching { startLockTask() }
        }
    }

    override fun onStop() {
        super.onStop()
        // On Android 12–16 gesture navigation, swiping Home or tapping a widget can bypass onUserLeaveHint().
        val am = getSystemService(android.media.AudioManager::class.java)
        val inCall = am != null && (
            am.mode == android.media.AudioManager.MODE_RINGTONE ||
                am.mode == android.media.AudioManager.MODE_IN_CALL
            )
        val inCallBypass = VigilGuardBridge.readSnapshot(this).callBypassActive
        val pm = getSystemService(android.os.PowerManager::class.java)
        val screenOn = pm?.isInteractive ?: true
        if (
            currentSession.isActive &&
            currentSession.focusMode == FocusMode.STRICT_LOCKDOWN &&
            currentSession.strictGuard &&
            !userUnlocked &&
            !completedShown &&
            !expectingExternalResult &&
            !inCall &&
            !inCallBypass &&
            screenOn &&
            !isFinishing
        ) {
            FocusNotificationHelper.postOngoingFocusNotification(this, currentSession)
            val relaunch = Intent(this, FocusLockActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            runCatching { startActivity(relaunch) }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val am = getSystemService(android.media.AudioManager::class.java)
        val inCall = am != null && (
            am.mode == android.media.AudioManager.MODE_RINGTONE ||
                am.mode == android.media.AudioManager.MODE_IN_CALL
            )
        val inCallBypass = VigilGuardBridge.readSnapshot(this).callBypassActive
        if (
            currentSession.isActive &&
            currentSession.focusMode == FocusMode.STRICT_LOCKDOWN &&
            currentSession.strictGuard &&
            !userUnlocked &&
            !completedShown &&
            !expectingExternalResult &&
            !inCall &&
            !inCallBypass
        ) {
            FocusNotificationHelper.postOngoingFocusNotification(this, currentSession)
            val relaunch = Intent(this, FocusLockActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            runCatching { startActivity(relaunch) }
        }
    }

    private fun releaseLockTaskSafely() {
        runCatching { stopLockTask() }
    }

    companion object {
        const val EXTRA_SHOW_COMPLETE = "extra_show_complete"
        const val EXTRA_COMPLETE_LABEL = "extra_complete_label"
        const val EXTRA_COMPLETE_MINUTES = "extra_complete_minutes"
        const val EXTRA_BLOCKED_PACKAGE_ATTEMPT = "extra_blocked_package_attempt"
        const val EXTRA_OPEN_ALLOWED_APPS = "extra_open_allowed_apps"
        const val BLOCKED_HOME_SENTINEL = "__vigil_home_launcher__"

        fun createIntent(context: Context): Intent =
            Intent(context, FocusLockActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
    }
}

@Composable
private fun FocusLockScreen(
    session: FocusSessionState,
    blockedAppBanner: String?,
    forcedComplete: Boolean,
    forcedCompleteLabel: String,
    forcedCompleteMinutes: Int,
    accessibilityActive: Boolean,
    openAllowedAppsInitially: Boolean,
    onConsumedOpenAllowedApps: () -> Unit,
    onTimerFinishedNaturally: () -> Unit,
    onEarlyUnlockCompleted: () -> Unit,
    onBeforeLaunchExternal: () -> Unit,
    onAfterExternalReturn: () -> Unit,
    onCloseAfterComplete: () -> Unit,
    onLaunchAllowedApp: (String) -> Unit,
    onOpenDialer: () -> Unit,
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showChallenge by remember { mutableStateOf(false) }
    var showAllowedAppsDialog by remember { mutableStateOf(false) }
    var naturalComplete by remember { mutableStateOf(forcedComplete) }

    LaunchedEffect(openAllowedAppsInitially, session.focusMode) {
        if (openAllowedAppsInitially && session.focusMode == FocusMode.BLOCK_SELECTED_APPS) {
            showAllowedAppsDialog = true
            onConsumedOpenAllowedApps()
        }
    }

    LaunchedEffect(session.isActive, session.endTimeMillis, forcedComplete) {
        if (forcedComplete) {
            naturalComplete = true
            return@LaunchedEffect
        }
        while (session.isActive && !naturalComplete) {
            nowMillis = System.currentTimeMillis()
            if (session.endTimeMillis > 0L && nowMillis >= session.endTimeMillis) {
                naturalComplete = true
                onTimerFinishedNaturally()
                break
            }
            delay(250L)
        }
    }

    val bgColor = MaterialTheme.colorScheme.background

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AnimatedVisibility(visible = blockedAppBanner != null) {
                blockedAppBanner?.let { appName ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Block,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = if (appName == "Home screen / switching apps") {
                                    "Returned to Focus Lock. Pick another allowed app from the menu below, or finish your timer to unlock."
                                } else {
                                    "$appName blocked during Focus Lock. Finish your timer or pass the challenge to unlock."
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            if (naturalComplete || (!session.isActive && forcedComplete)) {
                val successColor = VigilThemeTokens.colors.success
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(104.dp)
                        .background(successColor.copy(alpha = 0.14f), CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Session completed",
                        tint = successColor,
                        modifier = Modifier.size(60.dp),
                    )
                }
                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    text = "FOCUS COMPLETE",
                    style = MonoTimeStyle,
                    color = successColor,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = forcedCompleteLabel,
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "You stayed locked in for $forcedCompleteMinutes minutes without unlocking early.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(32.dp))
                Button(
                    onClick = onCloseAfterComplete,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("focus_complete_done_button"),
                ) {
                    Text("Done", style = MaterialTheme.typography.titleMedium)
                }
            } else if (!session.isActive) {
                Text(
                    text = "No active focus session.",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onCloseAfterComplete) { Text("Back to Vigil") }
            } else if (showChallenge) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { showChallenge = false },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("focus_back_to_timer_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to timer")
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stay Focused")
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = formatCountdown(session.remainingMillis(nowMillis)),
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FocusChallengeHost(
                        session = session,
                        onUnlockSuccess = onEarlyUnlockCompleted,
                        onBeforeLaunchExternal = onBeforeLaunchExternal,
                        onAfterExternalReturn = onAfterExternalReturn,
                        modifier = Modifier.padding(22.dp),
                    )
                }
            } else {
                // Active Locked Countdown View
                val remaining = session.remainingMillis(nowMillis)
                val progress by animateFloatAsState(
                    targetValue = session.progress(nowMillis),
                    animationSpec = tween(250),
                    label = "focus_ring",
                )
                val ringTrack = MaterialTheme.colorScheme.surfaceContainerHighest
                val ringAccent = MaterialTheme.colorScheme.secondary

                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (session.focusMode == FocusMode.STRICT_LOCKDOWN) {
                                "STRICT LOCKDOWN ACTIVE"
                            } else {
                                "BLOCKING ${session.blockedPackages.size} APPS"
                            },
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = session.label,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(26.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(260.dp),
                ) {
                    Canvas(modifier = Modifier.size(260.dp)) {
                        val stroke = 16.dp.toPx()
                        drawArc(
                            color = ringTrack,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        drawArc(
                            color = ringAccent,
                            startAngle = -90f,
                            sweepAngle = 360f * (1f - progress),
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = formatCountdown(remaining),
                            style = AlarmClockStyle.copy(
                                fontSize = if (remaining >= 3_600_000L) AlarmClockStyle.fontSize * 0.78f else AlarmClockStyle.fontSize
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "OF ${session.durationMinutes} MIN",
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(26.dp))

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (accessibilityActive) VigilThemeTokens.colors.success else MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Preselected unlock: ${session.challengeType.label}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = buildString {
                                    append(if (accessibilityActive) "Accessibility Guard ON" else "Accessibility Guard OFF")
                                    if (session.blockSettingsDuringFocus) append(" · Settings Shield ON")
                                    append("\nPhone calls are always allowed.")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onOpenDialer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("focus_phone_call_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Phone,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Phone Call (Always Allowed)")
                }

                Spacer(modifier = Modifier.height(18.dp))

                if (session.focusMode == FocusMode.BLOCK_SELECTED_APPS) {
                    Button(
                        onClick = { showAllowedAppsDialog = true },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("focus_use_allowed_apps_button"),
                    ) {
                        Text("Open an Allowed App")
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                OutlinedButton(
                    onClick = { showChallenge = true },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.secondary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("focus_unlock_early_button"),
                ) {
                    Text("End Early (Complete Hard Challenge)")
                }
            }
        }
    }

    if (showAllowedAppsDialog) {
        AllowedAppsLauncherDialog(
            blockedPackages = session.blockedPackages,
            blockSettingsDuringFocus = session.blockSettingsDuringFocus,
            accessibilityActive = accessibilityActive,
            onLaunchApp = { pkg ->
                showAllowedAppsDialog = false
                onLaunchAllowedApp(pkg)
            },
            onDismiss = { showAllowedAppsDialog = false },
        )
    }
}

internal fun formatCountdown(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        "%d:%02d:%02d".format(hrs, mins, secs)
    } else {
        "%02d:%02d".format(mins, secs)
    }
}
