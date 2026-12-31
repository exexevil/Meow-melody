package com.meowmelody.music.ui.components

import kotlin.math.min

/**
 * Small, allocation-free helpers shared by the real-time visualizer renderer and its tests.
 */
internal object VisualizerDrawingMath {
    fun resolveBandCount(requested: Int, capacity: Int): Int =
        if (capacity <= 0 || requested <= 0) 0 else min(requested, capacity)

    fun sanitizeMagnitude(value: Float): Float =
        if (value.isNaN() || value.isInfinite()) 0f else value.coerceIn(0f, 1f)

    fun sanitizeWaveformSample(value: Float): Float =
        if (value.isNaN() || value.isInfinite()) 0f else value.coerceIn(-1f, 1f)

    fun mirroredHalfHeight(magnitude: Float, availableHeight: Float): Float {
        if (availableHeight.isNaN() || availableHeight.isInfinite() || availableHeight <= 0f) return 0f
        return sanitizeMagnitude(magnitude) * availableHeight * 0.5f
    }
}
