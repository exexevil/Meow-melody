package com.meowmelody.music.ui.scroll

import com.meowmelody.music.core.DeviceTier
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

    @Test
    fun lowEndTierUsesConservativeShareOfPlatformMaximum() {
        assertEquals(7_600f, resolveMaxFlingVelocity(10_000f, DeviceTier.LOW_END), 0.001f)
    }

    @Test
    fun midRangeTierKeepsMoreNaturalFlingMomentum() {
        assertEquals(8_600f, resolveMaxFlingVelocity(10_000f, DeviceTier.MID_RANGE), 0.001f)
    }

    @Test
    fun highEndTierStaysClosestToNativeFlingLimit() {
        assertEquals(9_600f, resolveMaxFlingVelocity(10_000f, DeviceTier.HIGH_END), 0.001f)
    }

    @Test
    fun invalidPlatformMaximumDisablesFlingSafely() {
        assertEquals(0f, resolveMaxFlingVelocity(Float.POSITIVE_INFINITY, DeviceTier.LOW_END), 0.001f)
        assertEquals(0f, resolveMaxFlingVelocity(Float.NaN, DeviceTier.HIGH_END), 0.001f)
    }
}
