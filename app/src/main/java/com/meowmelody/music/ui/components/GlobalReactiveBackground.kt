package com.meowmelody.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meowmelody.music.audio.AudioVisualizerEngine
import com.meowmelody.music.audio.MusicVisualFeatures
import com.meowmelody.music.core.PerformanceProfile
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.domain.AnimatedLightingMode
import com.meowmelody.music.domain.BackgroundColorSource
import com.meowmelody.music.domain.GlobalBackgroundSettings
import com.meowmelody.music.domain.GlobalBackgroundStyle
import com.meowmelody.music.ui.lighting.ArtworkPaletteCache
import com.meowmelody.music.ui.lighting.LightingMath
import com.meowmelody.music.ui.lighting.consumeFrameClock
import com.meowmelody.music.ui.lighting.rememberSystemLightingConstraints
import com.meowmelody.music.ui.lighting.smoothVisualValue
import kotlinx.coroutines.isActive
import androidx.compose.runtime.withFrameNanos
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shared, offline, music-reactive animated lighting & background rendered once behind the app.
 *
 * Performance & design guarantees:
 * - Shares [AudioVisualizerEngine] via [MusicVisualFeatures] (zero duplicate FFT engines).
 * - Uses LRU-cached 64px [ArtworkPaletteCache] with luminance/contrast guardrails.
 * - Adaptive mode is hardware-aware; opt-in Full Performance unlocks up to 60 FPS.
 * - Respects OS Battery Saver, animator duration scale, reduced motion, and peaceful pause settling.
 */
@Composable
fun GlobalReactiveBackground(
    artworkUri: String?,
    visualizerEngine: AudioVisualizerEngine,
    settings: GlobalBackgroundSettings,
    performanceProfile: PerformanceProfile,
    globalReducedMotion: Boolean,
    onConsumerDemandChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accent = LocalMeowAccent.current
    val baseBg = MaterialTheme.colorScheme.background
    val secondaryTheme = MaterialTheme.colorScheme.secondary
    val tertiaryTheme = MaterialTheme.colorScheme.tertiary
    val isDarkBackdrop = remember(baseBg) { baseBg.luminance() < 0.45f }

    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val isForeground = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val sysConstraints = rememberSystemLightingConstraints()
    val fullPerformanceMode = performanceProfile.fullPerformanceMode
    val effectiveReduced = settings.reducedMotion ||
        globalReducedMotion ||
        (sysConstraints.systemAnimatorDisabled && !fullPerformanceMode)
    val lightingActive = settings.enabled && settings.lightingMode != AnimatedLightingMode.OFF
    val batteryThrottled = sysConstraints.isPowerSaveMode && settings.respectBatterySaver && !fullPerformanceMode
    val wantsLiveAnalysis = lightingActive && isForeground && !effectiveReduced && !batteryThrottled

    DisposableEffect(wantsLiveAnalysis) {
        onConsumerDemandChanged(wantsLiveAnalysis)
        onDispose {
            onConsumerDemandChanged(false)
        }
    }

    var artPrimary by remember { mutableStateOf<Color?>(null) }
    var artSecondary by remember { mutableStateOf<Color?>(null) }

    LaunchedEffect(artworkUri, settings.artworkColorAdaptation, settings.colorSource, lightingActive, isDarkBackdrop) {
        val shouldExtract = lightingActive &&
            settings.artworkColorAdaptation &&
            settings.colorSource != BackgroundColorSource.THEME_ACCENT &&
            settings.colorSource != BackgroundColorSource.AMBIENT_MONOCHROME &&
            !artworkUri.isNullOrBlank()

        if (!shouldExtract) {
            artPrimary = null
            artSecondary = null
            return@LaunchedEffect
        }

        val cached = ArtworkPaletteCache.getOrExtract(context, artworkUri, isDarkBackdrop)
        artPrimary = cached?.primary
        artSecondary = cached?.secondary
    }

    val targetColorA = when (settings.colorSource) {
        BackgroundColorSource.ARTWORK_AND_ACCENT -> artPrimary ?: accent
        BackgroundColorSource.ARTWORK_ONLY -> artPrimary ?: secondaryTheme
        BackgroundColorSource.THEME_ACCENT -> accent
        BackgroundColorSource.AMBIENT_MONOCHROME -> Color(0xFF3B4354)
    }
    val targetColorB = when (settings.colorSource) {
        BackgroundColorSource.ARTWORK_AND_ACCENT -> artSecondary ?: secondaryTheme
        BackgroundColorSource.ARTWORK_ONLY -> artSecondary ?: artPrimary ?: tertiaryTheme
        BackgroundColorSource.THEME_ACCENT -> secondaryTheme
        BackgroundColorSource.AMBIENT_MONOCHROME -> Color(0xFF232834)
    }

    if (!lightingActive) {
        Box(modifier = modifier.fillMaxSize().background(baseBg))
        return
    }

    // Keep animated color reads in the draw phase: color tween frames should invalidate
    // only this background layer, not recompose its surrounding UI tree.
    val colorAState = animateColorAsState(targetColorA, animationSpec = tween(900), label = "bg_cA")
    val colorBState = animateColorAsState(targetColorB, animationSpec = tween(1100), label = "bg_cB")

    val featuresState = visualizerEngine.features.collectAsStateWithLifecycle()
    val initialSpec = remember(
        settings,
        performanceProfile.tier,
        fullPerformanceMode,
        effectiveReduced,
        sysConstraints.isPowerSaveMode
    ) {
        LightingMath.resolveLightingFrameSpec(
            mode = settings.lightingMode,
            lightingIntensity = settings.lightingIntensity,
            backgroundEnabled = settings.enabled,
            baseOpacity = settings.opacity,
            isPlaying = false,
            audioEnergy = 0f,
            beatPulse = 0f,
            deviceTier = performanceProfile.tier,
            requestedFps = if (fullPerformanceMode) 60 else settings.targetFps,
            lowPowerMode = settings.lowPowerMode && !fullPerformanceMode,
            reducedMotion = effectiveReduced,
            batterySaverActive = sysConstraints.isPowerSaveMode,
            respectBatterySaver = settings.respectBatterySaver,
            fullPerformanceMode = fullPerformanceMode
        )
    }

    if (initialSpec.isStaticFallback) {
        Canvas(modifier = modifier.fillMaxSize().background(baseBg)) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colorAState.value.copy(alpha = initialSpec.primaryGlowAlpha),
                        colorBState.value.copy(alpha = initialSpec.secondaryGlowAlpha * 0.65f),
                        Color.Transparent
                    ),
                    center = Offset(240f, 180f),
                    radius = 960f
                )
            )
        }
        return
    }

    val phase = remember { mutableFloatStateOf(0f) }
    val displayBass = remember { mutableFloatStateOf(0f) }
    val displayMid = remember { mutableFloatStateOf(0f) }
    val displayEnergy = remember { mutableFloatStateOf(0f) }
    val displayBeat = remember { mutableFloatStateOf(0f) }
    val displayIsPlaying = remember { mutableStateOf(false) }

    // Sample the shared FFT features on VSync, then smooth them at display cadence.
    // Mutable draw-state reads stay in the drawing phase instead of recomposing this root.
    LaunchedEffect(isForeground, initialSpec.targetFps, lightingActive) {
        if (!isForeground || !lightingActive || initialSpec.targetFps <= 0) return@LaunchedEffect
        var lastFrameNs = 0L
        while (isActive) {
            withFrameNanos { frameTimeNs ->
                val step = consumeFrameClock(lastFrameNs, frameTimeNs, initialSpec.targetFps)
                if (step != null) {
                    lastFrameNs = step.nextFrameNanos
                    val audio = featuresState.value
                    val dt = step.elapsedSeconds
                    displayIsPlaying.value = audio.isPlaying
                    displayBass.floatValue = smoothVisualValue(
                        displayBass.floatValue,
                        if (audio.isPlaying) audio.bass else 0f,
                        dt,
                        attackSeconds = 0.035f,
                        releaseSeconds = 0.14f
                    )
                    displayMid.floatValue = smoothVisualValue(
                        displayMid.floatValue,
                        if (audio.isPlaying) audio.mid else 0f,
                        dt,
                        attackSeconds = 0.055f,
                        releaseSeconds = 0.18f
                    )
                    displayEnergy.floatValue = smoothVisualValue(
                        displayEnergy.floatValue,
                        if (audio.isPlaying) audio.energyEnvelope else 0f,
                        dt,
                        attackSeconds = 0.055f,
                        releaseSeconds = 0.20f
                    )
                    displayBeat.floatValue = smoothVisualValue(
                        displayBeat.floatValue,
                        if (audio.isPlaying) audio.beatPulse else 0f,
                        dt,
                        attackSeconds = 0.022f,
                        releaseSeconds = 0.12f
                    )
                    val speedBoost = if (audio.isPlaying) {
                        0.95f + displayEnergy.floatValue * 1.25f + displayBeat.floatValue * 0.65f
                    } else {
                        0.18f
                    }
                    phase.floatValue =
                        (phase.floatValue + 0.495f * speedBoost * dt) % (2f * PI.toFloat())
                }
            }
        }
    }
    val intensity = settings.intensity.coerceIn(0.1f, 1f)
    val isEnhanced = settings.lightingMode == AnimatedLightingMode.ENHANCED

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBg)
            .drawWithCache {
                // Cache size-dependent drawing geometry; rebuild only after a size change.
                val ribbonPath = Path()
                val ribbonXFractions = FloatArray(15) { it / 14f }
                onDrawBehind {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@onDrawBehind

        val colorA = colorAState.value
        val colorB = colorBState.value
        val isPlaying = displayIsPlaying.value
        val audioEnergy = displayEnergy.floatValue
        val beatPulse = displayBeat.floatValue
        val spec = LightingMath.resolveLightingFrameSpec(
            mode = settings.lightingMode,
            lightingIntensity = settings.lightingIntensity,
            backgroundEnabled = settings.enabled,
            baseOpacity = settings.opacity,
            isPlaying = isPlaying,
            audioEnergy = audioEnergy,
            beatPulse = beatPulse,
            deviceTier = performanceProfile.tier,
            requestedFps = if (fullPerformanceMode) 60 else settings.targetFps,
            lowPowerMode = settings.lowPowerMode && !fullPerformanceMode,
            reducedMotion = effectiveReduced,
            batterySaverActive = sysConstraints.isPowerSaveMode,
            respectBatterySaver = settings.respectBatterySaver,
            fullPerformanceMode = fullPerformanceMode
        )

        val bass = displayBass.floatValue * intensity
        val mid = displayMid.floatValue * intensity
        val pulse = displayBeat.floatValue * intensity
        val env = displayEnergy.floatValue * intensity
        val p = phase.floatValue

        val alphaA = spec.primaryGlowAlpha
        val alphaB = spec.secondaryGlowAlpha

        when (settings.style) {
            GlobalBackgroundStyle.LIQUID_AURORA -> {
                val c1 = Offset(
                    x = w * (0.26f + 0.18f * cos(p)),
                    y = h * (0.22f + 0.14f * sin(p * 0.9f))
                )
                val r1 = maxOf(w, h) * (0.58f + bass * 0.24f + pulse * 0.08f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(colorA.copy(alpha = alphaA), Color.Transparent),
                        center = c1,
                        radius = r1
                    ),
                    radius = r1,
                    center = c1
                )

                val c2 = Offset(
                    x = w * (0.76f + 0.16f * sin(p * 0.8f)),
                    y = h * (0.74f + 0.14f * cos(p * 0.7f))
                )
                val r2 = maxOf(w, h) * (0.52f + mid * 0.20f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(colorB.copy(alpha = alphaB), Color.Transparent),
                        center = c2,
                        radius = r2
                    ),
                    radius = r2,
                    center = c2
                )
            }

            GlobalBackgroundStyle.ATMOSPHERIC_FLOW -> {
                val driftY = 0.08f * sin(p)
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to colorA.copy(alpha = alphaA * 0.9f),
                            (0.45f + driftY).coerceIn(0.2f, 0.7f) to colorB.copy(alpha = alphaB * 0.65f),
                            1.0f to Color.Transparent
                        )
                    )
                )
                val haloCenter = Offset(w * 0.5f, h * (0.20f + bass * 0.10f))
                val haloRadius = w * (0.72f + pulse * 0.20f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(colorA.copy(alpha = alphaA * 0.75f), Color.Transparent),
                        center = haloCenter,
                        radius = haloRadius
                    ),
                    radius = haloRadius,
                    center = haloCenter
                )
            }

            GlobalBackgroundStyle.SOFT_RIBBONS -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            colorA.copy(alpha = alphaA * 0.45f),
                            colorB.copy(alpha = alphaB * 0.35f),
                            Color.Transparent
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(w, h)
                    )
                )
                for (r in 0 until 2) {
                    ribbonPath.reset()
                    val baseY = h * (0.34f + r * 0.30f)
                    val amp = h * (0.04f + (if (r == 0) bass else mid) * 0.09f)
                    val freq = if (r == 0) 2.2f else 3.1f
                    for (i in 0..14) {
                        val x = ribbonXFractions[i] * w
                        val t = x / w
                        val y = baseY + sin(t * freq * PI.toFloat() + p + r * 1.4f) * amp
                        if (i == 0) ribbonPath.moveTo(x, y) else ribbonPath.lineTo(x, y)
                    }
                    drawPath(
                        path = ribbonPath,
                        color = (if (r == 0) colorA else colorB).copy(alpha = spec.ribbonAlpha),
                        style = Stroke(width = (36.dp.toPx() * (0.8f + env * 0.4f)))
                    )
                }
            }

            GlobalBackgroundStyle.NEBULA_PULSE -> {
                val center = Offset(w * 0.5f, h * (0.44f + 0.06f * sin(p * 0.7f)))
                val rOuter = maxOf(w, h) * (0.64f + bass * 0.24f + pulse * 0.10f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colorA.copy(alpha = alphaA * 0.85f),
                            colorB.copy(alpha = alphaB * 0.55f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = rOuter
                    ),
                    radius = rOuter,
                    center = center
                )
            }
        }

        // Coherent bottom aura tying FloatingMusicButton + PillNavigationBar into the scene in Enhanced mode
        if (isEnhanced) {
            val dockCenter = Offset(w * 0.5f, h * 0.96f)
            val dockRadius = w * (0.70f + pulse * 0.12f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colorA.copy(alpha = (spec.controlAccentAlpha * 0.75f).coerceIn(0.04f, 0.26f)),
                        Color.Transparent
                    ),
                    center = dockCenter,
                    radius = dockRadius
                ),
                radius = dockRadius,
                center = dockCenter
            )
        }
                }
            }
    ) {}
}
