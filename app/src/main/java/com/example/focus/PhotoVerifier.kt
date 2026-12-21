package com.example.focus

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

data class PhotoVerificationResult(
    val passed: Boolean,
    val message: String,
    val brightnessScore: Int,
    val colorVarianceScore: Int,
)

/**
 * Verifies a freshly captured photo is a real, bright, textured scene (outdoor/daylight)
 * rather than a blacked-out camera lens, pocket shot, or flat blank wall.
 * Thresholds are customizable per Focus session.
 */
object PhotoVerifier {
    fun verify(
        bitmap: Bitmap,
        minBrightnessPct: Int = 45,
        minDetailPct: Int = 18,
    ): PhotoVerificationResult {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) {
            return PhotoVerificationResult(false, "Could not read photo. Please try again.", 0, 0)
        }

        val stepX = (w / 24).coerceAtLeast(1)
        val stepY = (h / 24).coerceAtLeast(1)

        var lumSum = 0.0
        var brightPixels = 0
        var colorDiffSum = 0.0
        var sampleCount = 0

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val pixel = bitmap.getPixel(x, y)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                val lum = 0.299 * r + 0.587 * g + 0.114 * b
                lumSum += lum
                if (lum >= 120.0) brightPixels++
                colorDiffSum += (abs(r - g) + abs(g - b) + abs(r - b)) / 3.0
                sampleCount++
                x += stepX
            }
            y += stepY
        }

        val avgLum = (lumSum / sampleCount.coerceAtLeast(1)).toFloat()
        val brightRatio = brightPixels.toFloat() / sampleCount.coerceAtLeast(1)
        val avgColorDiff = (colorDiffSum / sampleCount.coerceAtLeast(1)).toFloat()

        val brightnessPct = ((avgLum / 255f) * 100f).toInt().coerceIn(0, 100)
        val variancePct = (avgColorDiff * 2.2f).toInt().coerceIn(0, 100)
        val minBrightPixelsRatio = ((minBrightnessPct / 100f) * 0.65f).coerceIn(0.2f, 0.55f)

        return when {
            brightnessPct < minBrightnessPct -> PhotoVerificationResult(
                passed = false,
                message = "Too dark ($brightnessPct% vs $minBrightnessPct% needed). Go outside or into bright daylight.",
                brightnessScore = brightnessPct,
                colorVarianceScore = variancePct,
            )
            brightRatio < minBrightPixelsRatio -> PhotoVerificationResult(
                passed = false,
                message = "Not enough daylight area detected. Capture an open outdoor scene or bright window.",
                brightnessScore = brightnessPct,
                colorVarianceScore = variancePct,
            )
            variancePct < minDetailPct -> PhotoVerificationResult(
                passed = false,
                message = "Too flat/monochrome ($variancePct% detail vs $minDetailPct% needed). Avoid blank walls or screens.",
                brightnessScore = brightnessPct,
                colorVarianceScore = variancePct,
            )
            else -> PhotoVerificationResult(
                passed = true,
                message = "Verified! Brightness $brightnessPct% (≥$minBrightnessPct%), detail $variancePct% (≥$minDetailPct%).",
                brightnessScore = brightnessPct,
                colorVarianceScore = variancePct,
            )
        }
    }

    /**
     * Quick perceptual fingerprint so users can't submit the exact same corner/scene twice
     * when photoCountTarget > 1.
     */
    fun computeFingerprint(bitmap: Bitmap): IntArray {
        val grid = 6
        val result = IntArray(grid * grid)
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        var idx = 0
        for (gy in 0 until grid) {
            val y = ((gy + 0.5f) * h / grid).toInt().coerceIn(0, h - 1)
            for (gx in 0 until grid) {
                val x = ((gx + 0.5f) * w / grid).toInt().coerceIn(0, w - 1)
                val px = bitmap.getPixel(x, y)
                val lum = (0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)).toInt()
                result[idx++] = lum
            }
        }
        return result
    }

    fun areTooSimilar(a: IntArray, b: IntArray): Boolean {
        if (a.size != b.size || a.isEmpty()) return false
        var diffSum = 0
        for (i in a.indices) {
            diffSum += abs(a[i] - b[i])
        }
        val avgDiff = diffSum.toFloat() / a.size
        return avgDiff < 14f
    }
}
