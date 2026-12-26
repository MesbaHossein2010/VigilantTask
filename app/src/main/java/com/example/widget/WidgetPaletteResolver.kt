package com.example.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import kotlin.math.min
import kotlin.math.roundToInt

data class ResolvedWidgetPalette(
    val bgBase: Int,
    val bgWithAlpha: Int,
    val cardBgWithAlpha: Int,
    val borderWithAlpha: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val critical: Int,
    val success: Int,
    val isDark: Boolean,
)

object WidgetPaletteResolver {

    val backgroundPresets = listOf(
        0xFF0C0F15.toInt() to "Obsidian",
        0xFF14213D.toInt() to "Midnight Navy",
        0xFF1C2432.toInt() to "Slate",
        0xFF0B2E2E.toInt() to "Deep Teal",
        0xFF1F1614.toInt() to "Espresso",
        0xFFF6F4EF.toInt() to "Warm Paper",
        0xFFFFFFFF.toInt() to "Crisp White",
    )

    val accentPresets = listOf(
        0xFFFF6B4A.toInt() to "Coral",
        0xFF91B4FF.toInt() to "Steel Blue",
        0xFF2EC4B6.toInt() to "Mint Teal",
        0xFFFFB547.toInt() to "Amber",
        0xFFD94E28.toInt() to "Vermilion",
        0xFF14213D.toInt() to "Navy",
        0xFFC23B68.toInt() to "Rose",
    )

    fun resolve(context: Context, config: WidgetConfig): ResolvedWidgetPalette {
        val alphaInt = ((config.opacityPercent.coerceIn(0, 100) / 100f) * 255f).toInt()
        val cardAlphaInt = ((config.opacityPercent.coerceIn(0, 100) / 100f) * 0.78f * 255f).toInt().coerceAtLeast(
            if (config.opacityPercent > 0) 24 else 0
        )

        val (bgBase, accent, isDark) = if (config.followAppTheme) {
            val themeMode = WidgetConfigStore.getAppThemeMode(context)
            val dynamic = WidgetConfigStore.getAppDynamicColor(context)
            val sysDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val dark = when (themeMode) {
                "DARK" -> true
                "LIGHT" -> false
                else -> sysDark
            }

            if (dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dynBg = ContextCompat.getColor(
                    context,
                    if (dark) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_50
                )
                val dynAccent = ContextCompat.getColor(
                    context,
                    if (dark) android.R.color.system_accent1_300 else android.R.color.system_accent1_600
                )
                Triple(dynBg, dynAccent, dark)
            } else {
                val palette = com.example.data.local.AppPalette.fromName(WidgetConfigStore.getAppPalette(context))
                if (dark) {
                    Triple(palette.widgetDarkBg, palette.widgetDarkAccent, true)
                } else {
                    Triple(palette.widgetLightBg, palette.widgetLightAccent, false)
                }
            }
        } else {
            val luminance = ColorUtils.calculateLuminance(config.customBgColor)
            val dark = luminance < 0.45
            Triple(config.customBgColor, config.customAccentColor, dark)
        }

        val cardBase = if (isDark) {
            ColorUtils.blendARGB(bgBase, Color.WHITE, 0.08f)
        } else {
            ColorUtils.blendARGB(bgBase, Color.BLACK, 0.045f)
        }
        val borderBase = if (isDark) {
            ColorUtils.blendARGB(bgBase, Color.WHITE, 0.16f)
        } else {
            ColorUtils.blendARGB(bgBase, Color.BLACK, 0.12f)
        }

        return ResolvedWidgetPalette(
            bgBase = bgBase,
            bgWithAlpha = ColorUtils.setAlphaComponent(bgBase, alphaInt),
            cardBgWithAlpha = ColorUtils.setAlphaComponent(cardBase, cardAlphaInt),
            borderWithAlpha = ColorUtils.setAlphaComponent(
                borderBase,
                (alphaInt * 0.85f).toInt().coerceAtLeast(if (config.opacityPercent > 5) 40 else 0)
            ),
            textPrimary = if (isDark) 0xFFF2F4F8.toInt() else 0xFF141821.toInt(),
            textSecondary = if (isDark) 0xFFA2ACC0.toInt() else 0xFF51596A.toInt(),
            accent = accent,
            critical = if (isDark) 0xFFFF5A5F.toInt() else 0xFFC82828.toInt(),
            success = if (isDark) 0xFF2EC4B6.toInt() else 0xFF0E7C7B.toInt(),
            isDark = isDark,
        )
    }

    /**
     * Computes conservative inner padding (in dp) so header text, badges, and buttons always
     * stay completely inside the visible widget shape regardless of corner cut style or radius.
     */
    fun computeSafeInnerPaddingDp(config: WidgetConfig, isCompact: Boolean = false): Int {
        val r = if (config.cornerShape == WidgetCornerShape.SQUARE) 0 else config.cornerRadiusDp.coerceIn(0, 36)
        val base = if (isCompact) 10 else 12
        val raw = when (config.cornerShape) {
            WidgetCornerShape.SQUARE -> base
            WidgetCornerShape.ROUNDED -> maxOf(base, (r * 0.42f).roundToInt() + 7)
            WidgetCornerShape.CHAMFER -> maxOf(base + 2, (r * 0.62f).roundToInt() + 7)
            WidgetCornerShape.SCALLOP -> maxOf(base + 2, (r * 0.78f).roundToInt() + 7)
        }
        return raw.coerceIn(base, if (isCompact) 18 else 32)
    }

    /**
     * Renders a crisp, aspect-ratio-accurate widget background bitmap matching the user's chosen
     * corner shape (Rounded, Beveled Cut, Notched, or Sharp) and corner radius in dp so corners
     * never stretch into huge ovals when resized on a phone home screen.
     */
    fun createWidgetBackgroundBitmap(
        context: Context,
        fillColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        shape: WidgetCornerShape = WidgetCornerShape.ROUNDED,
        cornerRadiusDp: Int = 20,
        widthDp: Int = 250,
        heightDp: Int = 160,
        strokeWidthDp: Float = 1.2f,
    ): Bitmap {
        val density = context.resources.displayMetrics.density.coerceIn(1f, 3.5f)
        val safeW = widthDp.coerceAtLeast(80)
        val safeH = heightDp.coerceAtLeast(56)
        val maxSidePx = 680f
        val scale = min(1f, maxSidePx / maxOf(safeW * density, safeH * density))
        val effectivePxPerDp = density * scale

        val widthPx = (safeW * effectivePxPerDp).roundToInt().coerceAtLeast(64)
        val heightPx = (safeH * effectivePxPerDp).roundToInt().coerceAtLeast(48)
        val strokeWidthPx = (strokeWidthDp * effectivePxPerDp).coerceAtLeast(1f)
        val rawRadiusPx = cornerRadiusDp.coerceIn(0, 36) * effectivePxPerDp
        val maxRadiusPx = min(widthPx, heightPx) * 0.42f
        val r = rawRadiusPx.coerceIn(0f, maxRadiusPx)

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val inset = strokeWidthPx / 2f
        val rect = RectF(inset, inset, widthPx - inset, heightPx - inset)
        val path = buildShapePath(rect, shape, r)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            style = Paint.Style.FILL
        }
        canvas.drawPath(path, fillPaint)

        if (Color.alpha(strokeColor) > 0 && strokeWidthPx > 0f) {
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = strokeColor
                style = Paint.Style.STROKE
                strokeWidth = strokeWidthPx
                strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(path, strokePaint)
        }
        return bitmap
    }

    private fun buildShapePath(rect: RectF, shape: WidgetCornerShape, radiusPx: Float): Path {
        val path = Path()
        val l = rect.left
        val t = rect.top
        val r = rect.right
        val b = rect.bottom
        val c = radiusPx.coerceIn(0f, min(rect.width(), rect.height()) * 0.45f)

        if (c <= 0.5f || shape == WidgetCornerShape.SQUARE) {
            path.addRect(rect, Path.Direction.CW)
            return path
        }

        when (shape) {
            WidgetCornerShape.ROUNDED -> {
                path.addRoundRect(rect, c, c, Path.Direction.CW)
            }
            WidgetCornerShape.CHAMFER -> {
                path.moveTo(l + c, t)
                path.lineTo(r - c, t)
                path.lineTo(r, t + c)
                path.lineTo(r, b - c)
                path.lineTo(r - c, b)
                path.lineTo(l + c, b)
                path.lineTo(l, b - c)
                path.lineTo(l, t + c)
                path.close()
            }
            WidgetCornerShape.SCALLOP -> {
                path.moveTo(l + c, t)
                path.lineTo(r - c, t)
                path.arcTo(RectF(r - c, t - c, r + c, t + c), 180f, -90f, false)
                path.lineTo(r, b - c)
                path.arcTo(RectF(r - c, b - c, r + c, b + c), 270f, -90f, false)
                path.lineTo(l + c, b)
                path.arcTo(RectF(l - c, b - c, l + c, b + c), 0f, -90f, false)
                path.lineTo(l, t + c)
                path.arcTo(RectF(l - c, t - c, l + c, t + c), 90f, -90f, false)
                path.close()
            }
            WidgetCornerShape.SQUARE -> {
                path.addRect(rect, Path.Direction.CW)
            }
        }
        return path
    }

    /**
     * Kept for small card items inside RemoteViews task rows.
     */
    fun createRoundedRectBitmap(
        fillColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        cornerRadiusPx: Float = 24f,
        strokeWidthPx: Float = 2f,
        widthPx: Int = 240,
        heightPx: Int = 120,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val inset = strokeWidthPx / 2f
        val rect = RectF(inset, inset, widthPx - inset, heightPx - inset)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, fillPaint)

        if (Color.alpha(strokeColor) > 0 && strokeWidthPx > 0f) {
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = strokeColor
                style = Paint.Style.STROKE
                strokeWidth = strokeWidthPx
            }
            canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, strokePaint)
        }
        return bitmap
    }

    fun createCircleBitmap(color: Int, sizePx: Int = 72): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, paint)
        return bitmap
    }

    /**
     * Renders a sleek rounded horizontal progress bar bitmap for nagging tasks inside widgets,
     * matching the in-app TaskCard progress bar across all widget themes and opacities.
     */
    fun createProgressBarBitmap(
        progress: Float,
        trackColor: Int,
        fillColor: Int,
        widthPx: Int = 280,
        heightPx: Int = 10,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val radius = heightPx / 2f

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = trackColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), radius, radius, trackPaint)

        val clamped = progress.coerceIn(0.04f, 1f)
        val fillWidth = (widthPx * clamped).coerceAtLeast(heightPx.toFloat())
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(0f, 0f, fillWidth, heightPx.toFloat()), radius, radius, fillPaint)
        return bitmap
    }
}
