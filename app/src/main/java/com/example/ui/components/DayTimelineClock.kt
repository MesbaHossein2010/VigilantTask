package com.example.ui.components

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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import com.example.data.local.AlarmSettings
import com.example.data.local.DeliveryMode
import com.example.data.local.NaggingMode
import com.example.data.local.TaskIconCatalog
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.NagCurveHelper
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
    val trueAngleDeg: Float,
    val angleDeg: Float,
    val trackOffsetDp: Float,
    val isPast: Boolean,
    val isPinned: Boolean,
    val isAlarm: Boolean,
    val isStarred: Boolean,
    val isReminder: Boolean,
    val isNagAnchor: Boolean,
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

private data class NagPulseDot(
    val id: String,
    val details: TaskWithDetails,
    val stepIndex: Int,
    val totalSteps: Int,
    val angleDeg: Float,
    val triggerMillis: Long,
    val deliveryMode: DeliveryMode,
    val isPast: Boolean,
    val color: Color,
)

private data class PreReminderBead(
    val id: String,
    val details: TaskWithDetails,
    val minutesBefore: Int,
    val angleDeg: Float,
    val triggerMillis: Long,
    val isPast: Boolean,
    val color: Color,
)

private sealed interface TimelineSelection {
    val taskId: Long

    data class MainMarker(val marker: TimelineMarker) : TimelineSelection {
        override val taskId: Long get() = marker.details.task.id
    }

    data class NagPulse(val pulse: NagPulseDot) : TimelineSelection {
        override val taskId: Long get() = pulse.details.task.id
    }

    data class PreReminder(val bead: PreReminderBead) : TimelineSelection {
        override val taskId: Long get() = bead.details.task.id
    }
}

/**
 * Full-space sleek modern 24-hour Circular Day Timeline.
 *
 * Visual language:
 * - Outer ring = 24-hour day flowing clockwise (00 top → 06 AM right → 12 PM bottom → 18 / 6 PM left).
 * - Tasks = circles; Reminders = rounded squares; Pre-reminders = tiny outer-ring beads.
 * - Crowded markers nudge slightly off the ring with a thin connector stem pointing straight back
 *   to a pinpoint dot at their exact minute.
 * - Inner ring (shown only when a Nagging task falls on the day) = translucent window arcs +
 *   every individual nag pulse (small dot = Simple, outlined ring = Pinned, red diamond = Alarm).
 */
@Composable
fun DayTimelineClock(
    allTasks: List<TaskWithDetails>,
    listsById: Map<Long, TaskListEntity>,
    nowMillis: Long,
    onItemClick: (Long) -> Unit,
    settings: AlarmSettings = AlarmSettings(),
    viewportHeightDp: Dp = 0.dp,
    onScrollToTasks: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = VigilThemeTokens.colors
    val isDark = colorScheme.background.luminance() < 0.5f

    var dayOffset by remember { mutableIntStateOf(0) }
    var selection by remember { mutableStateOf<TimelineSelection?>(null) }
    var showGuideDialog by remember { mutableStateOf(false) }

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

    // Build nagging window arcs AND every individual nag pulse overlapping this day
    val nagData = remember(allTasks, dayStartMillis, dayEndMillis, nowMillis, listsById, semantic, settings, dayOffset) {
        val arcs = mutableListOf<NaggingArcSegment>()
        val pulses = mutableListOf<NagPulseDot>()

        allTasks.forEach { details ->
            val t = details.task
            if (!t.isNagging || t.isCompleted || t.nagMissed) return@forEach
            val winStart = t.nagWindowStartMillis ?: t.createdAt
            val winEnd = t.expirationTimeMillis ?: (dayEndMillis + 1L)
            if (winEnd < dayStartMillis || winStart > dayEndMillis) return@forEach

            val clampedStart = maxOf(winStart, dayStartMillis)
            val clampedEnd = minOf(winEnd, dayEndMillis)
            if (clampedEnd <= clampedStart) return@forEach

            val startMin = ((clampedStart - dayStartMillis).toFloat() / 60_000f).coerceIn(0f, MINUTES_PER_DAY)
            val endMin = ((clampedEnd - dayStartMillis).toFloat() / 60_000f).coerceIn(startMin + 8f, MINUTES_PER_DAY)
            val color = resolveMarkerColor(t, listsById[t.listId], semantic, colorScheme.error)

            arcs.add(
                NaggingArcSegment(
                    taskId = t.id,
                    startAngleDeg = minuteToClockAngleDeg(startMin),
                    sweepAngleDeg = ((endMin - startMin) / MINUTES_PER_DAY * 360f).coerceIn(4f, 360f),
                    color = color,
                    isPast = clampedEnd < nowMillis,
                )
            )

            // Compute every individual nag step (custom Super Manual Mode or escalation curve)
            val customSteps = NagCurveHelper.parseCustomSteps(t.customNagScheduleJson)
            val allSteps = when {
                customSteps.isNotEmpty() -> customSteps
                t.expirationTimeMillis != null -> {
                    val safeStart = (t.nagWindowStartMillis ?: t.createdAt).coerceAtMost(t.expirationTimeMillis - 10_000L)
                    NagCurveHelper.buildSchedule(
                        startMillis = safeStart,
                        expirationMillis = t.expirationTimeMillis,
                        totalCount = t.nagTotalCount,
                        simpleEnd = t.nagSimpleEnd,
                        pinnedEnd = t.nagPinnedEnd,
                        mode = NaggingMode.fromName(t.naggingMode),
                        quietHoursEnabled = settings.nagQuietHoursEnabled,
                        quietStartHour = settings.nagQuietStartHour,
                        quietEndHour = settings.nagQuietEndHour,
                    )
                }
                else -> emptyList()
            }
            val totalCount = if (customSteps.isNotEmpty()) customSteps.size else t.nagTotalCount
            allSteps.forEach { step ->
                if (step.triggerAtMillis in dayStartMillis..dayEndMillis) {
                    val min = millisToMinuteOfDay(step.triggerAtMillis, dayStartMillis)
                    val isPast = dayOffset < 0 || (dayOffset == 0 && step.triggerAtMillis < nowMillis)
                    pulses.add(
                        NagPulseDot(
                            id = "nag_${t.id}_${step.index}",
                            details = details,
                            stepIndex = step.index + 1,
                            totalSteps = totalCount.coerceAtLeast(step.index + 1),
                            angleDeg = minuteToClockAngleDeg(min),
                            triggerMillis = step.triggerAtMillis,
                            deliveryMode = step.deliveryMode,
                            isPast = isPast,
                            color = color,
                        )
                    )
                }
            }
        }
        arcs to pulses
    }
    val naggingArcs = nagData.first
    val nagPulses = nagData.second
    val showInnerNagRing = naggingArcs.isNotEmpty() || nagPulses.isNotEmpty()

    // Build pre-reminder tiny beads on the outer 24h ring
    val preReminderBeads = remember(allTasks, dayStartMillis, dayEndMillis, nowMillis, dayOffset, listsById, semantic, colorScheme) {
        buildList {
            allTasks.forEach { details ->
                val t = details.task
                if (t.isCompleted || t.isNagging) return@forEach
                val trig = t.effectiveTriggerMillis ?: return@forEach
                if (!t.hasExactTime) return@forEach
                val accent = resolveMarkerColor(t, listsById[t.listId], semantic, colorScheme.secondary)
                t.preReminderMinutes.forEach { minsBefore ->
                    if (minsBefore <= 0) return@forEach
                    val preMillis = trig - minsBefore.toLong() * 60_000L
                    if (preMillis in dayStartMillis..dayEndMillis) {
                        val min = millisToMinuteOfDay(preMillis, dayStartMillis)
                        val isPast = dayOffset < 0 || (dayOffset == 0 && preMillis < nowMillis)
                        add(
                            PreReminderBead(
                                id = "pre_${t.id}_$minsBefore",
                                details = details,
                                minutesBefore = minsBefore,
                                angleDeg = minuteToClockAngleDeg(min),
                                triggerMillis = preMillis,
                                isPast = isPast,
                                color = accent,
                            )
                        )
                    }
                }
            }
        }
    }

    // Build main Task, Reminder & Nag-Anchor icon markers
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

        // Keep markers right ON the outer ring whenever possible; only nudge aside when colliding
        // and draw a thin stem back to the exact pinpoint dot on the ring!
        val placedAngles = mutableListOf<Pair<Float, Float>>()
        raw.map { (details, timePair) ->
            val t = details.task
            val baseAngle = minuteToClockAngleDeg(timePair.first)
            var chosenTrack = 0f
            var chosenAngle = baseAngle
            val candidateTracks = listOf(0f, 34f, -34f, 60f)
            for (track in candidateTracks) {
                val thresholdDeg = when {
                    track > 40f -> 12f
                    track > 0f -> 13f
                    track < 0f -> 18f
                    else -> 15f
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
                chosenAngle = (baseAngle + 9f) % 360f
            }
            placedAngles.add(chosenAngle to chosenTrack)

            val isPast = t.isCompleted || (dayOffset < 0) || (dayOffset == 0 && timePair.second < nowMillis)
            val accent = resolveMarkerColor(t, listsById[t.listId], semantic, colorScheme.secondary)

            TimelineMarker(
                details = details,
                minuteOfDay = timePair.first,
                trueAngleDeg = baseAngle,
                angleDeg = chosenAngle,
                trackOffsetDp = chosenTrack,
                isPast = isPast,
                isPinned = t.deliveryMode == DeliveryMode.PERSISTENT && !t.isCompleted,
                isAlarm = t.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM && !t.isCompleted,
                isStarred = t.isStarred,
                isReminder = t.isReminder,
                isNagAnchor = t.isNagging && !t.isCompleted,
                accentColor = accent,
                triggerMillis = timePair.second,
            )
        }
    }

    var remainingTasks = 0
    var remainingReminders = 0
    var passedCount = 0
    var activeCount = 0
    markers.forEach { m ->
        if (m.isPast) {
            passedCount++
        } else {
            activeCount++
            if (!m.details.task.isCompleted) {
                if (m.isReminder) remainingReminders++ else remainingTasks++
            }
        }
    }

    val daylightBrush = remember(colorScheme, isDark) {
        if (isDark) {
            Brush.sweepGradient(
                0.00f to colorScheme.primary.copy(alpha = 0.80f),
                0.25f to colorScheme.tertiary.copy(alpha = 0.82f),
                0.50f to colorScheme.secondary.copy(alpha = 0.74f),
                0.75f to colorScheme.primary.copy(alpha = 0.28f),
                1.00f to colorScheme.primary.copy(alpha = 0.80f),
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
            0.00f to colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.10f),
            0.25f to colorScheme.tertiary.copy(alpha = if (isDark) 0.16f else 0.10f),
            0.50f to colorScheme.secondary.copy(alpha = if (isDark) 0.14f else 0.09f),
            0.75f to colorScheme.primary.copy(alpha = 0.03f),
            1.00f to colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.10f),
        )
    }

    val targetHeroHeight = if (viewportHeightDp > 0.dp) {
        (viewportHeightDp - 4.dp).coerceAtLeast(380.dp)
    } else {
        0.dp
    }

    if (showGuideDialog) {
        TimelineGuideDialog(onDismiss = { showGuideDialog = false })
    }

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
        // Top row: centered < Today > switcher + subtle top-right `?` guide button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.72f else 0.85f),
                border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 2.dp),
                ) {
                    IconButton(
                        onClick = {
                            dayOffset--
                            selection = null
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
                                    selection = null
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
                                    if (nagPulses.isNotEmpty()) parts.add("${nagPulses.size} nag${if (nagPulses.size == 1) "" else "s"}")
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
                            selection = null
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

            IconButton(
                onClick = { showGuideDialog = true },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .testTag("timeline_help_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = "How the day timeline works",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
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
                (targetHeroHeight - 156.dp).coerceAtLeast(260.dp)
            } else {
                340.dp
            }
            val dialSizeDp = minOf(maxWidth, heightCap).coerceIn(260.dp, 388.dp)
            val density = LocalDensity.current
            val dialSizePx = with(density) { dialSizeDp.toPx() }
            // Leave comfortable outer room for nudged markers + labels
            val ringRadiusPx = dialSizePx * 0.365f
            val preRadiusPx = ringRadiusPx * 0.83f
            val ringStrokePx = with(density) { 6.dp.toPx() }
            val glowStrokePx = with(density) { 12.dp.toPx() }
            val nagRingGapPx = (dialSizePx * 0.095f).coerceIn(
                with(density) { 28.dp.toPx() },
                with(density) { 38.dp.toPx() },
            )
            val nagRadiusPx = ringRadiusPx - nagRingGapPx
            val nagStrokePx = with(density) { 5.dp.toPx() }
            val nagTrackStrokePx = with(density) { 1.dp.toPx() }
            val faceGap18Px = with(density) { 18.dp.toPx() }
            val faceGap12Px = with(density) { 12.dp.toPx() }
            val dotRingRadius = ringRadiusPx + with(density) { 11.dp.toPx() }
            val cardinalDotRadiusPx = with(density) { 2.2.dp.toPx() }
            val minorDotRadiusPx = with(density) { 1.1.dp.toPx() }
            val chevSizePx = with(density) { 3.5.dp.toPx() }
            val chevStrokePx = with(density) { 1.3.dp.toPx() }
            val stemStrokePx = with(density) { 1.3.dp.toPx() }
            val stemBgDotPx = with(density) { 3.5.dp.toPx() }
            val stemDotPx = with(density) { 2.3.dp.toPx() }
            val rayGap24Px = with(density) { 24.dp.toPx() }
            val rayGap8Px = with(density) { 8.dp.toPx() }
            val rayTip6Px = with(density) { 6.dp.toPx() }
            val nowRayStrokePx = with(density) { 2.dp.toPx() }
            val nowOrbGlowPx = with(density) { 10.dp.toPx() }
            val nowOrbBgPx = with(density) { 5.2.dp.toPx() }
            val nowOrbDotPx = with(density) { 3.5.dp.toPx() }
            val elapsedColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.17f else 0.13f)
            val dotColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.32f else 0.25f)
            val majorDotColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.68f else 0.55f)
            val stemColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.45f else 0.38f)
            val chevronColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.36f else 0.30f)
            val nowColor = semantic.critical
            val bgColor = colorScheme.background
            val haloRadiusPx = dialSizePx * 0.50f
            val ambientHaloBrush = remember(colorScheme, isDark, dialSizePx) {
                val c = Offset(dialSizePx / 2f, dialSizePx / 2f)
                Brush.radialGradient(
                    colors = listOf(
                        colorScheme.primary.copy(alpha = if (isDark) 0.09f else 0.05f),
                        colorScheme.tertiary.copy(alpha = if (isDark) 0.04f else 0.015f),
                        Color.Transparent,
                    ),
                    center = c,
                    radius = haloRadiusPx,
                )
            }
            val chevronPath = remember { Path() }

            Box(
                modifier = Modifier
                    .size(dialSizeDp)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                    ) { selection = null },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(dialSizeDp)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val topLeft = Offset(center.x - ringRadiusPx, center.y - ringRadiusPx)
                    val arcSize = Size(ringRadiusPx * 2f, ringRadiusPx * 2f)

                    // Subtle atmospheric ambient halo behind the ring
                    drawCircle(
                        brush = ambientHaloBrush,
                        radius = haloRadiusPx,
                        center = center,
                    )

                    // Inner clockface disc comfortably inside the inner orbit
                    val faceBaseRadius = if (showInnerNagRing) nagRadiusPx else ringRadiusPx - faceGap18Px
                    val faceRadius = (faceBaseRadius - faceGap12Px).coerceAtLeast(0f)
                    drawCircle(
                        color = colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.42f else 0.62f),
                        radius = faceRadius,
                        center = center,
                    )

                    // Base hairline muted elapsed track (outer 24h day ring)
                    drawArc(
                        color = elapsedColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = ringStrokePx, cap = StrokeCap.Round),
                    )

                    // Upcoming vibrant gradient ring + soft glow ribbon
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

                    // Inner Nagging-Window circle (ONLY drawn when there is at least one nagging task today!)
                    if (showInnerNagRing) {
                        val nagTopLeft = Offset(center.x - nagRadiusPx, center.y - nagRadiusPx)
                        val nagArcSize = Size(nagRadiusPx * 2f, nagRadiusPx * 2f)
                        drawArc(
                            color = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.13f else 0.10f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = nagTopLeft,
                            size = nagArcSize,
                            style = Stroke(width = nagTrackStrokePx),
                        )
                        naggingArcs.forEach { seg ->
                            drawArc(
                                color = seg.color.copy(alpha = if (seg.isPast) 0.14f else 0.36f),
                                startAngle = seg.startAngleDeg,
                                sweepAngle = seg.sweepAngleDeg,
                                useCenter = false,
                                topLeft = nagTopLeft,
                                size = nagArcSize,
                                style = Stroke(width = nagStrokePx, cap = StrokeCap.Round),
                            )
                        }
                    }

                    // Minimalist hour dots + subtle clockwise direction chevrons at 03, 09, 15, 21
                    for (hour in 0 until 24) {
                        val rad = minuteToClockAngleDeg(hour * 60f) * PI / 180.0
                        val isCardinal = hour % 6 == 0
                        val dotPos = Offset(
                            center.x + (dotRingRadius * cos(rad)).toFloat(),
                            center.y + (dotRingRadius * sin(rad)).toFloat(),
                        )
                        drawCircle(
                            color = if (isCardinal) majorDotColor else dotColor,
                            radius = if (isCardinal) cardinalDotRadiusPx else minorDotRadiusPx,
                            center = dotPos,
                        )
                    }

                    chevronPath.reset()
                    for (hr in intArrayOf(3, 9, 15, 21)) {
                        val rad = minuteToClockAngleDeg(hr * 60f) * PI / 180.0
                        val cx = center.x + (dotRingRadius * cos(rad)).toFloat()
                        val cy = center.y + (dotRingRadius * sin(rad)).toFloat()
                        val tx = (-sin(rad)).toFloat()
                        val ty = (cos(rad)).toFloat()
                        val nx = (cos(rad)).toFloat()
                        val ny = (sin(rad)).toFloat()
                        chevronPath.moveTo(cx - tx * chevSizePx + nx * chevSizePx * 0.7f, cy - ty * chevSizePx + ny * chevSizePx * 0.7f)
                        chevronPath.lineTo(cx + tx * chevSizePx, cy + ty * chevSizePx)
                        chevronPath.lineTo(cx - tx * chevSizePx - nx * chevSizePx * 0.7f, cy - ty * chevSizePx - ny * chevSizePx * 0.7f)
                    }
                    drawPath(
                        path = chevronPath,
                        color = chevronColor,
                        style = Stroke(width = chevStrokePx, cap = StrokeCap.Round),
                    )

                    // Thin connector stems & exact-time pinpoint dots for every nudged marker
                    markers.forEach { marker ->
                        if (abs(marker.trackOffsetDp) > 2f || angularDistanceDeg(marker.trueAngleDeg, marker.angleDeg) > 1.5f) {
                            val trueRad = marker.trueAngleDeg * PI / 180.0
                            val placedRad = marker.angleDeg * PI / 180.0
                            val anchorPoint = Offset(
                                center.x + (ringRadiusPx * cos(trueRad)).toFloat(),
                                center.y + (ringRadiusPx * sin(trueRad)).toFloat(),
                            )
                            val placedR = ringRadiusPx + marker.trackOffsetDp * density.density
                            val markerPoint = Offset(
                                center.x + (placedR * cos(placedRad)).toFloat(),
                                center.y + (placedR * sin(placedRad)).toFloat(),
                            )
                            drawLine(
                                color = if (marker.isPast) stemColor.copy(alpha = 0.45f) else marker.accentColor.copy(alpha = 0.65f),
                                start = anchorPoint,
                                end = markerPoint,
                                strokeWidth = stemStrokePx,
                                cap = StrokeCap.Round,
                            )
                            drawCircle(
                                color = bgColor,
                                radius = stemBgDotPx,
                                center = anchorPoint,
                            )
                            drawCircle(
                                color = if (marker.isPast) colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else marker.accentColor,
                                radius = stemDotPx,
                                center = anchorPoint,
                            )
                        }
                    }

                    preReminderBeads.forEach { bead ->
                        val rad = bead.angleDeg * PI / 180.0
                        val cosA = cos(rad).toFloat()
                        val sinA = sin(rad).toFloat()
                        drawLine(
                            color = if (bead.isPast) stemColor.copy(alpha = 0.3f) else bead.color.copy(alpha = 0.45f),
                            start = Offset(center.x + preRadiusPx * cosA, center.y + preRadiusPx * sinA),
                            end = Offset(center.x + ringRadiusPx * cosA, center.y + ringRadiusPx * sinA),
                            strokeWidth = nagTrackStrokePx,
                            cap = StrokeCap.Round,
                        )
                    }

                    // Minimalist glowing NOW ray & pinpoint orb (only on Today)
                    if (dayOffset == 0) {
                        val rad = nowAngleDeg * PI / 180.0
                        val cosA = cos(rad).toFloat()
                        val sinA = sin(rad).toFloat()
                        val rayStartR = (if (showInnerNagRing) nagRadiusPx else ringRadiusPx - rayGap24Px) - rayGap8Px
                        val rayMidR = (rayStartR + ringRadiusPx) * 0.5f
                        val rayEndR = ringRadiusPx + rayTip6Px
                        drawLine(
                            color = nowColor.copy(alpha = 0.25f),
                            start = Offset(center.x + rayStartR * cosA, center.y + rayStartR * sinA),
                            end = Offset(center.x + rayMidR * cosA, center.y + rayMidR * sinA),
                            strokeWidth = nowRayStrokePx,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = nowColor.copy(alpha = 0.80f),
                            start = Offset(center.x + rayMidR * cosA, center.y + rayMidR * sinA),
                            end = Offset(center.x + rayEndR * cosA, center.y + rayEndR * sinA),
                            strokeWidth = nowRayStrokePx,
                            cap = StrokeCap.Round,
                        )
                        val dotCenter = Offset(center.x + ringRadiusPx * cosA, center.y + ringRadiusPx * sinA)
                        drawCircle(
                            color = nowColor.copy(alpha = 0.24f),
                            radius = nowOrbGlowPx,
                            center = dotCenter,
                        )
                        drawCircle(
                            color = bgColor,
                            radius = nowOrbBgPx,
                            center = dotCenter,
                        )
                        drawCircle(
                            color = nowColor,
                            radius = nowOrbDotPx,
                            center = dotCenter,
                        )
                    }
                }

                // Clear 24h cardinal labels with subtle AM/PM hints (placed cleanly inside dial bounds)
                val labelRadiusPx = ringRadiusPx + with(density) { 27.dp.toPx() }
                listOf(
                    Triple("00", "12AM", -90f),
                    Triple("06", "6AM", 0f),
                    Triple("12", "NOON", 90f),
                    Triple("18", "6PM", 180f),
                ).forEach { (hourTxt, hint, deg) ->
                    val rad = deg * PI / 180.0
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.offset {
                            IntOffset(
                                x = (labelRadiusPx * cos(rad)).roundToInt(),
                                y = (labelRadiusPx * sin(rad)).roundToInt(),
                            )
                        },
                    ) {
                        Text(
                            text = hourTxt,
                            style = MonoTimeStyle.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.4.sp,
                            ),
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        )
                        Text(
                            text = hint,
                            style = MonoTimeStyle.copy(
                                fontSize = 7.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.50f),
                        )
                    }
                }

                // Center summary hub
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 44.dp),
                ) {
                    Text(
                        text = if (dayOffset == 0) clockTimeLabel else dayLabel.uppercase(),
                        style = if (dayOffset == 0) {
                            MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.Light,
                                fontSize = 34.sp,
                                letterSpacing = (-1.1).sp,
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
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.1.sp,
                        ),
                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = when {
                            activeCount > 0 -> colorScheme.primary.copy(alpha = if (isDark) 0.18f else 0.12f)
                            else -> colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
                        },
                    ) {
                        Text(
                            text = when {
                                markers.isEmpty() && naggingArcs.isEmpty() -> "Clear day"
                                activeCount > 0 -> "$activeCount ahead"
                                else -> "All past"
                            },
                            style = MonoTimeStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            color = if (activeCount > 0) colorScheme.primary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 3.dp),
                        )
                    }
                }

                // 1) Tiny Pre-Reminder Beads sitting directly on the outer 24h ring
                preReminderBeads.forEach { bead ->
                    val rad = bead.angleDeg * PI / 180.0
                    val isSelected = (selection as? TimelineSelection.PreReminder)?.bead?.id == bead.id
                    val beadVisualSize = if (isSelected) 11.dp else 7.dp
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = (preRadiusPx * cos(rad)).roundToInt(),
                                    y = (preRadiusPx * sin(rad)).roundToInt(),
                                )
                            }
                            .minimumInteractiveComponentSize()
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                selection = if (isSelected) null else TimelineSelection.PreReminder(bead)
                            }
                            .semantics {
                                contentDescription = "Pre-reminder ${bead.minutesBefore} minutes before ${bead.details.task.title} at ${TimeFormatters.formatClockTime(bead.triggerMillis)}"
                            }
                            .testTag("timeline_pre_${bead.id}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(beadVisualSize)
                                .clip(CircleShape)
                                .background(
                                    if (bead.isPast) colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                    else bead.color.copy(alpha = 0.85f)
                                )
                                .border(
                                    width = if (isSelected) 1.6.dp else 1.dp,
                                    color = if (isSelected) colorScheme.onSurface else bgColor,
                                    shape = CircleShape,
                                ),
                        )
                    }
                }

                // 2) Every Individual Nag Pulse sitting along the inner Nagging Window ring
                nagPulses.forEach { pulse ->
                    val rad = pulse.angleDeg * PI / 180.0
                    val isSelected = (selection as? TimelineSelection.NagPulse)?.pulse?.id == pulse.id
                    val isAlarmPulse = pulse.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
                    val isPinnedPulse = pulse.deliveryMode == DeliveryMode.PERSISTENT
                    val pulseColor = when {
                        pulse.isPast -> colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
                        isAlarmPulse -> semantic.critical
                        else -> pulse.color
                    }
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = (nagRadiusPx * cos(rad)).roundToInt(),
                                    y = (nagRadiusPx * sin(rad)).roundToInt(),
                                )
                            }
                            .minimumInteractiveComponentSize()
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                selection = if (isSelected) null else TimelineSelection.NagPulse(pulse)
                            }
                            .semantics {
                                contentDescription = "Nag ${pulse.stepIndex} of ${pulse.totalSteps} (${pulse.deliveryMode.name.lowercase()}) for ${pulse.details.task.title} at ${TimeFormatters.formatClockTime(pulse.triggerMillis)}"
                            }
                            .testTag("timeline_nag_dot_${pulse.id}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            isAlarmPulse -> {
                                // Rotated coral/red diamond for alarm-tier nag pulses
                                Box(
                                    modifier = Modifier
                                        .size(if (isSelected) 14.dp else 11.dp)
                                        .rotate(45f)
                                        .clip(RoundedCornerShape(2.5.dp))
                                        .background(pulseColor)
                                        .border(
                                            width = if (isSelected) 1.8.dp else 1.2.dp,
                                            color = if (isSelected) colorScheme.onSurface else bgColor,
                                            shape = RoundedCornerShape(2.5.dp),
                                        ),
                                )
                            }
                            isPinnedPulse -> {
                                // Outlined ring dot for pinned-tier nag pulses
                                Box(
                                    modifier = Modifier
                                        .size(if (isSelected) 14.dp else 11.dp)
                                        .clip(CircleShape)
                                        .background(bgColor)
                                        .border(
                                            width = if (isSelected) 2.4.dp else 2.dp,
                                            color = if (isSelected) colorScheme.onSurface else pulseColor,
                                            shape = CircleShape,
                                        ),
                                )
                            }
                            else -> {
                                // Clean small solid dot for simple nag pulses
                                Box(
                                    modifier = Modifier
                                        .size(if (isSelected) 12.dp else 8.5.dp)
                                        .clip(CircleShape)
                                        .background(pulseColor)
                                        .border(
                                            width = if (isSelected) 1.6.dp else 1.dp,
                                            color = if (isSelected) colorScheme.onSurface else bgColor,
                                            shape = CircleShape,
                                        ),
                                )
                            }
                        }
                    }
                }

                // 3) Main Tasks, Reminders & Nag-Anchor icon markers
                markers.forEach { marker ->
                    val rad = marker.angleDeg * PI / 180.0
                    val effectiveRadiusPx = ringRadiusPx + with(density) { marker.trackOffsetDp.dp.toPx() }
                    val isSelected = (selection as? TimelineSelection.MainMarker)?.marker?.details?.task?.id == marker.details.task.id
                    val markerVisualSize = when {
                        isSelected -> 36.dp
                        marker.isNagAnchor -> 24.dp
                        marker.isStarred -> 32.dp
                        else -> 28.dp
                    }
                    val markerShape = if (marker.isReminder) {
                        RoundedCornerShape(9.dp)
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
                                selection = if (isSelected) null else TimelineSelection.MainMarker(marker)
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
                        if (marker.isStarred && !marker.isPast) {
                            Box(
                                modifier = Modifier
                                    .size(markerVisualSize + 10.dp)
                                    .clip(markerShape)
                                    .background(marker.accentColor.copy(alpha = 0.22f)),
                            )
                        }
                        if (marker.isPinned || isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(markerVisualSize + 6.dp)
                                    .border(
                                        width = if (isSelected) 2.2.dp else 1.8.dp,
                                        color = if (isSelected) colorScheme.onSurface else marker.accentColor,
                                        shape = markerShape,
                                    ),
                            )
                        } else if (marker.isAlarm || marker.isNagAnchor) {
                            Box(
                                modifier = Modifier
                                    .size(markerVisualSize + 5.dp)
                                    .border(
                                        width = 1.4.dp,
                                        color = if (marker.isAlarm) semantic.critical.copy(alpha = 0.72f) else marker.accentColor.copy(alpha = 0.65f),
                                        shape = markerShape,
                                    ),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(markerVisualSize)
                                .clip(markerShape)
                                .background(baseFill)
                                .border(
                                    width = 1.5.dp,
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
                                modifier = Modifier.size(
                                    when {
                                        marker.isNagAnchor && !isSelected -> 13.dp
                                        marker.isStarred || isSelected -> 18.dp
                                        else -> 16.dp
                                    }
                                ),
                            )
                        }
                        if (marker.isStarred) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(bgColor),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = if (marker.isPast) colorScheme.onSurfaceVariant else semantic.medium,
                                    modifier = Modifier.size(9.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom dock slot: floating preview card when anything is selected, else crisp legend + swipe-up cue
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp, start = 4.dp, end = 4.dp)
                .heightIn(min = 66.dp),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = selection != null,
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
            ) {
                selection?.let { sel ->
                    TimelinePreviewCard(
                        selection = sel,
                        onEdit = { onItemClick(sel.taskId) },
                        onClose = { selection = null },
                    )
                }
            }

            if (selection == null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (markers.isNotEmpty() || showInnerNagRing) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LegendItem("Task", isSquare = false, color = colorScheme.primary, outlined = false)
                            LegendItem("Reminder", isSquare = true, color = colorScheme.secondary, outlined = false)
                            if (showInnerNagRing) {
                                LegendItem("Nag", isSquare = false, color = semantic.critical, outlined = true)
                            } else {
                                LegendItem("Pinned", isSquare = false, color = colorScheme.onSurfaceVariant, outlined = true)
                            }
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
private fun TimelinePreviewCard(
    selection: TimelineSelection,
    onEdit: () -> Unit,
    onClose: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = VigilThemeTokens.colors

    val details: TaskWithDetails
    val typeLabel: String
    val timeStr: String
    val accent: Color
    val isPast: Boolean
    val isReminder: Boolean
    val isPinned: Boolean
    val isAlarm: Boolean
    val isNag: Boolean

    when (selection) {
        is TimelineSelection.MainMarker -> {
            val m = selection.marker
            val t = m.details.task
            details = m.details
            typeLabel = when {
                m.isReminder -> "REMINDER"
                t.isNagging -> "NEXT NAG"
                else -> "TASK"
            }
            timeStr = if (t.hasExactTime || t.isNagging) TimeFormatters.formatClockTime(m.triggerMillis) else "All day"
            accent = m.accentColor
            isPast = m.isPast
            isReminder = m.isReminder
            isPinned = m.isPinned
            isAlarm = m.isAlarm
            isNag = t.isNagging
        }
        is TimelineSelection.NagPulse -> {
            val p = selection.pulse
            val tierLabel = when (p.deliveryMode) {
                DeliveryMode.FULL_SCREEN_ALARM -> "ALARM"
                DeliveryMode.PERSISTENT -> "PINNED"
                DeliveryMode.STANDARD -> "SIMPLE"
            }
            details = p.details
            typeLabel = "NAG ${p.stepIndex}/${p.totalSteps} · $tierLabel"
            timeStr = TimeFormatters.formatClockTime(p.triggerMillis)
            accent = if (p.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) semantic.critical else p.color
            isPast = p.isPast
            isReminder = false
            isPinned = p.deliveryMode == DeliveryMode.PERSISTENT
            isAlarm = p.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
            isNag = true
        }
        is TimelineSelection.PreReminder -> {
            val b = selection.bead
            details = b.details
            typeLabel = "PRE-REMINDER · ${b.minutesBefore}m BEFORE"
            timeStr = TimeFormatters.formatClockTime(b.triggerMillis)
            accent = b.color
            isPast = b.isPast
            isReminder = b.details.task.isReminder
            isPinned = false
            isAlarm = false
            isNag = false
        }
    }

    val t = details.task
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerLow,
        shadowElevation = 4.dp,
        border = BorderStroke(
            1.dp,
            if (isPast) colorScheme.outlineVariant.copy(alpha = 0.6f)
            else accent.copy(alpha = 0.5f),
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
                    .clip(if (isReminder) RoundedCornerShape(11.dp) else CircleShape)
                    .background(if (isPast) colorScheme.surfaceContainerHighest else accent.copy(alpha = 0.16f))
                    .border(
                        width = if (isPinned) 1.5.dp else 1.dp,
                        color = if (isPast) colorScheme.outlineVariant else accent.copy(alpha = 0.6f),
                        shape = if (isReminder) RoundedCornerShape(11.dp) else CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = TaskIconCatalog.resolveIcon(t.iconKey, isReminder),
                    contentDescription = null,
                    tint = if (isPast) colorScheme.onSurfaceVariant else accent,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = typeLabel,
                        style = MonoTimeStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = if (isPast) colorScheme.onSurfaceVariant else accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isPast) {
                        Text(
                            text = if (isReminder) "· PASSED" else "· PAST",
                            style = MonoTimeStyle.copy(fontSize = 9.sp),
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isPinned) {
                        Icon(Icons.Rounded.PushPin, "Pinned", tint = accent, modifier = Modifier.size(11.dp))
                    }
                    if (isAlarm) {
                        Icon(Icons.Rounded.Alarm, "Alarm", tint = semantic.critical, modifier = Modifier.size(11.dp))
                    }
                    if (isNag) {
                        Icon(Icons.Rounded.NotificationsActive, "Nagging", tint = accent, modifier = Modifier.size(11.dp))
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
                    Icon(Icons.Rounded.Schedule, null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
                    Text(
                        text = timeStr,
                        style = MonoTimeStyle.copy(fontSize = 10.sp),
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            TextButton(
                onClick = onEdit,
                modifier = Modifier.testTag("timeline_preview_edit"),
            ) {
                Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Edit")
            }

            IconButton(
                onClick = onClose,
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
