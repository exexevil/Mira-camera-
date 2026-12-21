package com.example

import com.example.camera.CameraCapabilityInspector
import com.example.editor.EditRecipe
import com.example.editor.EditorProcessor
import com.example.filters.FilterCategory
import com.example.filters.MiraFilterCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
