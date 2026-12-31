package com.meowmelody.music.ui.components

import android.os.SystemClock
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
import com.meowmelody.music.audio.MusicVisualFeatures
import com.meowmelody.music.core.DeviceTier
import com.meowmelody.music.core.PerformanceProfile
import com.meowmelody.music.ui.lighting.rememberSystemLightingConstraints
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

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

    val wantsAudioFeatures = shouldAnimate && playbackIsPlaying

    DisposableEffect(wantsAudioFeatures) {
        onAudioDemandChanged(wantsAudioFeatures)
        onDispose {
            onAudioDemandChanged(false)
        }
    }

    // Use elapsed-time updates rather than relying on a display-frame callback. This keeps the
    // animation clock reliable across refresh-rate changes and low-power frame throttling.
    LaunchedEffect(shouldAnimate, targetFps, performanceProfile.fullPerformanceMode) {
        if (!shouldAnimate) return@LaunchedEffect

        val frameIntervalMs = resolveSnowFrameIntervalMs(
            targetFps = targetFps,
            fullPerformanceMode = performanceProfile.fullPerformanceMode
        )
        val maxElapsedNs = frameIntervalMs * 3L * 1_000_000L
        var lastFrameNs = SystemClock.elapsedRealtimeNanos()

        while (isActive) {
            delay(frameIntervalMs)
            val nowNs = SystemClock.elapsedRealtimeNanos()
            val elapsedNs = (nowNs - lastFrameNs).coerceIn(0L, maxElapsedNs)
            lastFrameNs = nowNs

            val deltaSeconds = (elapsedNs / 1_000_000_000f).coerceIn(0f, 0.10f)
            phaseSeconds.floatValue = (phaseSeconds.floatValue + deltaSeconds) % 120f
        }
    }

    if (!visible) return

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val audio: MusicVisualFeatures = featuresState.value
        val energy = if (audio.isPlaying && shouldAnimate) audio.energyEnvelope.coerceIn(0f, 1f) else 0f
        val bass = if (audio.isPlaying && shouldAnimate) audio.bass.coerceIn(0f, 1f) else 0f
        val beat = if (audio.isPlaying && shouldAnimate) audio.beatPulse.coerceIn(0f, 1f) else 0f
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
