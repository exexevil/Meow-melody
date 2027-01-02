package com.meowmelody.music.ui.scroll

import kotlin.math.abs

/**
 * Returns the pixel distance needed to move an active lyric line back toward the
 * center focus zone, or null when the line is already comfortably within that zone.
 *
 * A positive delta means the line is below center and the list should scroll forward.
 */
internal fun resolveLyricsFocusScrollDelta(
    itemOffsetPx: Int,
    itemSizePx: Int,
    viewportStartOffsetPx: Int,
    viewportEndOffsetPx: Int,
    focusZoneFraction: Float = 0.16f
): Float? {
    val viewportHeightPx = viewportEndOffsetPx - viewportStartOffsetPx
    if (itemSizePx <= 0 || viewportHeightPx <= 0 || !focusZoneFraction.isFinite()) return null

    val itemCenterPx = itemOffsetPx + itemSizePx / 2f
    val viewportCenterPx = (viewportStartOffsetPx + viewportEndOffsetPx) / 2f
    val deltaPx = itemCenterPx - viewportCenterPx
    val tolerancePx = viewportHeightPx * focusZoneFraction.coerceIn(0f, 0.45f)

    return deltaPx.takeIf { abs(it) > tolerancePx }
}
