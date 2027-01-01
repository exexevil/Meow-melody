package com.meowmelody.music.domain

import kotlin.math.roundToInt

/**
 * Pure mapping for the in-app playback volume control.
 * The service remains the single owner of the actual player gain.
 */
object PlaybackVolumeMath {
    fun clamp(value: Float): Float =
        if (value.isNaN()) 1f else value.coerceIn(0f, 1f)

    fun fromVerticalPosition(y: Float, height: Float): Float {
        if (height.isNaN() || height.isInfinite() || height <= 0f || y.isNaN()) return 1f
        return 1f - (y / height).coerceIn(0f, 1f)
    }

    fun toStreamIndex(value: Float, maxIndex: Int): Int {
        val safeMax = maxIndex.coerceAtLeast(0)
        return (clamp(value) * safeMax).roundToInt().coerceIn(0, safeMax)
    }

    fun fromStreamIndex(index: Int, maxIndex: Int): Float {
        val safeMax = maxIndex.coerceAtLeast(0)
        if (safeMax == 0) return 0f
        return index.coerceIn(0, safeMax).toFloat() / safeMax.toFloat()
    }

    fun effectiveVolume(baseVolume: Float, sleepScale: Float, fadeScale: Float): Float =
        clamp(baseVolume) * clamp(sleepScale) * clamp(fadeScale)
}
