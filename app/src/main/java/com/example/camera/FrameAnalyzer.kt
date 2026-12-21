package com.example.camera

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

data class TelemetryFrame(
    val luminanceBins: FloatArray = FloatArray(32),
    val redBins: FloatArray = FloatArray(32),
    val greenBins: FloatArray = FloatArray(32),
    val blueBins: FloatArray = FloatArray(32),
    val highlightClipPercent: Float = 0f,
    val meanLuma: Float = 0.5f,
    /** Sparse normalized (x,y) coordinates of high-contrast edges for focus peaking. */
    val peakingPoints: List<Pair<Float, Float>> = emptyList(),
    /** Sparse normalized (x,y) coordinates of overexposed areas for zebra stripes. */
    val zebraPoints: List<Pair<Float, Float>> = emptyList(),
) {
    override fun equals(other: Any?): Boolean = other is TelemetryFrame &&
        meanLuma == other.meanLuma &&
        highlightClipPercent == other.highlightClipPercent &&
        peakingPoints.size == other.peakingPoints.size &&
        zebraPoints.size == other.zebraPoints.size &&
        luminanceBins.contentEquals(other.luminanceBins) &&
        redBins.contentEquals(other.redBins)

    override fun hashCode(): Int =
        luminanceBins.contentHashCode() * 31 + meanLuma.hashCode()
}

/**
 * Unified, low-overhead ImageAnalysis analyzer for MIRA Camera:
 *  - Bundled offline ML Kit Face Detection (FAST mode, tracking IDs, atomic backpressure)
 *  - Genuine YUV_420_888 -> RGB + Luma histogram (ITU-R BT.601 integer math — zero fake channels)
 *  - Focus peaking edge detection and zebra highlight clipping aligned to PreviewView crop
 *  - Zero wasteful Bitmap allocations
 */
class MiraFrameAnalyzer(
    private val isFaceTrackingEnabled: () -> Boolean,
    private val isHistogramEnabled: () -> Boolean,
    private val isPeakingEnabled: () -> Boolean,
    private val isZebraEnabled: () -> Boolean,
    private val isSceneHintEnabled: () -> Boolean = { false },
    private val isFrontCamera: () -> Boolean,
    private val getPreviewSize: () -> Pair<Int, Int>,
    private val onFacesUpdated: (List<TrackedFaceBox>) -> Unit,
    private val onTelemetry: (TelemetryFrame) -> Unit,
) : ImageAnalysis.Analyzer {

    private val faceDetector: FaceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(0.12f)
            .enableTracking()
            .build()
    )

    private val smoother = FaceBoxSmoother()
    private val isDetectingFace = AtomicBoolean(false)
    private var lastFaceRunMs = 0L
    private var lastTelemetryMs = 0L
    private var isClosed = false

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy) {
        if (isClosed) {
            image.close()
            return
        }

        var delegatedCloseToMlKit = false
        try {
            val now = SystemClock.elapsedRealtime()
            val wantOverlayTelemetry = isHistogramEnabled() || isPeakingEnabled() || isZebraEnabled()
            val wantTelemetry = wantOverlayTelemetry || isSceneHintEnabled()
            val telemetryIntervalMs = if (wantOverlayTelemetry) 140L else 650L
            val wantFaces = isFaceTrackingEnabled()

            // 1. Real-time telemetry (genuine RGB + Luma histogram, peaking, zebra, or lightweight AI luma hint)
            if (wantTelemetry && (now - lastTelemetryMs) >= telemetryIntervalMs) {
                lastTelemetryMs = now
                computeTelemetry(image)?.let(onTelemetry)
            }

            // 2. Real-time bundled ML Kit Face Tracking (throttled ~110ms + non-overlapping guard)
            if (!wantFaces) {
                smoother.clear()
                onFacesUpdated(emptyList())
            } else if ((now - lastFaceRunMs) >= 110L && isDetectingFace.compareAndSet(false, true)) {
                val mediaImage = image.image
                val (pvW, pvH) = getPreviewSize()
                if (mediaImage != null && pvW > 0 && pvH > 0) {
                    lastFaceRunMs = now
                    delegatedCloseToMlKit = true

                    val rot = image.imageInfo.rotationDegrees
                    val rawW = image.width
                    val rawH = image.height
                    val crop = image.cropRect
                    val cropL = crop.left
                    val cropT = crop.top
                    val cropR = crop.right
                    val cropB = crop.bottom
                    val mirror = isFrontCamera()
                    val inputImage = InputImage.fromMediaImage(mediaImage, rot)

                    faceDetector.process(inputImage)
                        .addOnSuccessListener { faces ->
                            val mapped = faces.mapNotNull { face ->
                                val box = face.boundingBox
                                val norm = CoordinateMapper.mapFaceRectToPreview(
                                    boxLeft = box.left.toFloat(),
                                    boxTop = box.top.toFloat(),
                                    boxRight = box.right.toFloat(),
                                    boxBottom = box.bottom.toFloat(),
                                    rawWidth = rawW,
                                    rawHeight = rawH,
                                    cropLeft = cropL,
                                    cropTop = cropT,
                                    cropRight = cropR,
                                    cropBottom = cropB,
                                    rotationDegrees = rot,
                                    previewWidth = pvW,
                                    previewHeight = pvH,
                                    isFrontCamera = mirror,
                                ) ?: return@mapNotNull null
                                face.trackingId to norm
                            }
                            onFacesUpdated(smoother.update(mapped, SystemClock.elapsedRealtime()))
                        }
                        .addOnFailureListener {
                            onFacesUpdated(smoother.update(emptyList(), SystemClock.elapsedRealtime()))
                        }
                        .addOnCompleteListener {
                            isDetectingFace.set(false)
                            image.close()
                        }
                } else {
                    isDetectingFace.set(false)
                }
            }
        } catch (_: Throwable) {
            isDetectingFace.set(false)
        } finally {
            if (!delegatedCloseToMlKit) {
                image.close()
            }
        }
    }

    private fun computeTelemetry(image: ImageProxy): TelemetryFrame? {
        if (image.planes.size < 3) return null
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val w = image.width
        val h = image.height
        if (w < 8 || h < 8) return null

        val yBins = IntArray(32)
        val rBins = IntArray(32)
        val gBins = IntArray(32)
        val bBins = IntArray(32)
        var sumLuma = 0L
        var sampleCount = 0
        var clipCount = 0

        val peaking = ArrayList<Pair<Float, Float>>(140)
        val zebra = ArrayList<Pair<Float, Float>>(140)

        val step = 8
        val wantPeak = isPeakingEnabled()
        val wantZebra = isZebraEnabled()
        val wantHist = isHistogramEnabled()
        val mirror = isFrontCamera()
        val rot = image.imageInfo.rotationDegrees
        val crop = image.cropRect
        val (pvW, pvH) = getPreviewSize()

        val yLimit = yBuf.limit()
        val uLimit = uBuf.limit()
        val vLimit = vBuf.limit()

        for (y in crop.top + step until (crop.bottom - step) step step) {
            val yRow = y * yPlane.rowStride
            val yNextRow = (y + step) * yPlane.rowStride
            val uvRow = (y shr 1) * uPlane.rowStride
            val vRow = (y shr 1) * vPlane.rowStride

            for (x in crop.left + step until (crop.right - step) step step) {
                val yi = yRow + x * yPlane.pixelStride
                if (yi >= yLimit) continue
                val luma = yBuf.get(yi).toInt() and 0xFF
                sumLuma += luma
                sampleCount++

                if (wantHist) {
                    yBins[(luma shr 3).coerceIn(0, 31)]++
                    val ui = uvRow + (x shr 1) * uPlane.pixelStride
                    val vi = vRow + (x shr 1) * vPlane.pixelStride
                    if (ui < uLimit && vi < vLimit) {
                        val u = (uBuf.get(ui).toInt() and 0xFF) - 128
                        val v = (vBuf.get(vi).toInt() and 0xFF) - 128
                        // Genuine ITU-R BT.601 integer conversion
                        val r = (luma + ((359 * v) shr 8)).coerceIn(0, 255)
                        val g = (luma - ((88 * u + 183 * v) shr 8)).coerceIn(0, 255)
                        val b = (luma + ((454 * u) shr 8)).coerceIn(0, 255)
                        rBins[(r shr 3).coerceIn(0, 31)]++
                        gBins[(g shr 3).coerceIn(0, 31)]++
                        bBins[(b shr 3).coerceIn(0, 31)]++
                    }
                }

                if (luma >= 242) {
                    clipCount++
                    if (wantZebra && zebra.size < 140) {
                        mapOverlayPoint(x, y, w, h, crop.left, crop.top, crop.right, crop.bottom, rot, pvW, pvH, mirror)
                            ?.let { zebra.add(it) }
                    }
                }

                if (wantPeak && peaking.size < 160) {
                    val ri = yRow + (x + step) * yPlane.pixelStride
                    val di = yNextRow + x * yPlane.pixelStride
                    if (ri < yLimit && di < yLimit) {
                        val edge = abs(luma - (yBuf.get(ri).toInt() and 0xFF)) +
                            abs(luma - (yBuf.get(di).toInt() and 0xFF))
                        if (edge >= 62) {
                            mapOverlayPoint(x, y, w, h, crop.left, crop.top, crop.right, crop.bottom, rot, pvW, pvH, mirror)
                                ?.let { peaking.add(it) }
                        }
                    }
                }
            }
        }

        val maxY = yBins.maxOrNull()?.coerceAtLeast(1) ?: 1
        val maxRgb = maxOf(
            rBins.maxOrNull() ?: 1,
            gBins.maxOrNull() ?: 1,
            bBins.maxOrNull() ?: 1,
            1,
        )
        return TelemetryFrame(
            luminanceBins = FloatArray(32) { yBins[it].toFloat() / maxY.toFloat() },
            redBins = FloatArray(32) { rBins[it].toFloat() / maxRgb.toFloat() },
            greenBins = FloatArray(32) { gBins[it].toFloat() / maxRgb.toFloat() },
            blueBins = FloatArray(32) { bBins[it].toFloat() / maxRgb.toFloat() },
            highlightClipPercent = if (sampleCount > 0) clipCount.toFloat() / sampleCount * 100f else 0f,
            meanLuma = if (sampleCount > 0) sumLuma.toFloat() / sampleCount / 255f else 0.5f,
            peakingPoints = peaking,
            zebraPoints = zebra,
        )
    }

    private fun mapOverlayPoint(
        rawX: Int,
        rawY: Int,
        rawW: Int,
        rawH: Int,
        cropL: Int,
        cropT: Int,
        cropR: Int,
        cropB: Int,
        rot: Int,
        pvW: Int,
        pvH: Int,
        mirror: Boolean,
    ): Pair<Float, Float>? {
        val rx: Float
        val ry: Float
        when (((rot % 360) + 360) % 360) {
            90 -> {
                rx = rawH - rawY.toFloat()
                ry = rawX.toFloat()
            }
            180 -> {
                rx = rawW - rawX.toFloat()
                ry = rawH - rawY.toFloat()
            }
            270 -> {
                rx = rawY.toFloat()
                ry = rawW - rawX.toFloat()
            }
            else -> {
                rx = rawX.toFloat()
                ry = rawY.toFloat()
            }
        }
        val mapped = CoordinateMapper.mapFaceRectToPreview(
            boxLeft = rx - 6f,
            boxTop = ry - 6f,
            boxRight = rx + 6f,
            boxBottom = ry + 6f,
            rawWidth = rawW,
            rawHeight = rawH,
            cropLeft = cropL,
            cropTop = cropT,
            cropRight = cropR,
            cropBottom = cropB,
            rotationDegrees = rot,
            previewWidth = pvW.coerceAtLeast(1),
            previewHeight = pvH.coerceAtLeast(1),
            isFrontCamera = mirror,
        ) ?: return null
        return mapped.centerX to mapped.centerY
    }

    fun close() {
        isClosed = true
        smoother.clear()
        runCatching { faceDetector.close() }
    }
}
