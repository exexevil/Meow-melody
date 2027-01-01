package com.meowmelody.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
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
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.ui.lighting.consumeFrameClock
import com.meowmelody.music.ui.lighting.rememberSystemLightingConstraints
import com.meowmelody.music.ui.lighting.smoothVisualValue
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private data class AudioParticleSeed(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val speed: Float,
    val drift: Float,
    val phase: Float,
    val depth: Float,
    val twinkleSpeed: Float,
    val colorIndex: Int,
    val hasGlow: Boolean,
    val hasTrail: Boolean
)

internal data class AudioReactiveParticlePolicy(
    val shouldAnimate: Boolean,
    val shouldConsumeAudio: Boolean,
    val particleCount: Int,
    val targetFps: Int
)

/**
 * Keeps the overlay lightweight on entry-level devices while preserving a richer field
 * when the user explicitly selects Full Performance.
 */
internal fun resolveAudioReactiveParticlePolicy(
    tier: DeviceTier,
    totalRamMb: Long,
    isLowRamFlag: Boolean,
    visible: Boolean,
    isPlaying: Boolean,
    isForeground: Boolean,
    animationsEnabled: Boolean,
    reducedMotion: Boolean,
    systemAnimatorDisabled: Boolean,
    isPowerSaveMode: Boolean,
    fullPerformanceMode: Boolean = false
): AudioReactiveParticlePolicy {
    val constrainedHardware = tier == DeviceTier.LOW_END ||
        isLowRamFlag ||
        totalRamMb in 1L..4_300L

    val baseCount = when {
        fullPerformanceMode -> 48
        constrainedHardware -> 16
        tier == DeviceTier.MID_RANGE -> 28
        else -> 36
    }
    val baseFps = if (constrainedHardware) 24 else 35

    val targetFps = when {
        fullPerformanceMode -> 35
        isPowerSaveMode -> minOf(baseFps, 15)
        systemAnimatorDisabled -> minOf(baseFps, 18)
        else -> baseFps
    }
    val particleCount = when {
        fullPerformanceMode -> baseCount
        isPowerSaveMode -> (baseCount / 2).coerceAtLeast(8)
        systemAnimatorDisabled -> (baseCount * 3 / 4).coerceAtLeast(8)
        else -> baseCount
    }

    val shouldAnimate = visible &&
        isForeground &&
        animationsEnabled &&
        !reducedMotion

    return AudioReactiveParticlePolicy(
        shouldAnimate = shouldAnimate,
        shouldConsumeAudio = shouldAnimate && isPlaying,
        particleCount = particleCount,
        targetFps = targetFps
    )
}

/**
 * App-wide, audio-reactive particle field. It consumes only normalized features produced by the
 * existing AudioVisualizerEngine; it never creates another PCM tap, FFT processor, or microphone.
 */
@Composable
fun AudioReactiveParticleOverlay(
    visualizerEngine: AudioVisualizerEngine,
    performanceProfile: PerformanceProfile,
    visible: Boolean,
    isPlaying: Boolean,
    animationsEnabled: Boolean,
    reducedMotion: Boolean,
    onConsumerDemandChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val isForeground = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val systemConstraints = rememberSystemLightingConstraints()

    val policy = remember(
        performanceProfile.tier,
        performanceProfile.totalRamMb,
        performanceProfile.isLowRamFlag,
        performanceProfile.fullPerformanceMode,
        visible,
        isPlaying,
        isForeground,
        animationsEnabled,
        reducedMotion,
        systemConstraints.systemAnimatorDisabled,
        systemConstraints.isPowerSaveMode
    ) {
        resolveAudioReactiveParticlePolicy(
            tier = performanceProfile.tier,
            totalRamMb = performanceProfile.totalRamMb,
            isLowRamFlag = performanceProfile.isLowRamFlag,
            visible = visible,
            isPlaying = isPlaying,
            isForeground = isForeground,
            animationsEnabled = animationsEnabled,
            reducedMotion = reducedMotion,
            systemAnimatorDisabled = systemConstraints.systemAnimatorDisabled,
            isPowerSaveMode = systemConstraints.isPowerSaveMode,
            fullPerformanceMode = performanceProfile.fullPerformanceMode
        )
    }

    val currentDemandCallback by rememberUpdatedState(onConsumerDemandChanged)
    val currentPlaybackPlaying by rememberUpdatedState(isPlaying)
    DisposableEffect(policy.shouldConsumeAudio) {
        currentDemandCallback(policy.shouldConsumeAudio)
        onDispose { currentDemandCallback(false) }
    }

    val audioFeatures = visualizerEngine.features.collectAsStateWithLifecycle()
    val elapsedSeconds = remember { mutableFloatStateOf(0f) }
    val audioBlend = remember { mutableFloatStateOf(0f) }
    val displayBass = remember { mutableFloatStateOf(0f) }
    val displayMid = remember { mutableFloatStateOf(0f) }
    val displayTreble = remember { mutableFloatStateOf(0f) }
    val displayEnergy = remember { mutableFloatStateOf(0f) }
    val displayBeat = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(policy.shouldAnimate, policy.targetFps) {
        if (!policy.shouldAnimate) {
            audioBlend.floatValue = 0f
            displayBass.floatValue = 0f
            displayMid.floatValue = 0f
            displayTreble.floatValue = 0f
            displayEnergy.floatValue = 0f
            displayBeat.floatValue = 0f
            return@LaunchedEffect
        }

        var lastFrameNs = 0L
        while (isActive) {
            withFrameNanos { frameTimeNs ->
                val step = consumeFrameClock(lastFrameNs, frameTimeNs, policy.targetFps)
                if (step != null) {
                    lastFrameNs = step.nextFrameNanos
                    val audio = audioFeatures.value
                    val dt = step.elapsedSeconds
                    val audioIsPlaying = currentPlaybackPlaying && audio.isPlaying

                    // Blend audio reactivity in and out instead of abruptly switching motion modes.
                    audioBlend.floatValue = smoothVisualValue(
                        audioBlend.floatValue,
                        if (audioIsPlaying) 1f else 0f,
                        dt,
                        attackSeconds = 0.42f,
                        releaseSeconds = 0.68f
                    )
                    displayBass.floatValue = smoothVisualValue(
                        displayBass.floatValue,
                        if (audioIsPlaying) audio.bass else 0f,
                        dt,
                        attackSeconds = 0.055f,
                        releaseSeconds = 0.30f
                    )
                    displayMid.floatValue = smoothVisualValue(
                        displayMid.floatValue,
                        if (audioIsPlaying) audio.mid else 0f,
                        dt,
                        attackSeconds = 0.070f,
                        releaseSeconds = 0.32f
                    )
                    displayTreble.floatValue = smoothVisualValue(
                        displayTreble.floatValue,
                        if (audioIsPlaying) audio.treble else 0f,
                        dt,
                        attackSeconds = 0.045f,
                        releaseSeconds = 0.26f
                    )
                    displayEnergy.floatValue = smoothVisualValue(
                        displayEnergy.floatValue,
                        if (audioIsPlaying) audio.energyEnvelope else 0f,
                        dt,
                        attackSeconds = 0.065f,
                        releaseSeconds = 0.34f
                    )
                    displayBeat.floatValue = smoothVisualValue(
                        displayBeat.floatValue,
                        if (audioIsPlaying) audio.beatPulse else 0f,
                        dt,
                        attackSeconds = 0.030f,
                        releaseSeconds = 0.25f
                    )
                    elapsedSeconds.floatValue =
                        (elapsedSeconds.floatValue + dt) % 600f
                }
            }
        }
    }

    if (!policy.shouldAnimate) return

    val accent = LocalMeowAccent.current
    val secondary = androidx.compose.material3.MaterialTheme.colorScheme.secondary
    val tertiary = androidx.compose.material3.MaterialTheme.colorScheme.tertiary
    val palette = remember(accent, secondary, tertiary) {
        arrayOf(accent, secondary, tertiary)
    }
    val density = LocalDensity.current.density
    val seeds = remember(policy.particleCount) {
        Array(policy.particleCount) { index ->
            AudioParticleSeed(
                x = ((index * 137 + 31) % 997) / 997f,
                y = ((index * 229 + 71) % 991) / 991f,
                radiusDp = 0.55f + ((index * 11 + 5) % 10) / 10f,
                speed = 0.45f + ((index * 13 + 3) % 17) / 20f,
                drift = -0.45f + ((index * 7 + 2) % 19) / 22f,
                phase = (index * 2.3999632f) % (2f * PI.toFloat()),
                depth = 0.52f + ((index * 5 + 4) % 13) / 28f,
                twinkleSpeed = 0.75f + ((index * 3 + 1) % 11) / 8f,
                colorIndex = index % 3,
                hasGlow = index % 4 == 0,
                hasTrail = index % 3 == 0
            )
        }
    }

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val time = elapsedSeconds.floatValue
        val audioMix = audioBlend.floatValue.coerceIn(0f, 1f)
        val bass = displayBass.floatValue * audioMix
        val mid = displayMid.floatValue * audioMix
        val treble = displayTreble.floatValue * audioMix
        val energy = displayEnergy.floatValue * audioMix
        val beat = displayBeat.floatValue * audioMix
        val centerX = width * 0.5f

        for (index in seeds.indices) {
            val seed = seeds[index]
            val depth = seed.depth
            // Per-particle, deterministic idle paths keep the field gently drifting without music.
            // Audio features are layered over this base motion when playback resumes.
            val orbitTime = time * (0.16f + mid * 0.58f) + seed.phase
            val pulseScale = 1f + beat * 0.12f + bass * 0.018f

            val baseX = centerX + (seed.x - 0.5f) * width * pulseScale
            val baseY = (seed.y * height +
                time * (5.5f + seed.speed * 10f + bass * 7f) * depth) % height

            val orbitX = sin(orbitTime) * width * (0.005f + mid * 0.028f) * depth
            val orbitY = cos(orbitTime * 0.79f) * height * (0.004f + mid * 0.016f) * depth
            val driftX = sin(time * (0.13f + seed.speed * 0.10f) + seed.phase) *
                width * (0.006f + abs(seed.drift) * 0.012f)
            val idleX = sin(time * (0.11f + seed.speed * 0.09f) + seed.phase) *
                width * (0.009f + abs(seed.drift) * 0.018f) +
                cos(time * (0.07f + seed.twinkleSpeed * 0.025f) + seed.phase * 1.43f) *
                width * 0.0045f
            val idleY = cos(time * (0.09f + seed.speed * 0.07f) + seed.phase * 1.27f) *
                height * 0.012f
            val rawX = baseX + orbitX + driftX + idleX
            val x = ((rawX % width) + width) % width
            val rawY = baseY + orbitY + idleY +
                sin(time * 0.31f + seed.phase) * height * 0.006f
            val y = ((rawY % height) + height) % height
            val shimmer = (sin(time * seed.twinkleSpeed + seed.phase) * 0.5f + 0.5f)
                .coerceIn(0f, 1f)

            val particleColor = palette[seed.colorIndex]
            val alpha = (
                0.065f +
                    energy * 0.105f +
                    treble * shimmer * 0.075f +
                    beat * 0.025f
                ).coerceIn(0.035f, 0.25f) * depth
            val radius = density * seed.radiusDp *
                (0.82f + bass * 0.42f + beat * 0.50f) *
                (0.78f + shimmer * 0.32f)
            val center = Offset(x, y)

            if (seed.hasTrail) {
                val trailLength = radius * (2.2f + seed.speed * 2.8f)
                drawLine(
                    color = particleColor.copy(alpha = alpha * 0.22f),
                    start = Offset(x - orbitX * 0.12f, y - trailLength),
                    end = center,
                    strokeWidth = (radius * 0.48f).coerceAtLeast(0.45f * density)
                )
            }

            if (seed.hasGlow) {
                drawCircle(
                    color = particleColor.copy(alpha = alpha * 0.13f),
                    radius = radius * 3.1f,
                    center = center
                )
            }

            drawCircle(
                color = particleColor.copy(alpha = alpha),
                radius = radius,
                center = center
            )
            drawCircle(
                color = Color.White.copy(alpha = alpha * (0.22f + treble * 0.24f)),
                radius = radius * 0.34f,
                center = center
            )
        }
    }
}
