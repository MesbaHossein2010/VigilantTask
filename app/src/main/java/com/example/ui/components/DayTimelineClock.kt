package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DeliveryMode
import com.example.data.local.TaskIconCatalog
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.TimeFormatters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MINUTES_PER_DAY = 1440f

private data class TimelineMarker(
    val details: TaskWithDetails,
    val minuteOfDay: Float,
    val angleDeg: Float,
    val trackOffsetDp: Float,
    val isPast: Boolean,
    val isPinned: Boolean,
    val isAlarm: Boolean,
    val isStarred: Boolean,
    val isReminder: Boolean,
    val accentColor: Color,
    val triggerMillis: Long,
)

private data class NaggingArcSegment(
    val taskId: Long,
    val startAngleDeg: Float,
    val sweepAngleDeg: Float,
    val color: Color,
    val isPast: Boolean,
)

/**
 * Full-space sleek modern 24-hour Circular Day Timeline.
 * Designed to own the Tasks viewport at rest and scroll completely off screen when the user
 * swipes up to reveal the task flaps.
 */
@Composable
fun DayTimelineClock(
    allTasks: List<TaskWithDetails>,
    listsById: Map<Long, TaskListEntity>,
    nowMillis: Long,
    onItemClick: (Long) -> Unit,
    viewportHeightDp: Dp = 0.dp,
    onScrollToTasks: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = VigilThemeTokens.colors
    val isDark = colorScheme.background.luminance() < 0.5f

    var dayOffset by remember { mutableIntStateOf(0) }
    var selectedTaskId by remember { mutableStateOf<Long?>(null) }

    val dayBounds = remember(nowMillis, dayOffset) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, dayOffset)
        }
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, 1)
        val end = cal.timeInMillis - 1L
        start to end
    }
    val dayStartMillis = dayBounds.first
    val dayEndMillis = dayBounds.second

    val dayLabel = remember(dayOffset, dayStartMillis) {
        when (dayOffset) {
            0 -> "Today"
            1 -> "Tomorrow"
            -1 -> "Yesterday"
            else -> SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(dayStartMillis))
        }
    }
    val dateSubLabel = remember(dayStartMillis) {
        SimpleDateFormat("EEE · MMM d", Locale.getDefault()).format(Date(dayStartMillis)).uppercase()
    }
    val clockTimeLabel = remember(nowMillis) {
        TimeFormatters.formatClockTime(nowMillis)
    }
    val nowMinuteOfDay = remember(nowMillis) {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        cal.get(Calendar.HOUR_OF_DAY) * 60f + cal.get(Calendar.MINUTE)
    }
    val nowAngleDeg = remember(nowMinuteOfDay) {
        minuteToClockAngleDeg(nowMinuteOfDay)
    }

    // Build nagging window arc bands overlapping this day
    val naggingArcs = remember(allTasks, dayStartMillis, dayEndMillis, nowMillis, listsById, semantic) {
        allTasks.mapNotNull { details ->
            val t = details.task
            if (!t.isNagging || t.isCompleted || t.nagMissed) return@mapNotNull null
            val winStart = t.nagWindowStartMillis ?: t.createdAt
            val winEnd = t.expirationTimeMillis ?: (dayEndMillis + 1L)
            if (winEnd < dayStartMillis || winStart > dayEndMillis) return@mapNotNull null
            val clampedStart = maxOf(winStart, dayStartMillis)
            val clampedEnd = minOf(winEnd, dayEndMillis)
            if (clampedEnd <= clampedStart) return@mapNotNull null
            val startMin = ((clampedStart - dayStartMillis).toFloat() / 60_000f).coerceIn(0f, MINUTES_PER_DAY)
            val endMin = ((clampedEnd - dayStartMillis).toFloat() / 60_000f).coerceIn(startMin + 8f, MINUTES_PER_DAY)
            val color = resolveMarkerColor(t, listsById[t.listId], semantic, colorScheme.error)
            NaggingArcSegment(
                taskId = t.id,
                startAngleDeg = minuteToClockAngleDeg(startMin),
                sweepAngleDeg = ((endMin - startMin) / MINUTES_PER_DAY * 360f).coerceIn(4f, 360f),
                color = color,
                isPast = clampedEnd < nowMillis,
            )
        }
    }

    // Build non-crowded icon markers positioned by clock angle on this day
    val markers = remember(allTasks, dayStartMillis, dayEndMillis, nowMillis, dayOffset, listsById, semantic, colorScheme) {
        val raw = allTasks.mapNotNull { details ->
            val t = details.task
            if (t.isNagging) {
                if (t.isCompleted && t.completedAt != null && t.completedAt in dayStartMillis..dayEndMillis) {
                    val m = millisToMinuteOfDay(t.completedAt, dayStartMillis)
                    return@mapNotNull Pair(details, m to t.completedAt)
                }
                val nextNag = t.nextNagAtMillis?.takeIf { !t.isCompleted && !t.nagMissed && it in dayStartMillis..dayEndMillis }
                if (nextNag != null) {
                    return@mapNotNull Pair(details, millisToMinuteOfDay(nextNag, dayStartMillis) to nextNag)
                }
                val exp = t.expirationTimeMillis?.takeIf { !t.isCompleted && it in dayStartMillis..dayEndMillis }
                if (exp != null) {
                    return@mapNotNull Pair(details, millisToMinuteOfDay(exp, dayStartMillis) to exp)
                }
                return@mapNotNull null
            }
            val trig = t.effectiveTriggerMillis ?: return@mapNotNull null
            if (trig !in dayStartMillis..dayEndMillis) return@mapNotNull null
            val min = if (t.hasExactTime) {
                millisToMinuteOfDay(trig, dayStartMillis)
            } else {
                9f * 60f
            }
            Pair(details, min to trig)
        }.sortedBy { it.second.first }

        // Resolve close/overlapping angles with gentle radial track staggering
        val placedAngles = mutableListOf<Pair<Float, Float>>()
        raw.map { (details, timePair) ->
            val t = details.task
            val baseAngle = minuteToClockAngleDeg(timePair.first)
            var chosenTrack = 0f
            var chosenAngle = baseAngle
            val candidateTracks = listOf(0f, -38f, 24f, -68f)
            for (track in candidateTracks) {
                val thresholdDeg = when {
                    track < -50f -> 22f
                    track < 0f -> 19f
                    track > 0f -> 14f
                    else -> 16f
                }
                val collides = placedAngles.any { (a, tr) ->
                    abs(tr - track) < 10f && angularDistanceDeg(a, chosenAngle) < thresholdDeg
                }
                if (!collides) {
                    chosenTrack = track
                    break
                }
            }
            if (placedAngles.any { (a, tr) -> abs(tr - chosenTrack) < 10f && angularDistanceDeg(a, chosenAngle) < 12f }) {
                chosenAngle = (baseAngle + 10f) % 360f
            }
            placedAngles.add(chosenAngle to chosenTrack)

            val isPast = t.isCompleted || (dayOffset < 0) || (dayOffset == 0 && timePair.second < nowMillis)
            val accent = resolveMarkerColor(t, listsById[t.listId], semantic, colorScheme.secondary)

            TimelineMarker(
                details = details,
                minuteOfDay = timePair.first,
                angleDeg = chosenAngle,
                trackOffsetDp = chosenTrack,
                isPast = isPast,
                isPinned = t.deliveryMode == DeliveryMode.PERSISTENT && !t.isCompleted,
                isAlarm = t.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM && !t.isCompleted,
                isStarred = t.isStarred,
                isReminder = t.isReminder,
                accentColor = accent,
                triggerMillis = timePair.second,
            )
        }
    }

    val selectedMarker = remember(markers, selectedTaskId) {
        markers.firstOrNull { it.details.task.id == selectedTaskId }
    }
    val remainingTasks = remember(markers) {
        markers.count { !it.isPast && !it.isReminder && !it.details.task.isCompleted }
    }
    val remainingReminders = remember(markers) {
        markers.count { !it.isPast && it.isReminder && !it.details.task.isCompleted }
    }
    val passedCount = remember(markers) {
        markers.count { it.isPast }
    }

    // Refined silky sweep gradient matching the active Vigil palette
    val daylightBrush = remember(colorScheme, isDark) {
        if (isDark) {
            Brush.sweepGradient(
                0.00f to colorScheme.primary.copy(alpha = 0.78f),        // 06:00 Dawn
                0.25f to colorScheme.tertiary.copy(alpha = 0.80f),       // 12:00 Noon
                0.50f to colorScheme.secondary.copy(alpha = 0.72f),      // 18:00 Dusk
                0.75f to colorScheme.primary.copy(alpha = 0.28f),        // 00:00 Midnight
                1.00f to colorScheme.primary.copy(alpha = 0.78f),
            )
        } else {
            Brush.sweepGradient(
                0.00f to colorScheme.primary.copy(alpha = 0.72f),
                0.25f to colorScheme.tertiary.copy(alpha = 0.68f),
                0.50f to colorScheme.secondary.copy(alpha = 0.70f),
                0.75f to colorScheme.primary.copy(alpha = 0.22f),
                1.00f to colorScheme.primary.copy(alpha = 0.72f),
            )
        }
    }

    val glowRibbonBrush = remember(colorScheme, isDark) {
        Brush.sweepGradient(
            0.00f to colorScheme.primary.copy(alpha = if (isDark) 0.18f else 0.12f),
            0.25f to colorScheme.tertiary.copy(alpha = if (isDark) 0.18f else 0.12f),
            0.50f to colorScheme.secondary.copy(alpha = if (isDark) 0.16f else 0.11f),
            0.75f to colorScheme.primary.copy(alpha = 0.04f),
            1.00f to colorScheme.primary.copy(alpha = if (isDark) 0.18f else 0.12f),
        )
    }

    val targetHeroHeight = if (viewportHeightDp > 0.dp) {
        (viewportHeightDp - 4.dp).coerceAtLeast(380.dp)
    } else {
        0.dp
    }

    // Borderless ambient full-space container blending effortlessly into the background
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (targetHeroHeight > 0.dp) {
                    Modifier.heightIn(min = targetHeroHeight)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 4.dp)
            .testTag("day_timeline_clock_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Minimal floating day switcher (< Today >)
        Surface(
            shape = RoundedCornerShape(99.dp),
            color = colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.72f else 0.85f),
            border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 2.dp),
            ) {
                IconButton(
                    onClick = {
                        dayOffset--
                        selectedTaskId = null
                    },
                    modifier = Modifier.testTag("timeline_prev_day"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Previous day",
                        tint = colorScheme.onSurfaceVariant,
                    )
                }

                Column(
                    modifier = Modifier
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Jump to today",
                            onClick = {
                                dayOffset = 0
                                selectedTaskId = null
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = dayLabel,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.2.sp,
                        ),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = when {
                            dayOffset == 0 && remainingTasks == 0 && remainingReminders == 0 && markers.isEmpty() ->
                                "Clear schedule"
                            dayOffset == 0 && remainingTasks == 0 && remainingReminders == 0 ->
                                "$passedCount passed · Clear ahead"
                            else -> buildString {
                                val parts = mutableListOf<String>()
                                if (remainingTasks > 0) parts.add("$remainingTasks task${if (remainingTasks == 1) "" else "s"}")
                                if (remainingReminders > 0) parts.add("$remainingReminders rem")
                                if (parts.isEmpty()) parts.add("${markers.size} item${if (markers.size == 1) "" else "s"}")
                                append(parts.joinToString(" · "))
                            }
                        },
                        style = MonoTimeStyle.copy(fontSize = 10.sp),
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }

                IconButton(
                    onClick = {
                        dayOffset++
                        selectedTaskId = null
                    },
                    modifier = Modifier.testTag("timeline_next_day"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Next day",
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Giant sleek 24-hour dial filling the viewport center
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            val heightCap = if (targetHeroHeight > 0.dp) {
                (targetHeroHeight - 156.dp).coerceAtLeast(256.dp)
            } else {
                340.dp
            }
            val dialSizeDp = minOf(maxWidth, heightCap).coerceIn(256.dp, 388.dp)
            val density = LocalDensity.current
            val dialSizePx = with(density) { dialSizeDp.toPx() }
            val ringRadiusPx = dialSizePx * 0.398f
            val ringStrokePx = with(density) { 6.dp.toPx() }
            val glowStrokePx = with(density) { 12.dp.toPx() }
            val nagRingGapPx = (dialSizePx * 0.095f).coerceIn(
                with(density) { 28.dp.toPx() },
                with(density) { 40.dp.toPx() },
            )
            val nagRadiusPx = ringRadiusPx - nagRingGapPx
            val nagStrokePx = with(density) { 4.5.dp.toPx() }
            val elapsedColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.17f else 0.13f)
            val dotColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.34f else 0.28f)
            val majorDotColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.65f else 0.55f)
            val nowColor = semantic.critical
            val bgColor = colorScheme.background

            Box(
                modifier = Modifier
                    .size(dialSizeDp)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                    ) { selectedTaskId = null },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(dialSizeDp)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val topLeft = Offset(center.x - ringRadiusPx, center.y - ringRadiusPx)
                    val arcSize = Size(ringRadiusPx * 2f, ringRadiusPx * 2f)

                    // Subtle atmospheric ambient halo behind the ring
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                colorScheme.primary.copy(alpha = if (isDark) 0.10f else 0.055f),
                                colorScheme.tertiary.copy(alpha = if (isDark) 0.04f else 0.02f),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = size.minDimension * 0.50f,
                        ),
                        radius = size.minDimension * 0.50f,
                        center = center,
                    )

                    // Ultra-subtle inner clockface disc nested comfortably inside the inner ring
                    val faceRadius = (nagRadiusPx - with(density) { 14.dp.toPx() }).coerceAtLeast(0f)
                    drawCircle(
                        color = colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.42f else 0.62f),
                        radius = faceRadius,
                        center = center,
                    )

                    // Base hairline muted elapsed track
                    drawArc(
                        color = elapsedColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = ringStrokePx, cap = StrokeCap.Round),
                    )

                    // Upcoming vibrant gradient ring + soft translucent glow ribbon
                    when {
                        dayOffset > 0 -> {
                            drawArc(
                                brush = glowRibbonBrush,
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = glowStrokePx, cap = StrokeCap.Round),
                            )
                            drawArc(
                                brush = daylightBrush,
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = ringStrokePx, cap = StrokeCap.Round),
                            )
                        }
                        dayOffset == 0 -> {
                            val remainingSweep = (360f - (nowMinuteOfDay / MINUTES_PER_DAY * 360f)).coerceAtLeast(0f)
                            if (remainingSweep > 0.5f) {
                                drawArc(
                                    brush = glowRibbonBrush,
                                    startAngle = nowAngleDeg,
                                    sweepAngle = remainingSweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = glowStrokePx, cap = StrokeCap.Round),
                                )
                                drawArc(
                                    brush = daylightBrush,
                                    startAngle = nowAngleDeg,
                                    sweepAngle = remainingSweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = ringStrokePx, cap = StrokeCap.Round),
                                )
                            }
                        }
                    }

                    // Spaciously separated inner nagging-window circle
                    val nagTopLeft = Offset(center.x - nagRadiusPx, center.y - nagRadiusPx)
                    val nagArcSize = Size(nagRadiusPx * 2f, nagRadiusPx * 2f)
                    if (naggingArcs.isNotEmpty()) {
                        drawArc(
                            color = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.10f else 0.08f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = nagTopLeft,
                            size = nagArcSize,
                            style = Stroke(width = with(density) { 1.dp.toPx() }),
                        )
                    }
                    naggingArcs.forEach { seg ->
                        drawArc(
                            color = seg.color.copy(alpha = if (seg.isPast) 0.14f else 0.42f),
                            startAngle = seg.startAngleDeg,
                            sweepAngle = seg.sweepAngleDeg,
                            useCenter = false,
                            topLeft = nagTopLeft,
                            size = nagArcSize,
                            style = Stroke(width = nagStrokePx, cap = StrokeCap.Round),
                        )
                    }

                    // Sleek minimal hour dots around outer orbit (replacing heavy ticks)
                    val dotRingRadius = ringRadiusPx + with(density) { 12.dp.toPx() }
                    for (hour in 0 until 24) {
                        val rad = minuteToClockAngleDeg(hour * 60f) * PI / 180.0
                        val isCardinal = hour % 6 == 0
                        val dotPos = Offset(
                            center.x + (dotRingRadius * cos(rad)).toFloat(),
                            center.y + (dotRingRadius * sin(rad)).toFloat(),
                        )
                        drawCircle(
                            color = if (isCardinal) majorDotColor else dotColor,
                            radius = with(density) { if (isCardinal) 2.2.dp.toPx() else 1.15.dp.toPx() },
                            center = dotPos,
                        )
                    }

                    // Minimalist glowing NOW ray & pinpoint orb (only on Today)
                    if (dayOffset == 0) {
                        val rad = nowAngleDeg * PI / 180.0
                        val cosA = cos(rad).toFloat()
                        val sinA = sin(rad).toFloat()
                        val rayStartR = nagRadiusPx - with(density) { 10.dp.toPx() }
                        val rayEndR = ringRadiusPx + with(density) { 6.dp.toPx() }
                        drawLine(
                            brush = Brush.linearGradient(
                                colors = listOf(Color.Transparent, nowColor.copy(alpha = 0.78f)),
                                start = Offset(center.x + rayStartR * cosA, center.y + rayStartR * sinA),
                                end = Offset(center.x + rayEndR * cosA, center.y + rayEndR * sinA),
                            ),
                            start = Offset(center.x + rayStartR * cosA, center.y + rayStartR * sinA),
                            end = Offset(center.x + rayEndR * cosA, center.y + rayEndR * sinA),
                            strokeWidth = with(density) { 2.dp.toPx() },
                            cap = StrokeCap.Round,
                        )
                        val dotCenter = Offset(center.x + ringRadiusPx * cosA, center.y + ringRadiusPx * sinA)
                        drawCircle(
                            color = nowColor.copy(alpha = 0.24f),
                            radius = with(density) { 10.dp.toPx() },
                            center = dotCenter,
                        )
                        drawCircle(
                            color = bgColor,
                            radius = with(density) { 5.2.dp.toPx() },
                            center = dotCenter,
                        )
                        drawCircle(
                            color = nowColor,
                            radius = with(density) { 3.5.dp.toPx() },
                            center = dotCenter,
                        )
                    }
                }

                // Thin refined cardinal numerals (00 top, 06 right, 12 bottom, 18 left)
                val labelRadiusPx = ringRadiusPx + with(density) { 25.dp.toPx() }
                listOf("00" to -90f, "06" to 0f, "12" to 90f, "18" to 180f).forEach { (text, deg) ->
                    val rad = deg * PI / 180.0
                    Text(
                        text = text,
                        style = MonoTimeStyle.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.5.sp,
                        ),
                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.offset {
                            IntOffset(
                                x = (labelRadiusPx * cos(rad)).roundToInt(),
                                y = (labelRadiusPx * sin(rad)).roundToInt(),
                            )
                        },
                    )
                }

                // Sleek modern center hub
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(horizontal = 48.dp),
                ) {
                    Text(
                        text = if (dayOffset == 0) clockTimeLabel else dayLabel.uppercase(),
                        style = if (dayOffset == 0) {
                            MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.Light,
                                fontSize = 36.sp,
                                letterSpacing = (-1.2).sp,
                            )
                        } else {
                            MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                            )
                        },
                        color = colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    Text(
                        text = dateSubLabel,
                        style = MonoTimeStyle.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.2.sp,
                        ),
                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (markers.isEmpty() && naggingArcs.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                        ) {
                            Text(
                                text = "Clear day",
                                style = MonoTimeStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    } else {
                        val activeCount = markers.count { !it.isPast }
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = if (activeCount > 0) {
                                colorScheme.primary.copy(alpha = if (isDark) 0.18f else 0.12f)
                            } else {
                                colorScheme.surfaceContainerHighest.copy(alpha = 0.8f)
                            },
                        ) {
                            Text(
                                text = if (activeCount > 0) "$activeCount ahead" else "All past",
                                style = MonoTimeStyle.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                                color = if (activeCount > 0) colorScheme.primary else colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                // Larger crisp task & reminder icon markers placed cleanly along the ring
                markers.forEach { marker ->
                    val rad = marker.angleDeg * PI / 180.0
                    val effectiveRadiusPx = ringRadiusPx + with(density) { marker.trackOffsetDp.dp.toPx() }
                    val isSelected = selectedTaskId == marker.details.task.id
                    val markerVisualSize = when {
                        isSelected -> 38.dp
                        marker.isStarred -> 34.dp
                        else -> 30.dp
                    }
                    val markerShape = if (marker.isReminder) {
                        RoundedCornerShape(10.dp)
                    } else {
                        CircleShape
                    }
                    val baseFill = if (marker.isPast) {
                        colorScheme.surfaceContainerHighest
                    } else {
                        marker.accentColor
                    }
                    val iconTint = if (marker.isPast) {
                        colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
                    } else if (baseFill.luminance() > 0.62f) {
                        Color(0xFF14181F)
                    } else {
                        Color.White
                    }

                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = (effectiveRadiusPx * cos(rad)).roundToInt(),
                                    y = (effectiveRadiusPx * sin(rad)).roundToInt(),
                                )
                            }
                            .minimumInteractiveComponentSize()
                            .size(markerVisualSize + if (marker.isPinned || isSelected) 8.dp else 4.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                selectedTaskId = if (isSelected) null else marker.details.task.id
                            }
                            .semantics {
                                val kind = when {
                                    marker.isReminder -> "Reminder"
                                    marker.details.task.isNagging -> "Nagging task"
                                    else -> "Task"
                                }
                                contentDescription = "$kind: ${marker.details.task.title} at ${TimeFormatters.formatClockTime(marker.triggerMillis)}"
                            }
                            .testTag("timeline_marker_${marker.details.task.id}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Subtle colored glow halo for active starred items
                        if (marker.isStarred && !marker.isPast) {
                            Box(
                                modifier = Modifier
                                    .size(markerVisualSize + 10.dp)
                                    .clip(markerShape)
                                    .background(marker.accentColor.copy(alpha = 0.22f)),
                            )
                        }
                        // Pinned outline ring (matches pinned task visual language)
                        if (marker.isPinned || isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(markerVisualSize + 7.dp)
                                    .border(
                                        width = if (isSelected) 2.2.dp else 1.8.dp,
                                        color = if (isSelected) colorScheme.onSurface else marker.accentColor,
                                        shape = markerShape,
                                    ),
                            )
                        } else if (marker.isAlarm) {
                            Box(
                                modifier = Modifier
                                    .size(markerVisualSize + 6.dp)
                                    .border(
                                        width = 1.4.dp,
                                        color = semantic.critical.copy(alpha = 0.72f),
                                        shape = markerShape,
                                    ),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(markerVisualSize)
                                .alpha(if (marker.isPast) 0.54f else 1f)
                                .clip(markerShape)
                                .background(baseFill)
                                .border(
                                    width = 1.6.dp,
                                    color = bgColor,
                                    shape = markerShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = TaskIconCatalog.resolveIcon(
                                    key = marker.details.task.iconKey,
                                    isReminder = marker.isReminder,
                                ),
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(if (marker.isStarred || isSelected) 19.dp else 17.dp),
                            )
                        }
                        if (marker.isStarred) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(bgColor),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = if (marker.isPast) colorScheme.onSurfaceVariant else semantic.medium,
                                    modifier = Modifier.size(9.5.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom dock slot: floating preview card when selected, else minimal legend + "Swipe up for tasks" cue
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp, start = 4.dp, end = 4.dp)
                .heightIn(min = 66.dp),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = selectedMarker != null,
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
            ) {
                selectedMarker?.let { marker ->
                    val t = marker.details.task
                    val typeLabel = when {
                        marker.isReminder -> "REMINDER"
                        t.isNagging -> "NAGGING"
                        else -> "TASK"
                    }
                    val timeStr = if (t.hasExactTime || t.isNagging) {
                        TimeFormatters.formatClockTime(marker.triggerMillis)
                    } else {
                        "All day"
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colorScheme.surfaceContainerLow,
                        shadowElevation = 4.dp,
                        border = BorderStroke(
                            1.dp,
                            if (marker.isPast) colorScheme.outlineVariant.copy(alpha = 0.6f)
                            else marker.accentColor.copy(alpha = 0.5f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("timeline_selected_preview"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(if (marker.isReminder) RoundedCornerShape(11.dp) else CircleShape)
                                    .background(
                                        if (marker.isPast) colorScheme.surfaceContainerHighest
                                        else marker.accentColor.copy(alpha = 0.16f)
                                    )
                                    .border(
                                        width = if (marker.isPinned) 1.5.dp else 1.dp,
                                        color = if (marker.isPast) colorScheme.outlineVariant else marker.accentColor.copy(alpha = 0.6f),
                                        shape = if (marker.isReminder) RoundedCornerShape(11.dp) else CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = TaskIconCatalog.resolveIcon(t.iconKey, marker.isReminder),
                                    contentDescription = null,
                                    tint = if (marker.isPast) colorScheme.onSurfaceVariant else marker.accentColor,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = typeLabel,
                                        style = MonoTimeStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                                        color = if (marker.isPast) colorScheme.onSurfaceVariant else marker.accentColor,
                                    )
                                    if (marker.isPast) {
                                        Text(
                                            text = if (marker.isReminder) "· PASSED" else "· PAST",
                                            style = MonoTimeStyle.copy(fontSize = 9.5.sp),
                                            color = colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (marker.isPinned) {
                                        Icon(
                                            imageVector = Icons.Rounded.PushPin,
                                            contentDescription = "Pinned",
                                            tint = marker.accentColor,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                    if (marker.isAlarm) {
                                        Icon(
                                            imageVector = Icons.Rounded.Alarm,
                                            contentDescription = "Alarm",
                                            tint = semantic.critical,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                    if (t.isNagging) {
                                        Icon(
                                            imageVector = Icons.Rounded.NotificationsActive,
                                            contentDescription = "Nagging",
                                            tint = semantic.critical,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = t.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = timeStr,
                                        style = MonoTimeStyle.copy(fontSize = 10.sp),
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            TextButton(
                                onClick = { onItemClick(t.id) },
                                modifier = Modifier.testTag("timeline_preview_edit"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit")
                            }

                            IconButton(
                                onClick = { selectedTaskId = null },
                                modifier = Modifier.testTag("timeline_preview_close"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close preview",
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (selectedMarker == null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (markers.isNotEmpty() || naggingArcs.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LegendItem(
                                label = "Task",
                                isSquare = false,
                                color = colorScheme.primary,
                                outlined = false,
                            )
                            LegendItem(
                                label = "Reminder",
                                isSquare = true,
                                color = colorScheme.secondary,
                                outlined = false,
                            )
                            LegendItem(
                                label = "Pinned",
                                isSquare = false,
                                color = colorScheme.onSurfaceVariant,
                                outlined = true,
                            )
                        }
                    }

                    if (onScrollToTasks != null) {
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.72f else 0.9f),
                            border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(99.dp))
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "Scroll to task lists",
                                    onClick = onScrollToTasks,
                                )
                                .testTag("timeline_scroll_to_tasks"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                            ) {
                                Text(
                                    text = "Swipe up for tasks",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                    color = colorScheme.onSurfaceVariant,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendItem(
    label: String,
    isSquare: Boolean,
    color: Color,
    outlined: Boolean,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = if (isSquare) RoundedCornerShape(3.dp) else CircleShape
        Box(
            modifier = Modifier
                .size(8.dp)
                .then(
                    if (outlined) {
                        Modifier.border(1.3.dp, color, shape)
                    } else {
                        Modifier
                            .clip(shape)
                            .background(color)
                    }
                ),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
        )
    }
}

private fun minuteToClockAngleDeg(minuteOfDay: Float): Float {
    // 00:00 at top (-90°), 06:00 right (0°), 12:00 bottom (90°), 18:00 left (180°)
    return (minuteOfDay / MINUTES_PER_DAY * 360f) - 90f
}

private fun millisToMinuteOfDay(millis: Long, dayStartMillis: Long): Float =
    ((millis - dayStartMillis).toFloat() / 60_000f).coerceIn(0f, MINUTES_PER_DAY)

private fun angularDistanceDeg(a: Float, b: Float): Float {
    val diff = abs(a - b) % 360f
    return if (diff > 180f) 360f - diff else diff
}

private fun resolveMarkerColor(
    task: com.example.data.local.TaskEntity,
    list: TaskListEntity?,
    semantic: com.example.ui.theme.VigilSemanticColors,
    fallback: Color,
): Color {
    task.iconColorHex?.let { return Color(it) }
    if (task.isReminder) {
        TaskIconCatalog.byKey(task.iconKey)?.suggestedColorHex?.let { return Color(it) }
        return list?.let { Color(it.colorHex) } ?: fallback
    }
    return when (task.priority) {
        TaskPriority.CRITICAL -> semantic.critical
        TaskPriority.HIGH -> semantic.high
        TaskPriority.MEDIUM -> semantic.medium
        TaskPriority.LOW -> semantic.low
    }
}
