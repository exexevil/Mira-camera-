package com.example.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowLightAestheticEngineTest {

    @Test
    fun lowLightAestheticAppliesARestrainedGrade() {
        val original = IntArray(16) { index ->
            val base = 28 + index * 2
            (0xFF shl 24) or (base shl 16) or ((base + 4) shl 8) or (base + 9)
        }
        val pixels = original.copyOf()
        val stats = ImageLightingStats(
            meanLuma = 0.12f,
            p05Luma = 0.025f,
            p50Luma = 0.10f,
            p95Luma = 0.36f,
            noiseEstimate = 0.18f,
        )

        assertTrue(
            LowLightAestheticEngine.applyToPixels(
                pixels = pixels,
                width = 4,
                height = 4,
                stats = stats,
                protectPortraitSkin = false,
            )
        )
        assertTrue(pixels.indices.any { pixels[it] != original[it] })
        assertTrue(pixels.all { ((it shr 16) and 0xFF) in 0..255 })
        assertTrue(pixels.all { ((it shr 8) and 0xFF) in 0..255 })
        assertTrue(pixels.all { (it and 0xFF) in 0..255 })
    }

    @Test
    fun normalLightingIsLeftUntouched() {
        val pixels = IntArray(9) { 0xFF606060.toInt() }
        val before = pixels.copyOf()
        val normalStats = ImageLightingStats(
            meanLuma = 0.48f,
            p05Luma = 0.22f,
            p50Luma = 0.46f,
            p95Luma = 0.78f,
        )

        assertFalse(
            LowLightAestheticEngine.applyToPixels(
                pixels = pixels,
                width = 3,
                height = 3,
                stats = normalStats,
                protectPortraitSkin = false,
            )
        )
        assertTrue(pixels.contentEquals(before))
    }
}
