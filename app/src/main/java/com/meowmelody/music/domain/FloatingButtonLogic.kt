package com.meowmelody.music.domain

/**
 * Pure, unit-testable coordinate & boundary math for the freely draggable Floating Music Button.
 * Guarantees safe clamping across screen sizes, orientations, density, insets, and nav placements.
 */
object FloatingButtonLogic {

    data class SafeBoundsPx(
        val minX: Float,
        val maxX: Float,
        val minY: Float,
        val maxY: Float
    ) {
        val width: Float get() = (maxX - minX).coerceAtLeast(0f)
        val height: Float get() = (maxY - minY).coerceAtLeast(0f)
    }

    data class PositionPx(val x: Float, val y: Float)

    data class NormalizedPosition(val x: Float, val y: Float)

    /**
     * Computes usable top-left origin bounds for a square floating button of [buttonSizePx]
     * inside a container of [containerWidthPx] x [containerHeightPx].
     */
    fun computeSafeBounds(
        containerWidthPx: Float,
        containerHeightPx: Float,
        buttonSizePx: Float,
        insetLeftPx: Float,
        insetRightPx: Float,
        insetTopPx: Float,
        insetBottomPx: Float,
        edgeMarginPx: Float
    ): SafeBoundsPx {
        val minX = (insetLeftPx + edgeMarginPx).coerceAtLeast(0f)
        val maxX = (containerWidthPx - insetRightPx - edgeMarginPx - buttonSizePx).coerceAtLeast(minX)
        val minY = (insetTopPx + edgeMarginPx).coerceAtLeast(0f)
        val maxY = (containerHeightPx - insetBottomPx - edgeMarginPx - buttonSizePx).coerceAtLeast(minY)
        return SafeBoundsPx(minX = minX, maxX = maxX, minY = minY, maxY = maxY)
    }

    /**
     * Resolves saved normalized coordinates (or default lower-right above nav) into clamped pixel coordinates.
     */
    fun resolvePixelPosition(
        normalizedX: Float?,
        normalizedY: Float?,
        bounds: SafeBoundsPx
    ): PositionPx {
        val nx = (normalizedX ?: 1f).coerceIn(0f, 1f)
        val ny = (normalizedY ?: 1f).coerceIn(0f, 1f)
        return PositionPx(
            x = (bounds.minX + nx * bounds.width).coerceIn(bounds.minX, bounds.maxX),
            y = (bounds.minY + ny * bounds.height).coerceIn(bounds.minY, bounds.maxY)
        )
    }

    fun clampPosition(x: Float, y: Float, bounds: SafeBoundsPx): PositionPx {
        return PositionPx(
            x = x.coerceIn(bounds.minX, bounds.maxX),
            y = y.coerceIn(bounds.minY, bounds.maxY)
        )
    }

    fun toNormalized(x: Float, y: Float, bounds: SafeBoundsPx): NormalizedPosition {
        val clamped = clampPosition(x, y, bounds)
        val nx = if (bounds.width > 0.5f) (clamped.x - bounds.minX) / bounds.width else 1f
        val ny = if (bounds.height > 0.5f) (clamped.y - bounds.minY) / bounds.height else 1f
        return NormalizedPosition(
            x = nx.coerceIn(0f, 1f),
            y = ny.coerceIn(0f, 1f)
        )
    }

    /**
     * Distinguishes a deliberate tap from a drag gesture using total pointer displacement.
     */
    fun isDragExceeded(accumulatedDistancePx: Float, touchSlopPx: Float): Boolean {
        return accumulatedDistancePx > touchSlopPx.coerceAtLeast(1f)
    }
}
