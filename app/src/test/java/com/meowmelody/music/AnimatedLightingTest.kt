package com.meowmelody.music.ui.lighting

import com.meowmelody.music.core.DeviceTier
import com.meowmelody.music.domain.AnimatedLightingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimatedLightingTest {

    @Test
    fun `lighting mode OFF disables frame spec completely`() {
        val spec = LightingMath.resolveLightingFrameSpec(
            mode = AnimatedLightingMode.OFF,
            lightingIntensity = 0.9f,
            backgroundEnabled = true,
            baseOpacity = 0.6f,
            isPlaying = true,
            audioEnergy = 0.8f,
            beatPulse = 0.7f,
            deviceTier = DeviceTier.HIGH_END,
            requestedFps = 45,
            lowPowerMode = false,
            reducedMotion = false,
            batterySaverActive = false,
            respectBatterySaver = true
        )
        assertFalse(spec.enabled)
        assertEquals(0, spec.targetFps)
        assertEquals(0f, spec.primaryGlowAlpha, 0.0001f)
    }

    @Test
    fun `low end tier caps FPS strictly at 22 FPS and high end at 45 FPS`() {
        val lowEnd = LightingMath.resolveLightingFrameSpec(
            mode = AnimatedLightingMode.ENHANCED,
            lightingIntensity = 0.8f,
            backgroundEnabled = true,
            baseOpacity = 0.5f,
            isPlaying = true,
            audioEnergy = 0.6f,
            beatPulse = 0.5f,
            deviceTier = DeviceTier.LOW_END,
            requestedFps = 60,
            lowPowerMode = false,
            reducedMotion = false,
            batterySaverActive = false,
            respectBatterySaver = true
        )
        assertTrue(lowEnd.enabled)
        assertTrue(lowEnd.targetFps <= LightingMath.LOW_END_MAX_FPS)

        val highEnd = LightingMath.resolveLightingFrameSpec(
            mode = AnimatedLightingMode.ENHANCED,
            lightingIntensity = 0.8f,
            backgroundEnabled = true,
            baseOpacity = 0.5f,
            isPlaying = true,
            audioEnergy = 0.6f,
            beatPulse = 0.5f,
            deviceTier = DeviceTier.HIGH_END,
            requestedFps = 60,
            lowPowerMode = false,
            reducedMotion = false,
            batterySaverActive = false,
            respectBatterySaver = true
        )
        assertTrue(highEnd.targetFps <= LightingMath.MAX_LIGHTING_FPS)
    }

    @Test
    fun `battery saver or reduced motion transitions to calm static fallback`() {
        val batterySaved = LightingMath.resolveLightingFrameSpec(
            mode = AnimatedLightingMode.ENHANCED,
            lightingIntensity = 0.8f,
            backgroundEnabled = true,
            baseOpacity = 0.5f,
            isPlaying = true,
            audioEnergy = 0.9f,
            beatPulse = 0.9f,
            deviceTier = DeviceTier.MID_RANGE,
            requestedFps = 30,
            lowPowerMode = false,
            reducedMotion = false,
            batterySaverActive = true,
            respectBatterySaver = true
        )
        assertTrue(batterySaved.isStaticFallback)
        assertEquals(0, batterySaved.targetFps)
        assertTrue(batterySaved.primaryGlowAlpha > 0f)
    }

    @Test
    fun `paused playback gently dims lighting compared to active playback`() {
        val playing = LightingMath.resolveLightingFrameSpec(
            mode = AnimatedLightingMode.SUBTLE,
            lightingIntensity = 0.7f,
            backgroundEnabled = true,
            baseOpacity = 0.5f,
            isPlaying = true,
            audioEnergy = 0.7f,
            beatPulse = 0.6f,
            deviceTier = DeviceTier.MID_RANGE,
            requestedFps = 30,
            lowPowerMode = false,
            reducedMotion = false,
            batterySaverActive = false,
            respectBatterySaver = true
        )
        val paused = LightingMath.resolveLightingFrameSpec(
            mode = AnimatedLightingMode.SUBTLE,
            lightingIntensity = 0.7f,
            backgroundEnabled = true,
            baseOpacity = 0.5f,
            isPlaying = false,
            audioEnergy = 0f,
            beatPulse = 0f,
            deviceTier = DeviceTier.MID_RANGE,
            requestedFps = 30,
            lowPowerMode = false,
            reducedMotion = false,
            batterySaverActive = false,
            respectBatterySaver = true
        )
        assertTrue(paused.artworkHaloAlpha < playing.artworkHaloAlpha)
        assertTrue(paused.primaryGlowAlpha < playing.primaryGlowAlpha)
    }

    @Test
    fun `sanitizeGlowArgb clamps pure black and pure white into balanced visible hues`() {
        val sanitizedDark = LightingMath.sanitizeGlowArgb(0xFF000000.toInt(), darkBackdrop = true)
        val r = (sanitizedDark ushr 16) and 0xFF
        val g = (sanitizedDark ushr 8) and 0xFF
        val b = sanitizedDark and 0xFF
        assertTrue("Expected sanitized dark color to maintain readable luminance", r + g + b > 150)

        val sanitizedWhite = LightingMath.sanitizeGlowArgb(0xFFFFFFFF.toInt(), darkBackdrop = false)
        val wr = (sanitizedWhite ushr 16) and 0xFF
        val wg = (sanitizedWhite ushr 8) and 0xFF
        val wb = sanitizedWhite and 0xFF
        assertTrue("Expected sanitized white to avoid harsh full saturation whiteout", wr + wg + wb < 720)
    }
    @Test
    fun `full performance bypasses device and battery saver caps but keeps reduced motion`() {
        val fullPerformance = LightingMath.resolveLightingFrameSpec(
            mode = AnimatedLightingMode.ENHANCED,
            lightingIntensity = 0.8f,
            backgroundEnabled = true,
            baseOpacity = 0.5f,
            isPlaying = true,
            audioEnergy = 0.7f,
            beatPulse = 0.6f,
            deviceTier = DeviceTier.LOW_END,
            requestedFps = 60,
            lowPowerMode = true,
            reducedMotion = false,
            batterySaverActive = true,
            respectBatterySaver = true,
            fullPerformanceMode = true
        )
        assertTrue(fullPerformance.enabled)
        assertFalse(fullPerformance.isStaticFallback)
        assertEquals(60, fullPerformance.targetFps)

        val reducedMotion = LightingMath.resolveLightingFrameSpec(
            mode = AnimatedLightingMode.ENHANCED,
            lightingIntensity = 0.8f,
            backgroundEnabled = true,
            baseOpacity = 0.5f,
            isPlaying = true,
            audioEnergy = 0.7f,
            beatPulse = 0.6f,
            deviceTier = DeviceTier.LOW_END,
            requestedFps = 60,
            lowPowerMode = true,
            reducedMotion = true,
            batterySaverActive = false,
            respectBatterySaver = true,
            fullPerformanceMode = true
        )
        assertTrue(reducedMotion.isStaticFallback)
        assertEquals(0, reducedMotion.targetFps)
    }
}
