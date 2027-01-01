package com.meowmelody.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meowmelody.music.core.DeviceTier
import com.meowmelody.music.core.PerformanceProfile
import com.meowmelody.music.ui.lighting.rememberSystemLightingConstraints
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.isActive
import androidx.compose.runtime.withFrameNanos
import com.meowmelody.music.ui.lighting.consumeFrameClock

private data class SnowflakeSeed(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val speed: Float,
    val driftSpeed: Float,
    val swaySpeed: Float,
    val phase: Float,
    val style: Int
)

internal data class SnowAnimationPolicy(
    val shouldAnimate: Boolean,
    val particleCount: Int,
    val targetFps: Int
)

/** Advances the animation clock without introducing a periodic phase reset. */
internal fun advanceSnowAnimationTime(currentSeconds: Double, deltaSeconds: Float): Double {
    val safeCurrent = currentSeconds.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
    val safeDelta = deltaSeconds.takeIf { it.isFinite() }
        ?.coerceIn(0f, 0.10f)
        ?.toDouble()
        ?: 0.0
    return safeCurrent + safeDelta
}

/** Snow is an ambient UI effect: its workload depends only on the selected performance mode
 * and system constraints. It never subscribes to playback, PCM, FFT, or visualizer state.
 */
internal fun resolveSnowAnimationPolicy(
    tier: DeviceTier,
    visible: Boolean,
    isForeground: Boolean,
    animationsEnabled: Boolean,
    reducedMotion: Boolean,
    systemAnimatorDisabled: Boolean,
    isPowerSaveMode: Boolean,
    fullPerformanceMode: Boolean = false
): SnowAnimationPolicy {
    val baseCount = when {
        fullPerformanceMode -> 56
        tier == DeviceTier.LOW_END -> 18
        tier == DeviceTier.MID_RANGE -> 40
        else -> 48
    }
    val baseFps = when {
        fullPerformanceMode -> 35
        tier == DeviceTier.LOW_END -> 24
        else -> 35
    }
    val fps = when {
        fullPerformanceMode -> baseFps
        isPowerSaveMode -> minOf(baseFps, 15)
        systemAnimatorDisabled -> minOf(baseFps, 18)
        else -> baseFps
    }
    val particles = when {
        fullPerformanceMode -> baseCount
        isPowerSaveMode -> (baseCount / 2).coerceAtLeast(10)
        systemAnimatorDisabled -> (baseCount * 3 / 4).coerceAtLeast(10)
        else -> baseCount
    }
    return SnowAnimationPolicy(
        shouldAnimate = visible && isForeground && animationsEnabled && !reducedMotion,
        particleCount = particles,
        targetFps = fps
    )
}

@Composable
fun SnowParticleOverlay(
    performanceProfile: PerformanceProfile,
    visible: Boolean,
    animationsEnabled: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val isForeground = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val systemConstraints = rememberSystemLightingConstraints()

    val policy = remember(
        performanceProfile.tier,
        visible,
        isForeground,
        animationsEnabled,
        reducedMotion,
        systemConstraints.systemAnimatorDisabled,
        systemConstraints.isPowerSaveMode,
        performanceProfile.fullPerformanceMode
    ) {
        resolveSnowAnimationPolicy(
            tier = performanceProfile.tier,
            visible = visible,
            isForeground = isForeground,
            animationsEnabled = animationsEnabled,
            reducedMotion = reducedMotion,
            systemAnimatorDisabled = systemConstraints.systemAnimatorDisabled,
            isPowerSaveMode = systemConstraints.isPowerSaveMode,
            fullPerformanceMode = performanceProfile.fullPerformanceMode
        )
    }

    val seeds = remember(policy.particleCount) {
        List(policy.particleCount) { index ->
            SnowflakeSeed(
                x = ((index * 73 + 19) % 997) / 997f,
                y = ((index * 193 + 51) % 991) / 991f,
                radiusDp = 0.65f + ((index * 7 + 3) % 13) / 10f,
                speed = 0.62f + ((index * 13) % 17) / 18f,
                driftSpeed = -0.22f + ((index * 5) % 11) / 25f,
                swaySpeed = 0.42f + ((index * 11) % 19) / 12f,
                phase = (index * 2.3999632f) % (2f * PI.toFloat()),
                style = index % 5
            )
        }
    }

    val density = LocalDensity.current.density
    val elapsedSeconds = remember { mutableDoubleStateOf(0.0) }

    LaunchedEffect(policy.shouldAnimate, policy.targetFps) {
        if (!policy.shouldAnimate) return@LaunchedEffect
        var lastFrameNs = 0L
        while (isActive) {
            withFrameNanos { frameTimeNs ->
                val step = consumeFrameClock(lastFrameNs, frameTimeNs, policy.targetFps)
                if (step != null) {
                    lastFrameNs = step.nextFrameNanos
                    elapsedSeconds.doubleValue = advanceSnowAnimationTime(elapsedSeconds.doubleValue, step.elapsedSeconds)
                }
            }
        }
    }

    if (!visible) return

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas
        val timeSeconds = if (policy.shouldAnimate) elapsedSeconds.doubleValue else 0.0

        seeds.forEach { seed ->
            val radius = seed.radiusDp * density
            val depth = (0.48f + seed.radiusDp / 2.8f).coerceIn(0.55f, 1.18f)
            val travel = (height + radius * 2.5f).toDouble()
            val rawY = seed.y.toDouble() * travel +
                timeSeconds * (13.0 + seed.speed.toDouble() * 20.0) * depth.toDouble()
            val y = (rawY % travel).toFloat() - radius
            val breeze = sin(timeSeconds * 0.34 + seed.phase.toDouble()).toFloat() * width * 0.010f
            val sway = sin(timeSeconds * seed.swaySpeed.toDouble() + seed.phase.toDouble()).toFloat() *
                width * 0.0045f
            val drift = (
                timeSeconds * seed.driftSpeed.toDouble() * (2.5 + depth.toDouble() * 2.0)
            ).toFloat()
            val x = ((seed.x * width + breeze + sway + drift) % width + width) % width
            val shimmer = (
                sin(timeSeconds * (0.9 + seed.swaySpeed.toDouble() * 0.35) + seed.phase.toDouble()) * 0.5 + 0.5
            ).toFloat()
            val alpha = (0.22f + shimmer * 0.22f) * depth
            val center = Offset(x, y)
            val snowWhite = Color(0xFFEAF5FF)

            // Keep the halo sparse to avoid expensive full-screen transparent overdraw.
            if (seed.style == 0 && radius >= 1.4f * density) {
                drawCircle(
                    color = Color(0xFF9BCFFF).copy(alpha = alpha * 0.10f),
                    radius = radius * 2.1f,
                    center = center
                )
            }
            drawCircle(
                color = snowWhite.copy(alpha = if (seed.style == 1 || seed.style == 4) alpha * 0.78f else alpha),
                radius = if (seed.style == 1 || seed.style == 4) radius * 0.72f else radius,
                center = center
            )

            // Only a small subset receives a crystal silhouette; no blur or extra composables.
            if (seed.style == 0 && radius >= 1.4f * density) {
                val arm = radius * 1.85f
                val diagonal = arm * 0.866f
                val stroke = (radius * 0.22f).coerceAtLeast(0.55f * density)
                val crystalColor = snowWhite.copy(alpha = alpha * 0.72f)
                drawLine(crystalColor, Offset(x, y - arm), Offset(x, y + arm), stroke)
                drawLine(crystalColor, Offset(x - diagonal, y - arm * 0.5f), Offset(x + diagonal, y + arm * 0.5f), stroke)
                drawLine(crystalColor, Offset(x - diagonal, y + arm * 0.5f), Offset(x + diagonal, y - arm * 0.5f), stroke)
            }
        }
    }
}
