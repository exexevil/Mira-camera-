package com.example.ai

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Cohesive, restrained, scene-aware computational enhancement engines.
 *
 * Each engine analyzes real single-image luminance, dynamic range, white balance,
 * and colour distribution to produce natural, editable photographic adjustments
 * (never claiming multi-frame HDR stacking or synthetic AI generation).
 */
object SceneEnhancementEngines {

    /**
     * Genuine single-image Auto Lighting analyzer & tone plan builder.
     */
    fun buildAutoLightPlan(stats: ImageLightingStats, strength: Float): ToneAdjustPlan {
        val s = strength.coerceIn(0f, 1.3f)
        if (s <= 0.01f) return ToneAdjustPlan()

        val targetMedian = 0.48f
        val medianDelta = targetMedian - stats.p50Luma
        val expGain = (1f + (medianDelta * 0.55f).coerceIn(-0.18f, 0.34f) * s).coerceIn(0.82f, 1.42f)

        val shadowLift = when {
            stats.isBacklitCenter -> 0.24f * s
            stats.p05Luma < 0.08f && stats.shadowClipFraction > 0.06f -> 0.16f * s
            stats.isLowLight -> 0.14f * s
            else -> 0.05f * s
        }.coerceIn(0f, 0.28f)

        val hiRecovery = when {
            stats.highlightClipFraction > 0.05f -> 0.20f * s
            stats.p95Luma > 0.90f -> 0.11f * s
            else -> 0.04f * s
        }.coerceIn(0f, 0.25f)

        // Subtle local contrast boost when image looks flat/hazy
        val contrast = if (stats.dynamicRangeSpread < 0.62f) 0.14f * s else 0.04f * s

        // Restrained gray-world white balance damping (only corrects strong unwanted casts)
        val avgChannel = (stats.meanRed + stats.meanGreen + stats.meanBlue) / 3f
        val rBias = if (avgChannel > 0.05f) (avgChannel / max(0.05f, stats.meanRed) - 1f) else 0f
        val gBias = if (avgChannel > 0.05f) (avgChannel / max(0.05f, stats.meanGreen) - 1f) else 0f
        val bBias = if (avgChannel > 0.05f) (avgChannel / max(0.05f, stats.meanBlue) - 1f) else 0f
        // Damped heavily (22%) so golden hour / candlelit warm mood stays authentic
        val rGain = (1f + (rBias * 0.22f).coerceIn(-0.08f, 0.08f) * s)
        val gGain = (1f + (gBias * 0.22f).coerceIn(-0.06f, 0.06f) * s)
        val bGain = (1f + (bBias * 0.22f).coerceIn(-0.08f, 0.08f) * s)

        val vib = if (stats.saturationMean < 0.28f) 0.16f * s else 0.05f * s
        return ToneAdjustPlan(
            exposureGain = expGain,
            shadowLift = shadowLift,
            highlightRecovery = hiRecovery,
            contrast = contrast,
            redGain = rGain,
            greenGain = gGain,
            blueGain = bGain,
            vibrance = vib,
            sharpen = 0.10f * s,
        )
    }

    /**
     * Nature & Landscape enhancement: natural greenery, clear sky depth, mild haze reduction.
     */
    fun buildNaturePlan(stats: ImageLightingStats, strength: Float): ToneAdjustPlan {
        val s = strength.coerceIn(0f, 1.3f)
        if (s <= 0.01f) return ToneAdjustPlan()
        val hazy = stats.dynamicRangeSpread < 0.68f && stats.p05Luma > 0.09f
        return ToneAdjustPlan(
            shadowLift = 0.08f * s,
            highlightRecovery = (if (stats.p95Luma > 0.88f) 0.18f else 0.08f) * s,
            contrast = (if (hazy) 0.16f else 0.08f) * s,
            vibrance = 0.18f * s,
            greeneryBoost = 0.22f * s,
            skyBoost = 0.20f * s,
            dehaze = (if (hazy) 0.22f else 0.08f) * s,
            sharpen = 0.18f * s,
        )
    }

    /**
     * Architecture enhancement: crisp lines, realistic material tones, controlled contrast.
     */
    fun buildArchitecturePlan(stats: ImageLightingStats, strength: Float): ToneAdjustPlan {
        val s = strength.coerceIn(0f, 1.3f)
        if (s <= 0.01f) return ToneAdjustPlan()
        val auto = buildAutoLightPlan(stats, s * 0.65f)
        return auto.copy(
            shadowLift = max(auto.shadowLift, 0.11f * s),
            highlightRecovery = max(auto.highlightRecovery, 0.14f * s),
            contrast = 0.15f * s,
            dehaze = 0.12f * s,
            sharpen = 0.24f * s,
            vibrance = 0.08f * s,
        )
    }

    /**
     * Indoor / Food / Product enhancement: appetizing separation without neon saturation,
     * warm ambience respected for indoor lighting.
     */
    fun buildFoodOrProductPlan(scene: SceneType, stats: ImageLightingStats, strength: Float): ToneAdjustPlan {
        val s = strength.coerceIn(0f, 1.3f)
        if (s <= 0.01f) return ToneAdjustPlan()
        return when (scene) {
            SceneType.FOOD -> ToneAdjustPlan(
                exposureGain = (1f + (if (stats.meanLuma < 0.44f) 0.10f else 0.03f) * s),
                shadowLift = 0.09f * s,
                highlightRecovery = 0.08f * s,
                contrast = 0.12f * s,
                vibrance = 0.16f * s,
                warmFoodBoost = 0.20f * s,
                sharpen = 0.18f * s,
            )
            SceneType.PRODUCT_OBJECT -> ToneAdjustPlan(
                exposureGain = (1f + (0.48f - stats.p50Luma).coerceIn(-0.08f, 0.16f) * 0.5f * s),
                shadowLift = 0.07f * s,
                highlightRecovery = 0.12f * s,
                contrast = 0.15f * s,
                vibrance = 0.10f * s,
                sharpen = 0.24f * s,
            )
            else -> ToneAdjustPlan( // INDOOR — preserve cozy tungsten warmth
                exposureGain = (1f + (0.45f - stats.p50Luma).coerceIn(-0.06f, 0.18f) * 0.5f * s),
                shadowLift = 0.13f * s,
                highlightRecovery = 0.10f * s,
                contrast = 0.08f * s,
                redGain = 1.02f,
                blueGain = 0.99f,
                vibrance = 0.09f * s,
                chromaDenoise = (if (stats.noiseEstimate > 0.22f) 0.35f else 0.16f) * s,
                sharpen = 0.10f * s,
            )
        }
    }

    /**
     * Low-Light & Night enhancement: shadow detail + chroma noise reduction while preserving night mood.
     */
    fun buildLowLightPlan(stats: ImageLightingStats, strength: Float): ToneAdjustPlan {
        val s = strength.coerceIn(0f, 1.3f)
        if (s <= 0.01f) return ToneAdjustPlan()
        val darkness = ((0.30f - stats.meanLuma) / 0.22f).coerceIn(0.25f, 1f)
        return ToneAdjustPlan(
            exposureGain = (1f + 0.24f * darkness * s).coerceIn(1f, 1.38f),
            shadowLift = (0.18f + 0.10f * darkness) * s,
            highlightRecovery = 0.14f * s, // keep streetlamps/neon controlled
            contrast = 0.09f * s,
            vibrance = 0.08f * s,
            chromaDenoise = (0.48f * darkness + 0.18f) * s,
            lumaDenoise = (0.20f * darkness) * s,
            sharpen = 0.08f * s,
        )
    }

    /**
     * Applies a [ToneAdjustPlan] in-place onto [pixels] with natural roll-off and selective colour protection.
     */
    fun applyTonePlan(pixels: IntArray, width: Int, height: Int, plan: ToneAdjustPlan) {
        if (pixels.isEmpty()) return

        // 1. Denoise first so contrast/sharpen don't amplify sensor noise
        if (plan.chromaDenoise > 0.03f || plan.lumaDenoise > 0.03f) {
            ImageAnalysisMath.applyChromaLumaDenoise(
                pixels = pixels,
                width = width,
                height = height,
                chromaStrength = plan.chromaDenoise,
                lumaStrength = plan.lumaDenoise,
            )
        }

        val cScale = (1f + plan.contrast * 0.55f).coerceIn(0.65f, 1.55f)
        val dehazeScale = (1f + plan.dehaze * 0.32f)
        val dehazeLift = -plan.dehaze * 0.045f

        for (i in pixels.indices) {
            val p = pixels[i]
            var r = ((p shr 16) and 0xFF) / 255f
            var g = ((p shr 8) and 0xFF) / 255f
            var b = (p and 0xFF) / 255f

            // White balance + exposure
            r = (r * plan.redGain * plan.exposureGain + plan.brightnessOffset).coerceIn(0f, 1f)
            g = (g * plan.greenGain * plan.exposureGain + plan.brightnessOffset).coerceIn(0f, 1f)
            b = (b * plan.blueGain * plan.exposureGain + plan.brightnessOffset).coerceIn(0f, 1f)

            val luma = 0.299f * r + 0.587f * g + 0.114f * b

            // Shadow lift & highlight roll-off recovery
            val shadowW = (1f - luma) * (1f - luma)
            val hiW = luma * luma
            val toneDelta = plan.shadowLift * shadowW - plan.highlightRecovery * hiW
            r = (r + toneDelta).coerceIn(0f, 1f)
            g = (g + toneDelta).coerceIn(0f, 1f)
            b = (b + toneDelta).coerceIn(0f, 1f)

            // Contrast & mild dehaze centered near mid-gray
            if (abs(cScale - 1f) > 0.01f || plan.dehaze > 0.01f) {
                r = ((r - 0.5f) * cScale * dehazeScale + 0.5f + dehazeLift).coerceIn(0f, 1f)
                g = ((g - 0.5f) * cScale * dehazeScale + 0.5f + dehazeLift).coerceIn(0f, 1f)
                b = ((b - 0.5f) * cScale * dehazeScale + 0.5f + dehazeLift).coerceIn(0f, 1f)
            }

            // Vibrance (protects already-saturated colours & skin tones)
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val sat = if (maxC > 0.001f) (maxC - minC) / maxC else 0f
            val skinProtect = 1f - ImageAnalysisMath.skinProbability((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt()) * 0.65f
            val effSatBoost = plan.saturation + plan.vibrance * (1f - sat) * skinProtect
            if (abs(effSatBoost) > 0.005f) {
                val nl = 0.299f * r + 0.587f * g + 0.114f * b
                val f = (1f + effSatBoost * 0.72f).coerceIn(0f, 1.8f)
                r = (nl + (r - nl) * f).coerceIn(0f, 1f)
                g = (nl + (g - nl) * f).coerceIn(0f, 1f)
                b = (nl + (b - nl) * f).coerceIn(0f, 1f)
            }

            // Scene-targeted selective color enrichment (greenery, sky blue, warm food)
            if (plan.greeneryBoost > 0.01f && g > r + 0.03f && g > b + 0.03f) {
                val gw = ((g - max(r, b)) * 3f).coerceIn(0f, 1f) * plan.greeneryBoost
                g = (g + gw * 0.14f).coerceIn(0f, 1f)
                b = (b - gw * 0.03f).coerceIn(0f, 1f)
            }
            if (plan.skyBoost > 0.01f && b > g + 0.02f && b > r + 0.06f) {
                val sw = ((b - r) * 2.5f).coerceIn(0f, 1f) * plan.skyBoost
                b = (b + sw * 0.12f).coerceIn(0f, 1f)
                r = (r - sw * 0.04f).coerceIn(0f, 1f)
            }
            if (plan.warmFoodBoost > 0.01f && r > b + 0.08f && g > b) {
                val fw = ((r - b) * 2f).coerceIn(0f, 1f) * plan.warmFoodBoost
                r = (r + fw * 0.11f).coerceIn(0f, 1f)
                g = (g + fw * 0.05f).coerceIn(0f, 1f)
            }

            pixels[i] = (p and 0xFF000000.toInt()) or
                ((r * 255f).toInt() shl 16) or
                ((g * 255f).toInt() shl 8) or
                (b * 255f).toInt()
        }

        // 2. Subtle adaptive sharpening
        if (plan.sharpen > 0.04f && width >= 4 && height >= 4) {
            applyMildUnsharp(pixels, width, height, plan.sharpen)
        }
    }

    private fun applyMildUnsharp(pixels: IntArray, width: Int, height: Int, strength: Float) {
        val k = (strength.coerceIn(0f, 1f) * 0.30f)
        val src = pixels.copyOf()
        for (y in 1 until height - 1) {
            val off = y * width
            for (x in 1 until width - 1) {
                val i = off + x
                val c = src[i]
                val l = src[i - 1]
                val r = src[i + 1]
                val u = src[i - width]
                val d = src[i + width]
                val rc = (c shr 16) and 0xFF
                val gc = (c shr 8) and 0xFF
                val bc = c and 0xFF
                val lr = 4 * rc - ((l shr 16) and 0xFF) - ((r shr 16) and 0xFF) - ((u shr 16) and 0xFF) - ((d shr 16) and 0xFF)
                val lg = 4 * gc - ((l shr 8) and 0xFF) - ((r shr 8) and 0xFF) - ((u shr 8) and 0xFF) - ((d shr 8) and 0xFF)
                val lb = 4 * bc - (l and 0xFF) - (r and 0xFF) - (u and 0xFF) - (d and 0xFF)
                // Suppress ringing noise below tiny threshold
                if (abs(lr) + abs(lg) + abs(lb) < 12) continue
                val nr = (rc + lr * k).toInt().coerceIn(0, 255)
                val ng = (gc + lg * k).toInt().coerceIn(0, 255)
                val nb = (bc + lb * k).toInt().coerceIn(0, 255)
                pixels[i] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
            }
        }
    }
}
