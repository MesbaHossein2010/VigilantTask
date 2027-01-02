package com.example.focus

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddAlarm
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.example.data.local.FocusStats
import com.example.data.local.ThemeMode
import com.example.guard.InstalledAppsHelper
import com.example.guard.VigilGuardBridge
import com.example.ui.theme.AlarmClockStyle
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilTheme
import com.example.ui.theme.VigilThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

class FocusLockActivity : ComponentActivity() {

    private var userUnlocked = false
    private var completedShown = false
    private var expectingExternalResult = false
    private var currentSession = FocusSessionState()
    private val blockedAppLabelState = mutableStateOf<String?>(null)
    private val openAllowedAppsSignal = mutableStateOf(false)
    private val forcedCompleteState = mutableStateOf(false)
    private val completeLabelState = mutableStateOf("")
    private val completeMinutesState = mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyLockScreenWakeFlags()

        val app = application as VigilApplication
        consumeBlockedAttemptExtra(intent)

        // Never finish() straight back onto a blocked app underneath!
        // In BLOCK_SELECTED_APPS mode, Back returns cleanly to Home.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    completedShown || userUnlocked || !currentSession.isActive -> {
                        val shouldClear = completedShown || forcedCompleteState.value
                        forcedCompleteState.value = false
                        if (shouldClear) {
                            lifecycleScope.launch {
                                app.focusRepository.clearLastNaturalComplete()
                                finish()
                            }
                        } else {
                            finish()
                        }
                    }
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

        consumeCompletionExtras(intent)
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
            val focusStats by app.focusRepository.statsFlow.collectAsStateWithLifecycle(
                initialValue = FocusStats()
            )
            val lastNaturalComplete by app.focusRepository.lastNaturalCompleteFlow.collectAsStateWithLifecycle(
                initialValue = null
            )
            val activeForcedComplete by forcedCompleteState
            val completeLabelExtra by completeLabelState
            val completeMinutesExtra by completeMinutesState
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val blockedAppLabel by blockedAppLabelState

            // If FocusEndReceiver finished this session in the background within the last hour,
            // surface the celebration screen instead of a plain "No Active Focus Session" state.
            LaunchedEffect(session.isActive, lastNaturalComplete, userUnlocked) {
                val recent = lastNaturalComplete
                if (!session.isActive && !userUnlocked && !activeForcedComplete && recent != null) {
                    val ageMs = System.currentTimeMillis() - recent.completedAtMillis
                    if (ageMs in 0L..3_600_000L) {
                        completeLabelState.value = recent.label
                        completeMinutesState.value = recent.durationMinutes
                        forcedCompleteState.value = true
                    }
                }
            }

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
                    stats = focusStats,
                    blockedAppBanner = blockedAppLabel,
                    forcedComplete = activeForcedComplete,
                    forcedCompleteLabel = completeLabelExtra.ifBlank { session.label },
                    forcedCompleteMinutes = completeMinutesExtra.takeIf { it > 0 } ?: session.durationMinutes,
                    accessibilityActive = VigilGuardBridge.isAccessibilityServiceEnabled(this@FocusLockActivity),
                    openAllowedAppsInitially = openAllowedAppsSignal.value,
                    onConsumedOpenAllowedApps = { openAllowedAppsSignal.value = false },
                    onTimerFinishedNaturally = {
                        if (!completedShown) {
                            completedShown = true
                            val doneLabel = session.label
                            val doneMinutes = session.durationMinutes
                            completeLabelState.value = doneLabel
                            completeMinutesState.value = doneMinutes
                            forcedCompleteState.value = true
                            releaseLockTaskSafely()
                            VigilGuardBridge.clearFocusSession(this@FocusLockActivity)
                            com.example.guard.VigilGuardAccessibilityService.onFocusSessionStopped()
                            com.example.alarm.AlarmAudioPlayer.playCompletionChime(this@FocusLockActivity, "done_triumph")
                            lifecycleScope.launch {
                                app.focusRepository.finishSession(completedNaturally = true)
                                FocusNotificationHelper.cancelFocusEnd(this@FocusLockActivity)
                                FocusNotificationHelper.cancelFocusNotifications(this@FocusLockActivity)
                                FocusNotificationHelper.postFocusCompleteNotification(
                                    this@FocusLockActivity,
                                    doneLabel,
                                    doneMinutes,
                                    useFullScreenIntent = false,
                                )
                            }
                        }
                    },
                    onRestartFocus = { minutes ->
                        val safeMinutes = minutes.coerceIn(1, 480)
                        val labelToKeep = completeLabelExtra.takeIf { activeForcedComplete && it.isNotBlank() }
                            ?: currentSession.label
                        completedShown = false
                        userUnlocked = false
                        forcedCompleteState.value = false
                        lifecycleScope.launch {
                            FocusNotificationHelper.cancelAllFocusNotifications(this@FocusLockActivity)
                            val started = app.focusRepository.startSession(
                                currentSession.copy(
                                    label = labelToKeep,
                                    durationMinutes = safeMinutes,
                                )
                            )
                            FocusNotificationHelper.scheduleFocusEnd(this@FocusLockActivity, started.endTimeMillis)
                            FocusNotificationHelper.postOngoingFocusNotification(this@FocusLockActivity, started)
                            if (started.focusMode == FocusMode.STRICT_LOCKDOWN && started.pinScreen) {
                                runCatching { startLockTask() }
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
                        forcedCompleteState.value = false
                        releaseLockTaskSafely()
                        FocusNotificationHelper.cancelAllFocusNotifications(this@FocusLockActivity)
                        lifecycleScope.launch {
                            app.focusRepository.clearLastNaturalComplete()
                            finish()
                        }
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
        applyLockScreenWakeFlags()
        consumeBlockedAttemptExtra(intent)
        consumeCompletionExtras(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_ALLOWED_APPS, false)) {
            openAllowedAppsSignal.value = true
            intent.removeExtra(EXTRA_OPEN_ALLOWED_APPS)
        }
    }

    private fun applyLockScreenWakeFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun consumeCompletionExtras(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_SHOW_COMPLETE, false) == true) {
            userUnlocked = false
            completeLabelState.value = intent.getStringExtra(EXTRA_COMPLETE_LABEL).orEmpty()
            completeMinutesState.value = intent.getIntExtra(EXTRA_COMPLETE_MINUTES, 0)
            forcedCompleteState.value = true
            completedShown = true
            intent.removeExtra(EXTRA_SHOW_COMPLETE)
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
    stats: FocusStats,
    blockedAppBanner: String?,
    forcedComplete: Boolean,
    forcedCompleteLabel: String,
    forcedCompleteMinutes: Int,
    accessibilityActive: Boolean,
    openAllowedAppsInitially: Boolean,
    onConsumedOpenAllowedApps: () -> Unit,
    onTimerFinishedNaturally: () -> Unit,
    onRestartFocus: (Int) -> Unit,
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
        if (session.isActive && session.endTimeMillis > System.currentTimeMillis()) {
            naturalComplete = false
            showChallenge = false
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
                FocusCompleteCelebrationView(
                    label = forcedCompleteLabel.ifBlank { session.label },
                    completedMinutes = forcedCompleteMinutes.coerceAtLeast(1),
                    focusMode = session.focusMode,
                    stats = stats,
                    onStartCustomMinutes = { mins -> onRestartFocus(mins) },
                    onRunAgain = { onRestartFocus(forcedCompleteMinutes.coerceAtLeast(1)) },
                    onBackToVigil = onCloseAfterComplete,
                )
            } else if (!session.isActive) {
                val accent = MaterialTheme.colorScheme.secondary
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(84.dp)
                        .background(accent.copy(alpha = 0.12f), CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TimerOff,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(40.dp),
                    )
                }
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "No Active Focus Session",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Start a new session from the Focus tab, or pick a quick duration below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = onCloseAfterComplete,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilThemeTokens.colors.success,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("focus_idle_back_button"),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Back to Vigil", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                }
                Spacer(modifier = Modifier.height(14.dp))
                FocusExtendMinutesCard(
                    heading = "Or start a quick session",
                    completedMinutes = session.durationMinutes.coerceAtLeast(1),
                    showRunAgain = false,
                    onStartCustomMinutes = { mins -> onRestartFocus(mins) },
                    onRunAgain = {},
                )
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

@Composable
private fun FocusCompleteCelebrationView(
    label: String,
    completedMinutes: Int,
    focusMode: FocusMode,
    stats: FocusStats,
    onStartCustomMinutes: (Int) -> Unit,
    onRunAgain: () -> Unit,
    onBackToVigil: () -> Unit,
) {
    val successColor = VigilThemeTokens.colors.success
    val accentColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    val badgeScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.65f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "complete_badge_scale",
    )
    val ringSweep by animateFloatAsState(
        targetValue = if (entered) 360f else 0f,
        animationSpec = tween(durationMillis = 750),
        label = "complete_ring_sweep",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        // Radial glow + animated double ring + subtle sparkle dots
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(200.dp)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            successColor.copy(alpha = 0.24f),
                            successColor.copy(alpha = 0.08f),
                            Color.Transparent,
                        ),
                    ),
                    shape = CircleShape,
                ),
        ) {
            Canvas(
                modifier = Modifier
                    .size(168.dp)
                    .scale(badgeScale),
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val outerRadius = size.minDimension / 2f - 10.dp.toPx()
                val innerRadius = outerRadius - 14.dp.toPx()

                // Decorative sparkle dots around the badge
                val dotAngles = listOf(18, 56, 112, 154, 205, 248, 296, 338)
                dotAngles.forEachIndexed { idx, deg ->
                    val rad = Math.toRadians(deg.toDouble())
                    val dist = outerRadius + if (idx % 2 == 0) 9.dp.toPx() else 13.dp.toPx()
                    val pos = Offset(
                        x = center.x + (cos(rad) * dist).toFloat(),
                        y = center.y + (sin(rad) * dist).toFloat(),
                    )
                    val dotColor = when (idx % 3) {
                        0 -> successColor.copy(alpha = 0.85f)
                        1 -> accentColor.copy(alpha = 0.65f)
                        else -> tertiaryColor.copy(alpha = 0.55f)
                    }
                    drawCircle(
                        color = dotColor,
                        radius = if (idx % 2 == 0) 4.dp.toPx() else 2.5.dp.toPx(),
                        center = pos,
                    )
                }

                // Soft track ring
                drawCircle(
                    color = successColor.copy(alpha = 0.16f),
                    radius = innerRadius,
                    center = center,
                    style = Stroke(width = 7.dp.toPx()),
                )
                // Animated progress ring
                drawArc(
                    color = successColor,
                    startAngle = -90f,
                    sweepAngle = ringSweep,
                    useCenter = false,
                    topLeft = Offset(center.x - innerRadius, center.y - innerRadius),
                    size = androidx.compose.ui.geometry.Size(innerRadius * 2f, innerRadius * 2f),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(92.dp)
                    .scale(badgeScale)
                    .background(successColor, CircleShape),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Focus session completed",
                    tint = Color.White,
                    modifier = Modifier.size(50.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Surface(
            shape = RoundedCornerShape(99.dp),
            color = successColor.copy(alpha = 0.14f),
        ) {
            Text(
                text = "SESSION COMPLETE",
                style = MonoTimeStyle,
                color = successColor,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "Congratulations!",
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "You stayed locked in for $completedMinutes minutes with zero early unlocks.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(22.dp))

        // Summary stats card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp, horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompleteStatColumn(
                    value = "${completedMinutes}m",
                    label = "Duration",
                    valueColor = successColor,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(32.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                )
                CompleteStatColumn(
                    value = if (focusMode == FocusMode.STRICT_LOCKDOWN) "Lockdown" else "App Block",
                    label = "Mode",
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(32.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                )
                CompleteStatColumn(
                    value = if (stats.currentStreakDays > 0) "${stats.currentStreakDays}d" else "${stats.completedSessions.coerceAtLeast(1)}",
                    label = if (stats.currentStreakDays > 0) "Streak" else "Completed",
                    valueColor = accentColor,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Primary safe exit: finish & return unlocked (never accidentally restarts Focus).
        Button(
            onClick = onBackToVigil,
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = successColor,
                contentColor = Color.White,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("focus_complete_done_button"),
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Back to Vigil",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Calm, deliberate extension panel: pick a custom duration, then explicitly tap Start.
        FocusExtendMinutesCard(
            heading = "Need more time?",
            completedMinutes = completedMinutes,
            showRunAgain = true,
            onStartCustomMinutes = onStartCustomMinutes,
            onRunAgain = onRunAgain,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusExtendMinutesCard(
    heading: String,
    completedMinutes: Int,
    showRunAgain: Boolean,
    onStartCustomMinutes: (Int) -> Unit,
    onRunAgain: () -> Unit,
) {
    var minutesDraft by remember { mutableStateOf("10") }
    val parsedMinutes = minutesDraft.toIntOrNull()?.coerceIn(1, 480)
    val quickChips = remember { listOf(5, 10, 15, 25, 30) }

    fun adjustBy(delta: Int) {
        val current = parsedMinutes ?: 10
        val next = (current + delta).coerceIn(1, 480)
        minutesDraft = next.toString()
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddAlarm,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Pick minutes below, then tap Start to lock in again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Stepper + editable numeric input (1..480 min)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalIconButton(
                    onClick = { adjustBy(if ((parsedMinutes ?: 10) <= 10) -1 else -5) },
                    enabled = (parsedMinutes ?: 10) > 1,
                    modifier = Modifier.testTag("focus_extend_minus_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Decrease minutes",
                    )
                }

                OutlinedTextField(
                    value = minutesDraft,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(3)
                        if (digits.isEmpty()) {
                            minutesDraft = ""
                        } else {
                            val clamped = digits.toIntOrNull()?.coerceAtMost(480) ?: 1
                            minutesDraft = if (clamped == 0) "" else clamped.toString()
                        }
                    },
                    singleLine = true,
                    placeholder = { Text("10") },
                    suffix = {
                        Text(
                            text = "min",
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    textStyle = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("focus_extend_minutes_input"),
                )

                FilledTonalIconButton(
                    onClick = { adjustBy(if ((parsedMinutes ?: 10) < 10) 1 else 5) },
                    enabled = (parsedMinutes ?: 10) < 480,
                    modifier = Modifier.testTag("focus_extend_plus_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Increase minutes",
                    )
                }
            }

            // Quick-fill chips only set the field; they never start the session by accident.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                quickChips.forEach { presetMin ->
                    val selected = parsedMinutes == presetMin
                    Surface(
                        onClick = { minutesDraft = presetMin.toString() },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("focus_extend_chip_${presetMin}m"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Text(
                                text = "${presetMin}m",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Deliberate confirmation controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { parsedMinutes?.let(onStartCustomMinutes) },
                    enabled = parsedMinutes != null,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.secondary,
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (parsedMinutes != null) {
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("focus_complete_custom_start_button"),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (parsedMinutes != null) "Start ${parsedMinutes}m" else "Start",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }

                if (showRunAgain) {
                    TextButton(
                        onClick = onRunAgain,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("focus_complete_run_again_button"),
                    ) {
                        Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Again (${completedMinutes}m)",
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompleteStatColumn(
    value: String,
    label: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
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
