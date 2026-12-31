package com.meowmelody.music.ui.scroll

import org.junit.Assert.assertEquals
import org.junit.Test

class MeowScrollMotionTest {

    @Test
    fun capsPositiveFlingVelocityAtConfiguredMaximum() {
        assertEquals(4_200f, limitFlingVelocity(8_000f, 4_200f), 0.001f)
    }

    @Test
    fun capsNegativeFlingVelocitySymmetrically() {
        assertEquals(-4_200f, limitFlingVelocity(-8_000f, 4_200f), 0.001f)
    }

    @Test
    fun preservesVelocityBelowMaximum() {
        assertEquals(2_500f, limitFlingVelocity(2_500f, 4_200f), 0.001f)
    }

    @Test
    fun clampsInfiniteVelocityAndSafelyHandlesNan() {
        assertEquals(4_200f, limitFlingVelocity(Float.POSITIVE_INFINITY, 4_200f), 0.001f)
        assertEquals(0f, limitFlingVelocity(Float.NaN, 4_200f), 0.001f)
    }

    @Test
    fun disablesFlingWhenMaximumIsNotPositiveOrFinite() {
        assertEquals(0f, limitFlingVelocity(2_500f, 0f), 0.001f)
        assertEquals(0f, limitFlingVelocity(2_500f, Float.NaN), 0.001f)
    }
}
