package com.example

import com.example.camera.CameraCapabilityInspector
import com.example.camera.CoordinateMapper
import com.example.camera.FaceBoxSmoother
import com.example.camera.NormalizedFaceRect
import com.example.core.ImageExportHelper
import com.example.core.LocationHelper
import com.example.editor.EditRecipe
import com.example.editor.EditorProcessor
import com.example.filters.FilterCategory
import com.example.filters.MiraFilterCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class MiraUnitTests {

    @Test
    fun `filter catalog has at least 24 unique presets covering all 10 categories`() {
        val presets = MiraFilterCatalog.presets
        assertTrue("Expected at least 24 filters, got ${presets.size}", presets.size >= 24)
        assertEquals("Filter IDs must be unique", presets.size, presets.map { it.id }.toSet().size)

        val requiredCategories = FilterCategory.entries.filterNot {
            it == FilterCategory.ALL || it == FilterCategory.FAVOURITES
        }
        requiredCategories.forEach { category ->
            assertTrue(
                "Missing presets for category ${category.name}",
                presets.any { it.category == category }
            )
        }
    }

    @Test
    fun `filter lookup falls back gracefully to Original`() {
        val missing = MiraFilterCatalog.byId("does_not_exist")
        assertEquals("natural_pure", missing.id)
    }

    @Test
    fun `edit recipe tracks identity and geometric state`() {
        val identity = EditRecipe()
        assertTrue(identity.isIdentity)
        assertFalse(identity.hasGeometricChanges())

        val edited = identity.copy(
            cropLeft = 0.08f,
            rotate90Steps = 1,
            exposure = 0.35f,
            filterId = "cine_teal",
        )
        assertFalse(edited.isIdentity)
        assertTrue(edited.hasGeometricChanges())
    }

    @Test
    fun `tone lut maps default identity linearly and applies shadow lift`() {
        val defaultLut = EditorProcessor.buildToneLut(EditRecipe())
        assertEquals(256, defaultLut.size)
        assertEquals(0, defaultLut[0])
        assertEquals(255, defaultLut[255])

        val liftedLut = EditorProcessor.buildToneLut(EditRecipe(curveBlacks = 0.15f))
        assertTrue("Expected lifted blacks > 20, got ${liftedLut[0]}", liftedLut[0] > 20)
    }

    @Test
    fun `shutter speed formatter prints readable values`() {
        assertEquals("AUTO", CameraCapabilityInspector.formatShutterSpeed(0L))
        assertEquals("1/1000", CameraCapabilityInspector.formatShutterSpeed(1_000_000L))
        assertEquals("1/125", CameraCapabilityInspector.formatShutterSpeed(8_000_000L))
        assertEquals("1.0s", CameraCapabilityInspector.formatShutterSpeed(1_000_000_000L))
    }

    @Test
    fun `coordinate mapper handles portrait rotation and front mirroring accurately`() {
        // 640x480 raw sensor buffer rotated 90 deg -> 480x640 rotated frame (3:4 portrait)
        val rearRect = CoordinateMapper.mapFaceRectToPreview(
            boxLeft = 100f,
            boxTop = 200f,
            boxRight = 220f,
            boxBottom = 360f,
            rawWidth = 640,
            rawHeight = 480,
            cropLeft = 0,
            cropTop = 0,
            cropRight = 640,
            cropBottom = 480,
            rotationDegrees = 90,
            previewWidth = 480,
            previewHeight = 640,
            isFrontCamera = false,
        )
        assertNotNull(rearRect)
        assertEquals(100f / 480f, rearRect!!.left, 0.002f)
        assertEquals(200f / 640f, rearRect.top, 0.002f)
        assertEquals(220f / 480f, rearRect.right, 0.002f)
        assertEquals(360f / 640f, rearRect.bottom, 0.002f)

        val frontRect = CoordinateMapper.mapFaceRectToPreview(
            boxLeft = 100f,
            boxTop = 200f,
            boxRight = 220f,
            boxBottom = 360f,
            rawWidth = 640,
            rawHeight = 480,
            cropLeft = 0,
            cropTop = 0,
            cropRight = 640,
            cropBottom = 480,
            rotationDegrees = 90,
            previewWidth = 480,
            previewHeight = 640,
            isFrontCamera = true,
        )
        assertNotNull(frontRect)
        assertEquals(1f - rearRect.right, frontRect!!.left, 0.002f)
        assertEquals(1f - rearRect.left, frontRect.right, 0.002f)
    }

    @Test
    fun `coordinate mapper handles square fill-center crop and out-of-frame rejection`() {
        // 480x640 rotated frame displayed in 480x480 square preview (crops top/bottom equally)
        val center = CoordinateMapper.mapFaceRectToPreview(
            boxLeft = 190f,
            boxTop = 270f,
            boxRight = 290f,
            boxBottom = 370f,
            rawWidth = 640,
            rawHeight = 480,
            cropLeft = 0,
            cropTop = 0,
            cropRight = 640,
            cropBottom = 480,
            rotationDegrees = 90,
            previewWidth = 480,
            previewHeight = 480,
            isFrontCamera = false,
        )
        assertNotNull(center)
        assertEquals(0.5f, center!!.centerX, 0.005f)
        assertEquals(0.5f, center.centerY, 0.005f)

        // Face located strictly in cropped-off top region
        val croppedOff = CoordinateMapper.mapFaceRectToPreview(
            boxLeft = 100f,
            boxTop = 0f,
            boxRight = 200f,
            boxBottom = 50f,
            rawWidth = 640,
            rawHeight = 480,
            cropLeft = 0,
            cropTop = 0,
            cropRight = 640,
            cropBottom = 480,
            rotationDegrees = 90,
            previewWidth = 480,
            previewHeight = 480,
            isFrontCamera = false,
        )
        assertNull(croppedOff)
    }

    @Test
    fun `coordinate mapper respects cropRect offset`() {
        val mapped = CoordinateMapper.mapFaceRectToPreview(
            boxLeft = 120f,
            boxTop = 100f,
            boxRight = 220f,
            boxBottom = 200f,
            rawWidth = 640,
            rawHeight = 480,
            cropLeft = 80,
            cropTop = 60,
            cropRight = 560,
            cropBottom = 420,
            rotationDegrees = 0,
            previewWidth = 480,
            previewHeight = 360,
            isFrontCamera = false,
        )
        assertNotNull(mapped)
        assertEquals((120f - 80f) / 480f, mapped!!.left, 0.002f)
        assertEquals((100f - 60f) / 360f, mapped.top, 0.002f)
    }

    @Test
    fun `viewport aspect ratio resolves properly for portrait and landscape`() {
        assertEquals(0.75f, CoordinateMapper.resolveViewportRatio(4f / 3f, isLandscape = false, nativeWidthOverHeight = 0.75f), 0.001f)
        assertEquals(4f / 3f, CoordinateMapper.resolveViewportRatio(4f / 3f, isLandscape = true, nativeWidthOverHeight = 1.333f), 0.001f)
        assertEquals(9f / 16f, CoordinateMapper.resolveViewportRatio(16f / 9f, isLandscape = false, nativeWidthOverHeight = 0.75f), 0.001f)
        assertEquals(16f / 9f, CoordinateMapper.resolveViewportRatio(16f / 9f, isLandscape = true, nativeWidthOverHeight = 1.333f), 0.001f)
        assertEquals(1f, CoordinateMapper.resolveViewportRatio(1f, isLandscape = false, nativeWidthOverHeight = 0.75f), 0.001f)
        assertEquals(0.5625f, CoordinateMapper.resolveViewportRatio(0f, isLandscape = false, nativeWidthOverHeight = 0.5625f), 0.001f)
    }

    @Test
    fun `face box smoother smooths movement and expires stale detections`() {
        val smoother = FaceBoxSmoother(alpha = 0.5f, staleTimeoutMs = 300L)
        val initial = NormalizedFaceRect(0.2f, 0.2f, 0.4f, 0.4f)
        val first = smoother.update(listOf(42 to initial), nowMs = 1000L)
        assertEquals(1, first.size)
        assertEquals(42, first[0].id)
        assertEquals(0.2f, first[0].rect.left, 0.001f)

        val moved = NormalizedFaceRect(0.24f, 0.24f, 0.44f, 0.44f)
        val second = smoother.update(listOf(42 to moved), nowMs = 1100L)
        assertEquals(1, second.size)
        assertTrue("Smoothed left should lie between 0.20 and 0.24", second[0].rect.left > 0.20f && second[0].rect.left < 0.24f)

        val held = smoother.update(emptyList(), nowMs = 1350L)
        assertEquals("Face should briefly persist before stale timeout", 1, held.size)

        val expired = smoother.update(emptyList(), nowMs = 1500L)
        assertTrue("Face must expire once stale timeout elapses", expired.isEmpty())
    }

    @Test
    fun `location freshness check accepts valid fixes and rejects stale or inaccurate ones`() {
        val now = 1_700_000_000_000L
        assertTrue(LocationHelper.isFixFreshAndUsable(now - 30_000L, now, 12f, hasAccuracy = true))
        assertFalse("Stale fix (>5 min) must be rejected", LocationHelper.isFixFreshAndUsable(now - 360_000L, now, 10f, hasAccuracy = true))
        assertFalse("Far-future timestamp must be rejected", LocationHelper.isFixFreshAndUsable(now + 120_000L, now, 10f, hasAccuracy = true))
        assertFalse("Wildly inaccurate fix (>500m) must be rejected", LocationHelper.isFixFreshAndUsable(now - 5_000L, now, 900f, hasAccuracy = true))
        assertTrue("Fix without reported accuracy is allowed if fresh", LocationHelper.isFixFreshAndUsable(now - 5_000L, now, 0f, hasAccuracy = false))
    }

    @Test
    fun `exif timestamp and display formatters include timezone offset cleanly`() {
        val epochMs = 1_700_000_000_000L // 2023-11-14T22:13:20Z
        val (utcDate, utcOffset) = ImageExportHelper.formatExifTimestamp(epochMs, TimeZone.getTimeZone("UTC"))
        assertEquals("2023:11:14 22:13:20", utcDate)
        assertEquals("+00:00", utcOffset)

        val (istDate, istOffset) = ImageExportHelper.formatExifTimestamp(epochMs, TimeZone.getTimeZone("GMT+05:30"))
        assertEquals("2023:11:15 03:43:20", istDate)
        assertEquals("+05:30", istOffset)

        val (displayDate, displayTime) = ImageExportHelper.formatDisplayDateTime(istDate, istOffset)
        assertEquals("Nov 15, 2023", displayDate)
        assertEquals("03:43:20 (UTC+05:30)", displayTime)

        val (missingDate, missingTime) = ImageExportHelper.formatDisplayDateTime(null, null)
        assertNull(missingDate)
        assertNull(missingTime)
    }
}
