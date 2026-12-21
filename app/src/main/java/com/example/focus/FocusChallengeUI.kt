package com.example.focus

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.FocusSessionState
import com.example.data.local.MathDifficulty
import com.example.data.local.UnlockChallengeType
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import kotlin.random.Random

@Composable
fun FocusChallengeHost(
    session: FocusSessionState,
    onUnlockSuccess: () -> Unit,
    onBeforeLaunchExternal: () -> Unit,
    onAfterExternalReturn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (session.challengeType) {
        UnlockChallengeType.WALK_STEPS -> WalkStepsChallengePanel(
            targetSteps = session.stepTarget,
            onUnlocked = onUnlockSuccess,
            modifier = modifier,
        )
        UnlockChallengeType.OUTDOOR_PHOTO -> OutdoorPhotoChallengePanel(
            requiredCount = session.photoCountTarget,
            minBrightnessPct = session.photoMinBrightnessPct,
            minDetailPct = session.photoMinDetailPct,
            onBeforeLaunchCamera = onBeforeLaunchExternal,
            onAfterCameraReturn = onAfterExternalReturn,
            onUnlocked = onUnlockSuccess,
            modifier = modifier,
        )
        UnlockChallengeType.MATH_GAUNTLET -> MathGauntletChallengePanel(
            requiredStreak = session.mathProblemCount,
            difficulty = session.mathDifficulty,
            onUnlocked = onUnlockSuccess,
            modifier = modifier,
        )
        UnlockChallengeType.TYPING_PLEDGE -> TypingPledgeChallengePanel(
            targetPhrase = remember(session.startTimeMillis) { session.buildTargetPledgeText() },
            resetOnThreeTypos = session.strictPledgeResetOnTypo,
            onUnlocked = onUnlockSuccess,
            modifier = modifier,
        )
    }
}

@Composable
private fun WalkStepsChallengePanel(
    targetSteps: Int,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hasActivityPerm = remember {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACTIVITY_RECOGNITION,
            ) == PackageManager.PERMISSION_GRANTED
    }
    var trackerState by remember {
        mutableStateOf(
            StepTrackerUpdate(
                totalSteps = 0,
                mode = if (hasActivityPerm) StepSensorMode.HARDWARE_DETECTOR else StepSensorMode.BUTTERWORTH_ADAPTIVE,
            )
        )
    }
    var unlockedTriggered by remember { mutableStateOf(false) }

    val tracker = remember {
        StepChallengeTracker(context) { update ->
            trackerState = update
        }
    }

    DisposableEffect(Unit) {
        tracker.start(useHardwareFirst = hasActivityPerm)
        onDispose { tracker.stop() }
    }

    LaunchedEffect(trackerState.totalSteps, targetSteps) {
        if (trackerState.totalSteps >= targetSteps && !unlockedTriggered) {
            unlockedTriggered = true
            tracker.stop()
            onUnlocked()
        }
    }

    val progress by animateFloatAsState(
        targetValue = (trackerState.totalSteps.toFloat() / targetSteps.coerceAtLeast(1)).coerceIn(0f, 1f),
        animationSpec = tween(250),
        label = "step_progress",
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val accentColor = MaterialTheme.colorScheme.tertiary

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.DirectionsWalk,
                contentDescription = null,
                tint = accentColor,
            )
            Text(
                text = "Walk $targetSteps Steps",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Real rhythmic walking only — hand twists and shakes are rejected.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(20.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(196.dp),
        ) {
            Canvas(modifier = Modifier.size(196.dp)) {
                val strokeWidth = 14.dp.toPx()
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
                drawArc(
                    color = accentColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${trackerState.totalSteps}",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "OF $targetSteps STEPS",
                    style = MonoTimeStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (trackerState.warmupSteps > 0) {
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { trackerState.warmupSteps.toFloat() / StepChallengeTracker.WARMUP_STEPS_REQUIRED },
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(99.dp)),
            )
        }

        // Live Footstep Waveform Visualizer
        if (trackerState.waveformSamples.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            val waveColor = if (trackerState.warningActive) MaterialTheme.colorScheme.error else accentColor
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                val samples = trackerState.waveformSamples
                val midY = size.height / 2f
                drawLine(
                    color = waveColor.copy(alpha = 0.2f),
                    start = androidx.compose.ui.geometry.Offset(0f, midY),
                    end = androidx.compose.ui.geometry.Offset(size.width, midY),
                    strokeWidth = 2f,
                )
                if (samples.size >= 2) {
                    val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
                    val path = androidx.compose.ui.graphics.Path()
                    samples.forEachIndexed { idx, value ->
                        val px = idx * stepX
                        val py = (midY - value * (midY * 0.85f)).coerceIn(0f, size.height)
                        if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    drawPath(
                        path = path,
                        color = waveColor,
                        style = Stroke(width = 3.5f, cap = StrokeCap.Round),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (trackerState.warningActive) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = trackerState.statusHint,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = if (trackerState.warningActive) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = buildString {
                        append(trackerState.mode.label)
                        if (trackerState.sampleRateHz > 0) append(" · ${trackerState.sampleRateHz} Hz")
                    },
                    style = MonoTimeStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

        if (!hasActivityPerm && tracker.hasHardwareStepSensor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Tip: Allow Physical Activity in Settings or Focus before starting to combine hardware DSP + adaptive tracking.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun OutdoorPhotoChallengePanel(
    requiredCount: Int,
    minBrightnessPct: Int,
    minDetailPct: Int,
    onBeforeLaunchCamera: () -> Unit,
    onAfterCameraReturn: () -> Unit,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var verification by remember { mutableStateOf<PhotoVerificationResult?>(null) }
    val acceptedFingerprints = remember { mutableStateListOf<IntArray>() }
    var verifiedCount by remember { mutableIntStateOf(0) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview(),
    ) { bitmap ->
        onAfterCameraReturn()
        if (bitmap != null) {
            capturedBitmap = bitmap
            val res = PhotoVerifier.verify(bitmap, minBrightnessPct, minDetailPct)
            if (res.passed) {
                val fp = PhotoVerifier.computeFingerprint(bitmap)
                val duplicate = acceptedFingerprints.any { PhotoVerifier.areTooSimilar(it, fp) }
                if (duplicate) {
                    verification = PhotoVerificationResult(
                        passed = false,
                        message = "Too similar to a previous photo! Point at a different spot outdoors.",
                        brightnessScore = res.brightnessScore,
                        colorVarianceScore = res.colorVarianceScore,
                    )
                } else {
                    acceptedFingerprints.add(fp)
                    verifiedCount = acceptedFingerprints.size
                    verification = res
                }
            } else {
                verification = res
            }
        }
    }

    val successColor = VigilThemeTokens.colors.success
    val errorColor = MaterialTheme.colorScheme.error
    val allPhotosDone = verifiedCount >= requiredCount

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CameraAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
            Text(
                text = if (requiredCount == 1) "Outdoor / Daylight Photo" else "$requiredCount Distinct Daylight Photos",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Needs ≥$minBrightnessPct% brightness & ≥$minDetailPct% color detail. Duplicate shots are rejected.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(14.dp))

        LinearProgressIndicator(
            progress = { verifiedCount.toFloat() / requiredCount.coerceAtLeast(1) },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(99.dp)),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "VERIFIED PHOTOS  $verifiedCount / $requiredCount",
            style = MonoTimeStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(14.dp))

        val bmp = capturedBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Captured verification photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(
                        width = 2.dp,
                        color = if (verification?.passed == true) successColor else errorColor,
                        shape = RoundedCornerShape(18.dp),
                    ),
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        verification?.let { result ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (result.passed) {
                    successColor.copy(alpha = 0.14f)
                } else {
                    errorColor.copy(alpha = 0.14f)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (result.passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (result.passed) successColor else errorColor,
                        )
                        Text(
                            text = if (result.passed) "Photo #$verifiedCount Accepted" else "Photo Rejected",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (result.passed) successColor else errorColor,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = result.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "BRIGHT ${result.brightnessScore}%/$minBrightnessPct%   ·   DETAIL ${result.colorVarianceScore}%/$minDetailPct%",
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (allPhotosDone) {
            Button(
                onClick = onUnlocked,
                colors = ButtonDefaults.buttonColors(containerColor = successColor),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("focus_photo_unlock_button"),
            ) {
                Icon(Icons.Rounded.LockOpen, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Unlock Session")
            }
        } else {
            Button(
                onClick = {
                    onBeforeLaunchCamera()
                    try {
                        cameraLauncher.launch(null)
                    } catch (_: Exception) {
                        onAfterCameraReturn()
                    }
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("focus_take_photo_button"),
            ) {
                Icon(
                    imageVector = if (capturedBitmap == null) Icons.Rounded.CameraAlt else Icons.Rounded.Refresh,
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(8.dp))
                val label = when {
                    verifiedCount == 0 && capturedBitmap == null -> "Open Camera (Photo 1 of $requiredCount)"
                    verification?.passed == true -> "Take Next Distinct Photo (${verifiedCount + 1} of $requiredCount)"
                    else -> "Retake Photo (${verifiedCount + 1} of $requiredCount)"
                }
                Text(label)
            }
        }
    }
}

private data class MathProblem(val expression: String, val answer: Int)

private fun generateMathProblem(difficulty: MathDifficulty): MathProblem {
    return when (difficulty) {
        MathDifficulty.HARD -> {
            val a = Random.nextInt(11, 21)
            val b = Random.nextInt(6, 13)
            val c = Random.nextInt(15, 79)
            if (Random.nextBoolean()) {
                MathProblem("$a × $b + $c", a * b + c)
            } else {
                MathProblem("$a × $b − $c", a * b - c)
            }
        }
        MathDifficulty.BRUTAL -> {
            val a = Random.nextInt(11, 19)
            val b = Random.nextInt(6, 12)
            val c = Random.nextInt(7, 15)
            val d = Random.nextInt(4, 11)
            val e = Random.nextInt(11, 49)
            if (Random.nextBoolean()) {
                MathProblem("($a × $b) + ($c × $d) − $e", (a * b) + (c * d) - e)
            } else {
                MathProblem("($a × $b) − ($c × $d) + $e", (a * b) - (c * d) + e)
            }
        }
        MathDifficulty.INSANE -> {
            val a = Random.nextInt(16, 32)
            val b = Random.nextInt(12, 24)
            val c = Random.nextInt(11, 19)
            val d = Random.nextInt(6, 12)
            val e = Random.nextInt(17, 89)
            MathProblem("$a × $b − ($c × $d) + $e", (a * b) - (c * d) + e)
        }
    }
}

@Composable
private fun MathGauntletChallengePanel(
    requiredStreak: Int,
    difficulty: MathDifficulty,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var streak by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf(generateMathProblem(difficulty)) }
    var answerText by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

    val submit: () -> Unit = {
        val parsed = answerText.trim().toIntOrNull()
        if (parsed == problem.answer) {
            val nextStreak = streak + 1
            if (nextStreak >= requiredStreak) {
                onUnlocked()
            } else {
                streak = nextStreak
                problem = generateMathProblem(difficulty)
                answerText = ""
                feedback = "Correct! Keep going ($nextStreak / $requiredStreak)."
            }
        } else {
            streak = 0
            problem = generateMathProblem(difficulty)
            answerText = ""
            feedback = "Wrong (${problem.expression} is next). Streak reset to 0."
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Calculate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
            Text(
                text = "Math Gauntlet · ${difficulty.label}",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Solve $requiredStreak ${difficulty.label.lowercase()} problems in a row. Any mistake resets to 0.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(16.dp))

        LinearProgressIndicator(
            progress = { streak.toFloat() / requiredStreak.coerceAtLeast(1) },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(99.dp)),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "STREAK  $streak / $requiredStreak",
            style = MonoTimeStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(18.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 16.dp, vertical = 24.dp),
        ) {
            Text(
                text = "${problem.expression} = ?",
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedTextField(
            value = answerText,
            onValueChange = { raw ->
                answerText = raw.filter { it.isDigit() || it == '-' }.take(9)
            },
            label = { Text("Your answer") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("focus_math_input"),
        )

        feedback?.let { msg ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = if (msg.startsWith("Correct")) VigilThemeTokens.colors.success else MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Button(
            onClick = submit,
            enabled = answerText.isNotBlank(),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("focus_math_submit"),
        ) {
            Text("Check Answer")
        }
    }
}

@Composable
private fun TypingPledgeChallengePanel(
    targetPhrase: String,
    resetOnThreeTypos: Boolean,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var typed by remember { mutableStateOf("") }
    var pasteWarning by remember { mutableStateOf(false) }
    var mistakeCount by remember { mutableIntStateOf(0) }
    var resetNotice by remember { mutableStateOf<String?>(null) }

    val exactMatch = typed == targetPhrase
    val matchedPrefixLen = remember(typed, targetPhrase) {
        var i = 0
        while (i < typed.length && i < targetPhrase.length && typed[i] == targetPhrase[i]) {
            i++
        }
        i
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Keyboard,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Strict Typing Pledge",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (resetOnThreeTypos) {
                "Exact match required · No paste · 3 typos resets your progress."
            } else {
                "Type this statement character for character. Paste is disabled."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(14.dp))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = targetPhrase,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(16.dp),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedTextField(
            value = typed,
            onValueChange = { next ->
                val jump = next.length - typed.length
                if (jump > 4) {
                    pasteWarning = true
                    resetNotice = null
                } else {
                    pasteWarning = false
                    resetNotice = null
                    val addedChar = next.length > typed.length
                    if (addedChar && resetOnThreeTypos) {
                        val validPrefix = targetPhrase.startsWith(next)
                        if (!validPrefix) {
                            val newMistakes = mistakeCount + 1
                            if (newMistakes >= 3) {
                                mistakeCount = 0
                                typed = ""
                                resetNotice = "3 typos reached — pledge cleared! Start over carefully."
                                return@OutlinedTextField
                            } else {
                                mistakeCount = newMistakes
                                typed = next
                            }
                        } else {
                            typed = next
                        }
                    } else {
                        typed = next
                    }
                }
            },
            label = { Text("Type statement here") },
            minLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("focus_pledge_input"),
        )

        Spacer(modifier = Modifier.height(8.dp))

        when {
            pasteWarning -> Text(
                text = "Paste detected and blocked — type it manually.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            resetNotice != null -> Text(
                text = resetNotice!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            else -> {
                val isOnTrack = matchedPrefixLen == typed.length
                Text(
                    text = buildString {
                        append("$matchedPrefixLen / ${targetPhrase.length} chars")
                        if (resetOnThreeTypos) append("   ·   TYPOS $mistakeCount / 3")
                    },
                    style = MonoTimeStyle,
                    color = if (isOnTrack) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = onUnlocked,
            enabled = exactMatch,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("focus_pledge_unlock_button"),
        ) {
            Icon(Icons.Rounded.LockOpen, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Unlock Session")
        }
    }
}
