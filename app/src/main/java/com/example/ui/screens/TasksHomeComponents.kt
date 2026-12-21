package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.SmartList
import com.example.data.local.TaskEntity
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.TimeFormatters

@Composable
internal fun NextAlarmHeroCard(
    nextAlarm: TaskEntity?,
    totalAlarmCount: Int,
    nowMillis: Long,
    onEditAlarm: (Long) -> Unit,
    onViewAllAlarms: () -> Unit,
    onAddAlarm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = VigilThemeTokens.colors
    val bannerBg = semantic.alarmBanner
    val accent = semantic.alarmAccent
    val onAccent = if (accent.luminance() > 0.5f) Color(0xFF141619) else Color.White

    Surface(
        onClick = {
            if (nextAlarm != null) onEditAlarm(nextAlarm.id) else onAddAlarm()
        },
        color = bannerBg,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("next_alarm_hero_card"),
    ) {
        if (nextAlarm != null) {
            val trigger = nextAlarm.effectiveTriggerMillis ?: nowMillis
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Alarm,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "NEXT ALARM",
                            style = MonoTimeStyle,
                            color = accent,
                        )
                        Text(
                            text = "· ${TimeFormatters.formatCountdown(trigger, nowMillis)}",
                            style = MonoTimeStyle,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = TimeFormatters.formatClockTime(trigger),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                        Text(
                            text = nextAlarm.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.82f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    onClick = onViewAllAlarms,
                    color = accent,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("hero_view_all_alarms"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "$totalAlarmCount",
                            style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold),
                            color = onAccent,
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "View all alarms",
                            tint = onAccent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AlarmOff,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "No full-screen alarm set",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                    )
                    Text(
                        text = "Tap to arm a wake-screen alarm",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.68f),
                    )
                }
                Surface(
                    color = accent,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = onAccent,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "Alarm",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = onAccent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DailyPulseStrip(
    todayCount: Int,
    alarmCount: Int,
    overdueCount: Int,
    selectedSmartList: SmartList,
    onSelect: (SmartList) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = VigilThemeTokens.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PulseStatPill(
            label = "Today",
            count = todayCount,
            accent = MaterialTheme.colorScheme.primary,
            selected = selectedSmartList == SmartList.TODAY,
            onClick = { onSelect(SmartList.TODAY) },
            modifier = Modifier.weight(1f).testTag("pulse_today"),
        )
        PulseStatPill(
            label = "Alarms",
            count = alarmCount,
            accent = MaterialTheme.colorScheme.secondary,
            selected = selectedSmartList == SmartList.ALARMS,
            onClick = { onSelect(SmartList.ALARMS) },
            modifier = Modifier.weight(1f).testTag("pulse_alarms"),
        )
        PulseStatPill(
            label = "Overdue",
            count = overdueCount,
            accent = if (overdueCount > 0) semantic.critical else semantic.success,
            selected = selectedSmartList == SmartList.OVERDUE,
            onClick = { onSelect(SmartList.OVERDUE) },
            modifier = Modifier.weight(1f).testTag("pulse_overdue"),
        )
    }
}

@Composable
private fun PulseStatPill(
    label: String,
    count: Int,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        color = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (selected) 1.4.dp else 1.dp,
            color = if (selected) accent.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = if (selected || label == "Overdue" && count > 0) accent else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = label.uppercase(),
                style = MonoTimeStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
