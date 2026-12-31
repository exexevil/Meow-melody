package com.meowmelody.music.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class VisualizerDrawingMathTest {

    @Test
    fun resolvesOnlyTheActiveBandsWithinBufferCapacity() {
        assertEquals(28, VisualizerDrawingMath.resolveBandCount(28, 64))
        assertEquals(64, VisualizerDrawingMath.resolveBandCount(80, 64))
        assertEquals(0, VisualizerDrawingMath.resolveBandCount(-4, 64))
        assertEquals(0, VisualizerDrawingMath.resolveBandCount(12, 0))
    }

    @Test
    fun sanitizesMagnitudesToFiniteUnitRange() {
        assertEquals(0f, VisualizerDrawingMath.sanitizeMagnitude(Float.NaN), 0f)
        assertEquals(0f, VisualizerDrawingMath.sanitizeMagnitude(Float.POSITIVE_INFINITY), 0f)
        assertEquals(0f, VisualizerDrawingMath.sanitizeMagnitude(-0.3f), 0f)
        assertEquals(1f, VisualizerDrawingMath.sanitizeMagnitude(1.4f), 0f)
        assertEquals(0.42f, VisualizerDrawingMath.sanitizeMagnitude(0.42f), 0f)
    }

    @Test
    fun sanitizesWaveformSamplesBeforeDrawingPaths() {
        assertEquals(0f, VisualizerDrawingMath.sanitizeWaveformSample(Float.NaN), 0f)
        assertEquals(0f, VisualizerDrawingMath.sanitizeWaveformSample(Float.POSITIVE_INFINITY), 0f)
        assertEquals(-1f, VisualizerDrawingMath.sanitizeWaveformSample(-1.5f), 0f)
        assertEquals(1f, VisualizerDrawingMath.sanitizeWaveformSample(1.5f), 0f)
        assertEquals(0.4f, VisualizerDrawingMath.sanitizeWaveformSample(0.4f), 0f)
    }

    @Test
    fun mirroredBarsUseHalfOfAvailableHeightAndRejectInvalidGeometry() {
        assertEquals(25f, VisualizerDrawingMath.mirroredHalfHeight(0.5f, 100f), 0.001f)
        assertEquals(50f, VisualizerDrawingMath.mirroredHalfHeight(1f, 100f), 0.001f)
        assertEquals(0f, VisualizerDrawingMath.mirroredHalfHeight(0.5f, -100f), 0f)
        assertEquals(0f, VisualizerDrawingMath.mirroredHalfHeight(Float.NaN, 100f), 0f)
        assertEquals(0f, VisualizerDrawingMath.mirroredHalfHeight(0.5f, Float.POSITIVE_INFINITY), 0f)
    }
}
