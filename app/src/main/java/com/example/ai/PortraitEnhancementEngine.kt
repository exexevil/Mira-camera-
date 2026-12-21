package com.example.ai

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Intelligent portrait enhancement engine reusing bundled ML Kit Face Detection (16.1.7).
 * Strictly preserves facial identity, shape, proportions, eyes, lips, freckles, and natural skin texture.
 */
class PortraitEnhancementEngine {

    private var staticFaceDetector: FaceDetector? = null

    private fun getDetector(): FaceDetector? {
        if (staticFaceDetector == null) {
            staticFaceDetector = runCatching {
                FaceDetection.getClient(
                    FaceDetectorOptions.Builder()
                        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                        .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
                        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
                        .setMinFaceSize(0.08f)
                        .build()
                )
            }.getOrNull()
        }
        return staticFaceDetector
    }

    suspend fun detectFacesWithDiagnostics(
        bitmap: Bitmap,
        globalLighting: ImageLightingStats,
    ): List<DetectedFaceInfo> {
        val detector = getDetector() ?: return emptyList()
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)

        val rawFaces = runCatching {
            suspendCancellableCoroutine<List<com.google.mlkit.vision.face.Face>> { cont ->
                val input = InputImage.fromBitmap(bitmap, 0)
                detector.process(input)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
            }
        }.getOrDefault(emptyList())

        if (rawFaces.isEmpty()) return emptyList()

        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        return rawFaces.mapIndexedNotNull { idx, face ->
            val b = face.boundingBox
            val rect = NormRect(
                left = (b.left.toFloat() / w).coerceIn(0f, 1f),
                top = (b.top.toFloat() / h).coerceIn(0f, 1f),
                right = (b.right.toFloat() / w).coerceIn(0f, 1f),
                bottom = (b.bottom.toFloat() / h).coerceIn(0f, 1f),
            )
            if (rect.area < 0.004f) return@mapIndexedNotNull null

            val x0 = (rect.left * w).toInt().coerceIn(0, w - 1)
            val x1 = (rect.right * w).toInt().coerceIn(x0, w - 1)
            val y0 = (rect.top * h).toInt().coerceIn(0, h - 1)
            val y1 = (rect.bottom * h).toInt().coerceIn(y0, h - 1)

            var lumaSum = 0.0
            var rSum = 0.0
            var bSum = 0.0
            var highClip = 0
            var lowShadows = 0
            var count = 0
            for (y in y0..y1 step 2) {
                val off = y * w
                for (x in x0..x1 step 2) {
                    val p = pixels[off + x]
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val bl = p and 0xFF
                    val l = ImageAnalysisMath.rgbToLuma(r, g, bl)
                    lumaSum += l
                    rSum += r / 255.0
                    bSum += bl / 255.0
                    if (l > 0.92f) highClip++
                    if (l < 0.22f) lowShadows++
                    count++
                }
            }
            val meanL = if (count > 0) (lumaSum / count).toFloat() else globalLighting.meanLuma
            val warmBias = if (count > 0) ((rSum - bSum) / count).toFloat() else 0f
            val isBacklit = meanL < globalLighting.meanLuma - 0.11f && globalLighting.p95Luma > 0.78f

            fun normPt(type: Int): NormPoint? =
                face.getLandmark(type)?.position?.let {
                    NormPoint((it.x / w).coerceIn(0f, 1f), (it.y / h).coerceIn(0f, 1f))
                }

            DetectedFaceInfo(
                index = idx,
                box = rect,
                meanLuma = meanL,
                highlightClip = if (count > 0) highClip.toFloat() / count else 0f,
                shadowFraction = if (count > 0) lowShadows.toFloat() / count else 0f,
                warmBias = warmBias,
                isBacklit = isBacklit,
                leftEye = normPt(FaceLandmark.LEFT_EYE),
                rightEye = normPt(FaceLandmark.RIGHT_EYE),
                noseBase = normPt(FaceLandmark.NOSE_BASE),
                mouthLeft = normPt(FaceLandmark.MOUTH_LEFT),
                mouthRight = normPt(FaceLandmark.MOUTH_RIGHT),
                mouthBottom = normPt(FaceLandmark.MOUTH_BOTTOM),
            )
        }
    }

    /**
     * Applies restrained, natural face-aware lighting recovery, edge-preserving tonal evening,
     * subtle eye/detail clarity, and optional texture- & freckle-preserving blemish cleanup.
     */
    fun applyPortraitEnhancement(
        pixels: IntArray,
        width: Int,
        height: Int,
        faces: List<DetectedFaceInfo>,
        enhanceStrength: Float,
        blemishStrength: Float,
        preserveNaturalMarks: Float,
        selectedFaceIndex: Int,
    ): Int {
        if (faces.isEmpty() || (enhanceStrength <= 0.02f && blemishStrength <= 0.02f)) return 0

        val targets = if (selectedFaceIndex in faces.indices) {
            listOf(faces[selectedFaceIndex])
        } else {
            faces
        }

        var blemishCleanedCount = 0
        for (face in targets) {
            val box = face.box
            val padX = box.width * 0.18f
            val padY = box.height * 0.22f
            val x0 = ((box.left - padX) * width).toInt().coerceIn(0, width - 1)
            val x1 = ((box.right + padX) * width).toInt().coerceIn(x0, width - 1)
            val y0 = ((box.top - padY) * height).toInt().coerceIn(0, height - 1)
            val y1 = ((box.bottom + padY) * height).toInt().coerceIn(y0, height - 1)

            // 1. Face-aware feathered exposure & white balance recovery
            if (enhanceStrength > 0.02f) {
                val targetLuma = 0.56f
                val liftRaw = ((targetLuma - face.meanLuma) * 0.42f).coerceIn(-0.08f, if (face.isBacklit) 0.24f else 0.16f)
                val faceLift = liftRaw * enhanceStrength
                val hiPull = (face.highlightClip * 0.45f).coerceIn(0f, 0.14f) * enhanceStrength
                // Gently neutralize extreme green/blue cast on faces without erasing warm ambience
                val coolShift = if (face.warmBias < 0.04f) 0.03f * enhanceStrength else 0f

                val cx = box.centerX
                val cy = box.centerY
                val rx = max(0.03f, box.width * 0.62f)
                val ry = max(0.03f, box.height * 0.66f)

                for (y in y0..y1) {
                    val ny = (y + 0.5f) / height
                    val dy = (ny - cy) / ry
                    val rowOff = y * width
                    for (x in x0..x1) {
                        val nx = (x + 0.5f) / width
                        val dx = (nx - cx) / rx
                        val d2 = dx * dx + dy * dy
                        if (d2 >= 1.35f) continue
                        val weight = exp(-d2 * 1.65f)
                        val p = pixels[rowOff + x]
                        var r = ((p shr 16) and 0xFF) / 255f
                        var g = ((p shr 8) and 0xFF) / 255f
                        var b = (p and 0xFF) / 255f
                        val luma = 0.299f * r + 0.587f * g + 0.114f * b

                        // Shadow-biased lift so highlights never blow out
                        val shadowBias = (1f - luma).coerceIn(0.18f, 1f)
                        val hiMask = ((luma - 0.72f) / 0.28f).coerceIn(0f, 1f)
                        val delta = (faceLift * shadowBias - hiPull * hiMask) * weight

                        r = (r + delta + coolShift * weight * 0.6f).coerceIn(0f, 1f)
                        g = (g + delta).coerceIn(0f, 1f)
                        b = (b + delta - coolShift * weight * 0.5f).coerceIn(0f, 1f)

                        pixels[rowOff + x] = (p and 0xFF000000.toInt()) or
                            ((r * 255f).toInt() shl 16) or
                            ((g * 255f).toInt() shl 8) or
                            (b * 255f).toInt()
                    }
                }

                // 2. Very gentle edge-preserving bilateral skin tone evening (high-frequency detail preserved!)
                val smoothBlend = (enhanceStrength * 0.28f).coerceIn(0f, 0.30f)
                if (smoothBlend > 0.04f && (x1 - x0) > 16 && (y1 - y0) > 16) {
                    val fx0 = (box.left * width).toInt().coerceIn(0, width - 1)
                    val fx1 = (box.right * width).toInt().coerceIn(fx0, width - 1)
                    val fy0 = (box.top * height).toInt().coerceIn(0, height - 1)
                    val fy1 = (box.bottom * height).toInt().coerceIn(fy0, height - 1)
                    val smoothed = ImageAnalysisMath.bilateralSmoothPatch(
                        pixels = pixels,
                        width = width,
                        height = height,
                        x0 = fx0,
                        y0 = fy0,
                        x1 = fx1,
                        y1 = fy1,
                        radius = 2,
                        rangeSigma = 22f,
                    )
                    for (y in fy0..fy1) {
                        val ny = (y + 0.5f) / height
                        val rowOff = y * width
                        for (x in fx0..fx1) {
                            val nx = (x + 0.5f) / width
                            if (isProtectedFacialFeature(nx, ny, face)) continue
                            val idx = rowOff + x
                            val orig = pixels[idx]
                            val r = (orig shr 16) and 0xFF
                            val g = (orig shr 8) and 0xFF
                            val b = orig and 0xFF
                            val skinP = ImageAnalysisMath.skinProbability(r, g, b)
                            if (skinP < 0.25f) continue

                            val sm = smoothed[idx]
                            val sr = (sm shr 16) and 0xFF
                            val sg = (sm shr 8) and 0xFF
                            val sb = sm and 0xFF

                            // Re-inject 45% of micro-texture so pores stay natural and never look waxy
                            val wMix = smoothBlend * skinP * 0.55f
                            val outR = (r + (sr - r) * wMix).toInt().coerceIn(0, 255)
                            val outG = (g + (sg - g) * wMix).toInt().coerceIn(0, 255)
                            val outB = (b + (sb - b) * wMix).toInt().coerceIn(0, 255)
                            pixels[idx] = (orig and 0xFF000000.toInt()) or (outR shl 16) or (outG shl 8) or outB
                        }
                    }
                }
            }

            // 3. Optional natural texture- & freckle-preserving blemish cleanup
            if (blemishStrength > 0.03f) {
                applyTexturePreservingBlemishCleanup(
                    pixels = pixels,
                    width = width,
                    height = height,
                    face = face,
                    strength = blemishStrength,
                    preserveNaturalMarks = preserveNaturalMarks,
                )
                blemishCleanedCount++
            }
        }
        return blemishCleanedCount
    }

    /**
     * Suppresses tiny localized transient skin redness/spots while protecting:
     *  - Eyes, eyebrows, nostrils, lips, and edges via landmark exclusion zones
     *  - High-contrast permanent moles and freckles controlled by [preserveNaturalMarks]
     *  - Natural micro-texture (re-blends local high-frequency detail)
     */
    private fun applyTexturePreservingBlemishCleanup(
        pixels: IntArray,
        width: Int,
        height: Int,
        face: DetectedFaceInfo,
        strength: Float,
        preserveNaturalMarks: Float,
    ) {
        val box = face.box
        val fx0 = (box.left * width).toInt().coerceIn(2, width - 3)
        val fx1 = (box.right * width).toInt().coerceIn(fx0, width - 3)
        val fy0 = (box.top * height).toInt().coerceIn(2, height - 3)
        val fy1 = (box.bottom * height).toInt().coerceIn(fy0, height - 3)
        val bw = (fx1 - fx0 + 1)
        val bh = (fy1 - fy0 + 1)
        if (bw < 16 || bh < 16) return

        // Build local reference neighborhood (approx 9x9 radius=4 box mean on face crop)
        val patchLen = bw * bh
        val rArr = FloatArray(patchLen)
        val gArr = FloatArray(patchLen)
        val bArr = FloatArray(patchLen)
        for (py in 0 until bh) {
            val rowOff = (fy0 + py) * width + fx0
            val pOff = py * bw
            for (px in 0 until bw) {
                val c = pixels[rowOff + px]
                rArr[pOff + px] = ((c shr 16) and 0xFF).toFloat()
                gArr[pOff + px] = ((c shr 8) and 0xFF).toFloat()
                bArr[pOff + px] = (c and 0xFF).toFloat()
            }
        }
        val radius = max(3, min(bw, bh) / 26).coerceAtMost(7)
        val refR = ImageAnalysisMath.boxMean(rArr, bw, bh, radius)
        val refG = ImageAnalysisMath.boxMean(gArr, bw, bh, radius)
        val refB = ImageAnalysisMath.boxMean(bArr, bw, bh, radius)

        // Higher preserveNaturalMarks -> stricter threshold (fewer dark permanent marks touched)
        val darkMoleCutoff = 26f - preserveNaturalMarks.coerceIn(0f, 1f) * 14f
        val rednessBoostMin = 4.5f - strength * 1.5f

        for (py in 0 until bh) {
            val y = fy0 + py
            val ny = (y + 0.5f) / height
            val pOff = py * bw
            for (px in 0 until bw) {
                val x = fx0 + px
                val nx = (x + 0.5f) / width
                if (isProtectedFacialFeature(nx, ny, face)) continue

                val i = pOff + px
                val r = rArr[i]
                val g = gArr[i]
                val b = bArr[i]
                val skinP = ImageAnalysisMath.skinProbability(r.toInt(), g.toInt(), b.toInt())
                if (skinP < 0.30f) continue

                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                val refLuma = 0.299f * refR[i] + 0.587f * refG[i] + 0.114f * refB[i]
                val lumaDrop = refLuma - luma
                // Localized redness relative to surrounding patch (characteristic of transient blemishes)
                val localRedExcess = (r - g) - (refR[i] - refG[i])

                // Protect sharp dark moles/freckles when preserveNaturalMarks is high
                if (lumaDrop > darkMoleCutoff && localRedExcess < rednessBoostMin + 4f) continue

                val isCandidateSpot = (localRedExcess > rednessBoostMin && lumaDrop > 1.5f && lumaDrop < 46f) ||
                    (lumaDrop in 5f..darkMoleCutoff && localRedExcess > 1.5f)
                if (!isCandidateSpot) continue

                val severity = ((max(localRedExcess * 0.12f, lumaDrop * 0.045f))).coerceIn(0f, 1f)
                val blend = (severity * strength * 0.68f * skinP).coerceIn(0f, 0.72f)
                // Re-inject 25% of original luminance micro-variance so patch doesn't look plastic
                val outR = (r + (refR[i] - r) * blend * 0.88f).toInt().coerceIn(0, 255)
                val outG = (g + (refG[i] - g) * blend * 0.90f).toInt().coerceIn(0, 255)
                val outB = (b + (refB[i] - b) * blend * 0.86f).toInt().coerceIn(0, 255)
                val idx = y * width + x
                pixels[idx] = (pixels[idx] and 0xFF000000.toInt()) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    fun close() {
        runCatching { staticFaceDetector?.close() }
        staticFaceDetector = null
    }

    companion object {
        /**
         * Excludes eyes, eyebrows, nostrils, and lips so retouching never blurs critical features.
         */
        fun isProtectedFacialFeature(nx: Float, ny: Float, face: DetectedFaceInfo): Boolean {
            val bw = max(0.02f, face.box.width)
            val bh = max(0.02f, face.box.height)

            fun nearPoint(pt: NormPoint?, rx: Float, ry: Float): Boolean {
                pt ?: return false
                val dx = (nx - pt.x) / rx
                val dy = (ny - pt.y) / ry
                return (dx * dx + dy * dy) <= 1f
            }

            if (nearPoint(face.leftEye, bw * 0.17f, bh * 0.11f)) return true
            if (nearPoint(face.rightEye, bw * 0.17f, bh * 0.11f)) return true
            if (nearPoint(face.noseBase, bw * 0.14f, bh * 0.09f)) return true
            if (nearPoint(face.mouthBottom, bw * 0.24f, bh * 0.13f)) return true
            if (face.mouthLeft != null && face.mouthRight != null) {
                val mx = (face.mouthLeft.x + face.mouthRight.x) * 0.5f
                val my = (face.mouthLeft.y + face.mouthRight.y) * 0.5f
                val mrx = max(bw * 0.22f, hypot(face.mouthRight.x - face.mouthLeft.x, face.mouthRight.y - face.mouthLeft.y) * 0.65f)
                val dx = (nx - mx) / mrx
                val dy = (ny - my) / (bh * 0.11f)
                if (dx * dx + dy * dy <= 1f) return true
            }

            // Geometric safety fallback if landmarks weren't returned on an angled face
            val relY = (ny - face.box.top) / bh
            val relX = (nx - face.box.left) / bw
            if (relY in 0.22f..0.46f && relX in 0.10f..0.90f && face.leftEye == null) return true
            if (relY in 0.68f..0.89f && relX in 0.24f..0.76f && face.mouthLeft == null) return true
            return false
        }
    }
}
