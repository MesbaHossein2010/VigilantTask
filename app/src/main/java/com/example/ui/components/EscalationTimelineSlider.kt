package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.util.TimeFormatters
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun EscalationTimelineSlider(
    windowStartMillis: Long?,
    expirationTimeMillis: Long?,
    pinPermille: Int,
    alarmPermille: Int,
    onThresholdsChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val nowMillis = remember { System.currentTimeMillis() }
    val effectiveExp = expirationTimeMillis ?: (nowMillis + 24L * 3600_000L)
    val effectiveStart = windowStartMillis ?: nowMillis

    val nudges = remember(effectiveStart, effectiveExp) {
        TimeFormatters.computeNagScheduleTimestamps(
            nowMillis = nowMillis,
            windowStartMillis = effectiveStart,
            expirationTimeMillis = effectiveExp,
            maxPoints = 40,
        )
    }

    val totalNudges = nudges.size.coerceAtLeast(1)

    var pinIndex by remember(pinPermille, nudges) {
        mutableStateOf(TimeFormatters.permilleToStopIndex(pinPermille, nudges, effectiveStart, effectiveExp))
    }
    var alarmIndex by remember(alarmPermille, nudges, pinIndex) {
        mutableStateOf(TimeFormatters.permilleToStopIndex(alarmPermille, nudges, effectiveStart, effectiveExp).coerceAtLeast(pinIndex + 1))
    }

    var activeThumb by remember { mutableStateOf<Thumb?>(null) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.error
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant

    val regularCount = pinIndex
    val pinnedCount = (alarmIndex - pinIndex).coerceAtLeast(0)
    val alarmCount = (totalNudges - alarmIndex).coerceAtLeast(1)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics { contentDescription = "Escalation timeline slider with notification ticks and draggable thresholds" }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Regular ($regularCount)",
                style = MaterialTheme.typography.bodySmall,
                color = primaryColor
            )
            Text(
                text = "Pinned ($pinnedCount)",
                style = MaterialTheme.typography.bodySmall,
                color = secondaryColor
            )
            Text(
                text = "Alarm ($alarmCount)",
                style = MaterialTheme.typography.bodySmall,
                color = tertiaryColor
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .pointerInput(nudges) {
                    detectDragGestures(
                        onDragStart = { offset: Offset ->
                            val width = size.width.toFloat()
                            if (width > 0f && nudges.isNotEmpty()) {
                                val fraction = (offset.x / width).coerceIn(0f, 1f)
                                val targetX = fraction * width
                                var minDist = Float.MAX_VALUE
                                var closestIdx = 0
                                nudges.forEachIndexed { idx, ts ->
                                    val prog = TimeFormatters.progressPermilleOf(ts, effectiveStart, effectiveExp) / 1000f
                                    val tx = prog * width
                                    val dist = abs(tx - targetX)
                                    if (dist < minDist) {
                                        minDist = dist
                                        closestIdx = idx
                                    }
                                }
                                val pinNudgeX = (TimeFormatters.stopIndexToPermille(pinIndex, nudges, effectiveStart, effectiveExp) / 1000f) * width
                                val alarmNudgeX = (TimeFormatters.stopIndexToPermille(alarmIndex, nudges, effectiveStart, effectiveExp) / 1000f) * width
                                val distPin = abs(pinNudgeX - targetX)
                                val distAlarm = abs(alarmNudgeX - targetX)
                                activeThumb = if (distPin <= distAlarm) Thumb.PIN else Thumb.ALARM
                            }
                        },
                        onDrag = { change: PointerInputChange, dragAmount: Offset ->
                            change.consume()
                            val width = size.width.toFloat()
                            if (width > 0f && nudges.isNotEmpty()) {
                                val currentX = change.position.x.coerceIn(0f, width)
                                var minDist = Float.MAX_VALUE
                                var closestIdx = 0
                                nudges.forEachIndexed { idx, ts ->
                                    val prog = TimeFormatters.progressPermilleOf(ts, effectiveStart, effectiveExp) / 1000f
                                    val tx = prog * width
                                    val dist = abs(tx - currentX)
                                    if (dist < minDist) {
                                        minDist = dist
                                        closestIdx = idx
                                    }
                                }

                                when (activeThumb) {
                                    Thumb.PIN -> {
                                        val newPin = closestIdx.coerceIn(0, alarmIndex - 1)
                                        pinIndex = newPin
                                        val newPinP = TimeFormatters.stopIndexToPermille(newPin, nudges, effectiveStart, effectiveExp)
                                        val newAlarmP = TimeFormatters.stopIndexToPermille(alarmIndex, nudges, effectiveStart, effectiveExp)
                                        onThresholdsChanged(newPinP, newAlarmP)
                                    }
                                    Thumb.ALARM -> {
                                        val newAlarm = closestIdx.coerceIn(pinIndex + 1, nudges.size)
                                        alarmIndex = newAlarm
                                        val newPinP = TimeFormatters.stopIndexToPermille(pinIndex, nudges, effectiveStart, effectiveExp)
                                        val newAlarmP = TimeFormatters.stopIndexToPermille(newAlarm, nudges, effectiveStart, effectiveExp)
                                        onThresholdsChanged(newPinP, newAlarmP)
                                    }
                                    null -> {}
                                }
                            }
                        },
                        onDragEnd = { activeThumb = null },
                        onDragCancel = { activeThumb = null }
                    )
                }
                .pointerInput(nudges) {
                    detectTapGestures { offset: Offset ->
                        val width = size.width.toFloat()
                        if (width > 0f && nudges.isNotEmpty()) {
                            val targetX = offset.x
                            var minDist = Float.MAX_VALUE
                            var closestIdx = 0
                            nudges.forEachIndexed { idx, ts ->
                                val prog = TimeFormatters.progressPermilleOf(ts, effectiveStart, effectiveExp) / 1000f
                                val tx = prog * width
                                val dist = abs(tx - targetX)
                                if (dist < minDist) {
                                    minDist = dist
                                    closestIdx = idx
                                }
                            }
                            val pinNudgeX = (TimeFormatters.stopIndexToPermille(pinIndex, nudges, effectiveStart, effectiveExp) / 1000f) * width
                            val alarmNudgeX = (TimeFormatters.stopIndexToPermille(alarmIndex, nudges, effectiveStart, effectiveExp) / 1000f) * width
                            val distPin = abs(pinNudgeX - targetX)
                            val distAlarm = abs(alarmNudgeX - targetX)

                            if (distPin <= distAlarm) {
                                val newPin = closestIdx.coerceIn(0, alarmIndex - 1)
                                pinIndex = newPin
                                val newPinP = TimeFormatters.stopIndexToPermille(newPin, nudges, effectiveStart, effectiveExp)
                                val newAlarmP = TimeFormatters.stopIndexToPermille(alarmIndex, nudges, effectiveStart, effectiveExp)
                                onThresholdsChanged(newPinP, newAlarmP)
                            } else {
                                val newAlarm = closestIdx.coerceIn(pinIndex + 1, nudges.size)
                                alarmIndex = newAlarm
                                val newPinP = TimeFormatters.stopIndexToPermille(pinIndex, nudges, effectiveStart, effectiveExp)
                                val newAlarmP = TimeFormatters.stopIndexToPermille(newAlarm, nudges, effectiveStart, effectiveExp)
                                onThresholdsChanged(newPinP, newAlarmP)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
            ) {
                val w = size.width
                val h = size.height
                val centerY = h / 2f

                // Draw a tick mark for EVERY scheduled nudge timestamp calculated by the algorithm
                nudges.forEachIndexed { idx, ts ->
                    val prog = TimeFormatters.progressPermilleOf(ts, effectiveStart, effectiveExp) / 1000f
                    val tx = prog * w
                    val color = when {
                        idx < pinIndex -> primaryColor
                        idx < alarmIndex -> secondaryColor
                        else -> tertiaryColor
                    }
                    drawLine(
                        color = color.copy(alpha = 0.85f),
                        start = Offset(tx, centerY - 14f),
                        end = Offset(tx, centerY + 14f),
                        strokeWidth = 2.dp.toPx()
                    )
                }

                val pinPermilleVal = TimeFormatters.stopIndexToPermille(pinIndex, nudges, effectiveStart, effectiveExp)
                val alarmPermilleVal = TimeFormatters.stopIndexToPermille(alarmIndex, nudges, effectiveStart, effectiveExp)

                val pinX = (pinPermilleVal / 1000f) * w
                val alarmX = (alarmPermilleVal / 1000f) * w
                val trackHeight = 10.dp.toPx()

                // Normal region
                drawLine(
                    color = primaryColor,
                    start = Offset(0f, centerY),
                    end = Offset(pinX, centerY),
                    strokeWidth = trackHeight,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
                // Pinned region
                drawLine(
                    color = secondaryColor,
                    start = Offset(pinX, centerY),
                    end = Offset(alarmX, centerY),
                    strokeWidth = trackHeight,
                    cap = androidx.compose.ui.graphics.StrokeCap.Butt
                )
                // Alarm region
                drawLine(
                    color = tertiaryColor,
                    start = Offset(alarmX, centerY),
                    end = Offset(w, centerY),
                    strokeWidth = trackHeight,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )

                // Draw Pin thumb
                drawCircle(
                    color = Color.White,
                    radius = 14.dp.toPx(),
                    center = Offset(pinX, centerY)
                )
                drawCircle(
                    color = primaryColor,
                    radius = 9.dp.toPx(),
                    center = Offset(pinX, centerY)
                )

                // Draw Alarm thumb
                drawCircle(
                    color = Color.White,
                    radius = 14.dp.toPx(),
                    center = Offset(alarmX, centerY)
                )
                drawCircle(
                    color = secondaryColor,
                    radius = 9.dp.toPx(),
                    center = Offset(alarmX, centerY)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "First $regularCount regular reminders",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Next $pinnedCount pinned reminders",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "$alarmCount final alarm(s)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private enum class Thumb {
    PIN, ALARM
}
