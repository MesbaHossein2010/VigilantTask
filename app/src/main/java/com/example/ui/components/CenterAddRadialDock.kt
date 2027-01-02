package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddTask
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.AppTab
import com.example.ui.theme.VigilThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class AddOption {
    TASK,
    REMINDER,
    NAG,
}

private data class RadialOptionLayout(
    val option: AddOption,
    val label: String,
    val icon: ImageVector,
    val offsetX: Dp,
    val offsetY: Dp,
    val testTag: String,
)

private val radialOptions = listOf(
    RadialOptionLayout(
        option = AddOption.TASK,
        label = "Task",
        icon = Icons.Rounded.AddTask,
        offsetX = (-98).dp,
        offsetY = (-30).dp,
        testTag = "fab_add_task",
    ),
    RadialOptionLayout(
        option = AddOption.REMINDER,
        label = "Reminder",
        icon = Icons.Rounded.Notifications,
        offsetX = 0.dp,
        offsetY = (-84).dp,
        testTag = "fab_add_reminder",
    ),
    RadialOptionLayout(
        option = AddOption.NAG,
        label = "Nag",
        icon = Icons.Rounded.NotificationsActive,
        offsetX = 98.dp,
        offsetY = (-30).dp,
        testTag = "fab_add_nagging_task",
    ),
)

/**
 * Computes which arc option (if any) a drag offset relative to the center `+` button
 * is currently pointing toward.
 */
fun hitTestAddOption(
    dragFromCenterPx: Offset,
    densityScale: Float,
): AddOption? {
    val xDp = dragFromCenterPx.x / densityScale
    val yDp = dragFromCenterPx.y / densityScale
    // Ignore tiny jitter or drags downward back inside the bottom bar
    if (yDp > -24f) return null

    val targets = listOf(
        Triple(AddOption.TASK, -98f, -104f),
        Triple(AddOption.REMINDER, 0f, -158f),
        Triple(AddOption.NAG, 98f, -104f),
    )
    var best: AddOption? = null
    var bestDist = Float.MAX_VALUE
    for ((opt, tx, ty) in targets) {
        val d = hypot(xDp - tx, yDp - ty)
        if (d < bestDist) {
            bestDist = d
            best = opt
        }
    }
    if (bestDist <= 78f) return best

    // Fallback sector selection when finger slides cleanly upward past the arc ring
    return if (hypot(xDp, yDp) >= 56f && yDp <= -46f) {
        when {
            xDp < -38f -> AddOption.TASK
            xDp > 38f -> AddOption.NAG
            else -> AddOption.REMINDER
        }
    } else null
}

/**
 * Compact 4-tab bottom navigation bar with a YouTube-Shorts-inspired center `+` button.
 * Supports both:
 * - Single tap on `+` to toggle the 3-option arc menu (Task / Reminder / Nag).
 * - Press & hold (or drag upward) on `+` to slide directly onto an option and release.
 */
@Composable
fun CenterAddBottomBar(
    selectedTab: AppTab,
    isMenuOpen: Boolean,
    onSelectTab: (AppTab) -> Unit,
    tabIconProvider: (AppTab, Boolean) -> ImageVector,
    onToggleMenu: () -> Unit,
    onSlideStart: () -> Unit,
    onSlideDrag: (Offset) -> Unit,
    onSlideRelease: () -> Unit,
    onSlideCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val currentMenuOpen by rememberUpdatedState(isMenuOpen)
    val currentOnToggle by rememberUpdatedState(onToggleMenu)
    val currentOnSlideStart by rememberUpdatedState(onSlideStart)
    val currentOnSlideDrag by rememberUpdatedState(onSlideDrag)
    val currentOnSlideRelease by rememberUpdatedState(onSlideRelease)
    val currentOnSlideCancel by rememberUpdatedState(onSlideCancel)

    val plusRotation by animateFloatAsState(
        targetValue = if (isMenuOpen) 45f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "center_add_plus_rotation",
    )
    val plusScale by animateFloatAsState(
        targetValue = if (isMenuOpen) 1.06f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "center_add_plus_scale",
    )

    val leftTabs = remember { listOf(AppTab.TASKS, AppTab.LISTS) }
    val rightTabs = remember { listOf(AppTab.FOCUS, AppTab.SETTINGS) }

    Surface(
        color = colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
            HorizontalDivider(
                thickness = 0.75.dp,
                color = colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leftTabs.forEach { tab ->
                    val isSelected = selectedTab == tab
                    BottomBarTabItem(
                        tab = tab,
                        selected = isSelected,
                        icon = tabIconProvider(tab, isSelected),
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Center YouTube-Shorts-inspired `+` create button
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(68.dp)
                        .height(64.dp)
                        .semantics {
                            contentDescription = if (isMenuOpen) {
                                "Close quick add menu"
                            } else {
                                "Add task, reminder, or nagging task. Tap or hold and slide."
                            }
                        }
                        .testTag("center_add_button")
                        .pointerInput(Unit) {
                            val dragActivatePx = with(density) { 14.dp.toPx() }
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val centerPx = Offset(size.width / 2f, size.height / 2f)
                                val downPos = down.position
                                var slideMode = false
                                var finished = false

                                val holdJob = scope.launch {
                                    delay(175L)
                                    if (!finished && !slideMode) {
                                        slideMode = true
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        currentOnSlideStart()
                                    }
                                }

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                        if (change == null) {
                                            finished = true
                                            holdJob.cancel()
                                            if (slideMode) currentOnSlideCancel()
                                            break
                                        }
                                        if (!change.pressed) {
                                            finished = true
                                            holdJob.cancel()
                                            if (slideMode) {
                                                currentOnSlideRelease()
                                            } else {
                                                currentOnToggle()
                                            }
                                            break
                                        }
                                        val moved = (change.position - downPos).getDistance()
                                        if (!slideMode && moved > dragActivatePx) {
                                            slideMode = true
                                            holdJob.cancel()
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            currentOnSlideStart()
                                        }
                                        if (slideMode) {
                                            change.consume()
                                            currentOnSlideDrag(change.position - centerPx)
                                        }
                                    }
                                } finally {
                                    finished = true
                                    holdJob.cancel()
                                }
                            }
                        },
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isMenuOpen) colorScheme.onSurface else colorScheme.primary,
                        shadowElevation = if (isMenuOpen) 8.dp else 4.dp,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isMenuOpen) {
                                colorScheme.onSurface.copy(alpha = 0.2f)
                            } else {
                                colorScheme.primary.copy(alpha = 0.35f)
                            },
                        ),
                        modifier = Modifier
                            .size(50.dp)
                            .scale(plusScale),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = if (isMenuOpen) colorScheme.surface else colorScheme.onPrimary,
                                modifier = Modifier
                                    .size(28.dp)
                                    .rotate(plusRotation),
                            )
                        }
                    }
                }

                rightTabs.forEach { tab ->
                    val isSelected = selectedTab == tab
                    BottomBarTabItem(
                        tab = tab,
                        selected = isSelected,
                        icon = tabIconProvider(tab, isSelected),
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomBarTabItem(
    tab: AppTab,
    selected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val tint = if (selected) colorScheme.onSurface else colorScheme.onSurfaceVariant
    val pillBg = if (selected) colorScheme.primaryContainer else Color.Transparent

    Column(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                role = Role.Tab,
                onClickLabel = tab.label,
                onClick = onClick,
            )
            .semantics {
                this.selected = selected
                contentDescription = tab.label
            }
            .testTag("nav_bar_${tab.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(pillBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) colorScheme.onPrimaryContainer else tint,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 11.sp,
            ),
            color = tint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/**
 * Full-screen overlay rendering the soft scrim + 3-option fanned arc menu right above
 * the center `+` button. Supports tapping any pill or releasing a hold-and-slide gesture.
 */
@Composable
fun CenterAddOverlay(
    isOpen: Boolean,
    isSlideMode: Boolean,
    hoveredOption: AddOption?,
    onSelect: (AddOption) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = isOpen) { onDismiss() }

    val colorScheme = MaterialTheme.colorScheme
    val semantic = VigilThemeTokens.colors
    val density = LocalDensity.current
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val anchorBottomDp = navBottomDp + 86.dp

    val fanProgress by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        animationSpec = if (isOpen) {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        } else {
            tween(durationMillis = 150)
        },
        label = "center_add_fan_progress",
    )

    if (!isOpen && fanProgress <= 0.01f) return

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = navBottomDp + 68.dp)
            .background(Color.Black.copy(alpha = 0.36f * fanProgress.coerceIn(0f, 1f)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .testTag("center_add_overlay"),
    ) {
        // Subtle slide hint pill when user long-pressed `+`
        AnimatedVisibility(
            visible = isOpen && isSlideMode,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(100)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 178.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                tonalElevation = 4.dp,
            ) {
                Text(
                    text = when (hoveredOption) {
                        AddOption.TASK -> "Release for Task"
                        AddOption.REMINDER -> "Release for Reminder"
                        AddOption.NAG -> "Release for Nagging Task"
                        null -> "Slide to choose · Release"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }

        // Fanned arc options anchored right above the bottom bar center
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            radialOptions.forEach { layout ->
                val isHovered = hoveredOption == layout.option
                val hoverScale by animateFloatAsState(
                    targetValue = when {
                        isHovered -> 1.18f
                        hoveredOption != null -> 0.92f
                        else -> 1f
                    },
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "radial_opt_scale_${layout.option.name}",
                )
                val bgColor = when (layout.option) {
                    AddOption.TASK -> colorScheme.secondary
                    AddOption.REMINDER -> colorScheme.tertiary
                    AddOption.NAG -> semantic.critical
                }
                val fgColor = when (layout.option) {
                    AddOption.TASK -> colorScheme.onSecondary
                    AddOption.REMINDER -> colorScheme.onTertiary
                    AddOption.NAG -> Color.White
                }

                val targetX = with(density) { layout.offsetX.toPx() } * fanProgress
                val targetY = with(density) { layout.offsetY.toPx() } * fanProgress

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .offset { IntOffset(targetX.roundToInt(), targetY.roundToInt()) }
                        .alpha(fanProgress.coerceIn(0f, 1f))
                        .scale(fanProgress.coerceIn(0.4f, 1.1f) * hoverScale),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = bgColor,
                        shadowElevation = if (isHovered) 12.dp else 6.dp,
                        modifier = Modifier
                            .size(58.dp)
                            .then(
                                if (isHovered) {
                                    Modifier.border(
                                        width = 2.5.dp,
                                        color = Color.White,
                                        shape = CircleShape,
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .clip(CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "New ${layout.label}",
                                onClick = { onSelect(layout.option) },
                            )
                            .semantics { contentDescription = "New ${layout.label}" }
                            .testTag(layout.testTag),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = layout.icon,
                                contentDescription = null,
                                tint = fgColor,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = if (isHovered) colorScheme.onSurface else colorScheme.surface.copy(alpha = 0.94f),
                        shadowElevation = if (isHovered) 6.dp else 2.dp,
                    ) {
                        Text(
                            text = layout.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                            ),
                            color = if (isHovered) colorScheme.surface else colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
    }
}
