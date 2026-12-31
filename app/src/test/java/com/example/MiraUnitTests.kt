package com.example

import com.example.ai.AIPerformanceMode
import com.example.ai.AIPriority
import com.example.ai.AIScheduler
import com.example.ai.AdaptiveQualityProfile
import com.example.ai.BlurPreset
import com.example.ai.DeviceTier
import com.example.ai.HardwareCapabilityInspector
import com.example.ai.ImageAnalysisMath
import com.example.ai.ImageLightingStats
import com.example.ai.SceneClassifier
import com.example.ai.SceneEnhancementEngines
import com.example.ai.SceneType
import com.example.ai.SubjectSegmentationEngine
import com.example.ai.ThermalAndMemoryMonitor
import com.example.ai.ThermalStateLabel
import com.example.camera.CameraCapabilityInspector
import com.example.camera.CoordinateMapper
import com.example.camera.FaceBoxSmoother
import com.example.camera.NormalizedFaceRect
import com.example.core.ImageExportHelper
import com.example.core.LocationHelper
import com.example.core.MiraSettings
import com.example.documents.DocPoint
import com.example.documents.DocQuad
import com.example.editor.EditRecipe
import com.example.editor.EditorProcessor
import com.example.filters.FilterCategory
import com.example.filters.MiraFilterCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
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

    @Test
    fun `image analysis math accurately identifies dark and green-rich scenes`() {
        val w = 32
        val h = 32
        val darkPixels = IntArray(w * h) { (0xFF shl 24) or (20 shl 16) or (22 shl 8) or 28 }
        val darkStats = ImageAnalysisMath.analyzePixels(darkPixels, w, h, stride = 1)
        assertTrue("Expected low-light detection for dark frame", darkStats.isLowLight)
        assertTrue("Expected very dark detection", darkStats.isVeryDark)

        val forestPixels = IntArray(w * h) { i ->
            val y = i / w
            if (y < h / 2) {
                (0xFF shl 24) or (80 shl 16) or (145 shl 8) or 220 // sky
            } else {
                (0xFF shl 24) or (45 shl 16) or (135 shl 8) or 50 // foliage
            }
        }
        val natureStats = ImageAnalysisMath.analyzePixels(forestPixels, w, h, stride = 1)
        assertTrue("Expected strong greenery ratio", natureStats.greeneryRatio > 0.35f)
        assertTrue("Expected strong sky ratio", natureStats.skyBlueRatio > 0.35f)
    }

    @Test
    fun `guided filter preserves flat and sharp mask edges within valid bounds`() {
        val w = 24
        val h = 24
        val guide = FloatArray(w * h) { i -> if (i % w < w / 2) 0.1f else 0.9f }
        val coarseMask = FloatArray(w * h) { i -> if (i % w < w / 2) 0.05f else 0.95f }
        val refined = ImageAnalysisMath.guidedFilterMask(guide, coarseMask, w, h, radius = 3, eps = 0.002f)
        assertEquals(w * h, refined.size)
        assertTrue("Refined foreground must stay > 0.80", refined[10 * w + 20] > 0.80f)
        assertTrue("Refined background must stay < 0.20", refined[10 * w + 2] < 0.20f)
    }

    @Test
    fun `scene classifier handles portrait, group, pet, nature, architecture, food, and low-light`() {
        val balanced = ImageLightingStats(meanLuma = 0.48f, p50Luma = 0.47f)

        val (singleFace, _, _) = SceneClassifier.classify(emptyList(), faceCount = 1, subjectCount = 0, lighting = balanced, primaryFaceArea = 0.08f)
        assertEquals(SceneType.PORTRAIT, singleFace)

        val (group, _, _) = SceneClassifier.classify(emptyList(), faceCount = 3, subjectCount = 0, lighting = balanced, primaryFaceArea = 0.06f)
        assertEquals(SceneType.GROUP_PORTRAIT, group)

        val (pet, _, _) = SceneClassifier.classify(listOf("Dog" to 0.88f, "Animal" to 0.72f), faceCount = 0, subjectCount = 1, lighting = balanced)
        assertEquals(SceneType.PET_ANIMAL, pet)

        val (nature, _, _) = SceneClassifier.classify(listOf("Mountain" to 0.84f, "Sky" to 0.80f), faceCount = 0, subjectCount = 0, lighting = balanced.copy(greeneryRatio = 0.30f))
        assertEquals(SceneType.NATURE_LANDSCAPE, nature)

        val (arch, _, _) = SceneClassifier.classify(listOf("Building" to 0.85f, "Tower" to 0.76f), faceCount = 0, subjectCount = 0, lighting = balanced)
        assertEquals(SceneType.ARCHITECTURE, arch)

        val (food, _, _) = SceneClassifier.classify(listOf("Food" to 0.86f, "Dish" to 0.79f), faceCount = 0, subjectCount = 0, lighting = balanced)
        assertEquals(SceneType.FOOD, food)

        val (night, _, _) = SceneClassifier.classify(emptyList(), faceCount = 0, subjectCount = 0, lighting = ImageLightingStats(meanLuma = 0.14f, p50Luma = 0.12f))
        assertEquals(SceneType.NIGHT_LOW_LIGHT, night)
    }

    @Test
    fun `automatic background blur skips landscapes, architecture, wide groups, and low confidence`() {
        assertFalse(SubjectSegmentationEngine.shouldAllowAutomaticBlur(SceneType.NATURE_LANDSCAPE, 0, 1, 0.9f))
        assertFalse(SubjectSegmentationEngine.shouldAllowAutomaticBlur(SceneType.ARCHITECTURE, 0, 1, 0.9f))
        assertFalse(SubjectSegmentationEngine.shouldAllowAutomaticBlur(SceneType.GROUP_PORTRAIT, 5, 0, 0.9f))
        assertFalse(SubjectSegmentationEngine.shouldAllowAutomaticBlur(SceneType.PORTRAIT, 1, 0, 0.25f))
        assertTrue(SubjectSegmentationEngine.shouldAllowAutomaticBlur(SceneType.PORTRAIT, 1, 0, 0.82f))
        assertTrue(SubjectSegmentationEngine.shouldAllowAutomaticBlur(SceneType.PET_ANIMAL, 0, 1, 0.68f))
    }

    @Test
    fun `auto light plan brightens dark image without clipping highlights`() {
        val dark = ImageLightingStats(meanLuma = 0.18f, p50Luma = 0.16f, p05Luma = 0.03f, shadowClipFraction = 0.18f)
        val plan = SceneEnhancementEngines.buildAutoLightPlan(dark, strength = 0.85f)
        assertTrue("Expected positive exposure gain for dark photo", plan.exposureGain > 1.1f)
        assertTrue("Expected shadow lift", plan.shadowLift > 0.1f)

        val defaultRecipe = EditRecipe()
        assertFalse(defaultRecipe.toAIEditorOverrides().hasAnyActive)
        val blurRecipe = defaultRecipe.copy(aiBlurPreset = BlurPreset.NATURAL, aiBlurIntensity = 0.5f)
        assertTrue(blurRecipe.toAIEditorOverrides().hasAnyActive)
    }

    @Test
    fun `v1_3 defaults preserve full photo quality and safe document defaults`() {
        val defaults = MiraSettings()
        assertEquals(100, defaults.jpegQuality)
        assertTrue(defaults.highQualityCapture)
        assertEquals(100, defaults.editorDefaultExportScale)
        assertEquals(AIPerformanceMode.AUTO, defaults.aiPerformanceMode)
        assertEquals("A4", defaults.docPdfPageSize)
        assertEquals("Documents/MIRA", defaults.docSaveFolder)
    }

    @Test
    fun `hardware buffer budget guard rejects oversized frames safely`() {
        assertTrue(
            HardwareCapabilityInspector.canAllocateBuffer(
                width = 1000,
                height = 1000,
                bytesPerPixel = 4,
                copies = 2,
                safeBudgetBytes = 24L * 1024L * 1024L,
                availableHeapBytes = 128L * 1024L * 1024L,
            )
        )
        assertFalse(
            HardwareCapabilityInspector.canAllocateBuffer(
                width = 4000,
                height = 3000,
                bytesPerPixel = 4,
                copies = 2,
                safeBudgetBytes = 24L * 1024L * 1024L,
                availableHeapBytes = 128L * 1024L * 1024L,
            )
        )
    }

    @Test
    fun `thermal and memory profile resolver downgrades honestly under heat or low RAM`() {
        assertEquals(
            AdaptiveQualityProfile.FULL,
            ThermalAndMemoryMonitor.resolveProfile(
                mode = AIPerformanceMode.AUTO,
                tier = DeviceTier.HIGH_CAPABILITY,
                thermalState = ThermalStateLabel.NORMAL,
                thermalHeadroom = 0.2f,
                isBatterySaver = false,
                memoryPressureLevel = 0,
            )
        )
        assertEquals(
            AdaptiveQualityProfile.THERMAL_GUARD,
            ThermalAndMemoryMonitor.resolveProfile(
                mode = AIPerformanceMode.AUTO,
                tier = DeviceTier.HIGH_CAPABILITY,
                thermalState = ThermalStateLabel.NORMAL,
                thermalHeadroom = 0.90f, // API 30+ 0.90 = close to limit 1.0
                isBatterySaver = false,
                memoryPressureLevel = 0,
            )
        )
        assertEquals(
            AdaptiveQualityProfile.LOW_MEMORY,
            ThermalAndMemoryMonitor.resolveProfile(
                mode = AIPerformanceMode.QUALITY,
                tier = DeviceTier.LOW_MEMORY,
                thermalState = ThermalStateLabel.NORMAL,
                thermalHeadroom = Float.NaN,
                isBatterySaver = false,
                memoryPressureLevel = 0,
            )
        )

        // UI-hidden and background callbacks are cache-pressure signals, not
        // active foreground low-memory pressure for AI inference quality.
        listOf(20, 40, 60, 80).forEach { backgroundLevel ->
            assertEquals(
                "Background trim level $backgroundLevel must not lock the app into LOW_MEMORY",
                AdaptiveQualityProfile.BALANCED,
                ThermalAndMemoryMonitor.resolveProfile(
                    mode = AIPerformanceMode.BALANCED,
                    tier = DeviceTier.BALANCED,
                    thermalState = ThermalStateLabel.NORMAL,
                    thermalHeadroom = Float.NaN,
                    isBatterySaver = false,
                    memoryPressureLevel = backgroundLevel,
                )
            )
        }

        listOf(10, 15).forEach { foregroundPressure ->
            assertEquals(
                "Foreground trim level $foregroundPressure should enable LOW_MEMORY safeguards",
                AdaptiveQualityProfile.LOW_MEMORY,
                ThermalAndMemoryMonitor.resolveProfile(
                    mode = AIPerformanceMode.BALANCED,
                    tier = DeviceTier.BALANCED,
                    thermalState = ThermalStateLabel.NORMAL,
                    thermalHeadroom = Float.NaN,
                    isBatterySaver = false,
                    memoryPressureLevel = foregroundPressure,
                )
            )
        }
    }

    @Test
    fun `trim memory labels classify background callbacks before foreground pressure`() {
        val expectedLabels = listOf(
            5 to "RUNNING_MODERATE",
            10 to "RUNNING_LOW",
            15 to "RUNNING_CRITICAL",
            20 to "UI_HIDDEN",
            40 to "BACKGROUND",
            60 to "MODERATE",
            80 to "COMPLETE",
        )
        expectedLabels.forEach { (level, expectedLabel) ->
            assertEquals(
                "Unexpected trim-memory label for level $level",
                expectedLabel,
                ThermalAndMemoryMonitor.resolveTrimMemoryLabel(level),
            )
        }
    }

    @Test
    fun `doc quad validation accepts normal pages and rejects degenerate quads`() {
        val valid = DocQuad()
        assertTrue(valid.isValid())
        assertTrue(valid.area() > 0.7f)
        assertTrue(valid.isCloseTo(DocQuad(topLeft = DocPoint(0.07f, 0.07f))))

        val collapsed = DocQuad(
            topLeft = DocPoint(0.5f, 0.5f),
            topRight = DocPoint(0.51f, 0.5f),
            bottomRight = DocPoint(0.51f, 0.51f),
            bottomLeft = DocPoint(0.5f, 0.51f),
        )
        assertFalse(collapsed.isValid())
    }

    @Test
    fun `ai scheduler rethrows CancellationException cleanly`() {
        var rethrown = false
        try {
            runBlocking {
                AIScheduler.runPrioritized(AIPriority.P3_POST_CAPTURE_AI, "CancelTest") {
                    throw CancellationException("simulated cancel")
                }
            }
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue("AIScheduler must never swallow CancellationException", rethrown)
    }
}
