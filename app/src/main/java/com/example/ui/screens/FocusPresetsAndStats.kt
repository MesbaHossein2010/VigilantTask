package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Topic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.FocusMode
import com.example.data.local.FocusPresetEntity
import com.example.data.local.FocusSessionRecordEntity
import com.example.data.local.FocusSessionState
import com.example.data.local.UnlockChallengeType
import com.example.focus.FocusAnalyticsHelper
import com.example.focus.FocusStatsRange
import com.example.focus.FocusTopicBreakdown
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val FocusPresetPalette = listOf(
    0xFF0E7C7BL, // Teal
    0xFFD94E28L, // Terracotta
    0xFF3A5BA0L, // Cobalt
    0xFFB45309L, // Amber
    0xFF6D28D9L, // Violet
    0xFFBE185DL, // Berry
)

@Composable
internal fun FocusPresetsSection(
    presets: List<FocusPresetEntity>,
    selectedPresetId: Long?,
    onApplyPreset: (FocusPresetEntity) -> Unit,
    onQuickStartPreset: (FocusPresetEntity) -> Unit,
    onCreateNewPreset: () -> Unit,
    onEditPreset: (FocusPresetEntity) -> Unit,
    onUpdateSelectedPreset: (FocusPresetEntity) -> Unit,
) {
    val activePreset = remember(presets, selectedPresetId) {
        selectedPresetId?.let { id -> presets.firstOrNull { it.id == id } }
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = 14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "CUSTOM PRESETS",
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                FilledTonalButton(
                    onClick = onCreateNewPreset,
                    shape = RoundedCornerShape(99.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("focus_save_preset_button"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Save Current", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (presets.isEmpty()) {
                Text(
                    text = "Save your current timer, blocked apps & unlock challenge as a preset (e.g. \"Study Math\") so you or Vigil AI can trigger it anytime and track hours per topic.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(presets, key = { it.id }) { preset ->
                        val isSelected = preset.id == selectedPresetId
                        val accent = Color(preset.colorHex)
                        FocusPresetCard(
                            preset = preset,
                            accent = accent,
                            isSelected = isSelected,
                            onApply = { onApplyPreset(preset) },
                            onStart = { onQuickStartPreset(preset) },
                            onEdit = { onEditPreset(preset) },
                        )
                    }
                }
            }

            if (activePreset != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Loaded: ${activePreset.name}",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { onUpdateSelectedPreset(activePreset) },
                        modifier = Modifier.testTag("focus_update_active_preset_button"),
                    ) {
                        Text("Update Preset")
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusPresetCard(
    preset: FocusPresetEntity,
    accent: Color,
    isSelected: Boolean,
    onApply: () -> Unit,
    onStart: () -> Unit,
    onEdit: () -> Unit,
) {
    val challengeShort = when (preset.challengeType) {
        UnlockChallengeType.WALK_STEPS -> "${preset.stepTarget} steps"
        UnlockChallengeType.OUTDOOR_PHOTO -> "${preset.photoCountTarget} photo${if (preset.photoCountTarget == 1) "" else "s"}"
        UnlockChallengeType.MATH_GAUNTLET -> "${preset.mathProblemCount} math"
        UnlockChallengeType.TYPING_PLEDGE -> "${preset.pledgeSentenceCount}-line pledge"
    }
    val modeShort = if (preset.focusMode == FocusMode.STRICT_LOCKDOWN) {
        "Lockdown"
    } else {
        "${preset.blockedPackagesSet.size} apps"
    }

    Surface(
        onClick = onApply,
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (isSelected) 1.5.dp else 1.dp,
            if (isSelected) accent else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .width(214.dp)
            .testTag("focus_preset_card_${preset.id}"),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("focus_preset_edit_${preset.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit preset ${preset.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${FocusAnalyticsHelper.formatMinutes(preset.durationMinutes)} · $modeShort",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = challengeShort,
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                FilledTonalIconButton(
                    onClick = onStart,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = accent,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.testTag("focus_preset_start_${preset.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Start ${preset.name}",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun FocusPresetEditorDialog(
    initialName: String,
    initialColorHex: Long,
    currentConfig: FocusSessionState,
    existingPreset: FocusPresetEntity?,
    onSave: (name: String, colorHex: Long) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by remember(existingPreset?.id, initialName) { mutableStateOf(initialName) }
    var colorHex by remember(existingPreset?.id, initialColorHex) { mutableLongStateOf(initialColorHex) }

    val summaryLine = buildString {
        append(FocusAnalyticsHelper.formatMinutes(currentConfig.durationMinutes))
        append(" · ")
        append(
            if (currentConfig.focusMode == FocusMode.STRICT_LOCKDOWN) "Full Lockdown"
            else "${currentConfig.blockedPackages.size} blocked app${if (currentConfig.blockedPackages.size == 1) "" else "s"}"
        )
        append(" · ")
        append(
            when (currentConfig.challengeType) {
                UnlockChallengeType.WALK_STEPS -> "${currentConfig.stepTarget} steps"
                UnlockChallengeType.OUTDOOR_PHOTO -> "${currentConfig.photoCountTarget} photos"
                UnlockChallengeType.MATH_GAUNTLET -> "${currentConfig.mathProblemCount} ${currentConfig.mathDifficulty.label} math"
                UnlockChallengeType.TYPING_PLEDGE -> "${currentConfig.pledgeSentenceCount}-sentence pledge"
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existingPreset == null) "Save Focus Preset" else "Edit Preset",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Preset name") },
                    placeholder = { Text("e.g. Study Math") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("focus_preset_name_input"),
                )

                Text(
                    text = "Color tag",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FocusPresetPalette.forEach { hex ->
                        val selected = colorHex == hex
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .then(
                                    if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    else Modifier
                                )
                                .clickable { colorHex = hex },
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Selected color",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (existingPreset == null) {
                            "Saves current setup: $summaryLine"
                        } else {
                            "Updating saves your current setup: $summaryLine"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                if (existingPreset != null && onDelete != null) {
                    OutlinedButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("focus_preset_delete_button"),
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Delete Preset")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                enabled = name.trim().isNotEmpty(),
                onClick = { onSave(name.trim(), colorHex) },
                modifier = Modifier.testTag("focus_preset_confirm_save"),
            ) {
                Text(if (existingPreset == null) "Save" else "Save Changes")
            }
        },
    )
}

@Composable
internal fun FocusStatsTabContent(
    records: List<FocusSessionRecordEntity>,
    presets: List<FocusPresetEntity>,
    onStartFocusClick: () -> Unit,
) {
    var selectedRange by remember { mutableStateOf(FocusStatsRange.TODAY) }
    val summary = remember(records, presets, selectedRange) {
        FocusAnalyticsHelper.summarize(records, presets, selectedRange)
    }
    val semantic = VigilThemeTokens.colors
    val timeFmt = remember { SimpleDateFormat("EEE, MMM d · h:mm a", Locale.getDefault()) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Range selector: Today | This Week | This Month
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FocusStatsRange.entries.forEach { range ->
                val selected = selectedRange == range
                Surface(
                    onClick = { selectedRange = range },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("focus_stats_range_${range.name.lowercase()}"),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                        Text(
                            text = range.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // KPI Summary Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FocusCompactStat(
                icon = Icons.Rounded.Schedule,
                value = FocusAnalyticsHelper.formatMinutes(summary.totalMinutes),
                label = "Focused",
                modifier = Modifier.weight(1f),
            )
            FocusCompactStat(
                icon = Icons.Rounded.CheckCircle,
                value = "${summary.completedSessions}",
                label = "Completed",
                modifier = Modifier.weight(1f),
            )
            FocusCompactStat(
                icon = Icons.Rounded.Topic,
                value = "${summary.breakdown.size}",
                label = "Topics",
                modifier = Modifier.weight(1f),
            )
        }

        // Topic / Preset Breakdown
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BarChart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "BY TOPIC · ${selectedRange.label.uppercase(Locale.US)}",
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (summary.breakdown.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "No focus time logged ${selectedRange.label.lowercase(Locale.US)} yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(
                            onClick = onStartFocusClick,
                            shape = RoundedCornerShape(99.dp),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start a Session")
                        }
                    }
                } else {
                    val maxMinutes = summary.breakdown.maxOf { it.totalMinutes }.coerceAtLeast(1)
                    summary.breakdown.forEach { topic ->
                        TopicBreakdownRow(topic = topic, maxMinutes = maxMinutes)
                    }
                }
            }
        }

        // Session History Log
        if (summary.sessions.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "SESSION LOG (${summary.sessions.size})",
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    val shownSessions = summary.sessions.take(25)
                    shownSessions.forEachIndexed { idx, rec ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rec.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = timeFmt.format(Date(rec.startedAtMillis)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = FocusAnalyticsHelper.formatMinutes(rec.durationMinutes),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (rec.completedNaturally) {
                                        semantic.success.copy(alpha = 0.14f)
                                    } else {
                                        semantic.high.copy(alpha = 0.14f)
                                    },
                                ) {
                                    Text(
                                        text = if (rec.completedNaturally) "DONE" else "EARLY",
                                        style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold),
                                        color = if (rec.completedNaturally) semantic.success else semantic.high,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicBreakdownRow(
    topic: FocusTopicBreakdown,
    maxMinutes: Int,
) {
    val barColor = Color(topic.colorHex)
    val fraction by animateFloatAsState(
        targetValue = (topic.totalMinutes.toFloat() / maxMinutes.toFloat()).coerceIn(0.04f, 1f),
        animationSpec = tween(420),
        label = "topic_bar_${topic.key}",
    )

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(barColor),
            )
            Text(
                text = topic.label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${FocusAnalyticsHelper.formatMinutes(topic.totalMinutes)} · ${topic.sessionCount}×",
                style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(99.dp))
                    .background(barColor),
            )
        }
    }
}
