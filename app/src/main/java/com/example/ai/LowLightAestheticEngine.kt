package com.example.ai

import android.graphics.Bitmap
import kotlin.math.abs

/**
 * Adaptive single-frame night look for low-light MIRA captures.
 *
 * This deterministic image-processing pass is guided by offline scene and lighting
 * analysis. It preserves night exposure, rolls off bright lights, applies restrained
 * cool-shadow / warm-highlight grading, and reduces chroma emphasis in noisy shadows.
 *
 * Rows are processed in place to keep temporary memory bounded on entry-level devices.
 */
object LowLightAestheticEngine {

    fun apply(
        bitmap: Bitmap,
        stats: ImageLightingStats,
        protectPortraitSkin: Boolean,
        strength: Float = 0.78f,
    ): Boolean {
        if (bitmap.isRecycled || bitmap.width < 2 || bitmap.height < 2 || !stats.isLowLight) {
            return false
        }
        val amount = strength.coerceIn(0f, 1f)
        if (amount <= 0.01f) return false

        val width = bitmap.width
        val row = IntArray(width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            applyRow(row, stats, protectPortraitSkin, amount)
            bitmap.setPixels(row, 0, width, 0, y, width, 1)
        }
        return true
    }

    /** Pure JVM-testable counterpart used by regression tests. */
    fun applyToPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        stats: ImageLightingStats,
        protectPortraitSkin: Boolean,
        strength: Float = 0.78f,
    ): Boolean {
        if (width < 2 || height < 2 || pixels.size < width * height || !stats.isLowLight) {
            return false
        }
        val amount = strength.coerceIn(0f, 1f)
        if (amount <= 0.01f) return false
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = gradePixel(pixels[offset + x], stats, protectPortraitSkin, amount)
            }
        }
        return true
    }

    private fun applyRow(
        pixels: IntArray,
        stats: ImageLightingStats,
        protectPortraitSkin: Boolean,
        strength: Float,
    ) {
        for (index in pixels.indices) {
            pixels[index] = gradePixel(pixels[index], stats, protectPortraitSkin, strength)
        }
    }

    private fun gradePixel(
        pixel: Int,
        stats: ImageLightingStats,
        protectPortraitSkin: Boolean,
        strength: Float,
    ): Int {
        var red = ((pixel shr 16) and 0xFF) / 255f
        var green = ((pixel shr 8) and 0xFF) / 255f
        var blue = (pixel and 0xFF) / 255f
        val luma = (0.299f * red + 0.587f * green + 0.114f * blue).coerceIn(0f, 1f)

        val shadowWeight = (1f - smoothstep(0.10f, 0.72f, luma)).coerceIn(0f, 1f)
        val highlightWeight = smoothstep(0.48f, 0.96f, luma)
        val midWeight = (1f - abs(luma - 0.48f) / 0.48f).coerceIn(0f, 1f)

        // Add cinematic contrast around a low mid-point; allow only a tiny shadow lift.
        val contrast = 1f + 0.11f * strength
        var targetLuma = (luma - 0.42f) * contrast + 0.42f
        targetLuma += (0.012f * shadowWeight - 0.020f * highlightWeight) * strength
        targetLuma = targetLuma.coerceIn(0f, 1f)
        val gain = if (luma > 0.018f) targetLuma / luma else 1f
        red = (red * gain).coerceIn(0f, 1f)
        green = (green * gain).coerceIn(0f, 1f)
        blue = (blue * gain).coerceIn(0f, 1f)

        // Keep the night palette restrained. Skin-like pixels receive less split-toning.
        val skinProtection = if (protectPortraitSkin) {
            ImageAnalysisMath.skinProbability(
                (red * 255f).toInt(),
                (green * 255f).toInt(),
                (blue * 255f).toInt(),
            ).coerceIn(0f, 1f)
        } else 0f
        val gradeStrength = strength * (1f - skinProtection * 0.82f)
        red = (red - 0.006f * shadowWeight * gradeStrength +
            0.014f * highlightWeight * gradeStrength).coerceIn(0f, 1f)
        green = (green + 0.003f * highlightWeight * gradeStrength).coerceIn(0f, 1f)
        blue = (blue + 0.012f * shadowWeight * gradeStrength -
            0.007f * highlightWeight * gradeStrength).coerceIn(0f, 1f)

        // Suppress noisy shadow colour without flattening the brighter parts of the frame.
        val noisePenalty = stats.noiseEstimate.coerceIn(0f, 1f) * 0.08f
        val saturation = (1f - (0.075f + noisePenalty) * shadowWeight * strength +
            0.035f * midWeight * strength).coerceIn(0.78f, 1.08f)
        val gradedLuma = 0.299f * red + 0.587f * green + 0.114f * blue
        red = (gradedLuma + (red - gradedLuma) * saturation).coerceIn(0f, 1f)
        green = (gradedLuma + (green - gradedLuma) * saturation).coerceIn(0f, 1f)
        blue = (gradedLuma + (blue - gradedLuma) * saturation).coerceIn(0f, 1f)

        return (pixel and 0xFF000000.toInt()) or
            ((red * 255f).toInt().coerceIn(0, 255) shl 16) or
            ((green * 255f).toInt().coerceIn(0, 255) shl 8) or
            (blue * 255f).toInt().coerceIn(0, 255)
    }

    private fun smoothstep(edge0: Float, edge1: Float, value: Float): Float {
        val t = ((value - edge0) / (edge1 - edge0).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
