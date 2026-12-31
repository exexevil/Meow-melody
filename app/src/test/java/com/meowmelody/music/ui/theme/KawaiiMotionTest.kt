package com.meowmelody.music.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class KawaiiMotionTest {

    @Test
    fun `loop progress advances according to elapsed time`() {
        val advanced = advanceKawaiiLoopProgress(
            currentProgress = 0.25f,
            elapsedNanos = 300_000_000L,
            durationMs = 1_200
        )
        assertEquals(0.5f, advanced, 0.0001f)
    }

    @Test
    fun `loop progress wraps without a visible discontinuity`() {
        val advanced = advanceKawaiiLoopProgress(
            currentProgress = 0.75f,
            elapsedNanos = 600_000_000L,
            durationMs = 1_200
        )
        assertEquals(0.25f, advanced, 0.0001f)
    }

    @Test
    fun `negative elapsed time does not move the animation backwards`() {
        val advanced = advanceKawaiiLoopProgress(
            currentProgress = 0.3f,
            elapsedNanos = -10L,
            durationMs = 1_200
        )
        assertEquals(0.3f, advanced, 0.0001f)
    }

    @Test
    fun `non-positive duration safely disables loop progression`() {
        assertEquals(0f, advanceKawaiiLoopProgress(0.4f, 200_000_000L, 0), 0.0001f)
    }
}
