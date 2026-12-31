package com.meowmelody.music.ui.scroll

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.meowmelody.music.core.DeviceTier

/**
 * Shared fling policy for app-owned lazy lists. Dragging remains untouched; only the
 * post-gesture fling's starting velocity is bounded by the active device performance tier.
 */
internal val LocalMeowFlingBehavior = compositionLocalOf<FlingBehavior?> { null }

@Composable
internal fun rememberMeowFlingBehavior(tier: DeviceTier): FlingBehavior {
    val density = LocalDensity.current
    val platformFling = ScrollableDefaults.flingBehavior()
    val maxVelocityDpPerSecond = when (tier) {
        DeviceTier.LOW_END -> 2_800f
        DeviceTier.MID_RANGE -> 3_200f
        DeviceTier.HIGH_END -> 3_600f
    }
    val maxVelocityPxPerSecond = with(density) { maxVelocityDpPerSecond.dp.toPx() }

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
