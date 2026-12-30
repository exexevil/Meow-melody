package com.meowmelody.music.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.meowmelody.music.audio.AudioVisualizerEngine
import com.meowmelody.music.audio.MusicVisualFeatures
import com.meowmelody.music.core.PerformanceProfile
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.domain.BackgroundColorSource
import com.meowmelody.music.domain.GlobalBackgroundSettings
import com.meowmelody.music.domain.GlobalBackgroundStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shared, offline, music-reactive animated background rendered once behind the entire app.
 *
 * Performance & design guarantees:
 * - Shares [AudioVisualizerEngine] via [MusicVisualFeatures] (zero duplicate FFT engines).
 * - Uses simple GPU-friendly radial gradients & a single reused [Path] — ZERO full-screen blur.
 * - Extracts artwork dominant/vibrant colors offline using AndroidX Palette on a tiny 64px bitmap.
 * - Throttled gently to ~20-26 FPS (lower on low-RAM / realme C31) and completely paused when
 *   the screen is backgrounded, disabled, or reduced-motion is enabled.
 * - Never intercepts touches.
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

    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val isForeground = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val effectiveReduced = settings.reducedMotion || globalReducedMotion
    val wantsLiveAnalysis = settings.enabled && isForeground && !effectiveReduced

    DisposableEffect(wantsLiveAnalysis) {
        onConsumerDemandChanged(wantsLiveAnalysis)
        onDispose {
            onConsumerDemandChanged(false)
        }
    }

    // Extract subtle artwork palette offline only when artwork changes and adaptation is enabled
    var artPrimary by remember { mutableStateOf<Color?>(null) }
    var artSecondary by remember { mutableStateOf<Color?>(null) }

    LaunchedEffect(artworkUri, settings.artworkColorAdaptation, settings.colorSource, settings.enabled) {
        val shouldExtract = settings.enabled &&
            settings.artworkColorAdaptation &&
            settings.colorSource != BackgroundColorSource.THEME_ACCENT &&
            settings.colorSource != BackgroundColorSource.AMBIENT_MONOCHROME &&
            !artworkUri.isNullOrBlank()

        if (!shouldExtract) {
            artPrimary = null
            artSecondary = null
            return@LaunchedEffect
        }

        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(64)
                    .allowHardware(false)
                    .build()
                val res = context.imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
                val bmp: Bitmap = (res.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                val palette = Palette.from(bmp).maximumColorCount(8).generate()
                val p1 = palette.vibrantSwatch?.rgb ?: palette.dominantSwatch?.rgb
                val p2 = palette.mutedSwatch?.rgb ?: palette.darkVibrantSwatch?.rgb ?: p1
                if (p1 != null) Pair(Color(p1), Color(p2 ?: p1)) else null
            }.getOrNull()
        }
        artPrimary = extracted?.first
        artSecondary = extracted?.second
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

    val colorA by animateColorAsState(targetColorA, animationSpec = tween(900), label = "bg_cA")
    val colorB by animateColorAsState(targetColorB, animationSpec = tween(1100), label = "bg_cB")

    // Static fallback when disabled or reduced motion is enabled
    if (!settings.enabled) {
        Box(modifier = modifier.fillMaxSize().background(baseBg))
        return
    }

    if (effectiveReduced) {
        val calmAlpha = (settings.opacity * 0.45f).coerceIn(0.08f, 0.42f)
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(baseBg)
                .background(
                    Brush.radialGradient(
                        colors = listOf(colorA.copy(alpha = calmAlpha), Color.Transparent),
                        center = Offset(220f, 180f),
                        radius = 900f
                    )
                )
        )
        return
    }

    // Collect music features only while visible & live; reads happen inside Canvas draw phase
    val featuresState = visualizerEngine.features.collectAsStateWithLifecycle()

    // Gentle throttled ambient clock phase so background stays silky without spinning 60Hz when idle
    var phase by remember { mutableFloatStateOf(0f) }
    val effectiveFps = when {
        settings.lowPowerMode || performanceProfile.allowRgb565 -> settings.targetFps.coerceAtMost(22)
        else -> settings.targetFps.coerceIn(18, 30)
    }

    LaunchedEffect(isForeground, effectiveFps, settings.enabled) {
        if (!isForeground || !settings.enabled) return@LaunchedEffect
        val stepMs = (1000L / effectiveFps).coerceAtLeast(33L)
        while (isActive) {
            val f = featuresState.value
            val speedBoost = if (f.isPlaying) (1f + f.energyEnvelope * 1.4f + f.beatPulse * 0.8f) else 0.25f
            phase = (phase + 0.012f * speedBoost) % (2f * PI.toFloat())
            delay(stepMs)
        }
    }

    val ribbonPath = remember { Path() }
    val intensity = settings.intensity.coerceIn(0.1f, 1f)
    val baseOpacity = settings.opacity.coerceIn(0.1f, 0.85f)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(baseBg)
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val features: MusicVisualFeatures = featuresState.value
        val bass = features.bass * intensity
        val mid = features.mid * intensity
        val treble = features.treble * intensity
        val pulse = features.beatPulse * intensity
        val env = features.energyEnvelope * intensity
        val p = phase

        val alphaA = (baseOpacity * (0.28f + env * 0.42f + pulse * 0.16f)).coerceIn(0.05f, 0.65f)
        val alphaB = (baseOpacity * (0.22f + mid * 0.36f + treble * 0.12f)).coerceIn(0.04f, 0.52f)

        when (settings.style) {
            GlobalBackgroundStyle.LIQUID_AURORA -> {
                val c1 = Offset(
                    x = w * (0.26f + 0.18f * cos(p)),
                    y = h * (0.22f + 0.14f * sin(p * 0.9f))
                )
                val r1 = maxOf(w, h) * (0.58f + bass * 0.26f + pulse * 0.08f)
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
                val r2 = maxOf(w, h) * (0.52f + mid * 0.22f)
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
                // Soft ambient base glow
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
                // Two slow organic frequency-reactive ribbons (reuses single Path)
                val ribbonCount = 2
                for (r in 0 until ribbonCount) {
                    ribbonPath.reset()
                    val baseY = h * (0.34f + r * 0.30f)
                    val amp = h * (0.04f + (if (r == 0) bass else mid) * 0.09f)
                    val freq = if (r == 0) 2.2f else 3.1f
                    val step = w / 14f
                    for (i in 0..14) {
                        val x = i * step
                        val t = x / w
                        val y = baseY + sin(t * freq * PI.toFloat() + p + r * 1.4f) * amp
                        if (i == 0) ribbonPath.moveTo(x, y) else ribbonPath.lineTo(x, y)
                    }
                    drawPath(
                        path = ribbonPath,
                        color = (if (r == 0) colorA else colorB).copy(alpha = (alphaA * 0.55f).coerceIn(0.05f, 0.38f)),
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
    }
}
