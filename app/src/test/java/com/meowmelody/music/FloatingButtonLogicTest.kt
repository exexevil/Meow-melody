package com.meowmelody.music

import com.meowmelody.music.domain.FloatingButtonLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingButtonLogicTest {

    @Test
    fun defaultPositionPlacesButtonInLowerRightSafeCorner() {
        val bounds = FloatingButtonLogic.computeSafeBounds(
            containerWidthPx = 1080f,
            containerHeightPx = 2400f,
            buttonSizePx = 174f,
            insetLeftPx = 0f,
            insetRightPx = 0f,
            insetTopPx = 96f,
            insetBottomPx = 252f,
            edgeMarginPx = 36f
        )

        val pos = FloatingButtonLogic.resolvePixelPosition(null, null, bounds)
        assertEquals(bounds.maxX, pos.x, 0.01f)
        assertEquals(bounds.maxY, pos.y, 0.01f)
        assertEquals(1080f - 36f - 174f, pos.x, 0.01f)
        assertEquals(2400f - 252f - 36f - 174f, pos.y, 0.01f)
    }

    @Test
    fun clampingKeepsDraggedButtonInsideSafeBounds() {
        val bounds = FloatingButtonLogic.computeSafeBounds(
            containerWidthPx = 720f,
            containerHeightPx = 1600f,
            buttonSizePx = 116f,
            insetLeftPx = 16f,
            insetRightPx = 16f,
            insetTopPx = 48f,
            insetBottomPx = 168f,
            edgeMarginPx = 24f
        )

        val topLeft = FloatingButtonLogic.clampPosition(-500f, -200f, bounds)
        assertEquals(bounds.minX, topLeft.x, 0.01f)
        assertEquals(bounds.minY, topLeft.y, 0.01f)

        val bottomRight = FloatingButtonLogic.clampPosition(5000f, 9000f, bounds)
        assertEquals(bounds.maxX, bottomRight.x, 0.01f)
        assertEquals(bounds.maxY, bottomRight.y, 0.01f)
    }

    @Test
    fun normalizedCoordinatesRoundTripAndAdaptToOrientationResize() {
        val portrait = FloatingButtonLogic.computeSafeBounds(
            containerWidthPx = 720f,
            containerHeightPx = 1600f,
            buttonSizePx = 116f,
            insetLeftPx = 0f,
            insetRightPx = 0f,
            insetTopPx = 48f,
            insetBottomPx = 160f,
            edgeMarginPx = 24f
        )

        val midX = portrait.minX + portrait.width * 0.25f
        val midY = portrait.minY + portrait.height * 0.60f
        val norm = FloatingButtonLogic.toNormalized(midX, midY, portrait)
        assertEquals(0.25f, norm.x, 0.001f)
        assertEquals(0.60f, norm.y, 0.001f)

        val landscape = FloatingButtonLogic.computeSafeBounds(
            containerWidthPx = 1600f,
            containerHeightPx = 720f,
            buttonSizePx = 116f,
            insetLeftPx = 160f,
            insetRightPx = 0f,
            insetTopPx = 24f,
            insetBottomPx = 0f,
            edgeMarginPx = 24f
        )

        val resized = FloatingButtonLogic.resolvePixelPosition(norm.x, norm.y, landscape)
        assertTrue(resized.x in landscape.minX..landscape.maxX)
        assertTrue(resized.y in landscape.minY..landscape.maxY)
        assertEquals(landscape.minX + landscape.width * 0.25f, resized.x, 0.01f)
        assertEquals(landscape.minY + landscape.height * 0.60f, resized.y, 0.01f)
    }

    @Test
    fun degenerateTinyContainerDoesNotCrashOrProduceNaN() {
        val bounds = FloatingButtonLogic.computeSafeBounds(
            containerWidthPx = 50f,
            containerHeightPx = 50f,
            buttonSizePx = 120f,
            insetLeftPx = 20f,
            insetRightPx = 20f,
            insetTopPx = 20f,
            insetBottomPx = 20f,
            edgeMarginPx = 12f
        )

        assertEquals(bounds.minX, bounds.maxX, 0.01f)
        assertEquals(bounds.minY, bounds.maxY, 0.01f)
        val norm = FloatingButtonLogic.toNormalized(999f, 999f, bounds)
        assertEquals(1f, norm.x, 0.001f)
        assertEquals(1f, norm.y, 0.001f)
    }

    @Test
    fun dragExceededRespectsTouchSlop() {
        assertFalse(FloatingButtonLogic.isDragExceeded(10f, 16f))
        assertFalse(FloatingButtonLogic.isDragExceeded(16f, 16f))
        assertTrue(FloatingButtonLogic.isDragExceeded(17f, 16f))
    }
}
