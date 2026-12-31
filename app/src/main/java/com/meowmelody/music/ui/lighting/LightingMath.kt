package com.meowmelody.music.ui.lighting

import com.meowmelody.music.core.DeviceTier
import com.meowmelody.music.domain.AnimatedLightingMode
import kotlin.math.max
import kotlin.math.min

data class LightingFrameSpec(
    val enabled: Boolean,
    val targetFps: Int,
    val primaryGlowAlpha: Float,
    val secondaryGlowAlpha: Float,
    val artworkHaloAlpha: Float,
    val controlAccentAlpha: Float,
    val ribbonAlpha: Float,
    val isStaticFallback: Boolean
)

/**
 * Pure, unit-testable lighting math governing Meow Melody's cohesive animated lighting system:
 * - Supports Off, Subtle, and Enhanced modes with bounded alpha guardrails so text never loses contrast.
 * - Adapts FPS strictly <= 45 FPS across hardware tiers (and <= 22 FPS on low-end / realme C31).
 * - Transitions peacefully to calm static lighting when Battery Saver or Reduced Motion is active.
 * - Settles softly when paused rather than running intense motion loops.
 */
object LightingMath {

    const val MAX_LIGHTING_FPS = 45
    const val MAX_PERFORMANCE_FPS = 60
    const val LOW_END_MAX_FPS = 22
    const val MID_RANGE_MAX_FPS = 30

    fun resolveLightingFrameSpec(
        mode: AnimatedLightingMode,
        lightingIntensity: Float,
        backgroundEnabled: Boolean,
        baseOpacity: Float,
        isPlaying: Boolean,
        audioEnergy: Float,
        beatPulse: Float,
        deviceTier: DeviceTier,
        requestedFps: Int,
        lowPowerMode: Boolean,
        reducedMotion: Boolean,
        batterySaverActive: Boolean,
        respectBatterySaver: Boolean,
        fullPerformanceMode: Boolean = false
    ): LightingFrameSpec {
        if (!backgroundEnabled || mode == AnimatedLightingMode.OFF) {
            return LightingFrameSpec(
                enabled = false,
                targetFps = 0,
                primaryGlowAlpha = 0f,
                secondaryGlowAlpha = 0f,
                artworkHaloAlpha = 0f,
                controlAccentAlpha = 0f,
                ribbonAlpha = 0f,
                isStaticFallback = true
            )
        }

        // Full Performance bypasses app-level Battery Saver and device-tier caps.
        // Explicit Reduced Motion remains authoritative.
        val batteryThrottled = batterySaverActive && respectBatterySaver && !fullPerformanceMode
        val staticFallback = reducedMotion || batteryThrottled

        val safeIntensity = lightingIntensity.coerceIn(0.1f, 1.0f)
        val safeOpacity = baseOpacity.coerceIn(0.1f, 0.85f)
        val safeEnergy = audioEnergy.coerceIn(0f, 1f)
        val safePulse = beatPulse.coerceIn(0f, 1f)

        val tierCapFps = when {
            staticFallback -> 0
            fullPerformanceMode -> MAX_PERFORMANCE_FPS
            lowPowerMode || deviceTier == DeviceTier.LOW_END -> LOW_END_MAX_FPS
            deviceTier == DeviceTier.MID_RANGE -> MID_RANGE_MAX_FPS
            else -> MAX_LIGHTING_FPS
        }
        val effectiveFps = if (tierCapFps == 0) 0 else requestedFps.coerceIn(15, tierCapFps)

        val modeMultiplier = when (mode) {
            AnimatedLightingMode.OFF -> 0f
            AnimatedLightingMode.SUBTLE -> 0.82f
            AnimatedLightingMode.ENHANCED -> 1.18f
        }
        val stateFactor = when {
            staticFallback -> 0.50f
            isPlaying -> 1.0f
            else -> 0.58f // Calm paused state
        }
        val reactiveBoost = if (isPlaying && !staticFallback) {
            safeEnergy * 0.34f + safePulse * 0.14f
        } else {
            0f
        }

        val primary = (safeOpacity * modeMultiplier * stateFactor * (0.28f + reactiveBoost) * (0.65f + safeIntensity * 0.55f))
            .coerceIn(0.05f, 0.62f)
        val secondary = (primary * 0.78f).coerceIn(0.04f, 0.50f)
        val halo = (modeMultiplier * stateFactor * (0.18f + reactiveBoost * 0.65f) * (0.55f + safeIntensity * 0.55f))
            .coerceIn(0.06f, 0.52f)
        val control = (modeMultiplier * stateFactor * (0.12f + safePulse * 0.18f) * safeIntensity)
            .coerceIn(0.05f, 0.36f)
        val ribbon = (primary * 0.62f).coerceIn(0.04f, 0.40f)

        return LightingFrameSpec(
            enabled = true,
            targetFps = effectiveFps,
            primaryGlowAlpha = primary,
            secondaryGlowAlpha = secondary,
            artworkHaloAlpha = halo,
            controlAccentAlpha = control,
            ribbonAlpha = ribbon,
            isStaticFallback = staticFallback
        )
    }

    /**
     * Clamps extracted artwork colors so ambient glow never collapses to muddy dark gray
     * on dark themes or harsh washed-out neon on light themes.
     */
    fun sanitizeGlowArgb(argb: Int, darkBackdrop: Boolean): Int {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        var hue = when {
            delta < 1e-4f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        if (hue < 0f) hue += 360f

        var lum = (maxC + minC) * 0.5f
        var sat = if (delta < 1e-4f) 0f else delta / (1f - kotlin.math.abs(2f * lum - 1f)).coerceAtLeast(1e-4f)

        sat = sat.coerceIn(0.28f, 0.78f)
        lum = if (darkBackdrop) lum.coerceIn(0.42f, 0.68f) else lum.coerceIn(0.45f, 0.72f)

        val c = (1f - kotlin.math.abs(2f * lum - 1f)) * sat
        val x = c * (1f - kotlin.math.abs((hue / 60f) % 2f - 1f))
        val m = lum - c * 0.5f

        val (rp, gp, bp) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        val ri = ((rp + m).coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
        val gi = ((gp + m).coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
        val bi = ((bp + m).coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
    }
}
