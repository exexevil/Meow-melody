package com.meowmelody.music.ui.components

import com.meowmelody.music.core.DeviceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnowParticleOverlayTest {

    @Test
    fun `balanced mode keeps a moderate independent snowfall workload`() {
        val policy = resolveSnowAnimationPolicy(
            tier = DeviceTier.MID_RANGE,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = false
        )
        assertTrue(policy.shouldAnimate)
        assertEquals(28, policy.targetFps)
        assertEquals(34, policy.particleCount)
    }

    @Test
    fun `reduced performance uses a smaller snowfall budget`() {
        val policy = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = false
        )
        assertTrue(policy.shouldAnimate)
        assertEquals(20, policy.targetFps)
        assertEquals(20, policy.particleCount)
    }

    @Test
    fun `full performance bypasses adaptive and battery saver caps`() {
        val policy = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = true,
            isPowerSaveMode = true,
            fullPerformanceMode = true
        )
        assertTrue(policy.shouldAnimate)
        assertEquals(60, policy.targetFps)
        assertEquals(88, policy.particleCount)
    }

    @Test
    fun `battery saver reduces but does not freeze snowfall`() {
        val policy = resolveSnowAnimationPolicy(
            tier = DeviceTier.MID_RANGE,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = true
        )
        assertTrue(policy.shouldAnimate)
        assertEquals(15, policy.targetFps)
        assertEquals(17, policy.particleCount)
    }

    @Test
    fun `reduced motion and disabled animations stop snowfall`() {
        val reducedMotion = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = true,
            systemAnimatorDisabled = false,
            isPowerSaveMode = false
        )
        val disabled = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            visible = true,
            isForeground = true,
            animationsEnabled = false,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = false
        )
        assertFalse(reducedMotion.shouldAnimate)
        assertFalse(disabled.shouldAnimate)
    }

    @Test
    fun `snow pauses when hidden or outside foreground`() {
        val hidden = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            visible = false,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = false
        )
        val background = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            visible = true,
            isForeground = false,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = false
        )
        assertFalse(hidden.shouldAnimate)
        assertFalse(background.shouldAnimate)
    }
}
