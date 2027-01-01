package com.meowmelody.music.ui.components

import com.meowmelody.music.core.DeviceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnowParticleOverlayTest {

    @Test
    fun `balanced mode targets 35 fps with a moderate particle budget`() {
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
        assertEquals(35, policy.targetFps)
        assertEquals(40, policy.particleCount)
    }

    @Test
    fun `reduced performance lowers frame and particle budgets`() {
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
        assertEquals(24, policy.targetFps)
        assertEquals(18, policy.particleCount)
    }

    @Test
    fun `full performance targets 35 fps without audio coupling`() {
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
        assertEquals(35, policy.targetFps)
        assertEquals(56, policy.particleCount)
    }

    @Test
    fun `battery saver reduces snowfall workload`() {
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
        assertEquals(20, policy.particleCount)
    }

    @Test
    fun `system animation restriction reduces the visual workload`() {
        val policy = resolveSnowAnimationPolicy(
            tier = DeviceTier.MID_RANGE,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = true,
            isPowerSaveMode = false
        )
        assertTrue(policy.shouldAnimate)
        assertEquals(18, policy.targetFps)
        assertEquals(30, policy.particleCount)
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
    fun `snow clock stays continuous beyond two minutes`() {
        val afterBoundary = advanceSnowAnimationTime(119.98, 0.05f)
        val nextFrame = advanceSnowAnimationTime(afterBoundary, 0.03f)

        assertEquals(120.03, afterBoundary, 0.0001)
        assertTrue(nextFrame > afterBoundary)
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
