package com.meowmelody.music.domain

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

    fun effectiveVolume(baseVolume: Float, sleepScale: Float, fadeScale: Float): Float =
        clamp(baseVolume) * clamp(sleepScale) * clamp(fadeScale)
}
