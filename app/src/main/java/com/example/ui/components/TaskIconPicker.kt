package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.TaskIconCatalog
import com.example.data.local.TaskIconGroup
import com.example.ui.theme.MonoTimeStyle

/**
 * Compact expandable Icon & Color picker for Tasks, Reminders, and Nagging Tasks.
 * Shows the curated primary set first (Reminder icons for Reminders, Task icons for Tasks),
 * with quick access to the other set, preset color swatches, and the full HSV color picker.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskIconAndColorSection(
    selectedIconKey: String,
    selectedColorHex: Long?,
    isReminder: Boolean,
    fallbackColor: Color,
    onIconSelected: (String) -> Unit,
    onColorSelected: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var showFullColorPicker by remember { mutableStateOf(false) }
    var showAllGroups by remember { mutableStateOf(false) }

    val selectedOption = remember(selectedIconKey) { TaskIconCatalog.byKey(selectedIconKey) }
    val activeColor = remember(selectedColorHex, selectedOption, fallbackColor) {
        when {
            selectedColorHex != null -> Color(selectedColorHex)
            selectedOption != null -> Color(selectedOption.suggestedColorHex)
            else -> fallbackColor
        }
    }
    val primaryGroup = if (isReminder) TaskIconGroup.REMINDER else TaskIconGroup.TASK
    val displayedIcons = remember(primaryGroup, showAllGroups) {
        val primary = if (primaryGroup == TaskIconGroup.REMINDER) TaskIconCatalog.reminderIcons else TaskIconCatalog.taskIcons
        val secondary = if (primaryGroup == TaskIconGroup.REMINDER) TaskIconCatalog.taskIcons else TaskIconCatalog.reminderIcons
        if (showAllGroups) primary + secondary else primary
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        EditorSectionHeader("Icon & Color")
        Surface(
            onClick = { expanded = !expanded },
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(
                width = 1.dp,
                color = if (selectedOption != null || selectedColorHex != null) {
                    activeColor.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("task_icon_picker_toggle"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(if (isReminder) RoundedCornerShape(12.dp) else CircleShape)
                        .background(activeColor.copy(alpha = 0.16f))
                        .border(1.5.dp, activeColor.copy(alpha = 0.7f), if (isReminder) RoundedCornerShape(12.dp) else CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = selectedOption?.icon ?: if (isReminder) Icons.Rounded.Notifications else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = activeColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedOption?.label ?: if (isReminder) "Default Bell Icon" else "Auto (Priority badge)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            selectedColorHex != null -> "Custom color ${formatColorHex(selectedColorHex)} · shown on Timeline"
                            selectedOption != null -> "Shown on card & circular Day Timeline"
                            else -> "Tap to pick an icon & color for the Timeline"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Hide icon picker" else "Show icon picker",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (isReminder) "Reminder Icons" else "Task Icons",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (selectedIconKey.isNotBlank() || selectedColorHex != null) {
                                TextButton(
                                    onClick = {
                                        onIconSelected("")
                                        onColorSelected(null)
                                    },
                                    modifier = Modifier.testTag("task_icon_reset"),
                                ) {
                                    Text("Reset", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            TextButton(
                                onClick = { showAllGroups = !showAllGroups },
                                modifier = Modifier.testTag("task_icon_toggle_all"),
                            ) {
                                Text(
                                    text = if (showAllGroups) "Less" else "Show all",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        displayedIcons.forEach { option ->
                            val isSelected = selectedIconKey == option.key
                            val chipTint = if (isSelected) activeColor else MaterialTheme.colorScheme.onSurfaceVariant
                            Surface(
                                onClick = {
                                    if (isSelected) {
                                        onIconSelected("")
                                    } else {
                                        onIconSelected(option.key)
                                        if (selectedColorHex == null) {
                                            onColorSelected(option.suggestedColorHex)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) {
                                    activeColor.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) activeColor else MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier
                                    .size(52.dp)
                                    .testTag("icon_opt_${option.key}"),
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = option.icon,
                                        contentDescription = option.label,
                                        tint = chipTint,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = option.label,
                                        style = MonoTimeStyle.copy(fontSize = androidx.compose.ui.unit.TextUnit(8.5f, androidx.compose.ui.unit.TextUnitType.Sp)),
                                        color = chipTint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip,
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Badge Color",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        TextButton(
                            onClick = { showFullColorPicker = !showFullColorPicker },
                            modifier = Modifier.testTag("task_icon_custom_color_toggle"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Colorize,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (showFullColorPicker) "Hide picker" else "Custom")
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        TaskIconCatalog.colorSwatches.forEach { hex ->
                            val selected = selectedColorHex == hex
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { onColorSelected(hex) }
                                    .testTag("icon_color_${formatColorHex(hex).removePrefix("#")}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Black.copy(alpha = 0.14f),
                                            shape = CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected color",
                                            tint = contrastingContentColor(hex),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = showFullColorPicker) {
                        VigilHsvColorPicker(
                            selectedColorHex = selectedColorHex ?: selectedOption?.suggestedColorHex ?: 0xFF0E7C7BL,
                            onColorSelected = { onColorSelected(it) },
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}
