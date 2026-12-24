package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun EscalationTimelineSlider(
    pinPercent: Int,
    alarmPercent: Int,
    totalNags: Int,
    onThresholdsChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val safePin: Int = pinPercent.coerceIn(10, 80)
    val safeAlarm: Int = alarmPercent.coerceIn(safePin + 5, 95)

    var currentPin: Int by remember(safePin) { mutableStateOf(safePin) }
    var currentAlarm: Int by remember(safeAlarm) { mutableStateOf(safeAlarm) }

    val primaryColor: Color = MaterialTheme.colorScheme.primary
    val secondaryColor: Color = MaterialTheme.colorScheme.secondary
    val tertiaryColor: Color = MaterialTheme.colorScheme.error
    val surfaceVariant: Color = MaterialTheme.colorScheme.surfaceVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics { contentDescription = "Escalation timeline slider with two snap nodes" }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Normal ($currentPin%)",
                style = MaterialTheme.typography.bodySmall,
                color = primaryColor
            )
            Text(
                text = "Pinned ($currentAlarm%)",
                style = MaterialTheme.typography.bodySmall,
                color = secondaryColor
            )
            Text(
                text = "Alarm",
                style = MaterialTheme.typography.bodySmall,
                color = tertiaryColor
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .pointerInput(totalNags) {
                    detectTapGestures { offset: Offset ->
                        val width: Float = size.width.toFloat()
                        if (width > 0f) {
                            val fraction: Float = (offset.x / width).coerceIn(0f, 1f)
                            val rawPercent: Int = (fraction * 100f).roundToInt().coerceIn(5, 95)
                            
                            val distToPin: Int = abs(rawPercent - currentPin)
                            val distToAlarm: Int = abs(rawPercent - currentAlarm)

                            if (distToPin <= distToAlarm && rawPercent < currentAlarm - 5) {
                                val newPin: Int = rawPercent.coerceIn(10, 80)
                                currentPin = newPin
                                onThresholdsChanged(newPin, currentAlarm)
                            } else if (rawPercent > currentPin + 5) {
                                val newAlarm: Int = rawPercent.coerceIn(currentPin + 5, 95)
                                currentAlarm = newAlarm
                                onThresholdsChanged(currentPin, newAlarm)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            ) {
                val w: Float = size.width
                val h: Float = size.height
                val centerY: Float = h / 2f

                val pinX: Float = (currentPin / 100f) * w
                val alarmX: Float = (currentAlarm / 100f) * w

                // Normal region
                drawLine(
                    color = primaryColor,
                    start = Offset(0f, centerY),
                    end = Offset(pinX, centerY),
                    strokeWidth = h,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
                // Pinned region
                drawLine(
                    color = secondaryColor,
                    start = Offset(pinX, centerY),
                    end = Offset(alarmX, centerY),
                    strokeWidth = h,
                    cap = androidx.compose.ui.graphics.StrokeCap.Butt
                )
                // Alarm region
                drawLine(
                    color = tertiaryColor,
                    start = Offset(alarmX, centerY),
                    end = Offset(w, centerY),
                    strokeWidth = h,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )

                // Draw thumbs
                drawCircle(
                    color = Color.White,
                    radius = 12.dp.toPx(),
                    center = Offset(pinX, centerY)
                )
                drawCircle(
                    color = primaryColor,
                    radius = 8.dp.toPx(),
                    center = Offset(pinX, centerY)
                )

                drawCircle(
                    color = Color.White,
                    radius = 12.dp.toPx(),
                    center = Offset(alarmX, centerY)
                )
                drawCircle(
                    color = secondaryColor,
                    radius = 8.dp.toPx(),
                    center = Offset(alarmX, centerY)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Ignorable notifications with wider gaps",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Full screen alarms",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
