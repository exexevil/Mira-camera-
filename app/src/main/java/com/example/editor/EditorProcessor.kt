package com.example.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import com.example.ai.AIAnalysisResult
import com.example.ai.MiraAIEngine
import com.example.data.CustomFilterPresetEntity
import com.example.filters.FilterProcessor
import com.example.filters.MiraFilterCatalog
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Genuine off-thread computational photography processor powering both
 * responsive editor preview proxies and full-resolution exports.
 */
object EditorProcessor {

    fun render(
        source: Bitmap,
        recipe: EditRecipe,
        customPresets: List<CustomFilterPresetEntity> = emptyList(),
        highQualityEffects: Boolean = true,
        aiAnalysis: AIAnalysisResult? = null,
        aiEngine: MiraAIEngine? = null,
    ): Bitmap {
        // Step 0: Apply non-destructive on-device AI enhancements using cached analysis BEFORE crop/color/filter
        val aiOverrides = recipe.toAIEditorOverrides()
        val aiBase = if (aiAnalysis != null && aiEngine != null && aiOverrides.hasAnyActive) {
            aiEngine.applyOverridesSync(
                source = source,
                analysis = aiAnalysis,
                overrides = aiOverrides,
                maxDimension = if (highQualityEffects) 2560 else 1280,
            )
        } else {
            source
        }

        var working = applyGeometry(aiBase, recipe)
        if (aiBase !== source && working !== aiBase && !aiBase.isRecycled) {
            aiBase.recycle()
        }

        // Step 1: Apply integrated MIRA Filter base ColorMatrix
        val filter = MiraFilterCatalog.byId(recipe.filterId, customPresets)
        val combinedMatrix = FilterProcessor.buildColorMatrix(filter, recipe.filterIntensity)

        // Step 2: Light & Color adjustments via ColorMatrix
        val satBoost = (1f + recipe.saturation + recipe.vibrance * 0.45f).coerceIn(0f, 2.5f)
        combinedMatrix.postConcat(ColorMatrix().apply { setSaturation(satBoost) })

        if (abs(recipe.hue) > 0.005f) {
            combinedMatrix.postConcat(buildHueRotationMatrix(recipe.hue * 180f))
        }

        val contrastScale = (1f + recipe.contrast * 0.65f + recipe.clarity * 0.2f).coerceIn(0.35f, 2.2f)
        val exposureBias = (recipe.exposure * 72f) + (recipe.brightness * 56f)
        val contrastBias = (1f - contrastScale) * 128f
        val fadeLift = recipe.fade * 52f
        val fadeScale = 1f - recipe.fade * 0.2f

        val rGain = (1f + recipe.temperature * 0.18f + recipe.tint * 0.06f) * contrastScale * fadeScale
        val gGain = (1f - recipe.tint * 0.12f) * contrastScale * fadeScale
        val bGain = (1f - recipe.temperature * 0.18f + recipe.tint * 0.06f) * contrastScale * fadeScale
        val commonBias = exposureBias + contrastBias + fadeLift

        val toneMatrix = ColorMatrix(
            floatArrayOf(
                rGain, 0f, 0f, 0f, commonBias,
                0f, gGain, 0f, 0f, commonBias,
                0f, 0f, bGain, 0f, commonBias,
                0f, 0f, 0f, 1f, 0f,
            )
        )
        combinedMatrix.postConcat(toneMatrix)

        val result = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(combinedMatrix)
        }
        canvas.drawBitmap(working, 0f, 0f, paint)
        if (working !== source && !working.isRecycled) working.recycle()
        working = result

        // Step 3: Per-pixel tonal curve + shadows/highlights/whites/blacks + split-tone grading + HSL
        val needsPixelPass = recipe.hasToneCurveChanges() ||
            abs(recipe.highlights) > 0.01f ||
            abs(recipe.shadows) > 0.01f ||
            abs(recipe.whites) > 0.01f ||
            abs(recipe.blacks) > 0.01f ||
            abs(recipe.gradeShadowHue) > 0.01f ||
            abs(recipe.gradeHighlightHue) > 0.01f ||
            recipe.hsl.values.any { abs(it.hueShift) > 0.02f || abs(it.saturation) > 0.02f || abs(it.luminance) > 0.02f }

        if (needsPixelPass) {
            val lut = buildToneLut(recipe)
            applyToneAndGrading(working, lut, recipe)
        }

        // Step 4: Fast Unsharp-Mask sharpening when requested
        if (highQualityEffects && recipe.sharpen > 0.03f) {
            val sharpened = applySharpen(working, recipe.sharpen)
            if (sharpened !== working) {
                working.recycle()
                working = sharpened
            }
        }

        // Step 5: Vignette & Film Grain (combining filter + editor sliders)
        val totalVignette = (recipe.vignette + filter.vignette * recipe.filterIntensity).coerceIn(0f, 0.9f)
        if (totalVignette > 0.02f) {
            FilterProcessor.drawVignette(canvasFrom(working), working.width.toFloat(), working.height.toFloat(), totalVignette)
        }

        val totalGrain = (recipe.grain + filter.grain * recipe.filterIntensity).coerceIn(0f, 0.5f)
        if (highQualityEffects && totalGrain > 0.02f) {
            FilterProcessor.applyFastGrain(working, totalGrain)
        }

        return working
    }

    private fun canvasFrom(bitmap: Bitmap): Canvas = Canvas(bitmap)

    private fun applyGeometry(source: Bitmap, recipe: EditRecipe): Bitmap {
        if (!recipe.hasGeometricChanges()) return source
        val w = source.width
        val h = source.height
        val left = (recipe.cropLeft.coerceIn(0f, 0.95f) * w).toInt()
        val top = (recipe.cropTop.coerceIn(0f, 0.95f) * h).toInt()
        val right = (recipe.cropRight.coerceIn(recipe.cropLeft + 0.05f, 1f) * w).toInt()
        val bottom = (recipe.cropBottom.coerceIn(recipe.cropTop + 0.05f, 1f) * h).toInt()
        val cropW = (right - left).coerceAtLeast(16)
        val cropH = (bottom - top).coerceAtLeast(16)

        val matrix = Matrix().apply {
            if (recipe.flipHorizontal || recipe.flipVertical) {
                postScale(
                    if (recipe.flipHorizontal) -1f else 1f,
                    if (recipe.flipVertical) -1f else 1f,
                    cropW / 2f,
                    cropH / 2f,
                )
            }
            val totalAngle = (recipe.rotate90Steps * 90f) + recipe.straightenDeg
            if (abs(totalAngle) > 0.05f) {
                postRotate(totalAngle, cropW / 2f, cropH / 2f)
            }
        }
        return Bitmap.createBitmap(source, left, top, cropW, cropH, matrix, true)
    }

    /**
     * Builds a 256-entry luminance lookup table combining the 5-point tone curve
     * plus blacks, shadows, highlights, and whites adjustments.
     */
    fun buildToneLut(recipe: EditRecipe): IntArray {
        val xs = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        val ys = floatArrayOf(
            (recipe.curveBlacks + recipe.blacks * 0.18f).coerceIn(0f, 1f),
            (recipe.curveShadows + recipe.shadows * 0.22f).coerceIn(0f, 1f),
            recipe.curveMidtones.coerceIn(0f, 1f),
            (recipe.curveHighlights + recipe.highlights * 0.22f).coerceIn(0f, 1f),
            (recipe.curveWhites + recipe.whites * 0.18f).coerceIn(0f, 1f),
        )
        return IntArray(256) { i ->
            val x = i / 255f
            val y = interpolatePiecewise(xs, ys, x)
            (y * 255f).toInt().coerceIn(0, 255)
        }
    }

    private fun interpolatePiecewise(xs: FloatArray, ys: FloatArray, x: Float): Float {
        if (x <= xs.first()) return ys.first()
        if (x >= xs.last()) return ys.last()
        for (i in 0 until xs.lastIndex) {
            if (x <= xs[i + 1]) {
                val t = (x - xs[i]) / (xs[i + 1] - xs[i]).coerceAtLeast(0.0001f)
                // Smoothstep easing for natural photographic roll-off
                val smooth = t * t * (3f - 2f * t)
                return ys[i] + (ys[i + 1] - ys[i]) * smooth
            }
        }
        return x
    }

    private fun applyToneAndGrading(bitmap: Bitmap, lut: IntArray, recipe: EditRecipe) {
        val w = bitmap.width
        val h = bitmap.height
        val row = IntArray(w)
        val sGrade = recipe.gradeShadowHue * 28f
        val hGrade = recipe.gradeHighlightHue * 28f
        val hasHsl = recipe.hsl.values.any { abs(it.hueShift) > 0.02f || abs(it.saturation) > 0.02f || abs(it.luminance) > 0.02f }
        val hsv = FloatArray(3)

        for (y in 0 until h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val p = row[x]
                var r = lut[(p shr 16) and 0xFF]
                var g = lut[(p shr 8) and 0xFF]
                var b = lut[p and 0xFF]

                if (sGrade != 0f || hGrade != 0f) {
                    val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val sW = (1f - luma).coerceIn(0f, 1f)
                    val hW = luma.coerceIn(0f, 1f)
                    r = (r + sGrade * sW + hGrade * hW).toInt().coerceIn(0, 255)
                    b = (b - sGrade * sW - hGrade * hW).toInt().coerceIn(0, 255)
                }

                if (hasHsl) {
                    android.graphics.Color.RGBToHSV(r, g, b, hsv)
                    val hue = hsv[0]
                    var matched: HslAdjustment? = null
                    var bestWeight = 0f
                    recipe.hsl.forEach { (channel, adj) ->
                        val dist = kotlin.math.min(abs(hue - channel.hueCenterDeg), 360f - abs(hue - channel.hueCenterDeg))
                        if (dist < 40f) {
                            val weight = 1f - dist / 40f
                            if (weight > bestWeight) {
                                bestWeight = weight
                                matched = adj
                            }
                        }
                    }
                    if (matched != null && bestWeight > 0.05f) {
                        val m = matched!!
                        hsv[0] = (hsv[0] + m.hueShift * 35f * bestWeight + 360f) % 360f
                        hsv[1] = (hsv[1] + m.saturation * 0.55f * bestWeight).coerceIn(0f, 1f)
                        hsv[2] = (hsv[2] + m.luminance * 0.35f * bestWeight).coerceIn(0f, 1f)
                        val converted = android.graphics.Color.HSVToColor(hsv)
                        row[x] = (p and 0xFF000000.toInt()) or (converted and 0x00FFFFFF)
                        continue
                    }
                }
                row[x] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
            bitmap.setPixels(row, 0, w, 0, y, w, 1)
        }
    }

    private fun applySharpen(src: Bitmap, amount: Float): Bitmap {
        val w = src.width
        val h = src.height
        val strength = amount.coerceIn(0f, 1f) * 0.85f
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        // A 4-neighbour unsharp kernel only needs the previous/current/next rows.
        // Avoid two width*height IntArrays, which can add hundreds of MB on large photos.
        var previousRow = IntArray(w)
        var currentRow = IntArray(w)
        var nextRow = IntArray(w)
        val outputRow = IntArray(w)

        try {
            src.getPixels(currentRow, 0, w, 0, 0, w, 1)
            if (h > 1) {
                src.getPixels(nextRow, 0, w, 0, 1, w, 1)
            } else {
                currentRow.copyInto(nextRow)
            }

            for (y in 0 until h) {
                for (x in 0 until w) {
                    val c = currentRow[x]
                    if (x == 0 || x == w - 1 || y == 0 || y == h - 1) {
                        outputRow[x] = c
                        continue
                    }

                    val l = currentRow[x - 1]
                    val r = currentRow[x + 1]
                    val u = previousRow[x]
                    val d = nextRow[x]

                    val rc = (c shr 16) and 0xFF
                    val gc = (c shr 8) and 0xFF
                    val bc = c and 0xFF

                    val rLap = 4 * rc - ((l shr 16) and 0xFF) - ((r shr 16) and 0xFF) - ((u shr 16) and 0xFF) - ((d shr 16) and 0xFF)
                    val gLap = 4 * gc - ((l shr 8) and 0xFF) - ((r shr 8) and 0xFF) - ((u shr 8) and 0xFF) - ((d shr 8) and 0xFF)
                    val bLap = 4 * bc - (l and 0xFF) - (r and 0xFF) - (u and 0xFF) - (d and 0xFF)

                    val nr = (rc + rLap * strength * 0.35f).toInt().coerceIn(0, 255)
                    val ng = (gc + gLap * strength * 0.35f).toInt().coerceIn(0, 255)
                    val nb = (bc + bLap * strength * 0.35f).toInt().coerceIn(0, 255)
                    outputRow[x] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
                }
                result.setPixels(outputRow, 0, w, 0, y, w, 1)

                if (y + 1 < h) {
                    val recycledBuffer = previousRow
                    previousRow = currentRow
                    currentRow = nextRow
                    nextRow = recycledBuffer
                    val nextY = (y + 2).coerceAtMost(h - 1)
                    src.getPixels(nextRow, 0, w, 0, nextY, w, 1)
                }
            }
            return result
        } catch (t: Throwable) {
            if (!result.isRecycled) result.recycle()
            throw t
        }
    }

    private fun buildHueRotationMatrix(degrees: Float): ColorMatrix {
        val rad = Math.toRadians(degrees.toDouble())
        val cosV = cos(rad).toFloat()
        val sinV = sin(rad).toFloat()
        val lumR = 0.213f
        val lumG = 0.715f
        val lumB = 0.072f
        return ColorMatrix(
            floatArrayOf(
                lumR + cosV * (1 - lumR) + sinV * (-lumR), lumG + cosV * (-lumG) + sinV * (-lumG), lumB + cosV * (-lumB) + sinV * (1 - lumB), 0f, 0f,
                lumR + cosV * (-lumR) + sinV * 0.143f, lumG + cosV * (1 - lumG) + sinV * 0.140f, lumB + cosV * (-lumB) + sinV * (-0.283f), 0f, 0f,
                lumR + cosV * (-lumR) + sinV * (-(1 - lumR)), lumG + cosV * (-lumG) + sinV * lumG, lumB + cosV * (1 - lumB) + sinV * lumB, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            )
        )
    }
}
