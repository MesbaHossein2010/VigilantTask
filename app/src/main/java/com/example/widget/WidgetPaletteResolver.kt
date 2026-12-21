package com.example.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils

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
            } else if (dark) {
                Triple(0xFF141A24.toInt(), 0xFFFF6B4A.toInt(), true)
            } else {
                Triple(0xFFFFFFFF.toInt(), 0xFFD94E28.toInt(), false)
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
     * Renders a crisp rounded rectangle bitmap so RemoteViews widgets preserve rounded corners
     * across ANY custom color, Dynamic Color, or opacity percentage (0–100%).
     */
    fun createRoundedRectBitmap(
        fillColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        cornerRadiusPx: Float = 44f,
        strokeWidthPx: Float = 2f,
        widthPx: Int = 240,
        heightPx: Int = 160,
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
}
