package com.example.ai

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.Segmenter
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Responsible offline subject segmentation engine:
 *  - Human scenes: uses bundled ML Kit Selfie Segmentation (16.0.0-beta6, SINGLE_IMAGE_MODE)
 *    refined with our Fast Guided Filter for cleaner hair, ear, and shoulder edges.
 *  - Pets / products / objects (NO human face): NEVER misuses Selfie Segmentation!
 *    Uses bundled ML Kit Object Detection (17.0.2) bounding boxes + border-background color
 *    likelihood + Fast Guided Filter edge matting.
 *  - Landscapes / architecture / low-confidence / wide multi-subject scenes: skips blur cleanly.
 */
class SubjectSegmentationEngine {

    private var selfieSegmenter: Segmenter? = null
    private var objectDetector: ObjectDetector? = null

    private fun getSelfieSegmenter(): Segmenter? {
        if (selfieSegmenter == null) {
            selfieSegmenter = runCatching {
                Segmentation.getClient(
                    SelfieSegmenterOptions.Builder()
                        .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                        .build()
                )
            }.getOrNull()
        }
        return selfieSegmenter
    }

    private fun getObjectDetector(): ObjectDetector? {
        if (objectDetector == null) {
            objectDetector = runCatching {
                ObjectDetection.getClient(
                    ObjectDetectorOptions.Builder()
                        .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                        .enableMultipleObjects()
                        .enableClassification()
                        .build()
                )
            }.getOrNull()
        }
        return objectDetector
    }

    suspend fun detectObjects(bitmap: Bitmap): List<DetectedSubjectInfo> {
        val detector = getObjectDetector() ?: return emptyList()
        val w = bitmap.width.coerceAtLeast(1).toFloat()
        val h = bitmap.height.coerceAtLeast(1).toFloat()
        return runCatching {
            suspendCancellableCoroutine { cont ->
                val input = InputImage.fromBitmap(bitmap, 0)
                detector.process(input)
                    .addOnSuccessListener { objects ->
                        val mapped = objects.mapNotNull { obj ->
                            val b = obj.boundingBox
                            val rect = NormRect(
                                left = (b.left / w).coerceIn(0f, 1f),
                                top = (b.top / h).coerceIn(0f, 1f),
                                right = (b.right / w).coerceIn(0f, 1f),
                                bottom = (b.bottom / h).coerceIn(0f, 1f),
                            )
                            if (rect.area < 0.03f || rect.area > 0.92f) return@mapNotNull null
                            val topLabel = obj.labels.maxByOrNull { it.confidence }
                            DetectedSubjectInfo(
                                label = topLabel?.text ?: "Subject",
                                confidence = topLabel?.confidence ?: 0.58f,
                                box = rect,
                            )
                        }
                        if (cont.isActive) cont.resume(mapped)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(emptyList())
                    }
            }
        }.getOrDefault(emptyList())
    }

    data class SegmentationOutput(
        val mask: FloatArray?,
        val width: Int,
        val height: Int,
        val confidence: Float,
        val method: MaskMethod,
        val blurRecommended: Boolean,
        val skipReason: String? = null,
    )

    suspend fun segmentSubject(
        inferenceBitmap: Bitmap,
        sceneType: SceneType,
        faces: List<DetectedFaceInfo>,
        subjects: List<DetectedSubjectInfo>,
        guidedRadius: Int,
    ): SegmentationOutput {
        // Never apply portrait bokeh automatically to landscapes or architecture
        if (sceneType == SceneType.NATURE_LANDSCAPE || sceneType == SceneType.ARCHITECTURE) {
            return SegmentationOutput(
                mask = null,
                width = 0,
                height = 0,
                confidence = 0f,
                method = MaskMethod.SKIPPED_SCENE_TYPE,
                blurRecommended = false,
                skipReason = "Kept sharp for ${sceneType.label.lowercase()}",
            )
        }

        // Human path: bundled ML Kit Selfie Segmentation
        if (faces.isNotEmpty() || sceneType == SceneType.PORTRAIT || sceneType == SceneType.GROUP_PORTRAIT) {
            val humanMask = runSelfieSegmentation(inferenceBitmap, guidedRadius)
            if (humanMask != null) {
                // Ensure every detected face stays crisp in group shots
                val protectedMask = protectFacesInMask(humanMask.first, humanMask.second, humanMask.third, faces)
                val fgCoverage = protectedMask.count { it >= 0.5f }.toFloat() / protectedMask.size.coerceAtLeast(1)
                val confident = fgCoverage in 0.06f..0.82f
                val confidenceScore = if (confident) (0.72f + (0.45f - kotlin.math.abs(fgCoverage - 0.35f)) * 0.4f).coerceIn(0.55f, 0.94f) else 0.25f
                return SegmentationOutput(
                    mask = protectedMask,
                    width = humanMask.second,
                    height = humanMask.third,
                    confidence = confidenceScore,
                    method = if (confident) MaskMethod.HUMAN_ML_MASK else MaskMethod.SKIPPED_LOW_CONFIDENCE,
                    blurRecommended = confident && faces.size <= 3,
                    skipReason = when {
                        !confident -> "Subject framing ambiguous"
                        faces.size > 3 -> "Group kept sharp"
                        else -> null
                    },
                )
            }
        }

        // Non-human path (pets, food, products, individual objects): object detection + color-guided matte
        if (subjects.isNotEmpty()) {
            val primarySubjects = subjects.filter { it.confidence >= 0.45f }
            if (primarySubjects.isNotEmpty()) {
                val (objMask, mw, mh, conf) = buildObjectColorGuidedMask(inferenceBitmap, primarySubjects, guidedRadius)
                val ok = conf >= 0.48f
                return SegmentationOutput(
                    mask = if (ok) objMask else null,
                    width = if (ok) mw else 0,
                    height = if (ok) mh else 0,
                    confidence = conf,
                    method = if (ok) MaskMethod.OBJECT_COLOR_GUIDED_MASK else MaskMethod.SKIPPED_LOW_CONFIDENCE,
                    blurRecommended = ok && primarySubjects.size <= 2,
                    skipReason = if (!ok) "Low foreground contrast" else null,
                )
            }
        }

        return SegmentationOutput(
            mask = null,
            width = 0,
            height = 0,
            confidence = 0f,
            method = MaskMethod.SKIPPED_LOW_CONFIDENCE,
            blurRecommended = false,
            skipReason = "No clear single subject",
        )
    }

    private suspend fun runSelfieSegmentation(bitmap: Bitmap, guidedRadius: Int): Triple<FloatArray, Int, Int>? {
        val seg = getSelfieSegmenter() ?: return null
        val rawResult = runCatching {
            suspendCancellableCoroutine<Triple<FloatArray, Int, Int>?> { cont ->
                val input = InputImage.fromBitmap(bitmap, 0)
                seg.process(input)
                    .addOnSuccessListener { segMask ->
                        val mw = segMask.width
                        val mh = segMask.height
                        val buf = segMask.buffer
                        buf.rewind()
                        buf.order(ByteOrder.nativeOrder())
                        val floats = FloatArray(mw * mh)
                        for (i in floats.indices) {
                            if (buf.remaining() >= 4) {
                                floats[i] = buf.float.coerceIn(0f, 1f)
                            }
                        }
                        if (cont.isActive) cont.resume(Triple(floats, mw, mh))
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }.getOrNull() ?: return null

        val (rawMask, mw, mh) = rawResult
        val guideBitmap = if (bitmap.width != mw || bitmap.height != mh) {
            Bitmap.createScaledBitmap(bitmap, mw, mh, true)
        } else {
            bitmap
        }
        val pixels = IntArray(mw * mh)
        guideBitmap.getPixels(pixels, 0, mw, 0, 0, mw, mh)
        if (guideBitmap !== bitmap) guideBitmap.recycle()

        val luma = ImageAnalysisMath.extractLumaArray(pixels)
        val refined = ImageAnalysisMath.guidedFilterMask(
            guideLuma = luma,
            mask = rawMask,
            width = mw,
            height = mh,
            radius = guidedRadius.coerceIn(3, 8),
            eps = 0.0022f,
        )
        return Triple(refined, mw, mh)
    }

    private fun protectFacesInMask(
        mask: FloatArray,
        mw: Int,
        mh: Int,
        faces: List<DetectedFaceInfo>,
    ): FloatArray {
        if (faces.isEmpty()) return mask
        val out = mask.copyOf()
        for (face in faces) {
            val padX = face.box.width * 0.22f
            val padY = face.box.height * 0.28f
            val cx = face.box.centerX
            val cy = face.box.centerY
            val rx = max(0.04f, face.box.width * 0.5f + padX)
            val ry = max(0.04f, face.box.height * 0.5f + padY)
            val x0 = ((cx - rx) * mw).toInt().coerceIn(0, mw - 1)
            val x1 = ((cx + rx) * mw).toInt().coerceIn(0, mw - 1)
            val y0 = ((cy - ry) * mh).toInt().coerceIn(0, mh - 1)
            val y1 = ((cy + ry) * mh).toInt().coerceIn(0, mh - 1)
            for (y in y0..y1) {
                val ny = (y + 0.5f) / mh
                val dy = (ny - cy) / ry
                for (x in x0..x1) {
                    val nx = (x + 0.5f) / mw
                    val dx = (nx - cx) / rx
                    val d = dx * dx + dy * dy
                    if (d <= 1.1f) {
                        val protect = if (d <= 0.72f) 1f else ((1.1f - d) / 0.38f).coerceIn(0f, 1f)
                        val idx = y * mw + x
                        out[idx] = max(out[idx], protect)
                    }
                }
            }
        }
        return out
    }

    private data class MatteResult(val mask: FloatArray, val w: Int, val h: Int, val confidence: Float)

    /**
     * Border-vs-interior color likelihood matte inside ML Kit Object Detection boxes,
     * snapped to real pet/fur/object edges using Fast Guided Filter.
     */
    private fun buildObjectColorGuidedMask(
        bitmap: Bitmap,
        subjects: List<DetectedSubjectInfo>,
        guidedRadius: Int,
    ): MatteResult {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        // Estimate background mean color from outer frame borders
        var bgR = 0.0
        var bgG = 0.0
        var bgB = 0.0
        var bgCount = 0
        for (y in 0 until h step 2) {
            for (x in 0 until w step 2) {
                if (x < w * 0.08f || x > w * 0.92f || y < h * 0.08f || y > h * 0.92f) {
                    val p = pixels[y * w + x]
                    bgR += (p shr 16) and 0xFF
                    bgG += (p shr 8) and 0xFF
                    bgB += p and 0xFF
                    bgCount++
                }
            }
        }
        if (bgCount > 0) {
            bgR /= bgCount
            bgG /= bgCount
            bgB /= bgCount
        }

        val rawMask = FloatArray(w * h)
        var separationAccum = 0f
        var sepCount = 0

        for (subj in subjects) {
            val b = subj.box
            val cx = b.centerX
            val cy = b.centerY
            val rx = max(0.05f, b.width * 0.52f)
            val ry = max(0.05f, b.height * 0.52f)
            val x0 = (b.left * w).toInt().coerceIn(0, w - 1)
            val x1 = (b.right * w).toInt().coerceIn(0, w - 1)
            val y0 = (b.top * h).toInt().coerceIn(0, h - 1)
            val y1 = (b.bottom * h).toInt().coerceIn(0, h - 1)

            // Interior foreground color prototype
            var fgR = 0.0
            var fgG = 0.0
            var fgB = 0.0
            var fgCount = 0
            for (y in y0..y1 step 2) {
                val ny = (y + 0.5f) / h
                for (x in x0..x1 step 2) {
                    val nx = (x + 0.5f) / w
                    val dx = (nx - cx) / (rx * 0.55f)
                    val dy = (ny - cy) / (ry * 0.55f)
                    if (dx * dx + dy * dy <= 1f) {
                        val p = pixels[y * w + x]
                        fgR += (p shr 16) and 0xFF
                        fgG += (p shr 8) and 0xFF
                        fgB += p and 0xFF
                        fgCount++
                    }
                }
            }
            if (fgCount == 0) continue
            fgR /= fgCount
            fgG /= fgCount
            fgB /= fgCount

            val fgBgSep = kotlin.math.sqrt(
                ((fgR - bgR) * (fgR - bgR) + (fgG - bgG) * (fgG - bgG) + (fgB - bgB) * (fgB - bgB)).toFloat()
            )
            separationAccum += fgBgSep
            sepCount++

            for (y in y0..y1) {
                val ny = (y + 0.5f) / h
                val dy = (ny - cy) / ry
                for (x in x0..x1) {
                    val nx = (x + 0.5f) / w
                    val dx = (nx - cx) / rx
                    val ellip = dx * dx + dy * dy
                    if (ellip > 1.25f) continue
                    val p = pixels[y * w + x]
                    val pr = ((p shr 16) and 0xFF).toFloat()
                    val pg = ((p shr 8) and 0xFF).toFloat()
                    val pb = (p and 0xFF).toFloat()
                    val dFg = (pr - fgR) * (pr - fgR) + (pg - fgG) * (pg - fgG) + (pb - fgB) * (pb - fgB)
                    val dBg = (pr - bgR) * (pr - bgR) + (pg - bgG) * (pg - bgG) + (pb - bgB) * (pb - bgB)
                    val colorLikelihood = (dBg / (dFg + dBg + 120.0)).toFloat()
                    val spatialPrior = exp(-ellip * 1.15f).coerceIn(0f, 1f)
                    val prob = (colorLikelihood * 0.65f + spatialPrior * 0.35f).coerceIn(0f, 1f)
                    val idx = y * w + x
                    rawMask[idx] = max(rawMask[idx], if (ellip < 0.45f) max(prob, 0.72f) else prob)
                }
            }
        }

        val luma = ImageAnalysisMath.extractLumaArray(pixels)
        val refined = ImageAnalysisMath.guidedFilterMask(
            guideLuma = luma,
            mask = rawMask,
            width = w,
            height = h,
            radius = guidedRadius.coerceIn(3, 8),
            eps = 0.004f,
        )
        val avgSep = if (sepCount > 0) separationAccum / sepCount else 0f
        val conf = ((avgSep / 85f) * 0.7f + 0.25f).coerceIn(0.15f, 0.85f)
        return MatteResult(refined, w, h, conf)
    }

    fun close() {
        runCatching { selfieSegmenter?.close() }
        runCatching { objectDetector?.close() }
        selfieSegmenter = null
        objectDetector = null
    }

    companion object {
        /**
         * Pure rule check verifying whether bokeh background blur is appropriate for a scene.
         */
        fun shouldAllowAutomaticBlur(
            sceneType: SceneType,
            faceCount: Int,
            subjectCount: Int,
            maskConfidence: Float,
        ): Boolean {
            if (sceneType == SceneType.NATURE_LANDSCAPE || sceneType == SceneType.ARCHITECTURE) return false
            if (maskConfidence < 0.46f) return false
            if (faceCount > 3) return false
            if (faceCount == 0 && subjectCount == 0) return false
            return true
        }
    }
}
