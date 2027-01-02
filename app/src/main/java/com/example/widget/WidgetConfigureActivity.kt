package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.VigilApplication
import com.example.data.local.TaskListEntity
import com.example.data.local.ThemeMode
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class WidgetConfigureActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setResult(RESULT_CANCELED)
        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val app = application as VigilApplication
        val initialConfig = WidgetConfigStore.load(this, appWidgetId)

        setContent {
            val settings by app.settingsRepository.settingsFlow.collectAsStateWithLifecycle(
                initialValue = com.example.data.local.AlarmSettings()
            )
            val lists by app.repository.allLists.collectAsStateWithLifecycle(initialValue = emptyList())
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            VigilTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor,
                appPalette = settings.appPalette,
            ) {
                WidgetConfigureScreen(
                    initialConfig = initialConfig,
                    lists = lists,
                    onSave = { config ->
                        WidgetConfigStore.save(this, config)
                        lifecycleScope.launch {
                            WidgetUpdater.updateSingleWidget(this@WidgetConfigureActivity, appWidgetId)
                            val resultValue = Intent().apply {
                                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                            }
                            setResult(RESULT_OK, resultValue)
                            finish()
                        }
                    },
                    onCancel = { finish() },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WidgetConfigureScreen(
    initialConfig: WidgetConfig,
    lists: List<TaskListEntity>,
    onSave: (WidgetConfig) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    var config by remember { mutableStateOf(initialConfig) }
    val previewPalette = remember(config) { WidgetPaletteResolver.resolve(context, config) }
    val previewTimelineBitmap = remember(config.displayMode, previewPalette) {
        if (config.displayMode == WidgetDisplayMode.TASKS_ONLY) null
        else DayTimelineBitmapRenderer.render(
            context = context,
            tasks = emptyList(),
            palette = previewPalette,
            sizeDp = 148,
        ).asImageBitmap()
    }

    val selectedListNames = if (config.selectedListIds.isEmpty()) {
        "All Lists"
    } else {
        lists.filter { config.selectedListIds.contains(it.id) }.joinToString(", ") { it.name }
            .ifBlank { "All Lists" }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onCancel) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("WIDGET STUDIO", style = MonoTimeStyle, color = MaterialTheme.colorScheme.secondary)
                    Text("Customize Widget", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onSave(config) },
                    shape = RoundedCornerShape(99.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Live Preview over a subtle wallpaper-like gradient so opacity is unmistakably visible
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF2B4162), Color(0xFF12100E), Color(0xFF5C3D2E))
                        )
                    )
                    .padding(18.dp),
            ) {
                val density = LocalDensity.current
                val previewShape = remember(config.cornerShape, config.cornerRadiusDp, density) {
                    widgetComposeShape(
                        shape = config.cornerShape,
                        radiusPx = with(density) { config.cornerRadiusDp.dp.toPx() },
                    )
                }
                val safePadDp = remember(config.cornerShape, config.cornerRadiusDp) {
                    WidgetPaletteResolver.computeSafeInnerPaddingDp(config).dp
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(previewShape)
                        .background(Color(previewPalette.bgWithAlpha))
                        .border(1.dp, Color(previewPalette.borderWithAlpha), previewShape)
                        .padding(safePadDp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (config.showHeader) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = (config.customTitle.trim().takeIf { it.isNotEmpty() }
                                            ?: if (config.showOnlyAlarms) "ALARMS · $selectedListNames" else "VIGIL · $selectedListNames").uppercase(),
                                        color = Color(previewPalette.accent),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Live preview · ${config.opacityPercent}%",
                                        color = Color(previewPalette.textPrimary),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(previewPalette.accent)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        if (previewTimelineBitmap != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    bitmap = previewTimelineBitmap,
                                    contentDescription = "24-hour circular timeline preview",
                                    modifier = Modifier.size(if (config.displayMode == WidgetDisplayMode.TIMELINE_ONLY) 168.dp else 132.dp),
                                )
                            }
                        }

                        if (config.displayMode != WidgetDisplayMode.TIMELINE_ONLY) {
                            // Preview task card
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(previewPalette.cardBgWithAlpha))
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    if (config.showListTag) {
                                        Text("WORK · HIGH", color = Color(previewPalette.accent), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        "Sample Priority Task",
                                        color = Color(previewPalette.textPrimary),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (config.showNotes) {
                                        Text(
                                            "Shown automatically when widget is expanded larger.",
                                            color = Color(previewPalette.textSecondary),
                                            fontSize = 10.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        buildString {
                                            append("Today · 8:00 AM")
                                            if (config.showSubtaskCount) append(" · 1/3 steps")
                                        },
                                        color = Color(previewPalette.textSecondary),
                                        fontSize = 10.sp,
                                    )
                                    if (config.showPreReminders || config.showSoundBadge) {
                                        Text(
                                            listOfNotNull(
                                                if (config.showPreReminders) "Pre: 30m, 15m" else null,
                                                if (config.showSoundBadge) "Siren Pulse" else null,
                                            ).joinToString(" · "),
                                            color = Color(previewPalette.success),
                                            fontSize = 9.5.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Display Mode (Tasks / Timeline / Both)
            ConfigSectionCard("Display Mode") {
                Text(
                    "Show your classic task list, a live 24-hour circular timeline clock, or both stacked together.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WidgetDisplayMode.entries.forEach { mode ->
                        FilterChip(
                            selected = config.displayMode == mode,
                            onClick = { config = config.copy(displayMode = mode) },
                            label = { Text(mode.label) },
                        )
                    }
                }
            }

            // Custom Title
            OutlinedTextField(
                value = config.customTitle,
                onValueChange = { config = config.copy(customTitle = it) },
                label = { Text("Custom widget header (optional)") },
                placeholder = { Text("Leave blank to auto-name from lists") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // List Filter (All, or pick specific lists!)
            ConfigSectionCard("Lists to Display") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = config.selectedListIds.isEmpty(),
                        onClick = { config = config.copy(selectedListIds = emptySet()) },
                        label = { Text("All Lists") },
                    )
                    lists.forEach { list ->
                        val selected = config.selectedListIds.contains(list.id)
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val next = if (selected) config.selectedListIds - list.id else config.selectedListIds + list.id
                                config = config.copy(selectedListIds = next)
                            },
                            leadingIcon = {
                                Box(modifier = Modifier.size(9.dp).background(Color(list.colorHex), CircleShape))
                            },
                            label = { Text(list.name) },
                        )
                    }
                }
                ConfigSwitch(
                    title = "Full-Screen Alarms only",
                    subtitle = "Hide regular and low-priority tasks",
                    checked = config.showOnlyAlarms,
                    onCheckedChange = { config = config.copy(showOnlyAlarms = it) },
                )
            }

            // Colors & Theme Sync
            ConfigSectionCard("Palette & Transparency") {
                ConfigSwitch(
                    title = "Sync with App Theme & Colors",
                    subtitle = "Automatically follows Vigil Light / Dark / Dynamic Color changes",
                    checked = config.followAppTheme,
                    onCheckedChange = { config = config.copy(followAppTheme = it) },
                )

                if (!config.followAppTheme) {
                    Text("Background color", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WidgetPaletteResolver.backgroundPresets.forEach { (hex, label) ->
                            val selected = config.customBgColor == hex
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable { config = config.copy(customBgColor = hex) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .border(
                                            if (selected) 3.dp else 1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                            CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = label,
                                            tint = if (hex == 0xFFFFFFFF.toInt() || hex == 0xFFF6F4EF.toInt()) Color.Black else Color.White,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text("Accent color", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WidgetPaletteResolver.accentPresets.forEach { (hex, label) ->
                            val selected = config.customAccentColor == hex
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable { config = config.copy(customAccentColor = hex) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .border(
                                            if (selected) 3.dp else 0.dp,
                                            if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(Icons.Rounded.Check, contentDescription = label, tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Background opacity", style = MaterialTheme.typography.titleSmall)
                    Text("${config.opacityPercent}%", style = MonoTimeStyle, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = config.opacityPercent.toFloat(),
                    onValueChange = { config = config.copy(opacityPercent = it.roundToInt().coerceIn(0, 100)) },
                    valueRange = 0f..100f,
                )
            }

            // Corner Shape & Safe Radius
            ConfigSectionCard("Corner Shape & Cut") {
                Text(
                    "Pick smooth, beveled, notched, or sharp corners. Inner padding adjusts automatically so header text never clips outside the shape.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WidgetCornerShape.entries.forEach { shape ->
                        FilterChip(
                            selected = config.cornerShape == shape,
                            onClick = { config = config.copy(cornerShape = shape) },
                            label = { Text(shape.label) },
                        )
                    }
                }
                if (config.cornerShape != WidgetCornerShape.SQUARE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            if (config.cornerShape == WidgetCornerShape.ROUNDED) "Corner radius" else "Cut size",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text("${config.cornerRadiusDp} dp", style = MonoTimeStyle, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = config.cornerRadiusDp.toFloat(),
                        onValueChange = { config = config.copy(cornerRadiusDp = it.roundToInt().coerceIn(0, 36)) },
                        valueRange = 0f..36f,
                    )
                }
            }

            // Responsive Data Density Options
            ConfigSectionCard("Data Shown When Resized") {
                Text(
                    "Compact widgets automatically stay minimal; Standard & Expanded widgets display the details toggled below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ConfigSwitch("Show header & quick-add", "Display widget title, count, and + button", config.showHeader) {
                    config = config.copy(showHeader = it)
                }
                ConfigSwitch("Show list & priority label", "Color-coded list name above each task", config.showListTag) {
                    config = config.copy(showListTag = it)
                }
                ConfigSwitch("Show notes preview", "Displayed in expanded widget size", config.showNotes) {
                    config = config.copy(showNotes = it)
                }
                ConfigSwitch("Show pre-reminders", "e.g., Pre: 30m, 15m in expanded size", config.showPreReminders) {
                    config = config.copy(showPreReminders = it)
                }
                ConfigSwitch("Show unique sound label", "Displayed for alarms & custom sounds", config.showSoundBadge) {
                    config = config.copy(showSoundBadge = it)
                }
                ConfigSwitch("Show subtask progress", "e.g., 1/3 steps", config.showSubtaskCount) {
                    config = config.copy(showSubtaskCount = it)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ConfigSectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title.uppercase(), style = MonoTimeStyle, color = MaterialTheme.colorScheme.secondary)
            content()
        }
    }
}

@Composable
private fun ConfigSwitch(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun widgetComposeShape(shape: WidgetCornerShape, radiusPx: Float): Shape {
    if (radiusPx <= 0.5f || shape == WidgetCornerShape.SQUARE) return RectangleShape
    return when (shape) {
        WidgetCornerShape.ROUNDED -> GenericShape { size, _ ->
            val r = radiusPx.coerceIn(0f, minOf(size.width, size.height) * 0.42f)
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    rect = Rect(0f, 0f, size.width, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                )
            )
        }
        WidgetCornerShape.CHAMFER -> GenericShape { size, _ ->
            val c = radiusPx.coerceIn(0f, minOf(size.width, size.height) * 0.42f)
            moveTo(c, 0f)
            lineTo(size.width - c, 0f)
            lineTo(size.width, c)
            lineTo(size.width, size.height - c)
            lineTo(size.width - c, size.height)
            lineTo(c, size.height)
            lineTo(0f, size.height - c)
            lineTo(0f, c)
            close()
        }
        WidgetCornerShape.SCALLOP -> GenericShape { size, _ ->
            val c = radiusPx.coerceIn(0f, minOf(size.width, size.height) * 0.42f)
            moveTo(c, 0f)
            lineTo(size.width - c, 0f)
            arcTo(Rect(size.width - c, -c, size.width + c, c), 180f, -90f, false)
            lineTo(size.width, size.height - c)
            arcTo(Rect(size.width - c, size.height - c, size.width + c, size.height + c), 270f, -90f, false)
            lineTo(c, size.height)
            arcTo(Rect(-c, size.height - c, c, size.height + c), 0f, -90f, false)
            lineTo(0f, c)
            arcTo(Rect(-c, -c, c, c), 90f, -90f, false)
            close()
        }
        WidgetCornerShape.SQUARE -> RectangleShape
    }
}
