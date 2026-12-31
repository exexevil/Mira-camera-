package com.example

import com.example.camera.TelemetryFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TelemetryFrameEqualityTests {

    @Test
    fun `green and blue histogram updates are not discarded as equal frames`() {
        val baseline = TelemetryFrame(
            luminanceBins = FloatArray(32) { 0.25f },
            redBins = FloatArray(32) { 0.2f },
            greenBins = FloatArray(32) { 0.3f },
            blueBins = FloatArray(32) { 0.4f },
        )

        val greenChanged = baseline.copy(greenBins = FloatArray(32) { 0.8f })
        val blueChanged = baseline.copy(blueBins = FloatArray(32) { 0.9f })

        assertFalse(baseline == greenChanged)
        assertFalse(baseline == blueChanged)
    }

    @Test
    fun `overlay coordinates are part of telemetry frame identity`() {
        val baseline = TelemetryFrame(
            peakingPoints = listOf(0.2f to 0.3f),
            zebraPoints = listOf(0.6f to 0.7f),
        )

        val movedPeaking = baseline.copy(peakingPoints = listOf(0.25f to 0.35f))
        val movedZebra = baseline.copy(zebraPoints = listOf(0.65f to 0.75f))

        assertFalse(baseline == movedPeaking)
        assertFalse(baseline == movedZebra)
    }

    @Test
    fun `equal telemetry frames have equal hash codes`() {
        val first = TelemetryFrame(
            luminanceBins = FloatArray(32) { it / 32f },
            redBins = FloatArray(32) { 0.1f },
            greenBins = FloatArray(32) { 0.2f },
            blueBins = FloatArray(32) { 0.3f },
            peakingPoints = listOf(0.1f to 0.2f),
            zebraPoints = listOf(0.7f to 0.8f),
        )
        val second = first.copy(
            luminanceBins = first.luminanceBins.copyOf(),
            redBins = first.redBins.copyOf(),
            greenBins = first.greenBins.copyOf(),
            blueBins = first.blueBins.copyOf(),
        )

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }
}
