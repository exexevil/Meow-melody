package com.meowmelody.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.meowmelody.music.audio.AudioVisualizerEngine
import com.meowmelody.music.core.DeviceTier
import com.meowmelody.music.core.PerformanceProfile
import com.meowmelody.music.ui.lighting.rememberSystemLightingConstraints
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.isActive
import androidx.compose.runtime.withFrameNanos
import com.meowmelody.music.ui.lighting.consumeFrameClock
import com.meowmelody.music.ui.lighting.smoothVisualValue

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

internal fun resolveSnowFrameIntervalMs(targetFps: Int, fullPerformanceMode: Boolean): Long {
    val minimumIntervalMs = if (fullPerformanceMode) 16L else 33L
    return (1000L / targetFps.coerceIn(1, 60)).coerceAtLeast(minimumIntervalMs)
}

/**
 * Android's zero animator-duration scale and Battery Saver are quality hints, not a reason to
 * freeze this ambient effect. Keep motion active and lower its workload instead.
 */
internal fun resolveSnowAnimationPolicy(
    tier: DeviceTier,
    requestedFps: Int,
    visible: Boolean,
    isForeground: Boolean,
    animationsEnabled: Boolean,
    reducedMotion: Boolean,
    systemAnimatorDisabled: Boolean,
    isPowerSaveMode: Boolean,
    fullPerformanceMode: Boolean = false
): SnowAnimationPolicy {
    val baseCount = when {
        fullPerformanceMode -> when (tier) {
            DeviceTier.LOW_END -> 72
            DeviceTier.MID_RANGE -> 92
            DeviceTier.HIGH_END -> 112
        }
        else -> when (tier) {
            DeviceTier.LOW_END -> 26
            DeviceTier.MID_RANGE -> 42
            DeviceTier.HIGH_END -> 56
        }
    }
    val tierFpsLimit = when {
        fullPerformanceMode -> 60
        tier == DeviceTier.LOW_END -> 22
        tier == DeviceTier.MID_RANGE -> 28
        else -> 30
    }

    val normalFps = minOf(tierFpsLimit, requestedFps.coerceIn(18, 60)).coerceAtLeast(18)
    val fps = when {
        isPowerSaveMode && !fullPerformanceMode -> minOf(normalFps, 15)
        systemAnimatorDisabled -> minOf(normalFps, 18)
        else -> normalFps
    }
    val particleCount = when {
        fullPerformanceMode -> baseCount
        isPowerSaveMode -> (baseCount / 2).coerceAtLeast(12)
        systemAnimatorDisabled -> (baseCount * 3 / 4).coerceAtLeast(12)
        else -> baseCount
    }

    return SnowAnimationPolicy(
        shouldAnimate = visible && isForeground && animationsEnabled && !reducedMotion,
        particleCount = particleCount,
        targetFps = fps
    )
}

/**
 * Lightweight app-wide snowfall. It reuses the player's shared PCM/FFT feature stream,
 * never requests microphone access, and is intentionally placed below the full-screen player.
 */
@Composable
fun SnowParticleOverlay(
    visualizerEngine: AudioVisualizerEngine,
    performanceProfile: PerformanceProfile,
    visible: Boolean,
    playbackIsPlaying: Boolean,
    onAudioDemandChanged: (Boolean) -> Unit,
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
        performanceProfile.visualizerTargetFps,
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
            requestedFps = performanceProfile.visualizerTargetFps,
            visible = visible,
            isForeground = isForeground,
            animationsEnabled = animationsEnabled,
            reducedMotion = reducedMotion,
            systemAnimatorDisabled = systemConstraints.systemAnimatorDisabled,
            isPowerSaveMode = systemConstraints.isPowerSaveMode,
            fullPerformanceMode = performanceProfile.fullPerformanceMode
        )
    }

    val shouldAnimate = policy.shouldAnimate
    val particleCount = policy.particleCount
    val targetFps = policy.targetFps

    val seeds = remember(particleCount) {
        List(particleCount) { index ->
            val x = ((index * 73 + 19) % 997) / 997f
            val y = ((index * 193 + 51) % 991) / 991f
            val radius = 0.9f + ((index * 7) % 10) / 10f
            val speed = 0.55f + ((index * 13) % 17) / 18f
            val swaySpeed = 0.55f + ((index * 11) % 19) / 12f
            val phase = (index * 2.3999632f) % (2f * PI.toFloat())
            SnowflakeSeed(x, y, radius, speed, swaySpeed, phase)
        }
    }

    val density = LocalDensity.current.density
    val featuresState = visualizerEngine.features.collectAsStateWithLifecycle(
        initialValue = MusicVisualFeatures.IDLE
    )
    val phaseSeconds = remember { mutableFloatStateOf(0f) }
    val displayEnergy = remember { mutableFloatStateOf(0f) }
    val displayBass = remember { mutableFloatStateOf(0f) }
    val displayBeat = remember { mutableFloatStateOf(0f) }

    val wantsAudioFeatures = shouldAnimate && playbackIsPlaying

    DisposableEffect(wantsAudioFeatures) {
        onAudioDemandChanged(wantsAudioFeatures)
        onDispose {
            onAudioDemandChanged(false)
        }
    }

    // VSync-paced updates avoid timer drift; elapsed time keeps speed refresh-rate independent.
    LaunchedEffect(shouldAnimate, targetFps, performanceProfile.fullPerformanceMode) {
        if (!shouldAnimate) return@LaunchedEffect
        var lastFrameNs = 0L

        while (isActive) {
            withFrameNanos { frameTimeNs ->
                val step = consumeFrameClock(lastFrameNs, frameTimeNs, targetFps)
                if (step != null) {
                    lastFrameNs = step.nextFrameNanos
                    val dt = step.elapsedSeconds
                    val audio = featuresState.value
                    val playing = audio.isPlaying && shouldAnimate
                    displayEnergy.floatValue = smoothVisualValue(
                        displayEnergy.floatValue,
                        if (playing) audio.energyEnvelope else 0f,
                        dt,
                        attackSeconds = 0.055f,
                        releaseSeconds = 0.18f
                    )
                    displayBass.floatValue = smoothVisualValue(
                        displayBass.floatValue,
                        if (playing) audio.bass else 0f,
                        dt,
                        attackSeconds = 0.035f,
                        releaseSeconds = 0.14f
                    )
                    displayBeat.floatValue = smoothVisualValue(
                        displayBeat.floatValue,
                        if (playing) audio.beatPulse else 0f,
                        dt,
                        attackSeconds = 0.022f,
                        releaseSeconds = 0.12f
                    )
                    phaseSeconds.floatValue = (phaseSeconds.floatValue + dt) % 120f
                }
            }
        }
    }

    if (!visible) return

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val energy = if (shouldAnimate) displayEnergy.floatValue else 0f
        val bass = if (shouldAnimate) displayBass.floatValue else 0f
        val beat = if (shouldAnimate) displayBeat.floatValue else 0f
        val time = if (shouldAnimate) phaseSeconds.floatValue else 0f
        val densityScale = density

        for (seed in seeds) {
            val radius = seed.radiusDp * densityScale * (1f + beat * 0.52f + bass * 0.12f)
            val travel = height + radius * 2.4f
            val fallSpeed = (15f + seed.speed * 25f) * (0.82f + energy * 0.32f + beat * 0.58f)
            val rawY = (seed.y * travel + time * fallSpeed) % travel
            val y = rawY - radius
            val sway = sin(time * seed.swaySpeed + seed.phase) *
                width * (0.006f + beat * 0.018f + bass * 0.004f)
            val x = (seed.x * width + sway).coerceIn(-radius, width + radius)
            val shimmer = (sin(time * (1.2f + seed.swaySpeed) + seed.phase) * 0.5f + 0.5f)
            val alpha = (0.20f + shimmer * 0.16f + energy * 0.07f + beat * 0.18f).coerceIn(0.12f, 0.58f)
            val center = Offset(x, y)

            // A soft icy halo with a crisp center keeps the flakes visible without obscuring UI.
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
            if (beat > 0.24f) {
                val trailAlpha = (beat - 0.24f).coerceIn(0f, 0.76f) * alpha * 0.42f
                drawLine(
                    color = Color(0xFFBBDFFF).copy(alpha = trailAlpha),
                    start = Offset(x, y - radius * 0.8f),
                    end = Offset(x - sway * 0.12f, y - radius * (2.0f + beat * 1.4f)),
                    strokeWidth = (radius * 0.55f).coerceAtLeast(0.7f)
                )
            }
        }
    }
}
