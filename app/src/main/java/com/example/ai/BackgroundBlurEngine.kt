package com.example.ai

import kotlin.math.max
import kotlin.math.min

/**
 * Depth-aware natural bokeh background blur compositing engine.
 * Keeps the subject razor-sharp using the guided-filter foreground matte,
 * applies smooth progressive falloff, and avoids harsh cutout halos.
 */
object BackgroundBlurEngine {

    /**
     * Applies selective background blur in-place to [pixels].
     * Returns true when blur was actually applied.
     */
    fun applySelectiveBlur(
        pixels: IntArray,
        width: Int,
        height: Int,
        mask: FloatArray,
        maskWidth: Int,
        maskHeight: Int,
        preset: BlurPreset,
        intensity: Float,
    ): Boolean {
        val effIntensity = intensity.coerceIn(0f, 1f)
        if (preset == BlurPreset.OFF || effIntensity <= 0.03f) return false
        if (mask.isEmpty() || maskWidth < 4 || maskHeight < 4) return false

        val minDim = min(width, height)
        val radius = (minDim * preset.radiusFraction * (0.45f + effIntensity * 0.75f)).toInt().coerceIn(2, 26)

        // Generate smooth multi-pass circular-like bokeh background at reduced resolution for speed on realme C31
        val downScale = if (max(width, height) > 960) 2 else 1
        val bgW = max(8, width / downScale)
        val bgH = max(8, height / downScale)
        val bgSrc = if (downScale == 1) {
            pixels
        } else {
            val sub = IntArray(bgW * bgH)
            for (y in 0 until bgH) {
                val sy = (y * downScale).coerceAtMost(height - 1) * width
                val dy = y * bgW
                for (x in 0 until bgW) {
                    sub[dy + x] = pixels[sy + (x * downScale).coerceAtMost(width - 1)]
                }
            }
            sub
        }

        val scaledRadius = max(2, radius / downScale)
        val blurredBg = ImageAnalysisMath.separableBlurArgb(bgSrc, bgW, bgH, scaledRadius, passes = 2)

        // Slight subtle bokeh highlight pop (keeps background optical rather than flat grey blur)
        for (i in blurredBg.indices) {
            val p = blurredBg[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            if (luma > 195f) {
                val boost = ((luma - 195f) * 0.16f * effIntensity)
                val nr = (r + boost).toInt().coerceIn(0, 255)
                val ng = (g + boost).toInt().coerceIn(0, 255)
                val nb = (b + boost).toInt().coerceIn(0, 255)
                blurredBg[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }

        // Alpha-composite sharp foreground over bokeh background with smooth ramp
        for (y in 0 until height) {
            val ny = (y + 0.5f) / height
            val rowOff = y * width
            val bgY = ((y / downScale).coerceAtMost(bgH - 1)) * bgW
            for (x in 0 until width) {
                val nx = (x + 0.5f) / width
                val m = ImageAnalysisMath.sampleMaskBilinear(mask, maskWidth, maskHeight, nx, ny)
                // Smooth edge curve: keep confident foreground 100% sharp, blend softly on hair/fur edges
                val fgAlpha = smoothstep(0.26f, 0.78f, m)
                val bgMix = (1f - fgAlpha) * (0.35f + 0.65f * effIntensity)
                if (bgMix <= 0.01f) continue

                val fg = pixels[rowOff + x]
                val bg = blurredBg[bgY + (x / downScale).coerceAtMost(bgW - 1)]

                val fr = (fg shr 16) and 0xFF
                val fgr = (fg shr 8) and 0xFF
                val fb = fg and 0xFF

                val br = (bg shr 16) and 0xFF
                val bgr = (bg shr 8) and 0xFF
                val bb = bg and 0xFF

                val outR = (fr + (br - fr) * bgMix).toInt().coerceIn(0, 255)
                val outG = (fgr + (bgr - fgr) * bgMix).toInt().coerceIn(0, 255)
                val outB = (fb + (bb - fb) * bgMix).toInt().coerceIn(0, 255)
                pixels[rowOff + x] = (fg and 0xFF000000.toInt()) or (outR shl 16) or (outG shl 8) or outB
            }
        }
        return true
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
