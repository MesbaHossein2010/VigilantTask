package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AlarmSettings
import com.example.data.local.DeliveryMode
import com.example.data.local.NaggingMode
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.NagCurveHelper
import com.example.util.TimeFormatters
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NaggingCurveEditor(
    state: TaskEditorState,
    settings: AlarmSettings,
    nowMillis: Long,
) {
    val semantic = VigilThemeTokens.colors
    val effectiveStart = state.nagWindowStartMillis ?: nowMillis
    val effectiveEnd = state.expirationTimeMillis ?: (effectiveStart + 12L * 3_600_000L)
    val safeEnd = maxOf(effectiveEnd, effectiveStart + 60_000L)

    val split = NagCurveHelper.sanitizeSplit(
        totalCount = state.nagTotalCount,
        simpleEnd = state.nagSimpleEnd,
        pinnedEnd = state.nagPinnedEnd,
    )
    val rawSchedule = remember(effectiveStart, safeEnd, split, state.naggingMode) {
        NagCurveHelper.buildSchedule(
            startMillis = effectiveStart,
            expirationMillis = safeEnd,
            totalCount = split.totalCount,
            simpleEnd = split.simpleEnd,
            pinnedEnd = split.pinnedEnd,
            mode = state.naggingMode,
            quietHoursEnabled = false,
        )
    }
    val activeSchedule = remember(effectiveStart, safeEnd, split, state.naggingMode, settings.nagQuietHoursEnabled, settings.nagQuietStartHour, settings.nagQuietEndHour) {
        NagCurveHelper.buildSchedule(
            startMillis = effectiveStart,
            expirationMillis = safeEnd,
            totalCount = split.totalCount,
            simpleEnd = split.simpleEnd,
            pinnedEnd = split.pinnedEnd,
            mode = state.naggingMode,
            quietHoursEnabled = settings.nagQuietHoursEnabled,
            quietStartHour = settings.nagQuietStartHour,
            quietEndHour = settings.nagQuietEndHour,
        )
    }
    val quietSkippedCount = (rawSchedule.size - activeSchedule.size).coerceAtLeast(0)
    var showAllTimes by remember { mutableStateOf(false) }

    EditorSectionHeader("Escalation Curve & Mix")
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Total notification count
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Total Reminders",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "How many alerts fire inside your window",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { state.updateNagTotal(split.totalCount - 1) },
                        enabled = split.totalCount > NagCurveHelper.MIN_TOTAL_COUNT,
                        modifier = Modifier.testTag("nag_total_minus"),
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease total reminders", modifier = Modifier.size(18.dp))
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = "${split.totalCount}",
                            style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    IconButton(
                        onClick = { state.updateNagTotal(split.totalCount + 1) },
                        enabled = split.totalCount < NagCurveHelper.MAX_TOTAL_COUNT,
                        modifier = Modifier.testTag("nag_total_plus"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increase total reminders", modifier = Modifier.size(18.dp))
                    }
                }
            }

            Slider(
                value = split.totalCount.toFloat(),
                onValueChange = { raw -> state.updateNagTotal(raw.roundToInt()) },
                valueRange = NagCurveHelper.MIN_TOTAL_COUNT.toFloat()..NagCurveHelper.MAX_TOTAL_COUNT.toFloat(),
                steps = NagCurveHelper.MAX_TOTAL_COUNT - NagCurveHelper.MIN_TOTAL_COUNT - 1,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("nag_total_slider"),
            )

            // 2. Curve steepness selector (uses existing NaggingMode enum)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                NaggingMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.naggingMode == mode,
                        onClick = { state.naggingMode = mode },
                        label = { Text(mode.shortLabel) },
                        modifier = Modifier.testTag("nag_curve_mode_${mode.name.lowercase()}"),
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 3. Even-spaced two-thumb range slider for Simple -> Pinned -> Alarm split
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "When alerts switch stages",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Drag both dots",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                ThreeStageRangeBar(
                    totalCount = split.totalCount,
                    simpleEnd = split.simpleEnd,
                    pinnedEnd = split.pinnedEnd,
                    simpleColor = semantic.low,
                    pinnedColor = semantic.medium,
                    alarmColor = semantic.critical,
                    onSplitChange = { newSimpleEnd, newPinnedEnd ->
                        state.updateNagSplit(newSimpleEnd, newPinnedEnd)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nag_stage_range_slider"),
                )

                // Exact stage count cards with +/- boundary steppers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StageCountPill(
                        label = "Simple",
                        subtitle = "Swipeable",
                        count = split.simpleCount,
                        color = semantic.low,
                        onDecrement = {
                            if (split.simpleEnd > 0) state.updateNagSplit(split.simpleEnd - 1, split.pinnedEnd)
                        },
                        onIncrement = {
                            if (split.simpleEnd < split.pinnedEnd) state.updateNagSplit(split.simpleEnd + 1, split.pinnedEnd)
                        },
                        modifier = Modifier.weight(1f),
                        testTagPrefix = "nag_simple",
                    )
                    StageCountPill(
                        label = "Pinned",
                        subtitle = "Stays put",
                        count = split.pinnedCount,
                        color = semantic.medium,
                        onDecrement = null,
                        onIncrement = null,
                        modifier = Modifier.weight(1f),
                        testTagPrefix = "nag_pinned",
                    )
                    StageCountPill(
                        label = "Alarm",
                        subtitle = "Wakes screen",
                        count = split.alarmCount,
                        color = semantic.critical,
                        onDecrement = {
                            if (split.pinnedEnd < split.totalCount) state.updateNagSplit(split.simpleEnd, split.pinnedEnd + 1)
                        },
                        onIncrement = {
                            if (split.pinnedEnd > split.simpleEnd) state.updateNagSplit(split.simpleEnd, split.pinnedEnd - 1)
                        },
                        modifier = Modifier.weight(1f),
                        testTagPrefix = "nag_alarm",
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 4. Curved timeline preview showing true tightening gaps
            NaggingCurveTimelinePreview(
                startMillis = effectiveStart,
                expirationMillis = safeEnd,
                steps = activeSchedule,
                simpleColor = semantic.low,
                pinnedColor = semantic.medium,
                alarmColor = semantic.critical,
                nowMillis = nowMillis,
            )

            if (quietSkippedCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Quiet hours (${NagCurveHelper.formatHourLabel(settings.nagQuietStartHour)}–${NagCurveHelper.formatHourLabel(settings.nagQuietEndHour)}): skips $quietSkippedCount Simple/Pinned alert${if (quietSkippedCount == 1) "" else "s"} overnight. Alarms stay active.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }

            TextButton(
                onClick = { showAllTimes = !showAllTimes },
                modifier = Modifier
                    .align(Alignment.End)
                    .testTag("nag_toggle_all_times"),
            ) {
                Text(if (showAllTimes) "Hide schedule times" else "View all ${activeSchedule.size} times")
                Icon(
                    imageVector = if (showAllTimes) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(visible = showAllTimes) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    activeSchedule.forEachIndexed { idx, step ->
                        val color = when (step.deliveryMode) {
                            DeliveryMode.STANDARD -> semantic.low
                            DeliveryMode.PERSISTENT -> semantic.medium
                            DeliveryMode.FULL_SCREEN_ALARM -> semantic.critical
                        }
                        val modeText = when (step.deliveryMode) {
                            DeliveryMode.STANDARD -> "Simple"
                            DeliveryMode.PERSISTENT -> "Pinned"
                            DeliveryMode.FULL_SCREEN_ALARM -> "Alarm"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Text(
                                    text = "#${idx + 1} · $modeText",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = color,
                                )
                            }
                            Text(
                                text = TimeFormatters.formatDateTimeCompact(step.triggerAtMillis, nowMillis),
                                style = MonoTimeStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreeStageRangeBar(
    totalCount: Int,
    simpleEnd: Int,
    pinnedEnd: Int,
    simpleColor: Color,
    pinnedColor: Color,
    alarmColor: Color,
    onSplitChange: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeTotal = totalCount.coerceAtLeast(1)
    val currentSimple by rememberUpdatedState(simpleEnd.coerceIn(0, safeTotal))
    val currentPinned by rememberUpdatedState(pinnedEnd.coerceIn(currentSimple, safeTotal))
    val currentCallback by rememberUpdatedState(onSplitChange)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val tickColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
    var activeThumb by remember { mutableIntStateOf(0) } // 0=none, 1=simpleEnd, 2=pinnedEnd

    BoxWithConstraints(
        modifier = modifier
            .height(52.dp)
            .pointerInput(safeTotal) {
                detectTapGestures { offset ->
                    val pad = 16.dp.toPx()
                    val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                    val tapped = (((offset.x - pad) / usable) * safeTotal).roundToInt().coerceIn(0, safeTotal)
                    val d1 = abs(tapped - currentSimple)
                    val d2 = abs(tapped - currentPinned)
                    if (d1 < d2 || (d1 == d2 && tapped < currentSimple)) {
                        currentCallback(tapped.coerceAtMost(currentPinned), currentPinned)
                    } else {
                        currentCallback(currentSimple, tapped.coerceAtLeast(currentSimple))
                    }
                }
            }
            .pointerInput(safeTotal) {
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        val pad = 16.dp.toPx()
                        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                        val t1x = pad + usable * (currentSimple.toFloat() / safeTotal.toFloat())
                        val t2x = pad + usable * (currentPinned.toFloat() / safeTotal.toFloat())
                        val d1 = abs(start.x - t1x)
                        val d2 = abs(start.x - t2x)
                        activeThumb = when {
                            currentSimple == currentPinned -> 0 // decide on first drag direction
                            d1 <= d2 -> 1
                            else -> 2
                        }
                    },
                    onDragEnd = { activeThumb = 0 },
                    onDragCancel = { activeThumb = 0 },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val pad = 16.dp.toPx()
                        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                        val idx = (((change.position.x - pad) / usable) * safeTotal).roundToInt().coerceIn(0, safeTotal)
                        if (activeThumb == 0) {
                            activeThumb = if (dragAmount < 0f) 1 else 2
                        }
                        if (activeThumb == 1) {
                            val clamped = idx.coerceIn(0, currentPinned)
                            if (clamped != currentSimple) currentCallback(clamped, currentPinned)
                        } else {
                            val clamped = idx.coerceIn(currentSimple, safeTotal)
                            if (clamped != currentPinned) currentCallback(currentSimple, clamped)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        val padPx = with(density) { 16.dp.toPx() }
        val trackHeightPx = with(density) { 10.dp.toPx() }
        val thumbOuterPx = with(density) { 13.dp.toPx() }
        val thumbInnerPx = with(density) { 6.dp.toPx() }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
            val cy = size.height / 2f
            val x0 = padPx
            val x1 = padPx + usable * (currentSimple.toFloat() / safeTotal.toFloat())
            val x2 = padPx + usable * (currentPinned.toFloat() / safeTotal.toFloat())
            val x3 = padPx + usable

            // Simple segment
            if (x1 > x0) {
                drawRoundRect(
                    color = simpleColor,
                    topLeft = Offset(x0, cy - trackHeightPx / 2f),
                    size = Size(x1 - x0, trackHeightPx),
                    cornerRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f),
                )
            }
            // Pinned segment
            if (x2 > x1) {
                drawRoundRect(
                    color = pinnedColor,
                    topLeft = Offset(x1, cy - trackHeightPx / 2f),
                    size = Size(x2 - x1, trackHeightPx),
                    cornerRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f),
                )
            }
            // Alarm segment
            if (x3 > x2) {
                drawRoundRect(
                    color = alarmColor,
                    topLeft = Offset(x2, cy - trackHeightPx / 2f),
                    size = Size(x3 - x2, trackHeightPx),
                    cornerRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f),
                )
            }

            // Evenly spaced snap tick marks
            val tickHalfH = trackHeightPx * 0.9f
            for (i in 0..safeTotal) {
                val tx = padPx + usable * (i.toFloat() / safeTotal.toFloat())
                drawLine(
                    color = tickColor,
                    start = Offset(tx, cy + trackHeightPx / 2f + 4f),
                    end = Offset(tx, cy + trackHeightPx / 2f + 4f + tickHalfH * 0.65f),
                    strokeWidth = if (i == 0 || i == safeTotal) 2.5f else 1.5f,
                    cap = StrokeCap.Round,
                )
            }

            // Thumb 1 (Simple -> Pinned boundary)
            drawCircle(color = pinnedColor.copy(alpha = 0.22f), radius = thumbOuterPx + 5f, center = Offset(x1, cy))
            drawCircle(color = simpleColor, radius = thumbOuterPx, center = Offset(x1, cy))
            drawCircle(color = surfaceColor, radius = thumbInnerPx, center = Offset(x1, cy))

            // Thumb 2 (Pinned -> Alarm boundary)
            val offsetX2 = if (currentSimple == currentPinned) x2 + 2f else x2
            drawCircle(color = alarmColor.copy(alpha = 0.22f), radius = thumbOuterPx + 5f, center = Offset(offsetX2, cy))
            drawCircle(color = alarmColor, radius = thumbOuterPx, center = Offset(offsetX2, cy))
            drawCircle(color = surfaceColor, radius = thumbInnerPx, center = Offset(offsetX2, cy))
        }
    }
}

@Composable
private fun StageCountPill(
    label: String,
    subtitle: String,
    count: Int,
    color: Color,
    onDecrement: (() -> Unit)?,
    onIncrement: (() -> Unit)?,
    modifier: Modifier = Modifier,
    testTagPrefix: String,
) {
    Surface(
        color = color.copy(alpha = 0.11f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = when (label) {
                        "Simple" -> Icons.Rounded.Notifications
                        "Pinned" -> Icons.Rounded.PushPin
                        else -> Icons.Rounded.Alarm
                    },
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = color,
                    maxLines = 1,
                )
            }
            Text(
                text = "$count",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (onDecrement != null && onIncrement != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onDecrement,
                        modifier = Modifier.testTag("${testTagPrefix}_minus"),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = CircleShape,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease $label", modifier = Modifier.size(14.dp), tint = color)
                            }
                        }
                    }
                    IconButton(
                        onClick = onIncrement,
                        modifier = Modifier.testTag("${testTagPrefix}_plus"),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = CircleShape,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase $label", modifier = Modifier.size(14.dp), tint = color)
                            }
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }
}

@Composable
private fun NaggingCurveTimelinePreview(
    startMillis: Long,
    expirationMillis: Long,
    steps: List<NagCurveHelper.NagStep>,
    simpleColor: Color,
    pinnedColor: Color,
    alarmColor: Color,
    nowMillis: Long,
) {
    val spanMs = (expirationMillis - startMillis).coerceAtLeast(1_000L).toFloat()
    val trackBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val axisColor = MaterialTheme.colorScheme.outlineVariant

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Timing Curve Preview",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "${TimeFormatters.formatClockTime(startMillis)} → ${TimeFormatters.formatClockTime(expirationMillis)}",
                style = MonoTimeStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(trackBg)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            val baseY = size.height - 6f
            val topY = 8f
            val chartH = (baseY - topY).coerceAtLeast(1f)

            // Smooth escalating urgency curve underneath ticks
            val curvePath = Path().apply {
                moveTo(0f, baseY)
                cubicTo(
                    size.width * 0.48f, baseY - chartH * 0.14f,
                    size.width * 0.78f, baseY - chartH * 0.42f,
                    size.width, topY,
                )
            }
            val fillPath = Path().apply {
                addPath(curvePath)
                lineTo(size.width, baseY)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        simpleColor.copy(alpha = 0.22f),
                        pinnedColor.copy(alpha = 0.26f),
                        alarmColor.copy(alpha = 0.34f),
                    )
                ),
            )
            drawPath(
                path = curvePath,
                brush = Brush.horizontalGradient(colors = listOf(simpleColor, pinnedColor, alarmColor)),
                style = Stroke(width = 3f, cap = StrokeCap.Round),
            )

            // Baseline axis
            drawLine(
                color = axisColor,
                start = Offset(0f, baseY),
                end = Offset(size.width, baseY),
                strokeWidth = 2f,
            )

            // Actual curved notification ticks positioned proportionally by timestamp
            steps.forEach { step ->
                val frac = ((step.triggerAtMillis - startMillis).toFloat() / spanMs).coerceIn(0f, 1f)
                val x = frac * size.width
                val dotColor = when (step.deliveryMode) {
                    DeliveryMode.STANDARD -> simpleColor
                    DeliveryMode.PERSISTENT -> pinnedColor
                    DeliveryMode.FULL_SCREEN_ALARM -> alarmColor
                }
                val tickHeight = when (step.deliveryMode) {
                    DeliveryMode.STANDARD -> chartH * 0.38f
                    DeliveryMode.PERSISTENT -> chartH * 0.66f
                    DeliveryMode.FULL_SCREEN_ALARM -> chartH * 0.94f
                }
                drawLine(
                    color = dotColor.copy(alpha = 0.7f),
                    start = Offset(x, baseY),
                    end = Offset(x, baseY - tickHeight),
                    strokeWidth = 2.5f,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = dotColor,
                    radius = if (step.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) 6f else 4.5f,
                    center = Offset(x, baseY - tickHeight),
                )
            }
        }

        // Per-stage time span summary
        val simpleSteps = steps.filter { it.deliveryMode == DeliveryMode.STANDARD }
        val pinnedSteps = steps.filter { it.deliveryMode == DeliveryMode.PERSISTENT }
        val alarmSteps = steps.filter { it.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (simpleSteps.isNotEmpty()) {
                StageRangeLine("Simple", simpleSteps, simpleColor, nowMillis)
            }
            if (pinnedSteps.isNotEmpty()) {
                StageRangeLine("Pinned", pinnedSteps, pinnedColor, nowMillis)
            }
            if (alarmSteps.isNotEmpty()) {
                StageRangeLine("Alarm", alarmSteps, alarmColor, nowMillis)
            }
        }
    }
}

@Composable
private fun StageRangeLine(
    label: String,
    steps: List<NagCurveHelper.NagStep>,
    color: Color,
    nowMillis: Long,
) {
    val first = steps.first().triggerAtMillis
    val last = steps.last().triggerAtMillis
    val rangeText = if (steps.size == 1) {
        TimeFormatters.formatDateTimeCompact(first, nowMillis)
    } else {
        "${TimeFormatters.formatDateTimeCompact(first, nowMillis)} → ${TimeFormatters.formatDateTimeCompact(last, nowMillis)}"
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
            Text(
                text = "$label (${steps.size})",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = color,
            )
        }
        Text(
            text = rangeText,
            style = MonoTimeStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
