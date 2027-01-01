package com.meowmelody.music.ui.components

import com.meowmelody.music.core.DeviceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioReactiveParticleOverlayTest {

    private fun resolve(
        tier: DeviceTier = DeviceTier.MID_RANGE,
        totalRamMb: Long = 6_144L,
        isLowRamFlag: Boolean = false,
        visible: Boolean = true,
        isPlaying: Boolean = true,
        isForeground: Boolean = true,
        animationsEnabled: Boolean = true,
        reducedMotion: Boolean = false,
        systemAnimatorDisabled: Boolean = false,
        isPowerSaveMode: Boolean = false,
        fullPerformanceMode: Boolean = false
    ) = resolveAudioReactiveParticlePolicy(
        tier = tier,
        totalRamMb = totalRamMb,
        isLowRamFlag = isLowRamFlag,
        visible = visible,
        isPlaying = isPlaying,
        isForeground = isForeground,
        animationsEnabled = animationsEnabled,
        reducedMotion = reducedMotion,
        systemAnimatorDisabled = systemAnimatorDisabled,
        isPowerSaveMode = isPowerSaveMode,
        fullPerformanceMode = fullPerformanceMode
    )

    @Test
    fun balancedMidRangeUsesThirtyFiveFpsAndModerateParticleCount() {
        val policy = resolve()
        assertTrue(policy.shouldAnimate)
        assertEquals(35, policy.targetFps)
        assertEquals(28, policy.particleCount)
    }

    @Test
    fun lowMemoryDeviceUsesReducedParticleBudgetEvenInBalancedMode() {
        val policy = resolve(totalRamMb = 4_096L)
        assertTrue(policy.shouldAnimate)
        assertEquals(24, policy.targetFps)
        assertEquals(16, policy.particleCount)
    }

    @Test
    fun batterySaverReducesFrameRateAndParticleCount() {
        val policy = resolve(isPowerSaveMode = true)
        assertEquals(15, policy.targetFps)
        assertEquals(14, policy.particleCount)
    }

    @Test
    fun systemAnimatorRestrictionReducesWorkload() {
        val policy = resolve(systemAnimatorDisabled = true)
        assertEquals(18, policy.targetFps)
        assertEquals(21, policy.particleCount)
    }

    @Test
    fun fullPerformanceKeepsThirtyFiveFpsAndFortyEightParticles() {
        val policy = resolve(
            tier = DeviceTier.LOW_END,
            totalRamMb = 4_096L,
            isLowRamFlag = true,
            systemAnimatorDisabled = true,
            isPowerSaveMode = true,
            fullPerformanceMode = true
        )
        assertTrue(policy.shouldAnimate)
        assertEquals(35, policy.targetFps)
        assertEquals(48, policy.particleCount)
    }

    @Test
    fun particlesKeepMovingWhilePausedButReleaseTheAudioConsumer() {
        val paused = resolve(isPlaying = false)
        assertTrue(paused.shouldAnimate)
        assertFalse(paused.shouldConsumeAudio)

        val playing = resolve(isPlaying = true)
        assertTrue(playing.shouldAnimate)
        assertTrue(playing.shouldConsumeAudio)

        assertFalse(resolve(visible = false).shouldAnimate)
        assertFalse(resolve(isForeground = false).shouldAnimate)
    }

    @Test
    fun particlesRespectReducedMotionAndAnimationSetting() {
        assertFalse(resolve(reducedMotion = true).shouldAnimate)
        assertFalse(resolve(animationsEnabled = false).shouldAnimate)
    }
}
