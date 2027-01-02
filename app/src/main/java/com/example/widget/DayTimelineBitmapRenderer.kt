package com.example.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import com.example.data.local.DeliveryMode
import com.example.data.local.TaskEntity
import com.example.data.local.TaskIconCatalog
import com.example.data.local.TaskPriority
import com.example.util.TimeFormatters
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object DayTimelineBitmapRenderer {

    private const val MINUTES_PER_DAY = 1440f

    fun render(
        context: Context,
        tasks: List<TaskEntity>,
        palette: ResolvedWidgetPalette,
        sizeDp: Int = 220,
        nowMillis: Long = System.currentTimeMillis(),
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val sizePx = (sizeDp * density).toInt().coerceIn(220, 720)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val ringR = sizePx * 0.37f
        val ringStroke = sizePx * 0.044f
        val rect = RectF(cx - ringR, cy - ringR, cx + ringR, cy + ringR)

        val startOfDay = TimeFormatters.startOfTodayMillis(nowMillis)
        val endOfDay = TimeFormatters.endOfTodayMillis(nowMillis)
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60f + cal.get(Calendar.MINUTE)
        val nowAngle = minuteToAngleDeg(nowMin)

        // Base elapsed / muted ring
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = ringStroke
            strokeCap = Paint.Cap.ROUND
            color = withAlpha(palette.textSecondary, 56)
        }
        canvas.drawArc(rect, -90f, 360f, false, basePaint)

        // Upcoming vibrant arc harmonized with widget accent
        val remainingSweep = (360f - (nowMin / MINUTES_PER_DAY * 360f)).coerceAtLeast(0f)
        if (remainingSweep > 0.5f) {
            val shader = SweepGradient(
                cx, cy,
                intArrayOf(
                    withAlpha(palette.accent, 210),
                    withAlpha(palette.textPrimary, 175),
                    withAlpha(palette.accent, 145),
                    withAlpha(palette.textSecondary, 110),
                    withAlpha(palette.accent, 210),
                ),
                floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
            )
            val upPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = ringStroke
                strokeCap = Paint.Cap.ROUND
                this.shader = shader
            }
            canvas.drawArc(rect, nowAngle, remainingSweep, false, upPaint)
        }

        // Nagging task translucent curved window bands comfortably spaced inside the main ring
        val nagR = ringR - sizePx * 0.092f
        val nagRect = RectF(cx - nagR, cy - nagR, cx + nagR, cy + nagR)
        val nagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.025f
            strokeCap = Paint.Cap.ROUND
        }
        tasks.forEach { t ->
            if (!t.isNagging || t.isCompleted || t.nagMissed) return@forEach
            val ws = t.nagWindowStartMillis ?: t.createdAt
            val we = t.expirationTimeMillis ?: (endOfDay + 1L)
            if (we < startOfDay || ws > endOfDay) return@forEach
            val cs = maxOf(ws, startOfDay)
            val ce = minOf(we, endOfDay)
            if (ce <= cs) return@forEach
            val sm = ((cs - startOfDay).toFloat() / 60_000f).coerceIn(0f, MINUTES_PER_DAY)
            val em = ((ce - startOfDay).toFloat() / 60_000f).coerceIn(sm + 10f, MINUTES_PER_DAY)
            nagPaint.color = withAlpha(resolveColor(t, palette.accent), if (ce < nowMillis) 45 else 95)
            canvas.drawArc(
                nagRect,
                minuteToAngleDeg(sm),
                ((em - sm) / MINUTES_PER_DAY * 360f).coerceIn(5f, 360f),
                false,
                nagPaint,
            )
        }

        // Subtle cardinal labels (00, 06, 12, 18)
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.textSecondary, 175)
            textSize = sizePx * 0.048f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
        val labelR = ringR + sizePx * 0.095f
        val fm = labelPaint.fontMetrics
        val vOffset = -(fm.ascent + fm.descent) / 2f
        listOf("00" to -90f, "06" to 0f, "12" to 90f, "18" to 180f).forEach { (txt, deg) ->
            val rad = deg * PI / 180.0
            canvas.drawText(
                txt,
                cx + (labelR * cos(rad)).toFloat(),
                cy + (labelR * sin(rad)).toFloat() + vOffset,
                labelPaint,
            )
        }

        // NOW needle
        val nowRad = nowAngle * PI / 180.0
        val cosNow = cos(nowRad).toFloat()
        val sinNow = sin(nowRad).toFloat()
        val criticalRed = Color.parseColor("#EF4444")
        val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(criticalRed, 230)
            strokeWidth = sizePx * 0.014f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(
            cx + (nagR - sizePx * 0.03f) * cosNow,
            cy + (nagR - sizePx * 0.03f) * sinNow,
            cx + (ringR + sizePx * 0.032f) * cosNow,
            cy + (ringR + sizePx * 0.032f) * sinNow,
            needlePaint,
        )
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        dotPaint.color = withAlpha(criticalRed, 70)
        canvas.drawCircle(cx + ringR * cosNow, cy + ringR * sinNow, sizePx * 0.036f, dotPaint)
        dotPaint.color = criticalRed
        canvas.drawCircle(cx + ringR * cosNow, cy + ringR * sinNow, sizePx * 0.017f, dotPaint)

        // Marker pips for tasks & reminders due today
        val todayMarkers = tasks.mapNotNull { t ->
            if (t.isCompleted) return@mapNotNull null
            val trig = when {
                t.isNagging -> t.nextNagAtMillis?.takeIf { it in startOfDay..endOfDay }
                    ?: t.expirationTimeMillis?.takeIf { it in startOfDay..endOfDay }
                else -> t.effectiveTriggerMillis?.takeIf { it in startOfDay..endOfDay }
            } ?: return@mapNotNull null
            val min = if (t.hasExactTime || t.isNagging) {
                ((trig - startOfDay).toFloat() / 60_000f).coerceIn(0f, MINUTES_PER_DAY)
            } else {
                9f * 60f
            }
            Triple(t, minuteToAngleDeg(min), trig < nowMillis)
        }.sortedBy { it.second }

        val placed = mutableListOf<Pair<Float, Float>>()
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        todayMarkers.forEach { (task, baseAngle, isPast) ->
            val trackOptions = listOf(0f, -sizePx * 0.088f, sizePx * 0.072f)
            var offsetR = 0f
            for (opt in trackOptions) {
                val hit = placed.any { (a, tr) -> abs(tr - opt) < 6f && angularDist(a, baseAngle) < 16f }
                if (!hit) {
                    offsetR = opt
                    break
                }
            }
            placed.add(baseAngle to offsetR)

            val rad = baseAngle * PI / 180.0
            val r = ringR + offsetR
            val mx = cx + (r * cos(rad)).toFloat()
            val my = cy + (r * sin(rad)).toFloat()
            val pipR = sizePx * if (task.isStarred) 0.042f else 0.035f
            val baseColor = resolveColor(task, palette.accent)
            val fillCol = if (isPast) withAlpha(palette.textSecondary, 120) else baseColor

            // Starred halo
            if (task.isStarred && !isPast) {
                fillPaint.color = withAlpha(baseColor, 68)
                drawPipShape(canvas, mx, my, pipR * 1.45f, task.isReminder, fillPaint)
            }
            // Pinned outer outline ring
            if (task.deliveryMode == DeliveryMode.PERSISTENT && !isPast) {
                strokePaint.color = baseColor
                strokePaint.strokeWidth = sizePx * 0.011f
                drawPipShape(canvas, mx, my, pipR * 1.28f, task.isReminder, strokePaint)
            } else if (task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM && !isPast) {
                strokePaint.color = withAlpha(criticalRed, 190)
                strokePaint.strokeWidth = sizePx * 0.009f
                drawPipShape(canvas, mx, my, pipR * 1.25f, task.isReminder, strokePaint)
            }

            // Fill + crisp separator stroke
            fillPaint.color = fillCol
            drawPipShape(canvas, mx, my, pipR, task.isReminder, fillPaint)
            strokePaint.color = withAlpha(palette.bgWithAlpha, 230)
            strokePaint.strokeWidth = sizePx * 0.008f
            drawPipShape(canvas, mx, my, pipR, task.isReminder, strokePaint)

            // Crisp tiny center glyph (star for starred, letter/symbol for type)
            val isLightFill = Color.luminance(fillCol) > 0.62f
            glyphPaint.color = if (isPast) withAlpha(palette.bgWithAlpha, 210) else if (isLightFill) Color.BLACK else Color.WHITE
            glyphPaint.textSize = pipR * 1.05f
            val gfm = glyphPaint.fontMetrics
            val gv = -(gfm.ascent + gfm.descent) / 2f
            val ch = when {
                task.isStarred -> "★"
                task.isReminder -> "R"
                task.isNagging -> "!"
                else -> TaskIconCatalog.byKey(task.iconKey)?.label?.firstOrNull()?.uppercase() ?: "•"
            }
            canvas.drawText(ch, mx, my + gv, glyphPaint)
        }

        // Center clock & count
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.textPrimary
            textSize = sizePx * 0.135f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val tfm = timePaint.fontMetrics
        canvas.drawText(
            TimeFormatters.formatClockTime(nowMillis),
            cx,
            cy - (tfm.ascent + tfm.descent) / 2f - sizePx * 0.028f,
            timePaint,
        )

        val aheadCount = todayMarkers.count { !it.third }
        val countPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (aheadCount > 0) palette.accent else palette.textSecondary
            textSize = sizePx * 0.056f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
        val countLabel = if (aheadCount > 0) "$aheadCount AHEAD" else if (todayMarkers.isEmpty()) "CLEAR DAY" else "ALL PAST"
        canvas.drawText(countLabel, cx, cy + sizePx * 0.075f, countPaint)

        return bmp
    }

    private fun drawPipShape(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        isSquare: Boolean,
        paint: Paint,
    ) {
        if (isSquare) {
            val cr = r * 0.55f
            canvas.drawRoundRect(cx - r, cy - r, cx + r, cy + r, cr, cr, paint)
        } else {
            canvas.drawCircle(cx, cy, r, paint)
        }
    }

    private fun resolveColor(task: TaskEntity, fallbackAccent: Int): Int {
        task.iconColorHex?.let { return it.toInt() }
        if (task.isReminder) {
            TaskIconCatalog.byKey(task.iconKey)?.suggestedColorHex?.let { return it.toInt() }
            return fallbackAccent
        }
        return when (task.priority) {
            TaskPriority.CRITICAL -> Color.parseColor("#EF4444")
            TaskPriority.HIGH -> Color.parseColor("#F97316")
            TaskPriority.MEDIUM -> Color.parseColor("#F59E0B")
            TaskPriority.LOW -> Color.parseColor("#10B981")
        }
    }

    private fun minuteToAngleDeg(min: Float): Float = (min / MINUTES_PER_DAY * 360f) - 90f

    private fun angularDist(a: Float, b: Float): Float {
        val d = abs(a - b) % 360f
        return if (d > 180f) 360f - d else d
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
