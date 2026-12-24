package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.TaskEntity
import com.example.ui.theme.VigilThemeTokens
import com.example.util.TimeFormatters
import kotlin.math.abs
import kotlin.math.pow

/**
 * Interactive two-node discrete timeline slider for Escalating Nagging Tasks.
 *
 * Plots every computed nagging alert across the task window using a gentle accelerating curve
 * (wider gaps early, tighter gaps near the deadline) while guaranteeing crisp, clickable snap
 * stops between alerts so users can visually partition alerts into Normal -> Pinned -> Alarm.
 */
@Composable
fun EscalationTimelineSlider(
    nudges: List<Long>,
    windowStartMillis: Long,
    expirationTimeMillis: Long,
    nowMillis: Long,
    pinPermille: Int,
    alarmPermille: Int,
    quietHoursActive: Boolean,
    onSplitChanged: (pinPermille: Int, alarmPermille: Int) -> Unit,
    onResetDefault: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = VigilThemeTokens.colors
    val haptics = LocalHapticFeedback.current
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    if (nudges.isEmpty()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(10.dp),
            modifier = modifier.fillMaxWidth(),
        ) {
            Text(
                text = "This window is short enough for a single alert before it expires.",
                style = MaterialTheme.typography.bodySmall,
                color = onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
        return
    }

    val totalAlerts = nudges.size
    // Build dot positions (0..N-1) with wider gaps early and tighter gaps late using gap^0.32
    val layout = remember(nudges, windowStartMillis, expirationTimeMillis) {
        buildTimelineGeometry(nudges, windowStartMillis, expirationTimeMillis)
    }
    val dotFractions = layout.dotFractions
    val stopFractions = layout.stopFractions // size = N + 1, indices 0..N

    val pinIdx = remember(pinPermille, nudges, windowStartMillis, expirationTimeMillis) {
        TimeFormatters.permilleToStopIndex(pinPermille, nudges, windowStartMillis, expirationTimeMillis)
            .coerceIn(0, totalAlerts)
    }
    val alarmIdx = remember(alarmPermille, pinIdx, nudges, windowStartMillis, expirationTimeMillis) {
        TimeFormatters.permilleToStopIndex(alarmPermille, nudges, windowStartMillis, expirationTimeMillis)
            .coerceIn(pinIdx, totalAlerts)
    }

    val latestPinIdx by rememberUpdatedState(pinIdx)
    val latestAlarmIdx by rememberUpdatedState(alarmIdx)
    val latestStops by rememberUpdatedState(stopFractions)
    val latestNudges by rememberUpdatedState(nudges)
    val latestStart by rememberUpdatedState(windowStartMillis)
    val latestExp by rememberUpdatedState(expirationTimeMillis)
    val latestOnChanged by rememberUpdatedState(onSplitChanged)

    // 0 = none, 1 = dragging pin node, 2 = dragging alarm node
    var activeThumb by remember { mutableIntStateOf(0) }

    val emitStops: (Int, Int) -> Unit = { nextPin, nextAlarm ->
        val p = TimeFormatters.stopIndexToPermille(nextPin, latestNudges, latestStart, latestExp)
        val a = TimeFormatters.stopIndexToPermille(nextAlarm, latestNudges, latestStart, latestExp)
            .coerceAtLeast(p)
        latestOnChanged(p, a)
    }

    val pinXAnim by animateFloatAsState(
        targetValue = stopFractions[pinIdx],
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
        label = "esc_pin_x",
    )
    val alarmXAnim by animateFloatAsState(
        targetValue = stopFractions[alarmIdx],
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
        label = "esc_alarm_x",
    )

    val normalCount = pinIdx
    val pinnedCount = (alarmIdx - pinIdx).coerceAtLeast(0)
    val alarmCount = (totalAlerts - alarmIdx).coerceAtLeast(0)

    val isDefaultSplit = pinPermille == TaskEntity.DEFAULT_ESCALATE_PIN_PERMILLE &&
        alarmPermille == TaskEntity.DEFAULT_ESCALATE_ALARM_PERMILLE

    val activeCaption = remember(activeThumb, pinIdx, alarmIdx, nudges, nowMillis) {
        when {
            activeThumb == 1 && pinIdx < nudges.size ->
                "Pinned starts at alert #${pinIdx + 1} · ${TimeFormatters.formatDateTimeCompact(nudges[pinIdx], nowMillis)}"
            activeThumb == 1 ->
                "Pinned turned off (Normal → Alarm)"
            activeThumb == 2 && alarmIdx < nudges.size ->
                "Alarm starts at alert #${alarmIdx + 1} · ${TimeFormatters.formatDateTimeCompact(nudges[alarmIdx], nowMillis)}"
            activeThumb == 2 ->
                "Full-screen alarm turned off"
            else ->
                "$totalAlerts planned ${if (totalAlerts == 1) "alert" else "alerts"} · slide the two nodes to snap between them"
        }
    }

    val normalColor = semantic.low
    val pinnedColor = semantic.medium
    val alarmColor = semantic.critical

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("escalation_timeline_slider"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = activeCaption,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (activeThumb != 0) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = when (activeThumb) {
                    1 -> pinnedColor
                    2 -> alarmColor
                    else -> onSurfaceVariant
                },
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (!isDefaultSplit) {
                TextButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onResetDefault()
                    },
                    modifier = Modifier.testTag("escalation_reset_button"),
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Interactive two-node discrete timeline bar
        val horizontalPadDp = 18.dp
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .semantics {
                    contentDescription =
                        "Escalation split slider: $normalCount normal, $pinnedCount pinned, $alarmCount alarm alerts"
                }
                .pointerInput(Unit) {
                    val padPx = horizontalPadDp.toPx()
                    fun xToStop(x: Float): Int {
                        val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val frac = ((x - padPx) / usable).coerceIn(0f, 1f)
                        return latestStops.indices.minByOrNull { abs(latestStops[it] - frac) } ?: 0
                    }
                    detectTapGestures { offset ->
                        val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val frac = ((offset.x - padPx) / usable).coerceIn(0f, 1f)
                        val targetStop = xToStop(offset.x)
                        val distPin = abs(latestStops[latestPinIdx] - frac)
                        val distAlarm = abs(latestStops[latestAlarmIdx] - frac)
                        val movePin = when {
                            latestPinIdx == latestAlarmIdx -> frac < latestStops[latestPinIdx]
                            else -> distPin <= distAlarm
                        }
                        if (movePin) {
                            val clamped = targetStop.coerceIn(0, latestAlarmIdx)
                            if (clamped != latestPinIdx) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                emitStops(clamped, latestAlarmIdx)
                            }
                        } else {
                            val clamped = targetStop.coerceIn(latestPinIdx, latestNudges.size)
                            if (clamped != latestAlarmIdx) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                emitStops(latestPinIdx, clamped)
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    val padPx = horizontalPadDp.toPx()
                    var dragStartX = 0f
                    var currentX = 0f
                    fun xToStop(x: Float): Int {
                        val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val frac = ((x - padPx) / usable).coerceIn(0f, 1f)
                        return latestStops.indices.minByOrNull { abs(latestStops[it] - frac) } ?: 0
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            dragStartX = startOffset.x
                            currentX = startOffset.x
                            val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                            val frac = ((startOffset.x - padPx) / usable).coerceIn(0f, 1f)
                            val distPin = abs(latestStops[latestPinIdx] - frac)
                            val distAlarm = abs(latestStops[latestAlarmIdx] - frac)
                            activeThumb = when {
                                latestPinIdx == latestAlarmIdx -> 0 // resolve by drag direction on first move
                                distPin <= distAlarm -> 1
                                else -> 2
                            }
                        },
                        onDragEnd = { activeThumb = 0 },
                        onDragCancel = { activeThumb = 0 },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            currentX += dragAmount
                            if (activeThumb == 0) {
                                activeThumb = if (currentX < dragStartX) 1 else 2
                            }
                            val stop = xToStop(currentX)
                            if (activeThumb == 1) {
                                val clamped = stop.coerceIn(0, latestAlarmIdx)
                                if (clamped != latestPinIdx) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    emitStops(clamped, latestAlarmIdx)
                                }
                            } else {
                                val clamped = stop.coerceIn(latestPinIdx, latestNudges.size)
                                if (clamped != latestAlarmIdx) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    emitStops(latestPinIdx, clamped)
                                }
                            }
                        },
                    )
                },
        ) {
            val padPx = horizontalPadDp.toPx()
            val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
            val trackY = size.height * 0.5f
            val trackH = 12.dp.toPx()
            val trackTop = trackY - trackH / 2f

            val pinX = padPx + usableW * pinXAnim
            val alarmX = padPx + usableW * alarmXAnim
            val rightX = padPx + usableW

            // Full subtle base rail
            drawRoundRect(
                color = onSurfaceVariant.copy(alpha = 0.14f),
                topLeft = Offset(padPx, trackTop),
                size = Size(usableW, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
            )

            // Segment 1: Normal (left -> Node 1)
            if (pinX > padPx + 1f) {
                drawRoundRect(
                    color = normalColor.copy(alpha = 0.72f),
                    topLeft = Offset(padPx, trackTop),
                    size = Size(pinX - padPx, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                )
            }
            // Segment 2: Pinned (Node 1 -> Node 2)
            if (alarmX > pinX + 1f) {
                drawRect(
                    color = pinnedColor.copy(alpha = 0.85f),
                    topLeft = Offset(pinX, trackTop),
                    size = Size(alarmX - pinX, trackH),
                )
            }
            // Segment 3: Alarm (Node 2 -> right)
            if (rightX > alarmX + 1f) {
                drawRoundRect(
                    color = alarmColor.copy(alpha = 0.85f),
                    topLeft = Offset(alarmX, trackTop),
                    size = Size(rightX - alarmX, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                )
            }

            // Subtle discrete stop notches (between alerts) showing exactly where nodes click in
            stopFractions.forEach { stopFrac ->
                val sx = padPx + usableW * stopFrac
                drawLine(
                    color = surfaceColor.copy(alpha = 0.55f),
                    start = Offset(sx, trackTop + 1.dp.toPx()),
                    end = Offset(sx, trackTop + trackH - 1.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Actual planned nagging alert dots (colored live by which stage they fall in)
            dotFractions.forEachIndexed { idx, frac ->
                val dx = padPx + usableW * frac
                val dotColor = when {
                    idx < pinIdx -> normalColor
                    idx < alarmIdx -> pinnedColor
                    else -> alarmColor
                }
                // Crisp outer halo on white/surface for high contrast
                drawCircle(
                    color = surfaceColor,
                    radius = 5.5.dp.toPx(),
                    center = Offset(dx, trackY),
                )
                drawCircle(
                    color = dotColor,
                    radius = 3.8.dp.toPx(),
                    center = Offset(dx, trackY),
                )
            }

            // Node 1: Pinned start thumb
            val pinRadius = if (activeThumb == 1) 14.dp.toPx() else 12.dp.toPx()
            val alarmRadius = if (activeThumb == 2) 14.dp.toPx() else 12.dp.toPx()
            val overlapOffset = if (abs(pinX - alarmX) < 4f) -5.dp.toPx() else 0f

            // Draw inactive thumb below active thumb so the dragged node always stays crisp on top
            val drawPin: () -> Unit = {
                drawCircle(
                    color = pinnedColor.copy(alpha = if (activeThumb == 1) 0.25f else 0.14f),
                    radius = pinRadius + 6.dp.toPx(),
                    center = Offset(pinX, trackY + overlapOffset),
                )
                drawCircle(
                    color = surfaceColor,
                    radius = pinRadius,
                    center = Offset(pinX, trackY + overlapOffset),
                )
                drawCircle(
                    color = pinnedColor,
                    radius = pinRadius,
                    center = Offset(pinX, trackY + overlapOffset),
                    style = Stroke(width = 3.2.dp.toPx()),
                )
                drawCircle(
                    color = pinnedColor,
                    radius = 4.dp.toPx(),
                    center = Offset(pinX, trackY + overlapOffset),
                )
            }

            val drawAlarm: () -> Unit = {
                val ay = trackY - overlapOffset
                drawCircle(
                    color = alarmColor.copy(alpha = if (activeThumb == 2) 0.25f else 0.14f),
                    radius = alarmRadius + 6.dp.toPx(),
                    center = Offset(alarmX, ay),
                )
                drawCircle(
                    color = surfaceColor,
                    radius = alarmRadius,
                    center = Offset(alarmX, ay),
                )
                drawCircle(
                    color = alarmColor,
                    radius = alarmRadius,
                    center = Offset(alarmX, ay),
                    style = Stroke(width = 3.2.dp.toPx()),
                )
                drawCircle(
                    color = alarmColor,
                    radius = 4.dp.toPx(),
                    center = Offset(alarmX, ay),
                )
            }

            if (activeThumb == 1) {
                drawAlarm()
                drawPin()
            } else {
                drawPin()
                drawAlarm()
            }
        }

        // Start & expiration edge labels
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (windowStartMillis > nowMillis + 5_000L) {
                    "Start ${TimeFormatters.formatDateTimeCompact(windowStartMillis, nowMillis)}"
                } else {
                    "Now"
                },
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceVariant,
            )
            Text(
                text = "Expires ${TimeFormatters.formatDateTimeCompact(expirationTimeMillis, nowMillis)}",
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceVariant,
            )
        }

        // Live 3-stage breakdown pills showing count + exact start time
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StageSummaryTile(
                label = "Normal",
                count = normalCount,
                time = if (normalCount > 0) {
                    TimeFormatters.formatDateTimeCompact(nudges[0], nowMillis)
                } else "Off",
                icon = Icons.Outlined.Notifications,
                tint = normalColor,
                modifier = Modifier.weight(1f),
            )
            StageSummaryTile(
                label = "Pinned",
                count = pinnedCount,
                time = if (pinnedCount > 0 && pinIdx < nudges.size) {
                    TimeFormatters.formatDateTimeCompact(nudges[pinIdx], nowMillis)
                } else "Off",
                icon = Icons.Rounded.NotificationsActive,
                tint = pinnedColor,
                modifier = Modifier.weight(1f),
            )
            StageSummaryTile(
                label = "Alarm",
                count = alarmCount,
                time = if (alarmCount > 0 && alarmIdx < nudges.size) {
                    TimeFormatters.formatDateTimeCompact(nudges[alarmIdx], nowMillis)
                } else "Off",
                icon = Icons.Rounded.Alarm,
                tint = alarmColor,
                modifier = Modifier.weight(1f),
            )
        }

        Text(
            text = if (quietHoursActive) {
                "Early alerts are spaced wider and tighten near the deadline. All times honor Quiet Hours."
            } else {
                "Early alerts are spaced wider and tighten near the deadline."
            },
            style = MaterialTheme.typography.labelSmall,
            color = onSurfaceVariant,
        )
    }
}

private data class TimelineGeometry(
    val dotFractions: List<Float>,
    val stopFractions: List<Float>,
)

/**
 * Places alert dots with gaps proportional to (realDeltaMillis ^ 0.32) so early intervals feel
 * visibly wider and late intervals visibly tighter while remaining easy to target with a finger.
 */
private fun buildTimelineGeometry(
    nudges: List<Long>,
    windowStartMillis: Long,
    expirationTimeMillis: Long,
): TimelineGeometry {
    if (nudges.isEmpty()) return TimelineGeometry(emptyList(), listOf(0f, 1f))
    val boundaries = buildList {
        add(windowStartMillis)
        addAll(nudges)
        add(maxOf(expirationTimeMillis, nudges.last() + 60_000L))
    }
    val rawWeights = ArrayList<Double>(boundaries.size - 1)
    for (i in 0 until boundaries.lastIndex) {
        val gapMin = ((boundaries[i + 1] - boundaries[i]).coerceAtLeast(60_000L)) / 60_000.0
        rawWeights.add(gapMin.pow(0.32).coerceAtLeast(1.0))
    }
    val totalWeight = rawWeights.sum().coerceAtLeast(1.0)
    val cumulative = ArrayList<Float>(boundaries.size)
    var acc = 0.0
    cumulative.add(0f)
    for (w in rawWeights) {
        acc += w
        cumulative.add((acc / totalWeight).toFloat().coerceIn(0f, 1f))
    }
    // Alert dots live at cumulative[1..N]
    val dotFractions = cumulative.subList(1, cumulative.size - 1).toMutableList()
    if (dotFractions.size == 1) {
        dotFractions[0] = 0.5f
    } else {
        // Ensure a small comfortable minimum visual separation so dots never overlap on huge windows
        val minGap = (0.86f / (dotFractions.size + 1)).coerceAtMost(0.055f)
        for (i in dotFractions.indices) {
            val lo = if (i == 0) 0.06f else dotFractions[i - 1] + minGap
            dotFractions[i] = dotFractions[i].coerceAtLeast(lo)
        }
        if (dotFractions.last() > 0.94f) {
            val scale = 0.88f / (dotFractions.last() - dotFractions.first()).coerceAtLeast(0.01f)
            val first = dotFractions.first()
            for (i in dotFractions.indices) {
                dotFractions[i] = 0.06f + (dotFractions[i] - first) * scale
            }
        }
    }

    // Discrete snap stops live cleanly BETWEEN adjacent alert dots: [0, mid(0,1), ..., 1]
    val stopFractions = ArrayList<Float>(dotFractions.size + 1)
    stopFractions.add(0f)
    for (i in 1 until dotFractions.size) {
        stopFractions.add((dotFractions[i - 1] + dotFractions[i]) / 2f)
    }
    stopFractions.add(1f)
    return TimelineGeometry(dotFractions = dotFractions, stopFractions = stopFractions)
}

@Composable
private fun StageSummaryTile(
    label: String,
    count: Int,
    time: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val active = count > 0
    val displayTint = if (active) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) tint.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(icon, contentDescription = null, tint = displayTint, modifier = Modifier.size(13.dp))
            Text(
                text = if (active) "$label · $count" else label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = displayTint,
                maxLines = 1,
            )
        }
        Text(
            text = time,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
