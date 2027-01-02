package com.meowmelody.music.ui.lighting

import com.meowmelody.music.core.DeviceTier
import com.meowmelody.music.domain.AnimatedLightingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LightingMathTest {

    @Test
    fun `full performance honors requested background FPS below the 60 FPS ceiling`() {
        val spec = LightingMath.resolveLightingFrameSpec(
            mode = AnimatedLightingMode.SUBTLE,
            lightingIntensity = 0.48f,
            backgroundEnabled = true,
            baseOpacity = 0.28f,
            isPlaying = false,
            audioEnergy = 0f,
            beatPulse = 0f,
            deviceTier = DeviceTier.LOW_END,
            requestedFps = 20,
            lowPowerMode = false,
            reducedMotion = false,
            batterySaverActive = true,
            respectBatterySaver = true,
            fullPerformanceMode = true
        )

        assertEquals(20, spec.targetFps)
        assertFalse(spec.isStaticFallback)
    }
}
