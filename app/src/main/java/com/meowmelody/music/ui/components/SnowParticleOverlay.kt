package com.meowmelody.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meowmelody.music.audio.AudioVisualizerEngine
import com.meowmelody.music.audio.MusicVisualFeatures
import com.meowmelody.music.audio.VisualizerConsumer
import com.meowmelody.music.core.DeviceTier
import com.meowmelody.music.core.PerformanceProfile
import com.meowmelody.music.ui.lighting.rememberSystemLightingConstraints
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.isActive

private data class SnowflakeSeed(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val speed: Float,
    val swaySpeed: Float,
    val phase: Float
)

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
    animationsEnabled: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val isForeground = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val systemConstraints = rememberSystemLightingConstraints()
    val shouldAnimate = visible &&
        isForeground &&
        animationsEnabled &&
        !reducedMotion &&
        !systemConstraints.systemAnimatorDisabled &&
        !systemConstraints.isPowerSaveMode

    val particleCount = remember(performanceProfile.tier, systemConstraints.isPowerSaveMode) {
        val baseCount = when (performanceProfile.tier) {
            DeviceTier.LOW_END -> 26
            DeviceTier.MID_RANGE -> 42
            DeviceTier.HIGH_END -> 56
        }
        if (systemConstraints.isPowerSaveMode) (baseCount / 2).coerceAtLeast(12) else baseCount
    }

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
    val targetFps = remember(performanceProfile.tier, performanceProfile.visualizerTargetFps) {
        val tierLimit = when (performanceProfile.tier) {
            DeviceTier.LOW_END -> 22
            DeviceTier.MID_RANGE -> 28
            DeviceTier.HIGH_END -> 30
        }
        minOf(tierLimit, performanceProfile.visualizerTargetFps.coerceAtLeast(18)).coerceAtLeast(18)
    }

    val wantsAudioFeatures = shouldAnimate && playbackIsPlaying

    DisposableEffect(visualizerEngine, wantsAudioFeatures) {
        visualizerEngine.setConsumerActive(VisualizerConsumer.SNOW_PARTICLES, wantsAudioFeatures)
        onDispose {
            visualizerEngine.setConsumerActive(VisualizerConsumer.SNOW_PARTICLES, false)
        }
    }

    LaunchedEffect(shouldAnimate, targetFps) {
        if (!shouldAnimate) return@LaunchedEffect
        val frameIntervalNs = 1_000_000_000L / targetFps
        var lastFrameNs = 0L
        while (isActive) {
            withFrameNanos { frameNs ->
                if (lastFrameNs == 0L) {
                    lastFrameNs = frameNs
                } else {
                    val elapsedNs = (frameNs - lastFrameNs).coerceAtLeast(0L)
                    if (elapsedNs >= frameIntervalNs) {
                        val deltaSeconds = (elapsedNs / 1_000_000_000f).coerceIn(0f, 0.10f)
                        phaseSeconds.floatValue = (phaseSeconds.floatValue + deltaSeconds) % 120f
                        lastFrameNs = frameNs
                    }
                }
            }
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
