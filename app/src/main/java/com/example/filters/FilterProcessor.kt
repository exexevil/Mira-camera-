package com.example.filters

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.min
import kotlin.random.Random

/**
 * Unified color-science pipeline ensuring live viewfinder preview,
 * carousel thumbnails, captured photos, and editor exports look consistent.
 */
object FilterProcessor {

    /**
     * Builds a 4x5 Android ColorMatrix interpolated between identity and the filter's look.
     */
    fun buildColorMatrix(filter: MiraFilter, intensity: Float = filter.defaultIntensity): ColorMatrix {
        val t = intensity.coerceIn(0f, 1f)
        if (t <= 0.001f || filter.id == "natural_pure") return ColorMatrix()

        val result = ColorMatrix()

        // 1. Monochrome or saturation
        val targetSat = if (filter.monochrome) 0f else filter.saturation
        val sat = lerp(1f, targetSat, t)
        val satMatrix = ColorMatrix().apply { setSaturation(sat) }
        result.postConcat(satMatrix)

        // 2. Sepia blend
        if (filter.sepiaAmount > 0.01f) {
            val s = filter.sepiaAmount * t
            val sepia = ColorMatrix(
                floatArrayOf(
                    lerp(1f, 0.393f, s), lerp(0f, 0.769f, s), lerp(0f, 0.189f, s), 0f, 0f,
                    lerp(0f, 0.349f, s), lerp(1f, 0.686f, s), lerp(0f, 0.168f, s), 0f, 0f,
                    lerp(0f, 0.272f, s), lerp(0f, 0.534f, s), lerp(1f, 0.131f, s), 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
            result.postConcat(sepia)
        }

        // 3. Temperature & tint via balanced RGB gain/bias
        val temp = filter.temperature * t
        val tint = filter.tint * t
        val rGain = lerp(1f, filter.redScale, t) * (1f + temp * 0.14f + tint * 0.05f)
        val gGain = lerp(1f, filter.greenScale, t) * (1f - tint * 0.1f)
        val bGain = lerp(1f, filter.blueScale, t) * (1f - temp * 0.15f + tint * 0.06f)

        // 4. Exposure & contrast + fade black-level lift
        val expOffset = filter.exposure * t * 64f
        val contrast = lerp(1f, filter.contrast, t)
        val contrastOffset = (1f - contrast) * 128f
        val fadeLift = filter.fade * t * 52f

        val rBias = contrastOffset + expOffset + fadeLift + filter.redOffset * t
        val gBias = contrastOffset + expOffset + fadeLift + filter.greenOffset * t
        val bBias = contrastOffset + expOffset + fadeLift + filter.blueOffset * t

        val scale = 1f - filter.fade * t * 0.2f
        val toneMatrix = ColorMatrix(
            floatArrayOf(
                rGain * contrast * scale, 0f, 0f, 0f, rBias,
                0f, gGain * contrast * scale, 0f, 0f, gBias,
                0f, 0f, bGain * contrast * scale, 0f, bBias,
                0f, 0f, 0f, 1f, 0f,
            )
        )
        result.postConcat(toneMatrix)
        return result
    }

    /**
     * Converts an Android ColorMatrix array to a Compose ColorFilter matrix.
     */
    fun toComposeColorFilter(
        filter: MiraFilter,
        intensity: Float = filter.defaultIntensity,
    ): androidx.compose.ui.graphics.ColorFilter {
        val m = buildColorMatrix(filter, intensity)
        return androidx.compose.ui.graphics.ColorFilter.colorMatrix(
            androidx.compose.ui.graphics.ColorMatrix(m.array)
        )
    }

    /**
     * Applies filter (color matrix + optional vignette + optional film grain) to a Bitmap.
     * Safe to invoke off the main UI thread.
     */
    fun applyFilter(
        source: Bitmap,
        filter: MiraFilter,
        intensity: Float = filter.defaultIntensity,
    ): Bitmap {
        val t = intensity.coerceIn(0f, 1f)
        if (t <= 0.001f || filter.id == "natural_pure") return source

        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildColorMatrix(filter, t))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        val vig = filter.vignette * t
        if (vig > 0.02f) {
            drawVignette(canvas, out.width.toFloat(), out.height.toFloat(), vig)
        }

        val grain = filter.grain * t
        if (grain > 0.02f) {
            applyFastGrain(out, grain)
        }

        return out
    }

    fun drawVignette(canvas: Canvas, width: Float, height: Float, amount: Float) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = (kotlin.math.hypot(cx.toDouble(), cy.toDouble())).toFloat().coerceAtLeast(1f)
        val alpha = (amount.coerceIn(0f, 1f) * 210f).toInt()
        val grad = RadialGradient(
            cx,
            cy,
            radius,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(alpha, 0, 0, 0)),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = grad }
        canvas.drawRect(0f, 0f, width, height, paint)
    }

    fun applyFastGrain(bitmap: Bitmap, amount: Float) {
        val w = bitmap.width
        val h = bitmap.height
        val strength = (amount.coerceIn(0f, 0.6f) * 48f).toInt()
        if (strength <= 0) return

        // Process in row chunks to stay memory-safe on mid/low-range devices
        val rowBuffer = IntArray(w)
        val rng = Random(42)
        for (y in 0 until h) {
            bitmap.getPixels(rowBuffer, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val p = rowBuffer[x]
                val n = rng.nextInt(-strength, strength + 1)
                val r = (((p shr 16) and 0xFF) + n).coerceIn(0, 255)
                val g = (((p shr 8) and 0xFF) + n).coerceIn(0, 255)
                val b = ((p and 0xFF) + n).coerceIn(0, 255)
                rowBuffer[x] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
            bitmap.setPixels(rowBuffer, 0, w, 0, y, w, 1)
        }
    }

    /**
     * Generates a rich, color-accurate miniature reference bitmap (landscape + skin tone + sky)
     * used as a fallback thumbnail base before the first live camera frame arrives,
     * ensuring every filter tile visibly demonstrates its true tonal character.
     */
    fun createStudioReferenceBitmap(sizePx: Int = 140): Bitmap {
        val s = sizePx.coerceIn(64, 240)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val sky = android.graphics.LinearGradient(
            0f, 0f, 0f, s * 0.65f,
            intArrayOf(Color.rgb(42, 92, 168), Color.rgb(156, 198, 224), Color.rgb(245, 206, 162)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, s.toFloat(), s * 0.65f, Paint().apply { shader = sky })

        // Warm sunlit ridge
        val ground = android.graphics.LinearGradient(
            0f, s * 0.6f, 0f, s.toFloat(),
            intArrayOf(Color.rgb(58, 92, 62), Color.rgb(28, 34, 30)),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, s * 0.6f, s.toFloat(), s.toFloat(), Paint().apply { shader = ground })

        // Sun highlight orb
        canvas.drawCircle(
            s * 0.68f, s * 0.34f, min(s * 0.14f, 22f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 232, 186) }
        )

        // Foreground skin-tone / portrait swatch circle
        canvas.drawCircle(
            s * 0.34f, s * 0.72f, s * 0.17f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(218, 158, 128) }
        )
        // Crimson accent
        canvas.drawCircle(
            s * 0.72f, s * 0.76f, s * 0.11f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(210, 74, 72) }
        )
        return bmp
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
