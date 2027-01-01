package com.meowmelody.music.ui.lighting

import kotlin.math.exp

/**
 * Result of sampling a display-synchronized animation clock.
 * A null result means the target frame interval has not elapsed yet.
 */
internal data class FrameClockStep(
    val elapsedSeconds: Float,
    val nextFrameNanos: Long
)

internal fun resolveFrameIntervalNanos(targetFps: Int): Long =
    1_000_000_000L / targetFps.coerceIn(1, 120)

/**
 * Throttles work to a target cadence while sampling only on Compose's VSync frame clock.
 * Small cadence remainders are preserved; long stalls are bounded to avoid animation jumps.
 */
internal fun consumeFrameClock(
    lastFrameNanos: Long,
    frameTimeNanos: Long,
    targetFps: Int
): FrameClockStep? {
    if (lastFrameNanos <= 0L) {
        return FrameClockStep(elapsedSeconds = 0f, nextFrameNanos = frameTimeNanos)
    }

    val intervalNanos = resolveFrameIntervalNanos(targetFps)
    val elapsedNanos = (frameTimeNanos - lastFrameNanos).coerceAtLeast(0L)
    if (elapsedNanos < intervalNanos) return null

    val boundedElapsedNanos = elapsedNanos.coerceAtMost(intervalNanos * 3L)
    val nextFrameNanos = if (elapsedNanos > intervalNanos * 3L) {
        frameTimeNanos
    } else {
        lastFrameNanos + intervalNanos
    }

    return FrameClockStep(
        elapsedSeconds = (boundedElapsedNanos / 1_000_000_000f).coerceIn(0f, 0.10f),
        nextFrameNanos = nextFrameNanos
    )
}

/**
 * One-pole exponential smoothing with separate attack/release response times.
 * Fast attacks preserve beat impact; slower release removes abrupt visual pumping.
 */
internal fun smoothVisualValue(
    current: Float,
    target: Float,
    elapsedSeconds: Float,
    attackSeconds: Float = 0.045f,
    releaseSeconds: Float = 0.16f
): Float {
    val safeCurrent = current.coerceIn(0f, 1f)
    val safeTarget = target.coerceIn(0f, 1f)
    val deltaSeconds = elapsedSeconds.coerceIn(0f, 0.10f)
    if (deltaSeconds <= 0f || safeCurrent == safeTarget) return safeCurrent

    val responseSeconds = (
        if (safeTarget > safeCurrent) attackSeconds else releaseSeconds
    ).coerceAtLeast(0.001f)
    val alpha = (
        1.0 - exp(-deltaSeconds.toDouble() / responseSeconds.toDouble())
    ).toFloat().coerceIn(0f, 1f)
    return (safeCurrent + (safeTarget - safeCurrent) * alpha).coerceIn(0f, 1f)
}
