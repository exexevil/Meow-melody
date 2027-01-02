package com.meowmelody.music.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.meowmelody.music.core.DeviceTier

/**
 * Black Kawaii palette: a near-black plum atmosphere with bright pastel accents.
 * The player remains unmistakably Kawaii without using a light/white canvas.
 */
@Immutable
data class KawaiiPalette(
    val backgroundTop: Color = Color(0xFF08070C),
    val backgroundMid: Color = Color(0xFF100B18),
    val backgroundBottom: Color = Color(0xFF070A10),
    val cardSurface: Color = Color(0xF0181420),
    val cardBorder: Color = Color(0x66F29BCB),
    val pastelPink: Color = Color(0xFFFF8CB9),
    val pastelPinkSoft: Color = Color(0xFFD96F9B),
    val lavender: Color = Color(0xFFB89CFF),
    val babyBlue: Color = Color(0xFF86D3FF),
    val peach: Color = Color(0xFFFFB38F),
    val mint: Color = Color(0xFF8EE7CC),
    val cream: Color = Color(0xFF28202C),
    val inkPrimary: Color = Color(0xFFFFF5FB),
    val inkSecondary: Color = Color(0xFFD1BFD2),
    val buttonPrimary: Color = Color(0xFFFF84B4),
    val buttonOnPrimary: Color = Color(0xFF301321),
    val heartColor: Color = Color(0xFFFF84B4),
    val starColor: Color = Color(0xFFFFD47F),
    val cloudColor: Color = Color(0x42FFF3FA),
    // The mascot has cream fur, so its outline must stay dark even though UI text is light.
    val mascotOutline: Color = Color(0xFF513448)
)

@Immutable
data class KawaiiMotionConfig(
    val maxParticles: Int,
    val animateClouds: Boolean,
    val animateParticles: Boolean,
    val animateMascot: Boolean,
    val frameStepMs: Int
)

val LocalKawaiiPalette = staticCompositionLocalOf { KawaiiPalette() }

private val KawaiiMaterialColors = darkColorScheme(
    primary = Color(0xFFFF84B4),
    onPrimary = Color(0xFF301321),
    primaryContainer = Color(0xFF5D2946),
    onPrimaryContainer = Color(0xFFFFD8E8),
    secondary = Color(0xFFB89CFF),
    onSecondary = Color(0xFF241634),
    secondaryContainer = Color(0xFF3A2B54),
    onSecondaryContainer = Color(0xFFE9DDFF),
    tertiary = Color(0xFF86D3FF),
    onTertiary = Color(0xFF102738),
    tertiaryContainer = Color(0xFF1A4256),
    onTertiaryContainer = Color(0xFFCDEEFF),
    background = Color(0xFF08070C),
    onBackground = Color(0xFFFFF5FB),
    surface = Color(0xFF181420),
    onSurface = Color(0xFFFFF5FB),
    surfaceVariant = Color(0xFF282130),
    onSurfaceVariant = Color(0xFFD1BFD2),
    outline = Color(0xFF94758D),
    outlineVariant = Color(0xFF51424F)
)

/**
 * Pure, unit-testable helper adapting Kawaii ambient effects to hardware tier
 * and user reduced-motion preference so low-RAM phones stay responsive.
 */
fun resolveKawaiiMotionConfig(
    tier: DeviceTier,
    reducedMotion: Boolean,
    fullPerformanceMode: Boolean = false
): KawaiiMotionConfig {
    if (reducedMotion) {
        return KawaiiMotionConfig(
            maxParticles = 4,
            animateClouds = false,
            animateParticles = false,
            animateMascot = false,
            frameStepMs = 0
        )
    }
    if (fullPerformanceMode) {
        return KawaiiMotionConfig(
            maxParticles = 44,
            animateClouds = true,
            animateParticles = true,
            animateMascot = true,
            frameStepMs = 16
        )
    }
    return when (tier) {
        DeviceTier.LOW_END -> KawaiiMotionConfig(
            maxParticles = 6,
            animateClouds = false,
            animateParticles = true,
            animateMascot = true,
            frameStepMs = 45
        )
        DeviceTier.MID_RANGE -> KawaiiMotionConfig(
            maxParticles = 12,
            animateClouds = true,
            animateParticles = true,
            animateMascot = true,
            frameStepMs = 33
        )
        DeviceTier.HIGH_END -> KawaiiMotionConfig(
            maxParticles = 20,
            animateClouds = true,
            animateParticles = true,
            animateMascot = true,
            frameStepMs = 22
        )
    }
}

/**
 * Isolated dark MaterialTheme wrapper for the Kawaii Anime Player.
 * Applied ONLY inside NowPlayingScreen when PlayerThemeStyle.KAWAII_ANIME is active.
 */
@Composable
fun KawaiiPlayerTheme(content: @Composable () -> Unit) {
    val palette = KawaiiPalette()
    CompositionLocalProvider(LocalKawaiiPalette provides palette) {
        MaterialTheme(
            colorScheme = KawaiiMaterialColors,
            content = content
        )
    }
}


/**
 * Advances a normalized looping animation by elapsed time instead of a fixed amount per frame.
 * The same duration therefore produces the same motion speed at different device frame budgets.
 */
internal fun advanceKawaiiLoopProgress(
    currentProgress: Float,
    elapsedNanos: Long,
    durationMs: Int
): Float {
    if (durationMs <= 0) return 0f
    val durationNanos = durationMs.toLong() * 1_000_000L
    val next = currentProgress.coerceIn(0f, 1f).toDouble() +
        elapsedNanos.coerceAtLeast(0L).toDouble() / durationNanos.toDouble()
    return (next % 1.0).toFloat()
}
