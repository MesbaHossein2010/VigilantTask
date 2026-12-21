package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.alarm.AlarmAudioPlayer
import com.example.data.local.DeliveryMode
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.data.local.VigilSoundCatalog
import com.example.ui.components.priorityColor
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.VigilThemeTokens
import com.example.util.TimeFormatters
import kotlinx.coroutines.delay

@Composable
fun AlarmsScreen(
    allTasks: List<TaskWithDetails>,
    lists: List<TaskListEntity>,
    onTaskClick: (Long) -> Unit,
    onQuickReschedule: (TaskEntity) -> Unit,
    onAddAlarmTask: () -> Unit,
    onTestFullScreenAlarm: () -> Unit,
    onTestPersistentNotif: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val semantic = VigilThemeTokens.colors
    val listsById = remember(lists) { lists.associateBy { it.id } }
    val playingKey by AlarmAudioPlayer.playingKey.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        onDispose { AlarmAudioPlayer.stop() }
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            now = System.currentTimeMillis()
        }
    }

    val scheduledAlarms = remember(allTasks) {
        allTasks.filter {
            !it.task.isCompleted &&
                it.task.effectiveTriggerMillis != null &&
                it.task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
        }.sortedBy { it.task.effectiveTriggerMillis }
    }

    val persistentAlerts = remember(allTasks) {
        allTasks.filter {
            !it.task.isCompleted &&
                it.task.effectiveTriggerMillis != null &&
                it.task.deliveryMode == DeliveryMode.PERSISTENT
        }.sortedBy { it.task.effectiveTriggerMillis }
    }

    val nextAlarm = scheduledAlarms.firstOrNull { (it.task.effectiveTriggerMillis ?: 0L) >= now }
        ?: scheduledAlarms.firstOrNull()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "hero_alarm_card") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF0C0F15)),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_alarm_header),
                    contentDescription = "Horology alarm dial background",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFF0C0F15).copy(alpha = 0.92f),
                                    Color(0xFF0C0F15).copy(alpha = 0.45f),
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(22.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .background(SignalCoral, CircleShape)
                        )
                        Text(
                            text = if (nextAlarm != null) "NEXT PRIORITY ALARM" else "ALARM ENGINE READY",
                            style = MonoTimeStyle,
                            color = SignalCoral,
                        )
                    }

                    if (nextAlarm != null && nextAlarm.task.effectiveTriggerMillis != null) {
                        val trig = nextAlarm.task.effectiveTriggerMillis!!
                        Column {
                            Text(
                                text = TimeFormatters.formatClockTime(trig),
                                style = MaterialTheme.typography.displayMedium,
                                color = Color.White,
                            )
                            Text(
                                text = "${nextAlarm.task.title} · ${TimeFormatters.formatCountdown(trig, now)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFD0D7E6),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Column {
                            Text(
                                text = stringResource(R.string.empty_alarms_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Exact wake-screen alarms bypass Doze mode.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFB5BFCF),
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onTestFullScreenAlarm,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SignalCoral,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("test_fullscreen_alarm_button"),
                        ) {
                            Icon(Icons.Rounded.Alarm, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Alarm")
                        }
                        OutlinedButton(
                            onClick = onTestPersistentNotif,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("test_persistent_notif_button"),
                        ) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Pin", color = Color.White)
                        }
                    }
                }
            }
        }

        item(key = "hdr_fs_alarms") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "FULL-SCREEN ALARMS (${scheduledAlarms.size})",
                    style = MonoTimeStyle,
                    color = semantic.critical,
                )
                Surface(
                    onClick = onAddAlarmTask,
                    color = semantic.critical.copy(alpha = 0.14f),
                    shape = CircleShape,
                ) {
                    Text(
                        text = "+ New Alarm",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.critical,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }

        if (scheduledAlarms.isEmpty()) {
            item(key = "no_fs_alarms") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.empty_alarms_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        } else {
            items(scheduledAlarms, key = { "alarm_${it.task.id}" }) { details ->
                val task = details.task
                val trig = task.effectiveTriggerMillis ?: now
                val pColor = priorityColor(task.priority)
                val isPlaying = playingKey == "task_${task.id}"
                val soundLabel = VigilSoundCatalog.displayLabel(task.soundKey, task.customSoundUri, task.customSoundLabel)

                Surface(
                    onClick = { onTaskClick(task.id) },
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, pColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = TimeFormatters.formatClockTime(trig),
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = pColor,
                                )
                                Text(
                                    text = "${TimeFormatters.formatDateLabel(trig, now)} · ${TimeFormatters.formatCountdown(trig, now)}",
                                    style = MonoTimeStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row {
                                IconButton(
                                    onClick = {
                                        AlarmAudioPlayer.togglePreview(
                                            context = context,
                                            key = "task_${task.id}",
                                            uri = VigilSoundCatalog.resolveTaskSoundUri(context, task.soundKey, task.customSoundUri),
                                        )
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = "Preview task alarm sound",
                                        tint = if (isPlaying) semantic.critical else MaterialTheme.colorScheme.primary,
                                    )
                                }
                                IconButton(onClick = { onQuickReschedule(task) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Snooze,
                                        contentDescription = "Snooze or reschedule",
                                        tint = semantic.medium,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(soundLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (task.preReminderMinutes.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        "Pre: ${task.preReminderMinutes.joinToString(", ") { "${it}m" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            listsById[task.listId]?.let { list ->
                                Text(
                                    text = list.name,
                                    style = MonoTimeStyle,
                                    color = Color(list.colorHex),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (persistentAlerts.isNotEmpty()) {
            item(key = "hdr_persistent") {
                Text(
                    text = "PERSISTENT REMINDERS (${persistentAlerts.size})",
                    style = MonoTimeStyle,
                    color = semantic.medium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(persistentAlerts, key = { "pin_${it.task.id}" }) { details ->
                val task = details.task
                val trig = task.effectiveTriggerMillis ?: now
                Surface(
                    onClick = { onTaskClick(task.id) },
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(semantic.medium.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = semantic.medium)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(task.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${TimeFormatters.formatDueSummary(task.dueTimeMillis, task.hasExactTime, task.snoozedUntilMillis, now)} · ${VigilSoundCatalog.byKey(task.soundKey).label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onQuickReschedule(task) }) {
                            Icon(Icons.Rounded.Snooze, contentDescription = "Reschedule", tint = semantic.medium)
                        }
                    }
                }
            }
        }
    }
}
