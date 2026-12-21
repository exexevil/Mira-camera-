package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AIAnalysisResult
import com.example.ai.AIEditorOverrides
import com.example.ai.BlurPreset
import com.example.ai.ImageAnalysisMath
import com.example.ai.MaskMethod
import com.example.ai.MiraAIEngine
import com.example.ai.SceneType
import com.example.core.ImageExportHelper
import com.example.core.LocationAvailabilityStatus
import com.example.core.LocationHelper
import com.example.editor.EditRecipe
import com.example.filters.FilterProcessor
import com.example.filters.MiraFilterCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Keep pinned to 36; Robolectric 4.16.1 does not support API 37
class ExampleRobolectricTest {

    @Test
    fun `app name matches MIRA Camera`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("MIRA Camera", context.getString(R.string.app_name))
    }

    @Test
    fun `distinct filters produce distinct ColorMatrix transforms`() {
        val identity = FilterProcessor.buildColorMatrix(MiraFilterCatalog.byId("natural_pure"), 1f).array
        val noir = FilterProcessor.buildColorMatrix(MiraFilterCatalog.byId("bw_noir"), 1f).array
        val golden = FilterProcessor.buildColorMatrix(MiraFilterCatalog.byId("warm_golden"), 1f).array

        assertFalse("Noir matrix must differ from identity", identity.contentEquals(noir))
        assertFalse("Warm golden matrix must differ from identity", identity.contentEquals(golden))
        assertFalse("Noir and warm golden matrices must be distinct", noir.contentEquals(golden))
    }

    @Test
    fun `edit recipe json round trip preserves adjustments`() {
        val recipe = EditRecipe(
            cropLeft = 0.08f,
            cropRight = 0.92f,
            rotate90Steps = 1,
            straightenDeg = -4.5f,
            flipHorizontal = true,
            exposure = 0.35f,
            contrast = 0.25f,
            highlights = -0.2f,
            shadows = 0.4f,
            saturation = 0.15f,
            temperature = 0.3f,
            vignette = 0.35f,
            grain = 0.18f,
            sharpen = 0.22f,
            filterId = "cine_teal",
            filterIntensity = 0.72f,
        )
        assertTrue(recipe.hasGeometricChanges())

        val restored = EditRecipe.fromJson(recipe.toJson())
        assertEquals(recipe.cropLeft, restored.cropLeft, 0.001f)
        assertEquals(recipe.rotate90Steps, restored.rotate90Steps)
        assertEquals(recipe.straightenDeg, restored.straightenDeg, 0.001f)
        assertEquals(recipe.flipHorizontal, restored.flipHorizontal)
        assertEquals(recipe.exposure, restored.exposure, 0.001f)
        assertEquals(recipe.filterId, restored.filterId)
        assertEquals(recipe.filterIntensity, restored.filterIntensity, 0.001f)
    }

    @Test
    fun `crop bitmap to aspect ratio matches visible frame dimensions`() {
        val portrait4x3 = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
        val square = ImageExportHelper.cropBitmapToAspectRatio(portrait4x3, 1f)
        assertEquals(300, square.width)
        assertEquals(300, square.height)

        val tall9x16 = ImageExportHelper.cropBitmapToAspectRatio(portrait4x3, 9f / 16f)
        assertEquals(225, tall9x16.width)
        assertEquals(400, tall9x16.height)

        portrait4x3.recycle()
        if (square !== portrait4x3) square.recycle()
        if (tall9x16 !== portrait4x3) tall9x16.recycle()
    }

    @Test
    fun `location status reports OFF when disabled and PERMISSION_DENIED when enabled without grant`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(LocationAvailabilityStatus.OFF, LocationHelper.inspectStatus(context, settingEnabled = false))
        assertEquals(
            LocationAvailabilityStatus.PERMISSION_DENIED,
            LocationHelper.inspectStatus(context, settingEnabled = true),
        )
    }

    @Test
    fun `edit recipe preserves AI fields and gracefully loads legacy json without AI keys`() {
        val aiRecipe = EditRecipe(
            aiAutoEnhance = 0.72f,
            aiAutoLight = 0.65f,
            aiPortraitEnhance = 0.70f,
            aiBlemishCleanup = 0.45f,
            aiPreserveMarks = 0.82f,
            aiSelectedFaceIndex = 1,
            aiBlurPreset = BlurPreset.MEDIUM,
            aiBlurIntensity = 0.68f,
            aiNatureEnhance = 0.40f,
            aiDetectedScene = "Human Portrait",
        )
        val restored = EditRecipe.fromJson(aiRecipe.toJson())
        assertEquals(0.72f, restored.aiAutoEnhance, 0.001f)
        assertEquals(0.45f, restored.aiBlemishCleanup, 0.001f)
        assertEquals(0.82f, restored.aiPreserveMarks, 0.001f)
        assertEquals(1, restored.aiSelectedFaceIndex)
        assertEquals(BlurPreset.MEDIUM, restored.aiBlurPreset)
        assertEquals(0.68f, restored.aiBlurIntensity, 0.001f)
        assertEquals("Human Portrait", restored.aiDetectedScene)

        val legacy = EditRecipe.fromJson("""{"exposure":0.2,"filterId":"cine_teal"}""")
        assertEquals(0.2f, legacy.exposure, 0.001f)
        assertEquals("cine_teal", legacy.filterId)
        assertEquals(BlurPreset.OFF, legacy.aiBlurPreset)
        assertEquals(-1, legacy.aiSelectedFaceIndex)
    }

    @Test
    fun `ai engine applies non-mutating lighting and selective bokeh enhancement`() {
        val w = 48
        val h = 48
        val src = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            // Bright crisp center square on dark patterned background
            if (x in 16..32 && y in 16..32) {
                (0xFF shl 24) or (110 shl 16) or (100 shl 8) or 90
            } else {
                val checker = if ((x + y) % 2 == 0) 32 else 58
                (0xFF shl 24) or (checker shl 16) or (checker shl 8) or (checker + 6)
            }
        }
        src.setPixels(pixels, 0, w, 0, 0, w, h)
        val origCornerBefore = src.getPixel(2, 2)

        val mask = FloatArray(w * h) { i ->
            val x = i % w
            val y = i / w
            if (x in 16..32 && y in 16..32) 1f else 0f
        }
        val stats = ImageAnalysisMath.analyzePixels(pixels, w, h, stride = 1)
        val analysis = AIAnalysisResult(
            sceneType = SceneType.PRODUCT_OBJECT,
            sceneConfidence = 0.85f,
            lighting = stats,
            mask = mask,
            maskWidth = w,
            maskHeight = h,
            maskConfidence = 0.82f,
            maskMethod = MaskMethod.OBJECT_COLOR_GUIDED_MASK,
            blurRecommended = true,
        )
        val engine = MiraAIEngine()
        val enhanced = engine.applyOverridesSync(
            source = src,
            analysis = analysis,
            overrides = AIEditorOverrides(
                autoLight = 0.8f,
                blurPreset = BlurPreset.MEDIUM,
                blurIntensity = 0.8f,
            ),
        )
        assertEquals(w, enhanced.width)
        assertEquals(h, enhanced.height)
        assertFalse("Original source bitmap must never be recycled", src.isRecycled)
        assertEquals("Original source bitmap must never be mutated", origCornerBefore, src.getPixel(2, 2))
        assertTrue(
            "Enhanced background pixel should be brightened/blurred compared to original",
            enhanced.getPixel(2, 2) != origCornerBefore,
        )
        enhanced.recycle()
        src.recycle()
        engine.close()
    }
}
