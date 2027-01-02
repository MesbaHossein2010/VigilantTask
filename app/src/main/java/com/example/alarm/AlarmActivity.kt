package com.example.alarm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.VigilApplication
import com.example.data.local.DismissMode
import com.example.ui.theme.AlarmClockStyle
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.VigilTheme
import com.example.util.TimeFormatters
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class AlarmActivity : ComponentActivity() {

    private var userHandledAlarm = false
    private var lockTaskRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreenFlags()

        // Intentionally disable accidental back-button dismissal on high-priority alarms
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Must explicitly snooze, complete, or dismiss
            }
        })

        val app = application as VigilApplication

        setContent {
            VigilTheme(darkTheme = true, dynamicColor = false) {
                val ringingState by AlarmRingingService.ringingState.collectAsStateWithLifecycle()
                val isServiceActive by AlarmRingingService.isServiceActive.collectAsStateWithLifecycle()

                LaunchedEffect(ringingState?.keepScreenOn, ringingState?.pinScreenOnAlarm) {
                    if (ringingState?.keepScreenOn == true) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else if (ringingState != null) {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    if (ringingState?.pinScreenOnAlarm == true && !lockTaskRequested && !userHandledAlarm) {
                        lockTaskRequested = true
                        runCatching { startLockTask() }
                    }
                }

                val state = ringingState
                if (state == null) {
                    // Gracefully close only once the alarm service has actually stopped (never during cold-start loading).
                    LaunchedEffect(isServiceActive) {
                        if (!isServiceActive) {
                            delay(600)
                            if (AlarmRingingService.ringingState.value == null && !AlarmRingingService.isServiceActive.value) {
                                releaseLockTaskSafely()
                                finish()
                            }
                        }
                    }
                    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0C0F15)))
                } else {
                    FullScreenAlarmUI(
                        state = state,
                        onSnooze = { minutes ->
                            userHandledAlarm = true
                            com.example.guard.VigilGuardBridge.setAlarmRinging(this@AlarmActivity, active = false, strict = false)
                            releaseLockTaskSafely()
                            lifecycleScope.launch {
                                AlarmRingingService.stop(this@AlarmActivity)
                                if (!state.isTest && state.taskId > 0L) {
                                    app.repository.snoozeTaskByMinutes(state.taskId, minutes)
                                }
                                finish()
                            }
                        },
                        onComplete = {
                            userHandledAlarm = true
                            com.example.guard.VigilGuardBridge.setAlarmRinging(this@AlarmActivity, active = false, strict = false)
                            releaseLockTaskSafely()
                            val appCtx = applicationContext
                            lifecycleScope.launch {
                                AlarmRingingService.stop(this@AlarmActivity)
                                if (!state.isTest && state.taskId > 0L) {
                                    if (state.isReminder) {
                                        app.repository.acknowledgeReminder(state.taskId, cancelNotifications = true)
                                    } else {
                                        app.repository.completeTask(state.taskId, completed = true)
                                    }
                                }
                                if (!state.isReminder) {
                                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                                        kotlinx.coroutines.delay(140L)
                                        AlarmAudioPlayer.playCompletionChimeIfEnabled(appCtx, app.settingsRepository)
                                    }
                                }
                                finish()
                            }
                        },
                        onDismiss = {
                            userHandledAlarm = true
                            com.example.guard.VigilGuardBridge.setAlarmRinging(this@AlarmActivity, active = false, strict = false)
                            releaseLockTaskSafely()
                            lifecycleScope.launch {
                                AlarmRingingService.stop(this@AlarmActivity)
                                if (state.isReminder && !state.isTest && state.taskId > 0L) {
                                    app.repository.acknowledgeReminder(state.taskId, cancelNotifications = true)
                                }
                                // Never play the celebratory completion chime on Dismiss, Okay, or Reminders.
                                finish()
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!userHandledAlarm && AlarmRingingService.ringingState.value?.strictAlarmGuard == true) {
            AlarmRingingService.resurface(this)
        }
    }

    override fun onStop() {
        super.onStop()
        if (!userHandledAlarm && !isFinishing && AlarmRingingService.ringingState.value?.strictAlarmGuard == true) {
            AlarmRingingService.resurface(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureLockScreenFlags()
    }

    private fun releaseLockTaskSafely() {
        runCatching { stopLockTask() }
    }

    private fun configureLockScreenFlags() {
        // Keep display awake immediately so the screen does not dim back off before Compose renders.
        // Do NOT call requestDismissKeyguard() here — that asks Android to prompt for unlock instead
        // of displaying the alarm directly over the lock screen.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullScreenAlarmUI(
    state: RingingAlarmState,
    onSnooze: (Int) -> Unit,
    onComplete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val infinite = rememberInfiniteTransition(label = "alarm_pulse")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_ring",
    )
    val glow by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "alarm_glow",
    )

    var showCustomSnooze by remember { mutableStateOf(false) }
    val dismissMode = remember(state.dismissModeName) { DismissMode.fromName(state.dismissModeName) }

    val priorityColor = when (state.priorityLevel) {
        3 -> Color(0xFFFF5A5F)
        2 -> SignalCoral
        1 -> Color(0xFFFFB547)
        else -> Color(0xFF2EC4B6)
    }

    val currentTimeText = remember(state.elapsedSeconds) {
        TimeFormatters.formatCompact24(System.currentTimeMillis())
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0C0F15),
                        priorityColor.copy(alpha = 0.18f),
                        Color(0xFF0A0D12),
                    )
                )
            ),
    ) {
        // Animated concentric radar pulses
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * 0.28f)
            val baseR = size.minDimension * 0.18f
            for (i in 0..2) {
                val p = (pulse + i * 0.33f) % 1f
                drawCircle(
                    color = priorityColor.copy(alpha = (1f - p) * 0.38f),
                    radius = baseR + p * size.minDimension * 0.42f,
                    center = center,
                    style = Stroke(width = 3f),
                )
            }
            drawCircle(
                color = priorityColor.copy(alpha = glow * 0.16f),
                radius = baseR * 1.15f,
                center = center,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .widthIn(max = 560.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top Status Pill
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    color = priorityColor.copy(alpha = 0.2f),
                    shape = CircleShape,
                    modifier = Modifier.border(1.dp, priorityColor.copy(alpha = 0.55f), CircleShape),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Alarm,
                            contentDescription = "Alarm ringing",
                            tint = priorityColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = buildString {
                                when {
                                    state.isTest -> append("TEST ALARM")
                                    state.isReminder -> append("REMINDER")
                                    state.isNagging && state.nagProgressLabel.isNotBlank() -> append(state.nagProgressLabel)
                                    else -> append(state.listName.uppercase())
                                }
                                if (!state.isNagging && state.snoozeCount > 0) append(" · SNOOZED #${state.snoozeCount}")
                            },
                            style = MonoTimeStyle,
                            color = Color.White,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = currentTimeText,
                    style = AlarmClockStyle,
                    color = Color.White,
                )

                val elapsedFormatted = String.format("%02d:%02d", state.elapsedSeconds / 60, state.elapsedSeconds % 60)
                val timeoutLabel = if (state.timeoutSeconds > 0) {
                    " / ${String.format("%02d:%02d", state.timeoutSeconds / 60, state.timeoutSeconds % 60)}"
                } else ""
                Text(
                    text = "Ringing $elapsedFormatted$timeoutLabel · ${state.soundLabel}",
                    style = MonoTimeStyle,
                    color = Color(0xFFB3BCCF),
                )
                if (state.strictAlarmGuard) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = when {
                            state.isTest && state.pinScreenOnAlarm -> "TEST LOCKDOWN · TRY HOME OR RECENTS"
                            state.pinScreenOnAlarm -> "STRICT LOCK · PINNED UNTIL HANDLED"
                            else -> "STRICT GUARD · MUST SNOOZE OR DISMISS"
                        },
                        style = MonoTimeStyle.copy(fontSize = 10.sp),
                        color = priorityColor,
                    )
                }
            }

            // Center Task Card
            Surface(
                color = Color(0xFF141A24).copy(alpha = 0.9f),
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, priorityColor.copy(alpha = 0.35f), RoundedCornerShape(26.dp)),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.notes.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = state.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFB7C0D4),
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (state.subtasksPreview.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            state.subtasksPreview.forEach { sub ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(priorityColor, CircleShape)
                                    )
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFD5DCEB),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = state.dueLabel,
                        style = MonoTimeStyle,
                        color = priorityColor,
                    )
                }
            }

            // Bottom Actions: Snooze Presets + Custom "Minutes from now" + Done / Dismiss
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!state.isNagging || state.isTest) {
                    Text(
                        text = "Snooze & reschedule from now",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFB0B9CC),
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        state.snoozePresets.take(4).forEach { min ->
                            Surface(
                                onClick = { onSnooze(min) },
                                color = Color(0xFF1F2838),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .border(1.dp, Color(0xFF34415A), RoundedCornerShape(14.dp))
                                    .testTag("alarm_snooze_$min"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Snooze,
                                        contentDescription = null,
                                        tint = Color(0xFFFFB547),
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = TimeFormatters.formatSnoozeChip(min),
                                        style = MonoTimeStyle,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                        Surface(
                            onClick = { showCustomSnooze = true },
                            color = Color(0xFF28344B),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .border(1.dp, Color(0xFFFFB547).copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .testTag("alarm_snooze_custom"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = "Pick custom snooze minutes",
                                    tint = Color(0xFFFFB547),
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Custom",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFFFFB547),
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Tap Done if finished, or Okay to wait for the next alert",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFB0B9CC),
                        textAlign = TextAlign.Center,
                    )
                }

                // Mark Done button
                Button(
                    onClick = onComplete,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2EC4B6),
                        contentColor = Color(0xFF002E2A),
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("alarm_complete_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            state.isTest -> "Finish Test Alarm"
                            state.isReminder -> "Got it"
                            state.isNagging -> "Done"
                            else -> "Mark Task Complete"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                // Regular alarms cannot be dismissed away — only completed or pushed forward (snoozed).
                // Reminders & Nagging stages allow calm acknowledgement; Test Alarms keep a clean exit.
                val isRegularAlarm = !state.isNagging && !state.isReminder && !state.isTest
                val secondaryAction = {
                    if (isRegularAlarm) onSnooze(state.defaultSnoozeMinutes) else onDismiss()
                }
                val secondaryLabel = when {
                    isRegularAlarm -> "Snooze ${state.defaultSnoozeMinutes}m (ring again)"
                    state.isReminder && !state.isTest -> "Dismiss"
                    state.isNagging && !state.isTest -> "Okay"
                    else -> "Close Test Alarm"
                }
                val secondaryIcon = if (isRegularAlarm) Icons.Rounded.Snooze else Icons.Rounded.NotificationsOff
                when (dismissMode) {
                    DismissMode.SLIDE -> SlideToDismissBar(
                        accentColor = priorityColor,
                        label = when {
                            isRegularAlarm -> "Slide to ring again in ${state.defaultSnoozeMinutes}m"
                            state.isReminder && !state.isTest -> "Slide to dismiss reminder"
                            state.isNagging && !state.isTest -> "Slide for Okay (next nag stays)"
                            else -> "Slide to close test alarm"
                        },
                        onDismissed = secondaryAction,
                    )
                    DismissMode.HOLD -> HoldToDismissButton(
                        accentColor = priorityColor,
                        idleLabel = when {
                            isRegularAlarm -> "Hold 1.5s to ring again in ${state.defaultSnoozeMinutes}m"
                            state.isReminder && !state.isTest -> "Hold 1.5s to dismiss"
                            state.isNagging && !state.isTest -> "Hold 1.5s for Okay"
                            else -> "Hold 1.5s to close test"
                        },
                        onDismissed = secondaryAction,
                    )
                    DismissMode.TAP -> OutlinedButton(
                        onClick = secondaryAction,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("alarm_dismiss_button"),
                    ) {
                        Icon(
                            imageVector = secondaryIcon,
                            contentDescription = null,
                            tint = Color(0xFFE0E5F0),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(secondaryLabel, color = Color(0xFFE0E5F0))
                    }
                }
            }
        }
    }

    if (showCustomSnooze) {
        CustomMinutesSnoozeDialog(
            initialMinutes = state.defaultSnoozeMinutes,
            onConfirm = { minutes ->
                showCustomSnooze = false
                onSnooze(minutes)
            },
            onDismiss = { showCustomSnooze = false },
        )
    }
}

@Composable
private fun SlideToDismissBar(
    accentColor: Color,
    label: String = "Slide to dismiss alarm",
    onDismissed: () -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clip(CircleShape)
            .background(Color(0xFF1A2230))
            .border(1.dp, accentColor.copy(alpha = 0.4f), CircleShape)
            .testTag("alarm_slide_dismiss"),
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val thumbSizePx = with(density) { 54.dp.toPx() }
        val maxDragPx = (constraints.maxWidth - thumbSizePx - with(density) { 8.dp.toPx() }).coerceAtLeast(1f)
        var dragX by remember { mutableFloatStateOf(0f) }

        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = Color(0xFFAAB4C8).copy(alpha = (1f - (dragX / maxDragPx)).coerceIn(0f, 1f)),
            modifier = Modifier.align(Alignment.Center),
        )

        Box(
            modifier = Modifier
                .padding(4.dp)
                .offset { IntOffset(dragX.roundToInt(), 0) }
                .size(54.dp)
                .clip(CircleShape)
                .background(accentColor)
                .pointerInput(maxDragPx) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragX >= maxDragPx * 0.78f) {
                                onDismissed()
                            } else {
                                dragX = 0f
                            }
                        },
                        onDragCancel = { dragX = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            dragX = (dragX + dragAmount).coerceIn(0f, maxDragPx)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Slide to dismiss",
                tint = Color(0xFF0C0F15),
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

@Composable
private fun HoldToDismissButton(
    accentColor: Color,
    idleLabel: String = "Hold 1.5s to dismiss",
    onDismissed: () -> Unit,
) {
    var holding by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(holding) {
        if (holding) {
            val start = System.currentTimeMillis()
            while (holding && progress < 1f) {
                delay(25L)
                progress = ((System.currentTimeMillis() - start) / 1400f).coerceIn(0f, 1f)
            }
            if (progress >= 1f) onDismissed()
        } else {
            progress = 0f
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF1A2230))
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        holding = true
                        tryAwaitRelease()
                        holding = false
                    }
                )
            }
            .testTag("alarm_hold_dismiss"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress)
                .height(58.dp)
                .align(Alignment.CenterStart)
                .background(accentColor.copy(alpha = 0.55f))
        )
        Text(
            text = if (holding) "Keep holding..." else idleLabel,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomMinutesSnoozeDialog(
    initialMinutes: Int,
    title: String = "Snooze / Reschedule",
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var minutes by remember { mutableIntStateOf(initialMinutes.coerceIn(1, 240)) }
    val targetTime = remember(minutes) {
        TimeFormatters.formatClockTime(System.currentTimeMillis() + minutes * 60_000L)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = Color(0xFF161D29),
            shape = RoundedCornerShape(26.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFF2D384D), RoundedCornerShape(26.dp)),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "How many minutes from now?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF9AA4B8),
                )
                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "${minutes} min",
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFFB547),
                )
                Text(
                    text = "Alerts at $targetTime",
                    style = MonoTimeStyle,
                    color = Color(0xFF2EC4B6),
                )

                Spacer(modifier = Modifier.height(12.dp))
                Slider(
                    value = minutes.toFloat(),
                    onValueChange = { minutes = it.roundToInt().coerceIn(1, 180) },
                    valueRange = 1f..180f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFFFB547),
                        activeTrackColor = Color(0xFFFFB547),
                    ),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    listOf(-5, -1, +1, +5).forEach { delta ->
                        Surface(
                            onClick = { minutes = (minutes + delta).coerceIn(1, 1440) },
                            color = Color(0xFF232D3F),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (delta > 0) "+$delta" else "$delta",
                                    style = MonoTimeStyle,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(3, 5, 10, 15, 20, 30, 45, 60, 120).forEach { preset ->
                        val selected = minutes == preset
                        Surface(
                            onClick = { minutes = preset },
                            color = if (selected) Color(0xFFFFB547) else Color(0xFF1F2838),
                            shape = CircleShape,
                        ) {
                            Text(
                                text = TimeFormatters.formatSnoozeChip(preset),
                                style = MonoTimeStyle,
                                color = if (selected) Color(0xFF0C0F15) else Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = Color(0xFF9AA4B8))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(minutes) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFFB547),
                            contentColor = Color(0xFF0C0F15),
                        ),
                    ) {
                        Text("Set Snooze", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
