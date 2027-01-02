package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.DeliveryMode
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskWithDetails
import com.example.ui.theme.ListColorPalette
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListsScreen(
    lists: List<TaskListEntity>,
    allTasks: List<TaskWithDetails>,
    onOpenList: (Long) -> Unit,
    onSaveList: (name: String, colorHex: Long, existing: TaskListEntity?) -> Unit,
    onDeleteList: (TaskListEntity, Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = VigilThemeTokens.colors
    var editingList by remember { mutableStateOf<TaskListEntity?>(null) }
    var listPendingDelete by remember { mutableStateOf<TaskListEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val activeCountsByListId = remember(allTasks) {
        val activeMap = HashMap<Long, Int>()
        val alarmMap = HashMap<Long, Int>()
        val totalMap = HashMap<Long, Int>()
        allTasks.forEach { details ->
            val t = details.task
            totalMap[t.listId] = (totalMap[t.listId] ?: 0) + 1
            if (!t.isCompleted) {
                activeMap[t.listId] = (activeMap[t.listId] ?: 0) + 1
                if (t.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) {
                    alarmMap[t.listId] = (alarmMap[t.listId] ?: 0) + 1
                }
            }
        }
        Triple(activeMap, alarmMap, totalMap)
    }
    val activeMap = activeCountsByListId.first
    val alarmMap = activeCountsByListId.second
    val totalMap = activeCountsByListId.third

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ORGANIZATION",
                    style = MonoTimeStyle,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = "Your Lists",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Button(
                onClick = {
                    editingList = null
                    showCreateDialog = true
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("create_list_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("New List")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(lists, key = { it.id }) { list ->
                val activeCount = activeMap[list.id] ?: 0
                val alarmCount = alarmMap[list.id] ?: 0
                val accent = Color(list.colorHex)

                Surface(
                    onClick = { onOpenList(list.id) },
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(accent.copy(alpha = 0.16f))
                                .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(24.dp),
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = list.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "$activeCount active",
                                    style = MonoTimeStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (alarmCount > 0) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Alarm,
                                            contentDescription = null,
                                            tint = semantic.critical,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = "$alarmCount alarm${if (alarmCount > 1) "s" else ""}",
                                            style = MonoTimeStyle,
                                            color = semantic.critical,
                                        )
                                    }
                                }
                            }
                        }

                        IconButton(onClick = {
                            editingList = list
                            showCreateDialog = true
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit list",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (lists.size > 1) {
                            IconButton(
                                onClick = {
                                    val taskCount = totalMap[list.id] ?: 0
                                    if (taskCount == 0) {
                                        onDeleteList(list, null)
                                    } else {
                                        listPendingDelete = list
                                    }
                                },
                                modifier = Modifier.testTag("delete_list_button_${list.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete list",
                                    tint = semantic.critical,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        ListEditorDialog(
            existing = editingList,
            onSave = { name, color ->
                onSaveList(name, color, editingList)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    listPendingDelete?.let { pending ->
        val totalTasksInList = allTasks.count { it.task.listId == pending.id }
        val otherLists = lists.filter { it.id != pending.id }
        var selectedDestinationId by remember(pending.id) {
            mutableLongStateOf(otherLists.firstOrNull()?.id ?: -1L)
        }
        val selectedTarget = otherLists.firstOrNull { it.id == selectedDestinationId } ?: otherLists.firstOrNull()

        AlertDialog(
            onDismissRequest = { listPendingDelete = null },
            title = { Text("Delete \"${pending.name}\"?") },
            text = {
                val taskWord = if (totalTasksInList == 1) "task" else "tasks"
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = if (selectedTarget != null) {
                            "This list contains $totalTasksInList $taskWord. Move them to another list or delete them with it?"
                        } else {
                            "This list contains $totalTasksInList $taskWord. Delete them with the list?"
                        },
                    )
                    if (otherLists.size > 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Move tasks to:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                otherLists.forEach { target ->
                                    FilterChip(
                                        selected = target.id == selectedTarget?.id,
                                        onClick = { selectedDestinationId = target.id },
                                        label = { Text(target.name) },
                                    )
                                }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (selectedTarget != null) {
                            Button(
                                onClick = {
                                    onDeleteList(pending, selectedTarget.id)
                                    listPendingDelete = null
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("delete_list_move_tasks_button"),
                            ) {
                                Text("Move to \"${selectedTarget.name}\" & Delete")
                            }
                        }
                        TextButton(
                            onClick = {
                                onDeleteList(pending, null)
                                listPendingDelete = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("delete_list_all_button"),
                        ) {
                            Text("Delete List & All Tasks", color = semantic.critical)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { listPendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListEditorDialog(
    existing: TaskListEntity?,
    onSave: (String, Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var colorHex by remember { mutableLongStateOf(existing?.colorHex ?: ListColorPalette.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Create List" else "Edit List") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("List name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Accent color", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ListColorPalette.forEach { hex ->
                        val selected = colorHex == hex
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clickable { colorHex = hex },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (selected) 3.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), colorHex) },
                enabled = name.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
