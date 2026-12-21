package com.example.camera

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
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
        luminanceBins.contentEquals(other.luminanceBins)

    override fun hashCode(): Int =
        luminanceBins.contentHashCode() * 31 + meanLuma.hashCode()
}

/**
 * Lightweight throttled YUV analyzer producing real-time luminance histogram,
 * highlight zebra points, and Sobel-like focus peaking edges without stalling
 * lower-end processors (e.g. realme C31).
 */
class MiraFrameAnalyzer(
    private val isHistogramEnabled: () -> Boolean,
    private val isPeakingEnabled: () -> Boolean,
    private val isZebraEnabled: () -> Boolean,
    private val isFrontCamera: () -> Boolean,
    private val onTelemetry: (TelemetryFrame) -> Unit,
    private val onThumbnailSample: (Bitmap) -> Unit,
) : ImageAnalysis.Analyzer {

    private var lastTelemetryMs = 0L
    private var lastThumbMs = 0L

    override fun analyze(image: ImageProxy) {
        try {
            val now = SystemClock.elapsedRealtime()
            val wantTelemetry = isHistogramEnabled() || isPeakingEnabled() || isZebraEnabled()
            val shouldRunTelemetry = wantTelemetry && (now - lastTelemetryMs) >= 140L
            val shouldRunThumb = (now - lastThumbMs) >= 1800L

            if (!shouldRunTelemetry && !shouldRunThumb) return

            val yPlane = image.planes.firstOrNull() ?: return
            val yBuffer = yPlane.buffer
            val rowStride = yPlane.rowStride
            val pixelStride = yPlane.pixelStride
            val w = image.width
            val h = image.height
            if (w < 8 || h < 8) return

            if (shouldRunTelemetry) {
                lastTelemetryMs = now
                val bins = IntArray(32)
                var sumLuma = 0L
                var sampleCount = 0
                var clipCount = 0
                val peaking = ArrayList<Pair<Float, Float>>(120)
                val zebra = ArrayList<Pair<Float, Float>>(120)
                val step = 8
                val mirror = isFrontCamera()
                val wantPeak = isPeakingEnabled()
                val wantZebra = isZebraEnabled()

                for (y in step until (h - step) step step) {
                    val rowOffset = y * rowStride
                    val nextRowOffset = (y + step) * rowStride
                    for (x in step until (w - step) step step) {
                        val idx = rowOffset + x * pixelStride
                        if (idx >= yBuffer.limit()) continue
                        val luma = yBuffer.get(idx).toInt() and 0xFF
                        bins[(luma shr 3).coerceIn(0, 31)]++
                        sumLuma += luma
                        sampleCount++

                        val nx = if (mirror) 1f - (y.toFloat() / h) else (y.toFloat() / h)
                        val ny = x.toFloat() / w

                        if (luma >= 240) {
                            clipCount++
                            if (wantZebra && zebra.size < 160) {
                                zebra.add(nx to ny)
                            }
                        }

                        if (wantPeak && peaking.size < 180) {
                            val rightIdx = rowOffset + (x + step) * pixelStride
                            val downIdx = nextRowOffset + x * pixelStride
                            if (rightIdx < yBuffer.limit() && downIdx < yBuffer.limit()) {
                                val r = yBuffer.get(rightIdx).toInt() and 0xFF
                                val d = yBuffer.get(downIdx).toInt() and 0xFF
                                val edge = abs(luma - r) + abs(luma - d)
                                if (edge >= 62) {
                                    peaking.add(nx to ny)
                                }
                            }
                        }
                    }
                }

                val maxBin = bins.maxOrNull()?.coerceAtLeast(1) ?: 1
                val normLuma = FloatArray(32) { bins[it].toFloat() / maxBin.toFloat() }
                // Approximate subtle R/G/B separation for compact live RGB-style display
                val normR = FloatArray(32) { i -> normLuma[(i + 1).coerceAtMost(31)] * 0.9f }
                val normG = FloatArray(32) { i -> normLuma[i] }
                val normB = FloatArray(32) { i -> normLuma[(i - 1).coerceAtLeast(0)] * 0.88f }
                val mean = if (sampleCount > 0) (sumLuma.toFloat() / sampleCount / 255f) else 0.5f
                val clipPct = if (sampleCount > 0) (clipCount.toFloat() / sampleCount * 100f) else 0f

                onTelemetry(
                    TelemetryFrame(
                        luminanceBins = normLuma,
                        redBins = normR,
                        greenBins = normG,
                        blueBins = normB,
                        highlightClipPercent = clipPct,
                        meanLuma = mean,
                        peakingPoints = peaking,
                        zebraPoints = zebra,
                    )
                )
            }

            if (shouldRunThumb) {
                lastThumbMs = now
                // Fast luminance preview thumbnail update handled via PreviewView.bitmap on UI thread safely
                // Leave hook for lightweight fallback when needed
                val dummy = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                dummy.recycle()
            }
        } catch (_: Throwable) {
            // Never crash camera pipeline from telemetry analysis
        } finally {
            image.close()
        }
    }
}
