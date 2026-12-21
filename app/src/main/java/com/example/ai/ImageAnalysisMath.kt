package com.example.ai

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin computational photography math utilities.
 * Zero OpenCV/cloud dependencies and 100% JVM unit-testable.
 */
object ImageAnalysisMath {

    /**
     * Analyzes ARGB pixel array to derive genuine photometric, white-balance,
     * color-distribution, edge-density, and noise statistics.
     */
    fun analyzePixels(pixels: IntArray, width: Int, height: Int, stride: Int = 2): ImageLightingStats {
        if (pixels.isEmpty() || width < 4 || height < 4) return ImageLightingStats()
        val step = stride.coerceAtLeast(1)
        val hist = IntArray(64)
        var count = 0
        var sumLuma = 0.0
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var sumSat = 0.0
        var shadowClip = 0
        var highClip = 0
        var greenCount = 0
        var skyCount = 0
        var warmCount = 0
        var edgeHits = 0
        var edgeSamples = 0
        var noiseAccum = 0.0
        var noiseSamples = 0
        var centerLumaSum = 0.0
        var centerCount = 0
        var borderLumaSum = 0.0
        var borderCount = 0

        val cx0 = width * 0.28f
        val cx1 = width * 0.72f
        val cy0 = height * 0.25f
        val cy1 = height * 0.75f

        var y = 0
        while (y < height) {
            val rowOff = y * width
            var x = 0
            while (x < width) {
                val p = pixels[rowOff + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val sat = if (maxC > 0) (maxC - minC).toFloat() / maxC.toFloat() else 0f

                count++
                sumLuma += luma
                sumR += r / 255.0
                sumG += g / 255.0
                sumB += b / 255.0
                sumSat += sat
                hist[(luma * 63f).toInt().coerceIn(0, 63)]++

                if (luma <= 0.04f) shadowClip++
                if (luma >= 0.96f) highClip++

                // Natural foliage detection (green dominant over red & blue with moderate sat)
                if (g > r + 10 && g > b + 8 && sat > 0.14f && luma in 0.08f..0.85f) {
                    greenCount++
                }
                // Sky detection (upper half, blue dominant, moderate-to-bright luminance)
                if (y < height * 0.58f && b > g + 6 && b > r + 16 && luma > 0.30f && sat > 0.12f) {
                    skyCount++
                }
                // Warm food / product tone band (rich reds/oranges/ambers)
                if (r > b + 28 && r >= g && g > b + 8 && sat > 0.25f && luma in 0.18f..0.88f) {
                    warmCount++
                }

                if (x >= cx0 && x <= cx1 && y >= cy0 && y <= cy1) {
                    centerLumaSum += luma
                    centerCount++
                } else {
                    borderLumaSum += luma
                    borderCount++
                }

                // Local gradient for edge density + Laplacian proxy for noise estimate
                if (x + step < width && y + step < height) {
                    val pr = pixels[rowOff + x + step]
                    val pd = pixels[(y + step) * width + x]
                    val lumaR = (0.299f * ((pr shr 16) and 0xFF) + 0.587f * ((pr shr 8) and 0xFF) + 0.114f * (pr and 0xFF)) / 255f
                    val lumaD = (0.299f * ((pd shr 16) and 0xFF) + 0.587f * ((pd shr 8) and 0xFF) + 0.114f * (pd and 0xFF)) / 255f
                    val grad = abs(luma - lumaR) + abs(luma - lumaD)
                    edgeSamples++
                    if (grad > 0.14f) edgeHits++
                    if (grad < 0.08f) {
                        noiseAccum += grad
                        noiseSamples++
                    }
                }
                x += step
            }
            y += step
        }

        if (count == 0) return ImageLightingStats()
        val p05 = percentileFromHist(hist, count, 0.05f)
        val p50 = percentileFromHist(hist, count, 0.50f)
        val p95 = percentileFromHist(hist, count, 0.95f)
        val meanCenter = if (centerCount > 0) (centerLumaSum / centerCount).toFloat() else (sumLuma / count).toFloat()
        val meanBorder = if (borderCount > 0) (borderLumaSum / borderCount).toFloat() else (sumLuma / count).toFloat()

        return ImageLightingStats(
            meanLuma = (sumLuma / count).toFloat(),
            p05Luma = p05,
            p50Luma = p50,
            p95Luma = p95,
            shadowClipFraction = shadowClip.toFloat() / count,
            highlightClipFraction = highClip.toFloat() / count,
            meanRed = (sumR / count).toFloat(),
            meanGreen = (sumG / count).toFloat(),
            meanBlue = (sumB / count).toFloat(),
            saturationMean = (sumSat / count).toFloat(),
            greeneryRatio = greenCount.toFloat() / count,
            skyBlueRatio = skyCount.toFloat() / count,
            warmFoodRatio = warmCount.toFloat() / count,
            edgeDensity = if (edgeSamples > 0) edgeHits.toFloat() / edgeSamples else 0f,
            noiseEstimate = if (noiseSamples > 0) (noiseAccum / noiseSamples * 4.5f).toFloat().coerceIn(0f, 1f) else 0f,
            dynamicRangeSpread = (p95 - p05).coerceIn(0f, 1f),
            centerBorderLumaDiff = meanCenter - meanBorder,
        )
    }

    private fun percentileFromHist(hist: IntArray, total: Int, fraction: Float): Float {
        val target = (total * fraction).toInt()
        var acc = 0
        for (i in hist.indices) {
            acc += hist[i]
            if (acc >= target) return i / 63f
        }
        return 1f
    }

    /**
     * O(W*H) Fast Guided Filter (He et al.) using sliding box mean averages.
     * Refines coarse segmentation masks cleanly along hair, ears, fur, and product edges.
     */
    fun guidedFilterMask(
        guideLuma: FloatArray,
        mask: FloatArray,
        width: Int,
        height: Int,
        radius: Int = 5,
        eps: Float = 0.0025f,
    ): FloatArray {
        val n = width * height
        if (n == 0 || guideLuma.size != n || mask.size != n) return mask
        val r = radius.coerceIn(1, max(1, min(width, height) / 4))

        val meanI = boxMean(guideLuma, width, height, r)
        val meanP = boxMean(mask, width, height, r)

        val ip = FloatArray(n) { guideLuma[it] * mask[it] }
        val ii = FloatArray(n) { guideLuma[it] * guideLuma[it] }
        val meanIP = boxMean(ip, width, height, r)
        val meanII = boxMean(ii, width, height, r)

        val a = FloatArray(n)
        val b = FloatArray(n)
        for (i in 0 until n) {
            val covIP = meanIP[i] - meanI[i] * meanP[i]
            val varI = (meanII[i] - meanI[i] * meanI[i]).coerceAtLeast(0f)
            val ai = covIP / (varI + eps)
            a[i] = ai
            b[i] = meanP[i] - ai * meanI[i]
        }

        val meanA = boxMean(a, width, height, r)
        val meanB = boxMean(b, width, height, r)
        return FloatArray(n) { i ->
            (meanA[i] * guideLuma[i] + meanB[i]).coerceIn(0f, 1f)
        }
    }

    /**
     * O(W*H) separable box mean filter with clamped border indices.
     */
    fun boxMean(src: FloatArray, width: Int, height: Int, radius: Int): FloatArray {
        val tmp = FloatArray(width * height)
        val out = FloatArray(width * height)
        val r = radius.coerceAtLeast(1)

        // Horizontal pass
        for (y in 0 until height) {
            val off = y * width
            var sum = 0f
            for (k in -r..r) {
                sum += src[off + k.coerceIn(0, width - 1)]
            }
            val denom = (2 * r + 1).toFloat()
            tmp[off] = sum / denom
            for (x in 1 until width) {
                val addIdx = (x + r).coerceAtMost(width - 1)
                val subIdx = (x - r - 1).coerceAtLeast(0)
                sum += src[off + addIdx] - src[off + subIdx]
                tmp[off + x] = sum / denom
            }
        }

        // Vertical pass
        val denom = (2 * r + 1).toFloat()
        for (x in 0 until width) {
            var sum = 0f
            for (k in -r..r) {
                sum += tmp[k.coerceIn(0, height - 1) * width + x]
            }
            out[x] = sum / denom
            for (y in 1 until height) {
                val addY = (y + r).coerceAtMost(height - 1)
                val subY = (y - r - 1).coerceAtLeast(0)
                sum += tmp[addY * width + x] - tmp[subY * width + x]
                out[y * width + x] = sum / denom
            }
        }
        return out
    }

    /**
     * Multi-pass separable box blur approximating a natural smooth circular bokeh kernel.
     */
    fun separableBlurArgb(pixels: IntArray, width: Int, height: Int, radius: Int, passes: Int = 2): IntArray {
        if (radius <= 0 || width < 4 || height < 4) return pixels.copyOf()
        val r = radius.coerceIn(1, max(1, min(width, height) / 3))
        var src = pixels.copyOf()
        val tmp = IntArray(src.size)
        val dst = IntArray(src.size)
        val kernel = 2 * r + 1

        repeat(passes.coerceIn(1, 3)) {
            // Horizontal pass
            for (y in 0 until height) {
                val off = y * width
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (k in -r..r) {
                    val p = src[off + k.coerceIn(0, width - 1)]
                    sumR += (p shr 16) and 0xFF
                    sumG += (p shr 8) and 0xFF
                    sumB += p and 0xFF
                }
                tmp[off] = (0xFF shl 24) or ((sumR / kernel) shl 16) or ((sumG / kernel) shl 8) or (sumB / kernel)
                for (x in 1 until width) {
                    val pAdd = src[off + (x + r).coerceAtMost(width - 1)]
                    val pSub = src[off + (x - r - 1).coerceAtLeast(0)]
                    sumR += ((pAdd shr 16) and 0xFF) - ((pSub shr 16) and 0xFF)
                    sumG += ((pAdd shr 8) and 0xFF) - ((pSub shr 8) and 0xFF)
                    sumB += (pAdd and 0xFF) - (pSub and 0xFF)
                    tmp[off + x] = (0xFF shl 24) or ((sumR / kernel) shl 16) or ((sumG / kernel) shl 8) or (sumB / kernel)
                }
            }

            // Vertical pass
            for (x in 0 until width) {
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (k in -r..r) {
                    val p = tmp[k.coerceIn(0, height - 1) * width + x]
                    sumR += (p shr 16) and 0xFF
                    sumG += (p shr 8) and 0xFF
                    sumB += p and 0xFF
                }
                dst[x] = (0xFF shl 24) or ((sumR / kernel) shl 16) or ((sumG / kernel) shl 8) or (sumB / kernel)
                for (y in 1 until height) {
                    val pAdd = tmp[(y + r).coerceAtMost(height - 1) * width + x]
                    val pSub = tmp[(y - r - 1).coerceAtLeast(0) * width + x]
                    sumR += ((pAdd shr 16) and 0xFF) - ((pSub shr 16) and 0xFF)
                    sumG += ((pAdd shr 8) and 0xFF) - ((pSub shr 8) and 0xFF)
                    sumB += (pAdd and 0xFF) - (pSub and 0xFF)
                    dst[y * width + x] = (0xFF shl 24) or ((sumR / kernel) shl 16) or ((sumG / kernel) shl 8) or (sumB / kernel)
                }
            }
            System.arraycopy(dst, 0, src, 0, dst.size)
        }
        return src
    }

    /**
     * Bilinearly samples a normalized [0f..1f] mask onto target image dimensions.
     */
    fun sampleMaskBilinear(
        mask: FloatArray,
        maskW: Int,
        maskH: Int,
        nx: Float,
        ny: Float,
    ): Float {
        val fx = (nx * (maskW - 1)).coerceIn(0f, (maskW - 1).toFloat())
        val fy = (ny * (maskH - 1)).coerceIn(0f, (maskH - 1).toFloat())
        val x0 = fx.toInt()
        val y0 = fy.toInt()
        val x1 = (x0 + 1).coerceAtMost(maskW - 1)
        val y1 = (y0 + 1).coerceAtMost(maskH - 1)
        val tx = fx - x0
        val ty = fy - y0
        val v00 = mask[y0 * maskW + x0]
        val v10 = mask[y0 * maskW + x1]
        val v01 = mask[y1 * maskW + x0]
        val v11 = mask[y1 * maskW + x1]
        val top = v00 + (v10 - v00) * tx
        val bot = v01 + (v11 - v01) * tx
        return (top + (bot - top) * ty).coerceIn(0f, 1f)
    }

    /**
     * Fast edge-preserving bilateral filter on an ARGB region or image for natural tone evening
     * and shadow denoising without wiping fine detail.
     */
    fun bilateralSmoothPatch(
        pixels: IntArray,
        width: Int,
        height: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        radius: Int = 2,
        rangeSigma: Float = 26f,
    ): IntArray {
        val out = pixels.copyOf()
        val r = radius.coerceIn(1, 4)
        val invTwoSigmaR2 = 1f / (2f * rangeSigma * rangeSigma)
        val sx0 = x0.coerceIn(0, width - 1)
        val sy0 = y0.coerceIn(0, height - 1)
        val sx1 = x1.coerceIn(sx0, width - 1)
        val sy1 = y1.coerceIn(sy0, height - 1)

        for (y in sy0..sy1) {
            val rowOff = y * width
            for (x in sx0..sx1) {
                val c = pixels[rowOff + x]
                val cr = (c shr 16) and 0xFF
                val cg = (c shr 8) and 0xFF
                val cb = c and 0xFF
                var wSum = 0f
                var rSum = 0f
                var gSum = 0f
                var bSum = 0f

                val ny0 = (y - r).coerceAtLeast(0)
                val ny1 = (y + r).coerceAtMost(height - 1)
                val nx0 = (x - r).coerceAtLeast(0)
                val nx1 = (x + r).coerceAtMost(width - 1)

                for (ny in ny0..ny1) {
                    val nOff = ny * width
                    for (nx in nx0..nx1) {
                        val np = pixels[nOff + nx]
                        val nr = (np shr 16) and 0xFF
                        val ng = (np shr 8) and 0xFF
                        val nb = np and 0xFF
                        val dr = (nr - cr).toFloat()
                        val dg = (ng - cg).toFloat()
                        val db = (nb - cb).toFloat()
                        val rangeDist2 = dr * dr + dg * dg + db * db
                        val w = exp(-rangeDist2 * invTwoSigmaR2)
                        wSum += w
                        rSum += nr * w
                        gSum += ng * w
                        bSum += nb * w
                    }
                }
                val inv = if (wSum > 0f) 1f / wSum else 1f
                val outR = (rSum * inv).toInt().coerceIn(0, 255)
                val outG = (gSum * inv).toInt().coerceIn(0, 255)
                val outB = (bSum * inv).toInt().coerceIn(0, 255)
                out[rowOff + x] = (c and 0xFF000000.toInt()) or (outR shl 16) or (outG shl 8) or outB
            }
        }
        return out
    }

    /**
     * Chroma-focused + gentle edge-aware luminance denoising suited for low-light photos.
     */
    fun applyChromaLumaDenoise(
        pixels: IntArray,
        width: Int,
        height: Int,
        chromaStrength: Float,
        lumaStrength: Float,
    ) {
        if (chromaStrength <= 0.02f && lumaStrength <= 0.02f) return
        val n = width * height
        if (n == 0 || pixels.size != n) return
        val yArr = FloatArray(n)
        val uArr = FloatArray(n)
        val vArr = FloatArray(n)

        for (i in 0 until n) {
            val p = pixels[i]
            val r = ((p shr 16) and 0xFF).toFloat()
            val g = ((p shr 8) and 0xFF).toFloat()
            val b = (p and 0xFF).toFloat()
            yArr[i] = 0.299f * r + 0.587f * g + 0.114f * b
            uArr[i] = -0.168736f * r - 0.331264f * g + 0.5f * b
            vArr[i] = 0.5f * r - 0.418688f * g - 0.081312f * b
        }

        val smoothU = if (chromaStrength > 0.02f) boxMean(uArr, width, height, 2) else uArr
        val smoothV = if (chromaStrength > 0.02f) boxMean(vArr, width, height, 2) else vArr
        val smoothY = if (lumaStrength > 0.02f) boxMean(yArr, width, height, 1) else yArr

        val cw = chromaStrength.coerceIn(0f, 0.85f)
        val lw = lumaStrength.coerceIn(0f, 0.45f)

        for (i in 0 until n) {
            val p = pixels[i]
            // Reduce luma smoothing across strong edges to preserve detail
            val edgeDiff = abs(yArr[i] - smoothY[i])
            val edgeProtect = (1f - edgeDiff / 26f).coerceIn(0f, 1f)
            val y = yArr[i] + (smoothY[i] - yArr[i]) * lw * edgeProtect
            val u = uArr[i] + (smoothU[i] - uArr[i]) * cw
            val v = vArr[i] + (smoothV[i] - vArr[i]) * cw

            val r = (y + 1.402f * v).toInt().coerceIn(0, 255)
            val g = (y - 0.344136f * u - 0.714136f * v).toInt().coerceIn(0, 255)
            val b = (y + 1.772f * u).toInt().coerceIn(0, 255)
            pixels[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }
    }

    /**
     * Gentle heuristic check for YCbCr natural human skin tone (inclusive across skin tones).
     * Used strictly inside detected face regions to protect eyes, hair, and background.
     */
    fun skinProbability(r: Int, g: Int, b: Int): Float {
        val y = 0.299f * r + 0.587f * g + 0.114f * b
        if (y < 32f || y > 248f) return 0f
        val cb = 128f - 0.168736f * r - 0.331264f * g + 0.5f * b
        val cr = 128f + 0.5f * r - 0.418688f * g - 0.081312f * b
        val dCb = (cb - 107f) / 24f
        val dCr = (cr - 152f) / 24f
        val dist2 = dCb * dCb + dCr * dCr
        if (dist2 > 2.4f) return 0f
        return exp(-dist2 * 0.85f).coerceIn(0f, 1f)
    }

    fun rgbToLuma(r: Int, g: Int, b: Int): Float =
        (0.299f * r + 0.587f * g + 0.114f * b) / 255f

    fun extractLumaArray(pixels: IntArray): FloatArray = FloatArray(pixels.size) { i ->
        val p = pixels[i]
        rgbToLuma((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
    }

    fun colorDistance(p1: Int, p2: Int): Float {
        val dr = ((p1 shr 16) and 0xFF) - ((p2 shr 16) and 0xFF)
        val dg = ((p1 shr 8) and 0xFF) - ((p2 shr 8) and 0xFF)
        val db = (p1 and 0xFF) - (p2 and 0xFF)
        return sqrt((dr * dr + dg * dg + db * db).toFloat())
    }
}
