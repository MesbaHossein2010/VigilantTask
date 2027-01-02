package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DeliveryMode
import com.example.data.local.RecurrenceType
import com.example.data.local.TaskEntity
import com.example.data.local.TaskIconCatalog
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.data.local.VigilSoundCatalog
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.TimeFormatters

@Composable
fun priorityColor(priority: TaskPriority): Color {
    val semantic = VigilThemeTokens.colors
    return when (priority) {
        TaskPriority.CRITICAL -> semantic.critical
        TaskPriority.HIGH -> semantic.high
        TaskPriority.MEDIUM -> semantic.medium
        TaskPriority.LOW -> semantic.low
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskCard(
    item: TaskWithDetails,
    list: TaskListEntity?,
    isSelected: Boolean = false,
    isHighlighted: Boolean = false,
    isNotified: Boolean = false,
    onClick: () -> Unit,
    onToggleComplete: () -> Unit,
    onToggleStar: () -> Unit,
    onQuickReschedule: () -> Unit,
    modifier: Modifier = Modifier,
    nowMillis: Long = System.currentTimeMillis(),
) {
    val task = item.task
    val semantic = VigilThemeTokens.colors
    val pColor = priorityColor(task.priority)
    val customIconOption = TaskIconCatalog.byKey(task.iconKey)
    val accentColor = when {
        task.iconColorHex != null -> Color(task.iconColorHex)
        customIconOption != null -> Color(customIconOption.suggestedColorHex)
        task.isReminder -> MaterialTheme.colorScheme.tertiary
        else -> pColor
    }
    val now = nowMillis
    val trigger = task.effectiveTriggerMillis
    val isOverdue = !task.isCompleted && !task.isReminder && trigger != null && trigger < now
    val isPinnedCard = !task.isCompleted && (isNotified || task.deliveryMode == DeliveryMode.PERSISTENT)

    val cardBg by animateColorAsState(
        targetValue = when {
            isHighlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            task.isCompleted -> MaterialTheme.colorScheme.surfaceContainerLow
            else -> MaterialTheme.colorScheme.surface
        },
        label = "card_bg",
    )

    val borderStroke = when {
        isHighlighted -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        isSelected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        isNotified && !task.isCompleted -> BorderStroke(1.5.dp, semantic.medium.copy(alpha = 0.7f))
        isOverdue -> BorderStroke(1.dp, semantic.critical.copy(alpha = 0.45f))
        task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM && !task.isCompleted ->
            BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
        isPinnedCard && task.isReminder -> BorderStroke(1.2.dp, accentColor.copy(alpha = 0.45f))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        onClick = onClick,
        color = cardBg,
        shape = RoundedCornerShape(18.dp),
        border = borderStroke,
        tonalElevation = if (isSelected) 3.dp else 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (task.isCompleted) 0.72f else 1f)
            .testTag("task_card_${task.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Precision priority / reminder color edge strip
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(
                        when {
                            task.isCompleted -> MaterialTheme.colorScheme.outline
                            task.isReminder -> accentColor
                            else -> pColor
                        }
                    )
            )

            // Tactile 48.dp leading target: Icon badge for Reminders, Checkbox circle for Tasks
            if (task.isReminder) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(enabled = !task.isCompleted, onClick = onToggleComplete)
                        .semantics {
                            contentDescription = if (task.isCompleted) "Passed reminder" else "Acknowledge reminder"
                        }
                        .testTag("reminder_badge_${task.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    val badgeColor = if (task.isCompleted) MaterialTheme.colorScheme.outline else accentColor
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(badgeColor.copy(alpha = if (task.isCompleted) 0.12f else 0.18f))
                            .border(
                                width = if (isPinnedCard) 1.8.dp else 1.2.dp,
                                color = badgeColor.copy(alpha = if (task.isCompleted) 0.4f else 0.85f),
                                shape = RoundedCornerShape(10.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = TaskIconCatalog.resolveIcon(task.iconKey, isReminder = true),
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(onClick = onToggleComplete)
                        .semantics {
                            contentDescription = if (task.isCompleted) "Mark task incomplete" else "Mark task complete"
                        }
                        .testTag("task_check_${task.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    val checkScale by animateFloatAsState(
                        targetValue = if (task.isCompleted) 1.12f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "check_scale",
                    )
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .scale(checkScale)
                            .clip(CircleShape)
                            .background(if (task.isCompleted) semantic.success else Color.Transparent)
                            .border(
                                width = 2.dp,
                                color = if (task.isCompleted) semantic.success else pColor,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (task.isCompleted) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Core task body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!task.isReminder && customIconOption != null) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = if (task.isCompleted) 0.14f else 0.22f))
                                .border(
                                    width = 1.dp,
                                    color = accentColor.copy(alpha = if (task.isCompleted) 0.25f else 0.55f),
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = customIconOption.icon,
                                contentDescription = customIconOption.label,
                                tint = if (task.isCompleted) MaterialTheme.colorScheme.outline else accentColor,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                    if (list != null) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(Color(list.colorHex), CircleShape)
                        )
                        Text(
                            text = if (task.isReminder) "REMINDER · ${list.name.uppercase()}" else list.name.uppercase(),
                            style = MonoTimeStyle.copy(fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp)),
                            color = if (task.isReminder && !task.isCompleted) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    } else if (task.isReminder) {
                        Text(
                            text = "REMINDER",
                            style = MonoTimeStyle.copy(fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp)),
                            color = if (task.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else accentColor,
                            maxLines = 1,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        textDecoration = if (task.isCompleted && !task.isReminder) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (task.notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = task.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val hasMetadata = trigger != null ||
                    (!task.isNagging && task.preReminderMinutes.isNotEmpty()) ||
                    (!task.isNagging && item.subtasks.isNotEmpty()) ||
                    task.recurrence != RecurrenceType.NONE ||
                    task.deliveryMode != DeliveryMode.STANDARD ||
                    task.isNagging ||
                    task.isRenotifyOverdue ||
                    (task.isReminder && task.isCompleted) ||
                    (task.recurrence != RecurrenceType.NONE && task.streakCount > 0) ||
                    (isNotified && !task.isCompleted)

                val isNagResting = task.isNagging && !task.isCompleted && !task.nagMissed &&
                    task.nagWindowStartMillis != null && task.nagWindowStartMillis > now + 5_000L
                val showNagProgressBar = task.isNagging && !task.isCompleted && !task.nagMissed &&
                    !isNagResting && task.expirationTimeMillis != null
                val nagProgress = if (showNagProgressBar) {
                    TimeFormatters.nagWindowProgress(now, task.nagWindowStartMillis, task.expirationTimeMillis)
                } else 0f
                val nagAccentColor = when {
                    task.nagMissed -> semantic.critical
                    isNagResting -> MaterialTheme.colorScheme.secondary
                    nagProgress >= 0.85f -> semantic.critical
                    nagProgress >= 0.50f -> semantic.medium
                    else -> MaterialTheme.colorScheme.primary
                }

                if (showNagProgressBar) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(nagProgress.coerceAtLeast(0.04f))
                                .height(4.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(nagAccentColor),
                        )
                    }
                }

                if (task.isNagging && !task.isCompleted && !task.nagMissed) {
                    val nextNagLine = when {
                        isNagResting && task.nextNagAtMillis != null && task.nextNagAtMillis > now -> {
                            val whenText = if (TimeFormatters.isToday(task.nextNagAtMillis, now)) {
                                TimeFormatters.formatClockTime(task.nextNagAtMillis)
                            } else {
                                TimeFormatters.formatDateTimeCompact(task.nextNagAtMillis, now)
                            }
                            "First nag · $whenText (${TimeFormatters.formatCountdown(task.nextNagAtMillis, now)})"
                        }
                        task.nextNagAtMillis != null && task.nextNagAtMillis > now -> {
                            val whenText = if (TimeFormatters.isToday(task.nextNagAtMillis, now)) {
                                TimeFormatters.formatClockTime(task.nextNagAtMillis)
                            } else {
                                TimeFormatters.formatDateTimeCompact(task.nextNagAtMillis, now)
                            }
                            "Next nag · $whenText (${TimeFormatters.formatCountdown(task.nextNagAtMillis, now)})"
                        }
                        task.nextNagAtMillis != null -> "Next nag · Firing soon"
                        task.expirationTimeMillis != null && task.expirationTimeMillis > now -> {
                            val expText = if (TimeFormatters.isToday(task.expirationTimeMillis, now)) {
                                TimeFormatters.formatClockTime(task.expirationTimeMillis)
                            } else {
                                TimeFormatters.formatDateTimeCompact(task.expirationTimeMillis, now)
                            }
                            "Final alert · $expText"
                        }
                        else -> null
                    }
                    if (nextNagLine != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = nagAccentColor,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = nextNagLine,
                                style = MonoTimeStyle.copy(
                                    fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp),
                                ),
                                color = nagAccentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (hasMetadata) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (task.isReminder && task.isCompleted) {
                            MetaBadge(
                                icon = TaskIconCatalog.resolveIcon(task.iconKey, isReminder = true),
                                text = "Passed",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                bg = MaterialTheme.colorScheme.surfaceVariant,
                            )
                        }
                        if (isNotified && !task.isCompleted) {
                            MetaBadge(
                                icon = Icons.Rounded.NotificationsActive,
                                text = if (task.deliveryMode == DeliveryMode.PERSISTENT) "Pinned in shade" else "In notifications",
                                tint = semantic.medium,
                                bg = semantic.medium.copy(alpha = 0.16f),
                            )
                        }
                        if (trigger != null) {
                            MetaBadge(
                                icon = when {
                                    task.snoozedUntilMillis != null -> Icons.Rounded.Snooze
                                    task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM -> Icons.Rounded.Alarm
                                    task.deliveryMode == DeliveryMode.PERSISTENT -> Icons.Rounded.NotificationsActive
                                    else -> Icons.Outlined.Notifications
                                },
                                text = TimeFormatters.formatDueSummary(
                                    task.dueTimeMillis,
                                    task.hasExactTime,
                                    task.snoozedUntilMillis,
                                    now,
                                ),
                                tint = when {
                                    isOverdue -> semantic.critical
                                    task.snoozedUntilMillis != null -> semantic.medium
                                    task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM -> pColor
                                    else -> MaterialTheme.colorScheme.primary
                                },
                                bg = when {
                                    isOverdue -> semantic.critical.copy(alpha = 0.13f)
                                    task.snoozedUntilMillis != null -> semantic.medium.copy(alpha = 0.15f)
                                    task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM -> pColor.copy(alpha = 0.12f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                },
                            )
                        }

                        if (!task.isNagging && task.preReminderMinutes.isNotEmpty() && !task.isCompleted) {
                            MetaBadge(
                                icon = Icons.Rounded.Schedule,
                                text = task.preReminderMinutes.joinToString("·") {
                                    if (it >= 60 && it % 60 == 0) "${it / 60}h" else "${it}m"
                                } + " pre",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                bg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            )
                        }

                        if (!task.isNagging && item.subtasks.isNotEmpty()) {
                            val doneCount = item.subtasks.count { it.isCompleted }
                            MetaBadge(
                                icon = Icons.Rounded.Checklist,
                                text = "$doneCount/${item.subtasks.size}",
                                tint = if (doneCount == item.subtasks.size) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                bg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            )
                        }

                        if (task.recurrence != RecurrenceType.NONE && task.streakCount > 0) {
                            val streakScale by animateFloatAsState(
                                targetValue = if (task.isCompleted) 1.08f else 1f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                                label = "streak_scale",
                            )
                            MetaBadge(
                                icon = Icons.Rounded.Star,
                                text = "${task.streakCount} streak",
                                tint = semantic.medium,
                                bg = semantic.medium.copy(alpha = 0.16f),
                                modifier = Modifier.scale(streakScale),
                            )
                        }

                        if (task.isNagging) {
                            val statusText = when {
                                task.nagMissed -> "Expired"
                                isNagResting -> {
                                    val openLabel = TimeFormatters.formatDateTimeCompact(task.nagWindowStartMillis!!, now)
                                    val durSuffix = task.expirationTimeMillis?.let {
                                        " · ${TimeFormatters.formatIntervalFromMillis((it - task.nagWindowStartMillis).coerceAtLeast(60_000L))} window"
                                    }.orEmpty()
                                    "Opens $openLabel$durSuffix"
                                }
                                task.expirationTimeMillis != null ->
                                    "Nagging · ${TimeFormatters.formatRemainingWindow(task.expirationTimeMillis, now)}"
                                else -> "Nagging · Open-ended"
                            }
                            MetaBadge(
                                icon = Icons.Rounded.NotificationsActive,
                                text = statusText,
                                tint = nagAccentColor,
                                bg = nagAccentColor.copy(alpha = 0.13f),
                            )
                        } else if (task.isRenotifyOverdue && !task.isCompleted) {
                            MetaBadge(
                                icon = Icons.Rounded.NotificationsActive,
                                text = "Re-notify ${TimeFormatters.formatIntervalCompact(task.renotifyIntervalMinutes)}",
                                tint = semantic.high,
                                bg = semantic.high.copy(alpha = 0.13f),
                            )
                        }

                        if (task.recurrence != RecurrenceType.NONE) {
                            val repeatText = if (task.recurrence == RecurrenceType.CUSTOM_DAYS) {
                                "Every ${task.recurrenceIntervalDays}d"
                            } else {
                                task.recurrence.label
                            }
                            MetaBadge(
                                icon = Icons.Rounded.Repeat,
                                text = repeatText,
                                tint = MaterialTheme.colorScheme.tertiary,
                                bg = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                            )
                        }

                        if (!task.isCompleted && (task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM || task.customSoundUri != null)) {
                            MetaBadge(
                                icon = Icons.Rounded.MusicNote,
                                text = VigilSoundCatalog.displayLabel(task.soundKey, task.customSoundUri, task.customSoundLabel),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                bg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                    }
                }
            }

            // Right actions: Star + Quick Snooze on overdue/alarm items
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                IconButton(
                    onClick = onToggleStar,
                    modifier = Modifier.testTag("task_star_${task.id}"),
                ) {
                    Icon(
                        imageVector = if (task.isStarred) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                        contentDescription = if (task.isStarred) "Unstar task" else "Star task",
                        tint = if (task.isStarred) semantic.medium else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
                if (!task.isCompleted && trigger != null) {
                    IconButton(
                        onClick = onQuickReschedule,
                        modifier = Modifier.testTag("task_snooze_${task.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Snooze,
                            contentDescription = "Snooze or reschedule task",
                            tint = if (isOverdue) semantic.critical else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    tint: Color,
    bg: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = text,
            style = MonoTimeStyle.copy(fontSize = androidx.compose.ui.unit.TextUnit(10.5f, androidx.compose.ui.unit.TextUnitType.Sp)),
            color = tint,
            maxLines = 1,
        )
    }
}
