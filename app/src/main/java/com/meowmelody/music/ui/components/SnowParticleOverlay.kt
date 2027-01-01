package com.meowmelody.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
    val swaySpeed: Float,
    val phase: Float
)

internal data class SnowAnimationPolicy(
    val shouldAnimate: Boolean,
    val particleCount: Int,
    val targetFps: Int
)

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
        fullPerformanceMode -> 88
        tier == DeviceTier.LOW_END -> 20
        tier == DeviceTier.MID_RANGE -> 34
        else -> 44
    }
    val baseFps = when {
        fullPerformanceMode -> 60
        tier == DeviceTier.LOW_END -> 20
        tier == DeviceTier.MID_RANGE -> 28
        else -> 30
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
                radiusDp = 0.9f + ((index * 7) % 10) / 10f,
                speed = 0.55f + ((index * 13) % 17) / 18f,
                swaySpeed = 0.55f + ((index * 11) % 19) / 12f,
                phase = (index * 2.3999632f) % (2f * PI.toFloat())
            )
        }
    }

    val density = LocalDensity.current.density
    val elapsedSeconds = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(policy.shouldAnimate, policy.targetFps) {
        if (!policy.shouldAnimate) return@LaunchedEffect
        var lastFrameNs = 0L
        while (isActive) {
            withFrameNanos { frameTimeNs ->
                val step = consumeFrameClock(lastFrameNs, frameTimeNs, policy.targetFps)
                if (step != null) {
                    lastFrameNs = step.nextFrameNanos
                    elapsedSeconds.floatValue = (elapsedSeconds.floatValue + step.elapsedSeconds) % 120f
                }
            }
        }
    }

    if (!visible) return

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas
        val time = if (policy.shouldAnimate) elapsedSeconds.floatValue else 0f

        for (seed in seeds) {
            val radius = seed.radiusDp * density
            val travel = height + radius * 2.4f
            val y = ((seed.y * travel + time * (15f + seed.speed * 25f)) % travel) - radius
            val sway = sin(time * seed.swaySpeed + seed.phase) * width * 0.006f
            val x = (seed.x * width + sway).coerceIn(-radius, width + radius)
            val shimmer = sin(time * (1.2f + seed.swaySpeed) + seed.phase) * 0.5f + 0.5f
            val alpha = 0.20f + shimmer * 0.16f
            val center = Offset(x, y)

            drawCircle(
                color = Color(0xFF9BCFFF).copy(alpha = alpha * 0.23f),
                radius = radius * 2.8f,
                center = center
            )
            drawCircle(
                color = Color(0xFFEAF5FF).copy(alpha = alpha),
                radius = radius,
                center = center
            )
        }
    }
}
