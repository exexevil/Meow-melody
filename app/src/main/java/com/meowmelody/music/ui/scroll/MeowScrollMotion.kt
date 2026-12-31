package com.meowmelody.music.ui.scroll

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalViewConfiguration
import com.meowmelody.music.core.DeviceTier

/**
 * Shared fling policy for app-owned lazy lists. Dragging remains untouched; only the
 * post-gesture fling's starting velocity is bounded by the active device performance tier.
 */
internal val LocalMeowFlingBehavior = compositionLocalOf<FlingBehavior?> { null }

@Composable
internal fun rememberMeowFlingBehavior(tier: DeviceTier): FlingBehavior {
    val platformFling = ScrollableDefaults.flingBehavior()
    val platformMaximumVelocity = LocalViewConfiguration.current.maximumFlingVelocity
    val maxVelocityPxPerSecond = remember(platformMaximumVelocity, tier) {
        resolveMaxFlingVelocity(platformMaximumVelocity, tier)
    }

    return remember(platformFling, maxVelocityPxPerSecond) {
        VelocityCappedFlingBehavior(
            delegate = platformFling,
            maxVelocityPxPerSecond = maxVelocityPxPerSecond
        )
    }
}

@Composable
internal fun currentMeowFlingBehavior(): FlingBehavior =
    LocalMeowFlingBehavior.current ?: ScrollableDefaults.flingBehavior()

/**
 * Scale the platform-provided maximum instead of hard-coding px/dp values. This preserves
 * manufacturer density and input-device calibration while gently reducing extreme flicks.
 */
internal fun resolveMaxFlingVelocity(platformMaximumVelocity: Float, tier: DeviceTier): Float {
    if (!platformMaximumVelocity.isFinite() || platformMaximumVelocity <= 0f) return 0f
    val platformFraction = when (tier) {
        DeviceTier.LOW_END -> 0.76f
        DeviceTier.MID_RANGE -> 0.86f
        DeviceTier.HIGH_END -> 0.96f
    }
    return platformMaximumVelocity * platformFraction
}

/**
 * Pure velocity policy kept separate so both sign directions and invalid inputs are testable.
 */
internal fun limitFlingVelocity(initialVelocity: Float, maxVelocity: Float): Float {
    if (!maxVelocity.isFinite() || maxVelocity <= 0f || initialVelocity.isNaN()) return 0f
    return initialVelocity.coerceIn(-maxVelocity, maxVelocity)
}

@Stable
private class VelocityCappedFlingBehavior(
    private val delegate: FlingBehavior,
    private val maxVelocityPxPerSecond: Float
) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val cappedVelocity = limitFlingVelocity(initialVelocity, maxVelocityPxPerSecond)
        return with(delegate) { performFling(cappedVelocity) }
    }
}
