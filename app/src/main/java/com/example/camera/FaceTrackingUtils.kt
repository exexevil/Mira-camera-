package com.example.camera

import kotlin.math.abs
import kotlin.math.hypot

data class NormalizedFaceRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class TrackedFaceBox(
    val id: Int,
    val rect: NormalizedFaceRect,
    val lastSeenMs: Long,
)

/**
 * Pure, deterministic coordinate transformer mapping ML Kit face bounding boxes
 * (in rotated InputImage space) into normalized [0..1] visible PreviewView coordinates.
 *
 * Accounts for:
 *  - ImageProxy cropRect
 *  - Sensor / buffer rotation (0 / 90 / 180 / 270)
 *  - Front-camera horizontal mirroring
 *  - PreviewView FILL_CENTER aspect-ratio cropping
 */
object CoordinateMapper {

    fun mapFaceRectToPreview(
        boxLeft: Float,
        boxTop: Float,
        boxRight: Float,
        boxBottom: Float,
        rawWidth: Int,
        rawHeight: Int,
        cropLeft: Int,
        cropTop: Int,
        cropRight: Int,
        cropBottom: Int,
        rotationDegrees: Int,
        previewWidth: Int,
        previewHeight: Int,
        isFrontCamera: Boolean,
    ): NormalizedFaceRect? {
        if (rawWidth <= 0 || rawHeight <= 0 || previewWidth <= 0 || previewHeight <= 0) return null

        val rot = ((rotationDegrees % 360) + 360) % 360
        val swapped = rot == 90 || rot == 270

        // Rotated full image dimensions (ML Kit returns bounding boxes in this space)
        val imgW = (if (swapped) rawHeight else rawWidth).toFloat()
        val imgH = (if (swapped) rawWidth else rawHeight).toFloat()

        // Transform the raw cropRect into the same rotated coordinate space
        val rCropLeft: Float
        val rCropTop: Float
        val rCropRight: Float
        val rCropBottom: Float
        when (rot) {
            90 -> {
                rCropLeft = rawHeight - cropBottom.toFloat()
                rCropTop = cropLeft.toFloat()
                rCropRight = rawHeight - cropTop.toFloat()
                rCropBottom = cropRight.toFloat()
            }
            180 -> {
                rCropLeft = rawWidth - cropRight.toFloat()
                rCropTop = rawHeight - cropBottom.toFloat()
                rCropRight = rawWidth - cropLeft.toFloat()
                rCropBottom = rawHeight - cropTop.toFloat()
            }
            270 -> {
                rCropLeft = cropTop.toFloat()
                rCropTop = rawWidth - cropRight.toFloat()
                rCropRight = cropBottom.toFloat()
                rCropBottom = rawWidth - cropLeft.toFloat()
            }
            else -> {
                rCropLeft = cropLeft.toFloat()
                rCropTop = cropTop.toFloat()
                rCropRight = cropRight.toFloat()
                rCropBottom = cropBottom.toFloat()
            }
        }

        val cW = (rCropRight - rCropLeft).coerceAtLeast(1f).coerceAtMost(imgW)
        val cH = (rCropBottom - rCropTop).coerceAtLeast(1f).coerceAtMost(imgH)

        // Normalized [0..1] inside the cropped rotated frame
        val uLeft = ((boxLeft - rCropLeft) / cW)
        val vTop = ((boxTop - rCropTop) / cH)
        val uRight = ((boxRight - rCropLeft) / cW)
        val vBottom = ((boxBottom - rCropTop) / cH)

        // Apply PreviewView.ScaleType.FILL_CENTER transform to viewport aspect ratio
        val srcAspect = cW / cH
        val dstAspect = previewWidth.toFloat() / previewHeight.toFloat()

        val scaleX: Float
        val scaleY: Float
        if (srcAspect > dstAspect) {
            // Source wider than viewport -> crop left/right equally
            scaleX = srcAspect / dstAspect
            scaleY = 1f
        } else {
            // Source taller than viewport -> crop top/bottom equally
            scaleX = 1f
            scaleY = dstAspect / srcAspect
        }

        fun toViewX(u: Float): Float = (u - 0.5f) * scaleX + 0.5f
        fun toViewY(v: Float): Float = (v - 0.5f) * scaleY + 0.5f

        var nxLeft = toViewX(uLeft)
        var nxRight = toViewX(uRight)
        val nyTop = toViewY(vTop)
        val nyBottom = toViewY(vBottom)

        if (isFrontCamera) {
            val mLeft = 1f - nxRight
            val mRight = 1f - nxLeft
            nxLeft = mLeft
            nxRight = mRight
        }

        val clampedLeft = nxLeft.coerceIn(0f, 1f)
        val clampedTop = nyTop.coerceIn(0f, 1f)
        val clampedRight = nxRight.coerceIn(0f, 1f)
        val clampedBottom = nyBottom.coerceIn(0f, 1f)

        // Ignore faces completely outside the visible viewport frame
        if (clampedRight - clampedLeft < 0.03f || clampedBottom - clampedTop < 0.03f) {
            return null
        }

        return NormalizedFaceRect(
            left = clampedLeft,
            top = clampedTop,
            right = clampedRight,
            bottom = clampedBottom,
        )
    }

    /** Computes the target portrait/landscape aspect ratio (width / height) for a selected frame option. */
    fun resolveViewportRatio(
        optionRatio: Float,
        isLandscape: Boolean,
        nativeWidthOverHeight: Float,
    ): Float {
        if (optionRatio <= 0f) {
            // "Full" uses the actual available camera stream aspect ratio
            return nativeWidthOverHeight.coerceIn(0.45f, 2.25f)
        }
        if (abs(optionRatio - 1f) < 0.01f) return 1f
        val major = if (optionRatio >= 1f) optionRatio else 1f / optionRatio
        return if (isLandscape) major else 1f / major
    }
}

/**
 * Exponential Moving Average face-box smoother with tracking ID association
 * and automatic stale-face expiration to eliminate flicker and jitter.
 */
class FaceBoxSmoother(
    private val alpha: Float = 0.42f,
    private val staleTimeoutMs: Long = 380L,
) {
    private val tracked = LinkedHashMap<Int, TrackedFaceBox>()
    private var nextFallbackId = -1

    fun update(detections: List<Pair<Int?, NormalizedFaceRect>>, nowMs: Long): List<TrackedFaceBox> {
        val seenIds = HashSet<Int>()

        detections.forEach { (rawId, newRect) ->
            val resolvedId = when {
                rawId != null -> rawId
                else -> findClosestExisting(newRect, seenIds) ?: nextFallbackId--
            }
            seenIds.add(resolvedId)
            val prev = tracked[resolvedId]
            val smoothed = if (prev != null) {
                // Use stronger smoothing for tiny movements (anti-jitter) and snappier tracking on fast moves
                val delta = hypot(
                    (newRect.centerX - prev.rect.centerX).toDouble(),
                    (newRect.centerY - prev.rect.centerY).toDouble(),
                ).toFloat()
                val adaptiveAlpha = when {
                    delta < 0.006f -> 0.15f
                    delta > 0.06f -> 0.72f
                    else -> alpha
                }
                NormalizedFaceRect(
                    left = lerp(prev.rect.left, newRect.left, adaptiveAlpha),
                    top = lerp(prev.rect.top, newRect.top, adaptiveAlpha),
                    right = lerp(prev.rect.right, newRect.right, adaptiveAlpha),
                    bottom = lerp(prev.rect.bottom, newRect.bottom, adaptiveAlpha),
                )
            } else {
                newRect
            }
            tracked[resolvedId] = TrackedFaceBox(
                id = resolvedId,
                rect = smoothed,
                lastSeenMs = nowMs,
            )
        }

        // Remove expired faces when no longer visible
        val iter = tracked.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (nowMs - entry.value.lastSeenMs > staleTimeoutMs) {
                iter.remove()
            }
        }
        return tracked.values.toList()
    }

    fun clear() {
        tracked.clear()
    }

    private fun findClosestExisting(rect: NormalizedFaceRect, alreadyUsed: Set<Int>): Int? {
        return tracked.entries
            .filter { !alreadyUsed.contains(it.key) }
            .minByOrNull { (_, box) ->
                hypot(
                    (box.rect.centerX - rect.centerX).toDouble(),
                    (box.rect.centerY - rect.centerY).toDouble(),
                )
            }
            ?.takeIf { (_, box) ->
                hypot(
                    (box.rect.centerX - rect.centerX).toDouble(),
                    (box.rect.centerY - rect.centerY).toDouble(),
                ) < 0.18
            }
            ?.key
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
