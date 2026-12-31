package com.meowmelody.music.ui.components

import com.meowmelody.music.core.DeviceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnowParticleOverlayTest {

    @Test
    fun `battery saver reduces workload without freezing snowfall`() {
        val policy = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            requestedFps = 28,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = true
        )

        assertTrue(policy.shouldAnimate)
        assertEquals(15, policy.targetFps)
        assertEquals(13, policy.particleCount)
    }

    @Test
    fun `zero system animator scale throttles snowfall instead of stopping it`() {
        val policy = resolveSnowAnimationPolicy(
            tier = DeviceTier.MID_RANGE,
            requestedFps = 36,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = true,
            isPowerSaveMode = false
        )

        assertTrue(policy.shouldAnimate)
        assertEquals(18, policy.targetFps)
        assertEquals(31, policy.particleCount)
    }

    @Test
    fun `normal low end profile keeps bounded particle and frame counts`() {
        val policy = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            requestedFps = 45,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = false
        )

        assertTrue(policy.shouldAnimate)
        assertEquals(22, policy.targetFps)
        assertEquals(26, policy.particleCount)
    }

    @Test
    fun `explicit reduced motion and app animation settings still stop movement`() {
        val reducedMotionPolicy = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            requestedFps = 28,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = true,
            systemAnimatorDisabled = false,
            isPowerSaveMode = false
        )
        val animationsDisabledPolicy = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            requestedFps = 28,
            visible = true,
            isForeground = true,
            animationsEnabled = false,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = false
        )

        assertFalse(reducedMotionPolicy.shouldAnimate)
        assertFalse(animationsDisabledPolicy.shouldAnimate)
    }

    @Test
    fun `snow pauses outside regular foreground screens`() {
        val hiddenPolicy = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            requestedFps = 28,
            visible = false,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = false
        )
        val backgroundPolicy = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            requestedFps = 28,
            visible = true,
            isForeground = false,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = false
        )

        assertFalse(hiddenPolicy.shouldAnimate)
        assertFalse(backgroundPolicy.shouldAnimate)
    }
    @Test
    fun `battery saver takes precedence when both adaptive restrictions are active`() {
        val policy = resolveSnowAnimationPolicy(
            tier = DeviceTier.MID_RANGE,
            requestedFps = 36,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = true,
            isPowerSaveMode = true
        )

        assertEquals(15, policy.targetFps)
    }

    @Test
    fun `full performance uses a 60 FPS snow movement interval`() {
        assertEquals(16L, resolveSnowFrameIntervalMs(60, fullPerformanceMode = true))
        assertEquals(33L, resolveSnowFrameIntervalMs(30, fullPerformanceMode = false))
    }

    @Test
    fun `full performance bypasses tier and battery saver caps`() {
        val policy = resolveSnowAnimationPolicy(
            tier = DeviceTier.LOW_END,
            requestedFps = 60,
            visible = true,
            isForeground = true,
            animationsEnabled = true,
            reducedMotion = false,
            systemAnimatorDisabled = false,
            isPowerSaveMode = true,
            fullPerformanceMode = true
        )

        assertTrue(policy.shouldAnimate)
        assertEquals(60, policy.targetFps)
        assertEquals(72, policy.particleCount)
    }
}
