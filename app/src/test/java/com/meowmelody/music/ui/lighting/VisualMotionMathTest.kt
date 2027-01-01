package com.meowmelody.music.ui.lighting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualMotionMathTest {

    @Test
    fun `frame interval maps target refresh rates to nanoseconds`() {
        assertEquals(16_666_666L, resolveFrameIntervalNanos(60))
        assertEquals(33_333_333L, resolveFrameIntervalNanos(30))
        assertEquals(1_000_000_000L, resolveFrameIntervalNanos(1))
    }

    @Test
    fun `frame clock waits until target interval has elapsed`() {
        val first = consumeFrameClock(0L, 1_000_000_000L, targetFps = 60)
        assertEquals(0f, first!!.elapsedSeconds, 0.0001f)

        val tooSoon = consumeFrameClock(
            lastFrameNanos = first.nextFrameNanos,
            frameTimeNanos = 1_010_000_000L,
            targetFps = 60
        )
        assertNull(tooSoon)
    }

    @Test
    fun `frame clock preserves cadence and reports elapsed time`() {
        val step = consumeFrameClock(
            lastFrameNanos = 1_000_000_000L,
            frameTimeNanos = 1_020_000_000L,
            targetFps = 60
        )!!
        assertEquals(0.02f, step.elapsedSeconds, 0.0001f)
        assertEquals(1_016_666_666L, step.nextFrameNanos)
    }

    @Test
    fun `long frame stalls are bounded and reset cadence origin`() {
        val step = consumeFrameClock(
            lastFrameNanos = 1_000_000_000L,
            frameTimeNanos = 2_000_000_000L,
            targetFps = 60
        )!!
        assertEquals(0.05f, step.elapsedSeconds, 0.0001f)
        assertEquals(2_000_000_000L, step.nextFrameNanos)
    }

    @Test
    fun `audio feature smoothing attacks faster than it releases`() {
        val attack = smoothVisualValue(0f, 1f, 0.05f)
        val release = smoothVisualValue(1f, 0f, 0.05f)
        assertTrue("attack should react promptly", attack > 0.5f)
        assertTrue("release should decay more gently", release > 1f - attack)
    }

    @Test
    fun `audio smoothing clamps invalid values and never overshoots`() {
        assertEquals(0f, smoothVisualValue(-1f, -2f, 0.05f), 0.0001f)
        assertEquals(1f, smoothVisualValue(2f, 3f, 0.05f), 0.0001f)
        val value = smoothVisualValue(0.4f, 1f, 0.04f)
        assertTrue(value in 0.4f..1f)
        assertEquals(0.4f, smoothVisualValue(0.4f, 1f, 0f), 0.0001f)
    }
}
