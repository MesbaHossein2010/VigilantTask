package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.local.AlarmSettings
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.data.local.SubtaskEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditorContent(
    existing: TaskWithDetails?,
    lists: List<TaskListEntity>,
    settings: AlarmSettings,
    defaultPriority: TaskPriority,
    onSave: (TaskEntity, List<SubtaskEntity>) -> Unit,
    onDelete: (Long) -> Unit,
    onTestAlarm: (Long) -> Unit,
    onClose: () -> Unit
) {
    val task = existing?.task
    var title by remember(existing) { mutableStateOf(task?.title ?: "") }
    var notes by remember(existing) { mutableStateOf(task?.notes ?: "") }
    var selectedListId by remember(existing) { 
        mutableStateOf(task?.listId ?: lists.firstOrNull()?.id ?: 1L) 
    }
    var priority by remember(existing) { 
        mutableStateOf(task?.priority ?: defaultPriority) 
    }
    
    var isNagging by remember(existing) { mutableStateOf(task?.isNagging ?: false) }
    var naggingMode by remember(existing) { mutableStateOf(task?.naggingMode ?: TaskEntity.encodeEscalatingMode(350, 750)) }

    val (parsedPin, parsedAlarm) = remember(naggingMode) {
        TaskEntity.parseEscalationPermilles(naggingMode)
    }
    var pinPercent by remember(naggingMode) { mutableStateOf((parsedPin / 10).coerceIn(5, 90)) }
    var alarmPercent by remember(naggingMode) { mutableStateOf((parsedAlarm / 10).coerceIn(pinPercent + 5, 95)) }

    var subtasks by remember(existing) { 
        mutableStateOf(existing?.subtasks?.map { it.title } ?: emptyList()) 
    }
    var newSubtaskText by remember { mutableStateOf("") }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (task == null) "New Task" else "Edit Task",
                style = MaterialTheme.typography.titleLarge
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Close")
            }
        }

        // Card 1: Details & List
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Task Information", style = MaterialTheme.typography.titleMedium)

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task Title *") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes & Details") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
            }
        }

        // Card 2: Priority & Category
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Priority", style = MaterialTheme.typography.titleMedium)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TaskPriority.values().forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.name) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Card 3: Nagging & Escalation Timeline Slider
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Escalating Nagging Mode", style = MaterialTheme.typography.titleMedium)
                        Text("Progressive alerts: Normal -> Pinned -> Alarm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = isNagging,
                        onCheckedChange = { isNagging = it }
                    )
                }

                if (isNagging) {
                    HorizontalDivider()
                    Text("Escalation Windows & Timeline", style = MaterialTheme.typography.bodyMedium)
                    Text("Drag the two nodes to configure when notifications transition from ignorable to pinned, then to full alarms.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    EscalationTimelineSlider(
                        pinPercent = pinPercent,
                        alarmPercent = alarmPercent,
                        totalNags = 10,
                        onThresholdsChanged = { newPin: Int, newAlarm: Int ->
                            pinPercent = newPin
                            alarmPercent = newAlarm
                            naggingMode = TaskEntity.encodeEscalatingMode(newPin * 10, newAlarm * 10)
                        }
                    )
                }
            }
        }

        // Card 4: Subtasks
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Subtasks (${subtasks.size})", style = MaterialTheme.typography.titleMedium)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newSubtaskText,
                        onValueChange = { newSubtaskText = it },
                        label = { Text("Add subtask") },
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        singleLine = true
                    )
                    Button(
                        onClick = {
                            if (newSubtaskText.isNotBlank()) {
                                subtasks = subtasks + newSubtaskText.trim()
                                newSubtaskText = ""
                            }
                        },
                        enabled = newSubtaskText.isNotBlank()
                    ) {
                        Text("Add")
                    }
                }

                subtasks.forEachIndexed { index, sub ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("- $sub", style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = {
                            subtasks = subtasks.filterIndexed { i, _ -> i != index }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove subtask", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        // Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (task != null) {
                OutlinedButton(
                    onClick = { onDelete(task.id) },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Delete")
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            Row {
                if (task != null) {
                    TextButton(onClick = { onTestAlarm(task.id) }) {
                        Text("Test Alarm")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Button(
                    onClick = {
                        val baseTask = task ?: TaskEntity(
                            listId = selectedListId,
                            title = title.trim(),
                            dueTimeMillis = System.currentTimeMillis() + 3600000L // 1 hour default
                        )
                        val updated = baseTask.copy(
                            title = title.trim(),
                            notes = notes.trim(),
                            listId = selectedListId,
                            priorityLevel = priority.level,
                            isNagging = isNagging,
                            naggingMode = if (isNagging) naggingMode else TaskEntity.NAG_MODE_FIXED,
                            updatedAt = System.currentTimeMillis()
                        )
                        val subEntities = subtasks.mapIndexed { i, stTitle ->
                            SubtaskEntity(
                                taskId = updated.id,
                                title = stTitle,
                                sortOrder = i
                            )
                        }
                        onSave(updated, subEntities)
                    },
                    enabled = title.isNotBlank()
                ) {
                    Text(if (task == null) "Create Task" else "Save Changes")
                }
            }
        }
    }
}
