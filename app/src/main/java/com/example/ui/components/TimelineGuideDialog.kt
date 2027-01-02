package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens

/**
 * Clean visual guide explaining how Vigil's 24-hour Circular Day Timeline flows,
 * what the inner nagging-window ring represents, why overlapping icons have connector
 * stems, and what every size, shape, and color means — with concrete examples.
 */
@Composable
fun TimelineGuideDialog(
    onDismiss: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = VigilThemeTokens.colors

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp)
                .testTag("timeline_guide_dialog"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "24-HOUR DAY TIMELINE",
                            style = MonoTimeStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = colorScheme.primary,
                        )
                        Text(
                            text = "How the circle works",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("timeline_guide_close"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close guide",
                        )
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 1. Mini diagram explaining clockwise 24h flow
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            MiniClockFlowDiagram(
                                primary = colorScheme.primary,
                                critical = semantic.critical,
                                muted = colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                                nagColor = semantic.high,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Time flows clockwise",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colorScheme.onSurface,
                                )
                                Text(
                                    text = "00 (midnight) is at the top → 06 AM right → 12 PM bottom → 18 (6 PM) left → back to midnight.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Gray = already passed today · Colored arc = time ahead · Red dot = RIGHT NOW.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }

                    // 2. Two rings explained
                    GuideSectionTitle("The two rings")
                    GuideRow(
                        visual = {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .border(3.dp, colorScheme.primary, CircleShape),
                            )
                        },
                        title = "Outer ring — Your 24-hour day",
                        body = "Holds your scheduled Tasks, Reminders, and tiny pre-reminder beads at their exact clock times.",
                    )
                    GuideRow(
                        visual = {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .border(2.5.dp, semantic.high.copy(alpha = 0.65f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .border(1.5.dp, colorScheme.outlineVariant, CircleShape),
                                )
                            }
                        },
                        title = "Inner ring — Nagging windows",
                        body = "Only appears on days with a Nagging task. Shaded curved bands show when the window is open, and small marks show every single nag scheduled inside it.",
                    )

                    // 3. Why icons sometimes step aside
                    GuideRow(
                        visual = {
                            Canvas(modifier = Modifier.size(30.dp)) {
                                drawLine(
                                    color = colorScheme.outline,
                                    start = Offset(6f, size.height - 6f),
                                    end = Offset(size.width - 8f, 8f),
                                    strokeWidth = 3f,
                                    cap = StrokeCap.Round,
                                )
                                drawCircle(
                                    color = colorScheme.primary,
                                    radius = 5f,
                                    center = Offset(6f, size.height - 6f),
                                )
                                drawCircle(
                                    color = colorScheme.secondary,
                                    radius = 9f,
                                    center = Offset(size.width - 8f, 8f),
                                )
                            }
                        },
                        title = "Thin stem line = crowded time",
                        body = "When two items share nearly the same minute, one gently steps slightly off the ring so neither hides the other. The thin stem points back to the tiny dot at its exact minute.",
                    )

                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                    // 4. Every mark, shape, size & color
                    GuideSectionTitle("Marks, shapes & sizes")
                    GuideRow(
                        visual = {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF3B82F6)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Work, null, tint = Color.White, modifier = Modifier.size(15.dp))
                            }
                        },
                        title = "Circle (large) — Task",
                        body = "Checkable task. Colored with its custom color or priority color. Grayed out once past or done.",
                    )
                    GuideRow(
                        visual = {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color(0xFF0E7C7B)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Notifications, null, tint = Color.White, modifier = Modifier.size(15.dp))
                            }
                        },
                        title = "Rounded square — Reminder",
                        body = "Pure time-based notice (no checkbox, never piles up in Overdue).",
                    )
                    GuideRow(
                        visual = {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .border(1.8.dp, colorScheme.primary, CircleShape)
                                    .padding(4.dp)
                                    .clip(CircleShape)
                                    .background(colorScheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Star, null, tint = Color.White, modifier = Modifier.size(12.dp))
                            }
                        },
                        title = "Outer ring / coral ring / star",
                        body = "Matching outer ring = Pinned notification. Reddish ring = Full-screen Alarm. Top-right star = Starred item.",
                    )
                    GuideRow(
                        visual = {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .border(1.4.dp, semantic.critical, CircleShape)
                                    .padding(3.dp)
                                    .clip(CircleShape)
                                    .background(semantic.critical.copy(alpha = 0.85f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.NotificationsActive, null, tint = Color.White, modifier = Modifier.size(12.dp))
                            }
                        },
                        title = "Smaller ringed badge — Next nag",
                        body = "Shows the headline next alert (or deadline) for an active Nagging task.",
                    )
                    GuideRow(
                        visual = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(semantic.high),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(colorScheme.surface)
                                        .border(2.dp, semantic.high, CircleShape),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .rotate(45f)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(semantic.critical),
                                )
                            }
                        },
                        title = "Mini marks on inner ring — Every nag",
                        body = "Solid small dot = Simple nag · Outlined ring = Pinned nag · Red diamond = Alarm nag. Tap any dot to see its exact time!",
                    )
                    GuideRow(
                        visual = {
                            Box(
                                modifier = Modifier
                                    .size(26.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF0E7C7B).copy(alpha = 0.7f)),
                                )
                            }
                        },
                        title = "Tiny bead on outer ring — Pre-reminder",
                        body = "Marks each early heads-up (like 30m or 15m before) leading up to a Task or Reminder.",
                    )

                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                    // 5. Concrete examples
                    GuideSectionTitle("Quick examples")
                    ExampleCard(
                        title = "Study nagging window (2 PM – 10 PM)",
                        text = "Draws a shaded arc on the inner ring from lower-left (14:00) up to left-top (22:00). Each scheduled nag appears along that arc as a dot, outlined ring, or red diamond as it gets closer to 10 PM.",
                    )
                    ExampleCard(
                        title = "Flight at 6:00 PM with 1h & 15m heads-up",
                        text = "Shows a rounded square airplane badge at the left (18:00) on the outer ring, preceded by two tiny beads at 5:00 PM and 5:45 PM.",
                    )
                    ExampleCard(
                        title = "Two tasks at 9:00 AM",
                        text = "Both sit near 9:00 AM (right-bottom quadrant). One stays right on the ring; the second steps slightly aside with a thin line pointing straight to 9:00 AM so you can tap either easily.",
                    )
                }

                // Bottom action
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("timeline_guide_got_it"),
                    ) {
                        Text("Got it")
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniClockFlowDiagram(
    primary: Color,
    critical: Color,
    muted: Color,
    nagColor: Color,
) {
    Box(modifier = Modifier.size(86.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(72.dp)) {
            val stroke = Stroke(width = 7f, cap = StrokeCap.Round)
            // Past half (00 -> 10:30)
            drawArc(
                color = muted,
                startAngle = -90f,
                sweepAngle = 160f,
                useCenter = false,
                style = stroke,
            )
            // Upcoming half
            drawArc(
                color = primary,
                startAngle = 70f,
                sweepAngle = 200f,
                useCenter = false,
                style = stroke,
            )
            // Inner nag arc
            val inset = 14f
            drawArc(
                color = nagColor.copy(alpha = 0.55f),
                startAngle = 110f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                style = Stroke(width = 4.5f, cap = StrokeCap.Round),
            )
            // NOW dot at bottom-right
            val rad = Math.toRadians(70.0)
            val r = size.minDimension / 2f
            drawCircle(
                color = critical,
                radius = 6f,
                center = Offset(
                    center.x + (r * kotlin.math.cos(rad)).toFloat(),
                    center.y + (r * kotlin.math.sin(rad)).toFloat(),
                ),
            )
        }
        Text(
            text = "00",
            style = MonoTimeStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.TopCenter),
        )
        Text(
            text = "12",
            style = MonoTimeStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.BottomCenter),
        )
        Text(
            text = "18",
            style = MonoTimeStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterStart),
        )
        Text(
            text = "06",
            style = MonoTimeStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterEnd),
        )
    }
}

@Composable
private fun GuideSectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MonoTimeStyle.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
        color = MaterialTheme.colorScheme.secondary,
    )
}

@Composable
private fun GuideRow(
    visual: @Composable () -> Unit,
    title: String,
    body: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(38.dp)
                .padding(top = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            visual()
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ExampleCard(
    title: String,
    text: String,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
