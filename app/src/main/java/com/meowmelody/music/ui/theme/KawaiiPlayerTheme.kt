package com.meowmelody.music.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.meowmelody.music.core.DeviceTier

@Immutable
data class KawaiiPalette(
    val backgroundTop: Color = Color(0xFFFFEEF6),
    val backgroundMid: Color = Color(0xFFF3EBFF),
    val backgroundBottom: Color = Color(0xFFEAF6FF),
    val cardSurface: Color = Color(0xE8FFF9FC),
    val cardBorder: Color = Color(0xFFFFC2DC),
    val pastelPink: Color = Color(0xFFFF85B3),
    val pastelPinkSoft: Color = Color(0xFFFFC2DA),
    val lavender: Color = Color(0xFFC0A3FF),
    val babyBlue: Color = Color(0xFF9ED4FF),
    val peach: Color = Color(0xFFFFC3A3),
    val mint: Color = Color(0xFF9CEAD0),
    val cream: Color = Color(0xFFFFF8F2),
    val inkPrimary: Color = Color(0xFF3E2447),
    val inkSecondary: Color = Color(0xFF7A5A85),
    val buttonPrimary: Color = Color(0xFFFF7BAC),
    val buttonOnPrimary: Color = Color(0xFFFFFFFF),
    val heartColor: Color = Color(0xFFFF6EA8),
    val starColor: Color = Color(0xFFFFCE73),
    val cloudColor: Color = Color(0xCCFFFFFF)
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

private val KawaiiMaterialColors = lightColorScheme(
    primary = Color(0xFFFF7BAC),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFFC0A3FF),
    onSecondary = Color(0xFF3E2447),
    tertiary = Color(0xFF9ED4FF),
    background = Color(0xFFFFEEF6),
    onBackground = Color(0xFF3E2447),
    surface = Color(0xFFFFF9FC),
    onSurface = Color(0xFF3E2447),
    surfaceVariant = Color(0xFFF6E7F2),
    onSurfaceVariant = Color(0xFF7A5A85)
)

/**
 * Pure, unit-testable helper adapting Kawaii ambient effects to hardware tier
 * and user reduced-motion preference so low-RAM phones (e.g. realme C31) stay silky smooth.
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
 * Strictly isolated pastel MaterialTheme wrapper for the Kawaii Anime Player.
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
