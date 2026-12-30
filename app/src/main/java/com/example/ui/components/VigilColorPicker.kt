package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import java.util.Locale

/**
 * Returns a high-contrast foreground color (dark ink or pure white) for icons/labels
 * rendered on top of an arbitrary custom swatch color.
 */
fun contrastingContentColor(colorHex: Long): Color {
    return if (Color(colorHex).luminance() > 0.52f) Color(0xFF14181F) else Color.White
}

/** Formats an ARGB color `Long` as uppercase `#RRGGBB`. */
fun formatColorHex(colorHex: Long): String {
    val rgb = colorHex and 0x00FFFFFFL
    return String.format(Locale.US, "#%06X", rgb)
}

/** Parses a 6-digit `#RRGGBB` or `RRGGBB` string into an opaque `0xFFRRGGBB` `Long`. */
fun parseRgbHex(raw: String): Long? {
    val clean = raw.trim().removePrefix("#").uppercase(Locale.US)
    if (clean.length != 6 || clean.any { it !in '0'..'9' && it !in 'A'..'F' }) return null
    val rgb = clean.toLongOrNull(16) ?: return null
    return 0xFF000000L or rgb
}

private fun colorHexToHsv(colorHex: Long): FloatArray {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(Color(colorHex).toArgb(), hsv)
    return hsv
}

private fun hsvToColorHex(hue: Float, sat: Float, value: Float): Long {
    val argb = AndroidColor.HSVToColor(
        255,
        floatArrayOf(hue.coerceIn(0f, 360f), sat.coerceIn(0f, 1f), value.coerceIn(0f, 1f)),
    )
    return argb.toLong() and 0xFFFFFFFFL
}

/**
 * Compact, dependency-free HSV color picker with a 2D saturation/value pad,
 * rainbow hue bar, live color preview circle, and editable `#RRGGBB` hex input.
 */
@Composable
fun VigilHsvColorPicker(
    selectedColorHex: Long,
    onColorSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val initialHsv = remember { colorHexToHsv(selectedColorHex) }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2]) }
    var hexInput by remember { mutableStateOf(formatColorHex(selectedColorHex)) }
    var lastEmittedHex by remember { mutableStateOf(selectedColorHex) }

    // Keep picker synchronized if the user taps a preset swatch outside the picker.
    LaunchedEffect(selectedColorHex) {
        if (selectedColorHex != lastEmittedHex) {
            val hsv = colorHexToHsv(selectedColorHex)
            hue = hsv[0]
            saturation = hsv[1]
            value = hsv[2]
            hexInput = formatColorHex(selectedColorHex)
            lastEmittedHex = selectedColorHex
        }
    }

    fun emitFromHsv(h: Float, s: Float, v: Float) {
        hue = h.coerceIn(0f, 360f)
        saturation = s.coerceIn(0f, 1f)
        value = v.coerceIn(0f, 1f)
        val newHex = hsvToColorHex(hue, saturation, value)
        lastEmittedHex = newHex
        hexInput = formatColorHex(newHex)
        onColorSelected(newHex)
    }

    val hueColor = remember(hue) { Color.hsv(hue, 1f, 1f) }
    val hueStops = remember {
        listOf(
            Color(0xFFFF0000),
            Color(0xFFFFFF00),
            Color(0xFF00FF00),
            Color(0xFF00FFFF),
            Color(0xFF0000FF),
            Color(0xFFFF00FF),
            Color(0xFFFF0000),
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("hsv_color_picker"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 2D Saturation / Value plane
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .pointerInput(hue) {
                        detectTapGestures { offset ->
                            val s = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val v = 1f - (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                            emitFromHsv(hue, s, v)
                        }
                    }
                    .pointerInput(hue) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val s = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val v = 1f - (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                            emitFromHsv(hue, s, v)
                        }
                    },
            ) {
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color.White, hueColor)),
                )
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
                )
                val cx = saturation * size.width
                val cy = (1f - value) * size.height
                drawCircle(
                    color = Color.Black.copy(alpha = 0.45f),
                    radius = 11.dp.toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(width = 3.dp.toPx()),
                )
                drawCircle(
                    color = Color.White,
                    radius = 9.dp.toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }

        // Hue rainbow strip (48.dp touch container wrapping sleek 22.dp track)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val h = ((offset.x / size.width.toFloat()).coerceIn(0f, 1f)) * 360f
                        emitFromHsv(h, saturation, value)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val h = ((change.position.x / size.width.toFloat()).coerceIn(0f, 1f)) * 360f
                        emitFromHsv(h, saturation, value)
                    }
                }
                .testTag("hsv_hue_slider"),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            ) {
                drawRect(brush = Brush.horizontalGradient(hueStops))
                val x = (hue / 360f).coerceIn(0f, 1f) * size.width
                drawCircle(
                    color = Color.Black.copy(alpha = 0.45f),
                    radius = 10.dp.toPx(),
                    center = Offset(x, size.height / 2f),
                    style = Stroke(width = 3.dp.toPx()),
                )
                drawCircle(
                    color = Color.White,
                    radius = 8.dp.toPx(),
                    center = Offset(x, size.height / 2f),
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }

        // Live preview circle + editable hex code field
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(selectedColorHex))
                    .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
            Spacer(modifier = Modifier.width(12.dp))
            OutlinedTextField(
                value = hexInput,
                onValueChange = { raw ->
                    val filtered = raw
                        .uppercase(Locale.US)
                        .filter { it == '#' || it in '0'..'9' || it in 'A'..'F' }
                        .take(7)
                    hexInput = filtered
                    parseRgbHex(filtered)?.let { parsed ->
                        val hsv = colorHexToHsv(parsed)
                        hue = hsv[0]
                        saturation = hsv[1]
                        value = hsv[2]
                        lastEmittedHex = parsed
                        onColorSelected(parsed)
                    }
                },
                label = { Text("Hex color") },
                placeholder = { Text("#0E7C7B") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                ),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 0.dp)
                    .testTag("hsv_hex_input"),
            )
        }
    }
}
